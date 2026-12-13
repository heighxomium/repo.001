#!/usr/bin/env python3
"""Image-dataset producer: fetch the API's icon art into bundled media files.

The text datasets already carry the identity key of every icon family
(`HeroSkill.skillId`, `AcademySpell/AcademyTalent/AcademyRole.id`, equipment
`id`), so the app derives icon paths from them — `icons/skills/{id}.webp` and
siblings (docs/main/data.md, "Media datasets"). This producer owns the bytes
behind those paths as its own task with its own manifest, independent of the
text producers (docs/main/data.md "Media datasets"): a failing
image host never touches a text refresh, and every file it writes is
content-hash-stable (never re-written for identical bytes).

Families and their upstream identity:

  icons/skills/{skillId}.webp    hero detail  heroskilllist[].skilllist[].skillicon
  icons/spells/{id}.webp         /api/academy/spells    data.__data.skillid + skillicon
  icons/talents/{id}.webp        /api/academy/emblems   data.emblemskill.skillid + skillicon
  icons/emblems/{id}.webp        /api/academy/roles     data.emblem_id + emblem_icon
  icons/equipment/{equipid}.webp /api/academy/equipment equipid + equipicon (Academy id space)
  items/portraits/{catalogId}.webp  same feed, resolved through `catalogId` ONLY

Two equipment id spaces exist and collide numerically (Academy `2008` is
Corrosion Scythe; catalogue `2008` is Ice Queen Wand). `AssetImage` reads
`items/portraits/{catalogueId}.webp`, so `items` NEVER keys by raw `equipid`:
an equipment icon lands in `items/portraits/` only under its verified `catalogId`
(name join + reviewed overrides), while every Academy row also lands under its
own id in `icons/equipment/`.

Policy: wsrv.nl proxy URLs request a bounded square WebP (`output=webp&w=…&h=…&fit=cover`),
so `.webp` files are real WebP at icon resolution rather than full-size PNG/SVG bytes.
Bytes still pass a magic-byte check (webp/png/jpeg — raw SVG and HTML are rejected per
file) and are stored as fetched, so the manifest is hash-stable by construction. A
per-file failure logs a warning and leaves the previous file untouched — the same
left-untouched semantics as the text stages. The manifest (`icons/manifest.json`)
records per file: sha256, bytes, width, height, source URL and fetchedAt; identical
content keeps its existing entry verbatim, so unchanged runs rewrite nothing.

Images use their own downloader because icon URLs sit behind the wsrv.nl image
proxy rather than the Rone API hosts; both the initial host and every redirect
target are restricted to the documented HTTPS image hosts (`wsrv.nl`,
`images.weserv.nl`, `akmweb.youngjoygame.com`).

Run:
  python3 -m scripts.datasets.build_image_assets --stage all --input-dir test/api
  python3 -m scripts.datasets.build_image_assets --stage all --fetch
"""
from __future__ import annotations

import argparse
import hashlib
import logging
import struct
import sys
import time
from collections.abc import Callable, Iterable, Mapping, Sequence
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import parse_qsl, urlencode, urlparse, urlunparse
from urllib.request import HTTPRedirectHandler, Request, build_opener

try:  # package import (scripts.datasets.build_image_assets) used by the unit tests
    from .build_academy_assets import _catalog_item_ids, merge_pages, resolve_catalog_id
    from .build_hero_enrichment import project_roster
    from .rone_assets import atomic_write_json, load_json_document, positive_int
    from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages
except ImportError:  # direct script execution: python3 -m scripts.datasets.build_image_assets
    from build_academy_assets import _catalog_item_ids, merge_pages, resolve_catalog_id
    from build_hero_enrichment import project_roster
    from rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages

    from rone_assets import atomic_write_json, load_json_document, positive_int

LOGGER = logging.getLogger("build_image_assets")

ASSETS = Path(__file__).resolve().parents[2] / "app" / "src" / "main" / "assets"
MANIFEST_SCHEMA_VERSION = 1
MAX_IMAGE_BYTES = 4 * 1024 * 1024
IMAGE_FETCH_TIMEOUT_SECONDS = 15
IMAGE_FETCH_ATTEMPTS = 3
IMAGE_FETCH_INTERVAL_SECONDS = 0.05

FAMILY_DIRS: dict[str, str] = {
    "skills": "icons/skills",
    "spells": "icons/spells",
    "talents": "icons/talents",
    "emblems": "icons/emblems",
    "equipment": "icons/equipment",
    "items": "items/portraits",
}
FAMILY_EDGE_PX: dict[str, int] = {
    "skills": 96,
    "spells": 96,
    "talents": 96,
    "emblems": 96,
    "equipment": 128,
    "items": 128,
}
ALLOWED_IMAGE_HOSTS = frozenset({"wsrv.nl", "images.weserv.nl", "akmweb.youngjoygame.com"})
PROXY_HOSTS = frozenset({"wsrv.nl", "images.weserv.nl"})
STAGES: tuple[str, ...] = ("all", *FAMILY_DIRS)


@dataclass(frozen=True)
class IconTarget:
    """One icon the producer owns: its family, stable id, target path and source URL."""

    family: str
    key: int
    path: str
    source_url: str


# --------------------------------------------------------------------------- #
# Image bytes: magic check, dimensions, hashing
# --------------------------------------------------------------------------- #

def sniff_image(data: bytes) -> str:
    """Return the image format, or raise RoneError for anything that is not one.

    Only webp/png/jpeg pass: the app decodes with the platform bitmap decoders,
    and upstream's SVG/HTML error pages would otherwise land in the bundle as
    fake icons.
    """
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return "png"
    if data[:3] == b"\xff\xd8\xff":
        return "jpeg"
    head = data[:16].decode("utf-8", "replace").strip().lower()
    raise RoneError(f"response is not a webp/png/jpeg image (looks like {head[:40]!r})")


def image_size(data: bytes, image_format: str) -> tuple[int, int] | None:
    """Best-effort (width, height) from the header; None when undecodable.

    Good enough for manifest auditing — the validator only needs to notice
    absurd dimensions, not re-render the file.
    """
    try:
        if image_format == "png" and len(data) >= 24 and data[12:16] == b"IHDR":
            width, height = struct.unpack(">II", data[16:24])
            return width, height
        if image_format == "webp" and len(data) >= 16:
            chunk = data[12:16]
            if chunk == b"VP8X" and len(data) >= 30:
                width = int.from_bytes(data[24:27], "little") + 1
                height = int.from_bytes(data[27:30], "little") + 1
                return width, height
            if chunk == b"VP8L" and len(data) >= 25:
                bits = int.from_bytes(data[21:25], "little")
                return (bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1
            if chunk == b"VP8 " and len(data) >= 30:
                width, height = struct.unpack("<HH", data[26:30])
                return width & 0x3FFF, height & 0x3FFF
    except (struct.error, IndexError, ValueError):  # pragma: no cover - header paranoia
        return None
    return None


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


# --------------------------------------------------------------------------- #
# Payload extraction (shapes mirror the text producers' strict navigation)
# --------------------------------------------------------------------------- #

def _records_of(payload: Mapping[str, Any], context: str) -> Sequence[Mapping[str, Any]]:
    data = payload.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{context}: data must be an object")
    records = data.get("records")
    if not isinstance(records, list) or not all(isinstance(r, dict) for r in records):
        raise RoneError(f"{context}: data.records must be an array of objects")
    return records


def _data_of(record: Mapping[str, Any], context: str) -> Mapping[str, Any]:
    data = record.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{context}: record.data must be an object")
    return data


def validated_image_url(value: str) -> str:
    """Reject non-HTTPS URLs, credentials, non-standard ports and off-allowlist hosts."""
    try:
        parsed = urlparse(value.strip())
        hostname = parsed.hostname
        port = parsed.port
    except ValueError as exc:
        raise RoneError("image URL is malformed") from exc
    if parsed.scheme != "https" or hostname not in ALLOWED_IMAGE_HOSTS or parsed.username or parsed.password:
        raise RoneError(f"image URL host is not allowlisted: {hostname!r}")
    if port not in (None, 443):
        raise RoneError("image URL must use the standard HTTPS port")
    return value.strip()


def normalize_icon_url(value: str, edge_px: int) -> str:
    """Pin wsrv.nl proxy URLs to a bounded square WebP so `.webp` files are real WebP."""
    url = validated_image_url(value)
    parsed = urlparse(url)
    if parsed.hostname not in PROXY_HOSTS:
        return url
    edge = positive_int(edge_px, "icon edge")
    query = [
        (key, val)
        for key, val in parse_qsl(parsed.query, keep_blank_values=True)
        if key not in {"w", "h", "fit", "output", "q"}
    ]
    query.extend([("w", str(edge)), ("h", str(edge)), ("fit", "cover"), ("output", "webp")])
    return urlunparse(parsed._replace(query=urlencode(query)))


def _icon_url(value: Any) -> str | None:
    """An http(s) icon URL, or None when the row publishes no icon."""
    if not isinstance(value, str):
        return None
    value = value.strip()
    if not value.startswith(("http://", "https://")):
        return None  # reference tokens like "@__data.skillicon" never reach here
    return value


def _target(family: str, key: Any, url: Any, context: str) -> IconTarget | None:
    raw_url = _icon_url(url)
    if raw_url is None:
        return None
    identifier = positive_int(key, f"{context}: id")
    return IconTarget(
        family=family,
        key=identifier,
        path=f"{FAMILY_DIRS[family]}/{identifier}.webp",
        source_url=normalize_icon_url(raw_url, FAMILY_EDGE_PX[family]),
    )


def extract_skills(pages: Iterable[Mapping[str, Any]]) -> list[IconTarget]:
    """Hero detail pages → skill icons (heroskilllist[].skilllist[])."""
    targets: list[IconTarget] = []
    for page in pages:
        for record in _records_of(page, "/api/heroes/{id}"):
            data = _data_of(record, "/api/heroes/{id}")
            hero = data.get("hero")
            hero_data = hero.get("data") if isinstance(hero, dict) else None
            if not isinstance(hero_data, dict):
                raise RoneError("/api/heroes/{id}: record.data.hero.data must be an object")
            kits = hero_data.get("heroskilllist")
            if not isinstance(kits, list):
                raise RoneError("/api/heroes/{id}: heroskilllist must be an array")
            for kit_index, kit in enumerate(kits, start=1):
                if not isinstance(kit, dict):
                    raise RoneError(f"/api/heroes/{{id}}: heroskilllist[{kit_index}] must be an object")
                rows = kit.get("skilllist")
                if not isinstance(rows, list):
                    raise RoneError(f"/api/heroes/{{id}}: heroskilllist[{kit_index}].skilllist must be an array")
                for row_index, row in enumerate(rows, start=1):
                    context = f"/api/heroes/{{id}}: skilllist[{row_index}]"
                    if not isinstance(row, dict):
                        raise RoneError(f"{context} must be an object")
                    target = _target("skills", row.get("skillid"), row.get("skillicon"), context)
                    if target is not None:
                        targets.append(target)
    return targets


def extract_spells(pages: Iterable[Mapping[str, Any]]) -> list[IconTarget]:
    """/academy/spells → spell icons (the authoritative `data.__data` block)."""
    targets: list[IconTarget] = []
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/academy/spells"), start=1):
            data = _data_of(record, f"/api/academy/spells: records[{index}]")
            inner = data.get("__data")
            if not isinstance(inner, dict):
                raise RoneError(f"/api/academy/spells: records[{index}].data.__data must be an object")
            target = _target(
                "spells",
                inner.get("skillid"),
                inner.get("skillicon"),
                f"/api/academy/spells: records[{index}]",
            )
            if target is not None:
                targets.append(target)
    return targets


def extract_talents(pages: Iterable[Mapping[str, Any]]) -> list[IconTarget]:
    """/academy/emblems → talent icons (data.emblemskill)."""
    targets: list[IconTarget] = []
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/academy/emblems"), start=1):
            data = _data_of(record, f"/api/academy/emblems: records[{index}]")
            skill = data.get("emblemskill")
            if not isinstance(skill, dict):
                raise RoneError(f"/api/academy/emblems: records[{index}].data.emblemskill must be an object")
            target = _target(
                "talents",
                skill.get("skillid"),
                skill.get("skillicon"),
                f"/api/academy/emblems: records[{index}]",
            )
            if target is not None:
                targets.append(target)
    return targets


def extract_emblems(pages: Iterable[Mapping[str, Any]]) -> list[IconTarget]:
    """/academy/roles → emblem-set icons (emblem_id + emblem_icon)."""
    targets: list[IconTarget] = []
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/academy/roles"), start=1):
            data = _data_of(record, f"/api/academy/roles: records[{index}]")
            target = _target(
                "emblems",
                data.get("emblem_id"),
                data.get("emblem_icon"),
                f"/api/academy/roles: records[{index}]",
            )
            if target is not None:
                targets.append(target)
    return targets


def extract_equipment(pages: Iterable[Mapping[str, Any]]) -> list[IconTarget]:
    """/academy/equipment → Academy-id equipment icons (`icons/equipment/{equipid}.webp`)."""
    targets: list[IconTarget] = []
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/academy/equipment"), start=1):
            data = _data_of(record, f"/api/academy/equipment: records[{index}]")
            target = _target(
                "equipment",
                data.get("equipid"),
                data.get("equipicon"),
                f"/api/academy/equipment: records[{index}]",
            )
            if target is not None:
                targets.append(target)
    return targets


def extract_items(
    pages: Iterable[Mapping[str, Any]],
    catalog_item_ids: Mapping[str, int],
) -> list[IconTarget]:
    """/academy/equipment → `items/portraits/{catalogId}.webp`, ONLY via verified `catalogId`.

    Never keyed by raw `equipid`: Academy `1001` is Dagger while catalogue `1001`
    is Blade of Despair. Unresolved Academy rows stay in `icons/equipment/` only.
    """
    targets: list[IconTarget] = []
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/academy/equipment"), start=1):
            context = f"/api/academy/equipment: records[{index}]"
            data = _data_of(record, context)
            name = data.get("equipname")
            catalog_id = resolve_catalog_id(name if isinstance(name, str) else "", catalog_item_ids)
            if catalog_id <= 0:
                continue
            target = _target("items", catalog_id, data.get("equipicon"), context)
            if target is not None:
                targets.append(target)
    return targets


_EXTRACTORS: dict[str, Callable[[Iterable[Mapping[str, Any]]], list[IconTarget]]] = {
    "skills": extract_skills,
    "spells": extract_spells,
    "talents": extract_talents,
    "emblems": extract_emblems,
    "equipment": extract_equipment,
}


def collect_targets(
    source: CapturedSource | LiveSource,
    families: Sequence[str],
    *,
    catalog_item_ids: Mapping[str, int] | None = None,
) -> list[IconTarget]:
    """Every icon target for the requested families, de-duplicated per family/id."""
    wanted = tuple(families)
    unknown = set(wanted) - set(FAMILY_DIRS)
    if unknown:
        raise RoneError(f"unknown image families: {sorted(unknown)}")
    if "items" in wanted and catalog_item_ids is None:
        catalog_item_ids = _catalog_item_ids(ASSETS / "catalog" / "items.json")
    collected: list[IconTarget] = []
    # family -> (upstream source name, extractor input). `equipment` and `items` read
    # the same `/academy/equipment` response through two different projections, so a
    # `--stage all` run used to ask for that page twice. Keying on a source *name*
    # (not on the bound method's identity) keeps the sharing explicit.
    sources: dict[str, str] = {
        "skills": "heroes",
        "spells": "spells",
        "talents": "emblems",
        "emblems": "roles",
        "equipment": "equipment",
        "items": "equipment",
    }
    fetches: dict[str, Callable[[], list[Mapping[str, Any]]]] = {
        "heroes": lambda: [page for hero_id in source.hero_ids() for page in source.hero_detail(hero_id)],
        "spells": source.spells,
        "emblems": source.emblems,
        "roles": source.roles,
        "equipment": source.equipment,
    }
    # One fetch per source name; the manifest is written with sort_keys, so caching
    # cannot change file order or output bytes.
    memo: dict[str, list[Mapping[str, Any]]] = {}

    def pages_for(family: str) -> list[Mapping[str, Any]]:
        name = sources[family]
        if name not in memo:
            memo[name] = fetches[name]()
        return memo[name]

    for family in wanted:
        pages = pages_for(family)
        if family == "items":
            family_targets = extract_items(pages, catalog_item_ids or {})
        else:
            family_targets = _EXTRACTORS[family](pages)
        seen: dict[int, str] = {}
        for target in family_targets:
            previous = seen.get(target.key)
            if previous is None:
                seen[target.key] = target.source_url
                collected.append(target)
            elif previous != target.source_url:
                LOGGER.warning(
                    "%s icon %d published by two URLs; keeping the first",
                    family, target.key,
                )
    return collected


# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

class CapturedSource:
    """Replays captured API responses (`test/api` route layout) — no network."""

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    def _read(self, name: str) -> Mapping[str, Any]:
        path = self.directory / name
        if not path.is_file():
            raise RoneError(f"no captured response for {name} in {self.directory}")
        return load_json_document(path, name)

    def hero_ids(self) -> list[int]:
        ids = sorted(int(path.stem) for path in (self.directory / "heroes").glob("*.json") if path.stem.isdigit())
        if not ids:
            raise RoneError(f"no captured hero detail responses in {self.directory / 'heroes'}")
        return ids

    def hero_detail(self, hero_id: int) -> list[Mapping[str, Any]]:
        return [self._read(f"heroes/{hero_id}.json")]

    def spells(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/spells.json")]

    def emblems(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/emblems.json")]

    def roles(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/roles.json")]

    def equipment(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/equipment.json")]


class LiveSource:
    """Fetches the same routes the text producers use, throttled inside the rate limit.

    ``fetcher`` and ``sleeper`` are injectable so tests run without a network.
    """

    def __init__(self, base_url: str = API_BASES[0], *, fetcher: Any = None, sleeper: Any = None) -> None:
        self.base_url = base_url
        self._fetch = fetcher if fetcher is not None else fetch_pages
        self._sleep = sleeper if sleeper is not None else time.sleep
        self._last_request = 0.0

    def _pages(self, path: str, params: Mapping[str, Any] | None = None) -> list[Mapping[str, Any]]:
        now = time.monotonic()
        wait = self._last_request + MIN_REQUEST_INTERVAL_SECONDS - now
        if wait > 0:
            self._sleep(wait)
        self._last_request = time.monotonic()
        return list(self._fetch(path, dict(params or {}), base_url=self.base_url))

    def hero_ids(self) -> list[int]:
        # `/api/heroes` publishes `record.data.hero_id` (not `id`); share the text
        # producer's roster projection so the two cannot drift apart again.
        roster = project_roster(merge_pages(self._pages("/api/heroes", {"size": 1000}), "/api/heroes"))
        return sorted(roster)

    def hero_detail(self, hero_id: int) -> list[Mapping[str, Any]]:
        return self._pages(f"/api/heroes/{hero_id}")

    def spells(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/spells")

    def emblems(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/emblems")

    def roles(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/roles")

    def equipment(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/equipment")


# --------------------------------------------------------------------------- #
# Download + manifest
# --------------------------------------------------------------------------- #

class AllowlistedImageRedirectHandler(HTTPRedirectHandler):
    """Reject redirects to hosts outside the documented image proxy / CDN hosts."""

    def redirect_request(
        self, request: Request, file: Any, code: int, message: str, headers: Any, new_url: str,
    ) -> Request | None:
        validated_image_url(new_url)
        return super().redirect_request(request, file, code, message, headers, new_url)


def image_http_get(url: str, timeout: float = IMAGE_FETCH_TIMEOUT_SECONDS) -> bytes:
    """One GET for image bytes on allowlisted HTTPS hosts, with allowlisted redirects."""
    validated_image_url(url)
    request = Request(url, headers={"User-Agent": "mlbb-plus-image-build/1.0", "Accept": "image/*"})
    opener = build_opener(AllowlistedImageRedirectHandler())
    with opener.open(request, timeout=timeout) as response:
        body = response.read(MAX_IMAGE_BYTES + 1)
    if len(body) > MAX_IMAGE_BYTES:
        raise RoneError(f"{url}: image exceeds the {MAX_IMAGE_BYTES // (1024 * 1024)} MiB safety limit")
    return body


def fetch_image(url: str, transport: Callable[[str, float], bytes], sleeper: Callable[[float], Any]) -> bytes:
    """Download one icon with bounded retries; per-file failures surface as RoneError."""
    last_error: Exception | None = None
    for attempt in range(1, IMAGE_FETCH_ATTEMPTS + 1):
        try:
            return transport(url, IMAGE_FETCH_TIMEOUT_SECONDS)
        except Exception as exc:  # noqa: BLE001 - every transport raises its own type
            last_error = exc
            if attempt < IMAGE_FETCH_ATTEMPTS:
                sleeper(float(attempt))
    raise RoneError(f"{url}: image download failed after {IMAGE_FETCH_ATTEMPTS} attempts: {last_error}")


def manifest_path(assets_dir: Path) -> Path:
    return assets_dir / "icons" / "manifest.json"


def load_manifest(path: Path) -> dict[str, Any]:
    if not path.is_file():
        return {"schemaVersion": MANIFEST_SCHEMA_VERSION, "updated": "", "families": {}}
    document = load_json_document(path, "icons/manifest.json")
    schema = document.get("schemaVersion")
    if schema != MANIFEST_SCHEMA_VERSION:
        raise RoneError(f"icons/manifest.json: unsupported schemaVersion {schema!r}")
    if not isinstance(document.get("families"), dict):
        raise RoneError("icons/manifest.json: families must be an object")
    return dict(document)


def build(
    targets: Sequence[IconTarget],
    assets_dir: Path,
    *,
    transport: Callable[[str, float], bytes],
    sleeper: Callable[[float], Any] = time.sleep,
    dry_run: bool = False,
    manifest: Mapping[str, Any] | None = None,
    today: str | None = None,
) -> dict[str, Any]:
    """Fetch and stage every target; return the updated manifest document.

    Identical bytes keep their existing entry verbatim (content-hash skip), so an
    unchanged run rewrites neither files nor manifest. Per-file download/parse
    failures warn and leave the previous file untouched.
    """
    document = dict(manifest if manifest is not None else load_manifest(manifest_path(assets_dir)))
    families: dict[str, dict[str, Any]] = {name: dict(rows) for name, rows in document.get("families", {}).items()}
    stamp = today or datetime.now(timezone.utc).date().isoformat()
    written = skipped = failed = 0

    for target in sorted(targets, key=lambda t: (t.family, t.key)):
        try:
            data = fetch_image(target.source_url, transport, sleeper)
            sleeper(IMAGE_FETCH_INTERVAL_SECONDS)  # pace the icon CDN between files
            image_format = sniff_image(data)
            digest = sha256_hex(data)
            width, height = image_size(data, image_format)
        except RoneError as exc:
            LOGGER.warning("%s: left untouched (%s)", target.path, exc)
            failed += 1
            continue

        rows = families.setdefault(target.family, {})
        existing = rows.get(target.path)
        if isinstance(existing, dict) and existing.get("sha256") == digest:
            skipped += 1
            continue

        record: dict[str, Any] = {
            "sha256": digest,
            "bytes": len(data),
            "source": target.source_url,
            "fetchedAt": stamp,
        }
        if width is not None and height is not None:
            record["width"] = width
            record["height"] = height
        rows[target.path] = record
        if not dry_run:
            destination = assets_dir / target.path
            destination.parent.mkdir(parents=True, exist_ok=True)
            temporary = destination.with_name(destination.name + ".tmp")
            temporary.write_bytes(data)
            temporary.replace(destination)
        written += 1
        LOGGER.info("%s: %s (%d bytes)", target.path, "staged" if not dry_run else "would write", len(data))

    changed = written > 0
    document["families"] = families
    if changed or not document.get("updated"):
        document["updated"] = stamp
    document["schemaVersion"] = MANIFEST_SCHEMA_VERSION
    if changed and not dry_run:
        atomic_write_json(manifest_path(assets_dir), document)
    LOGGER.info(
        "images: %d written, %d unchanged, %d failed (left untouched)",
        written, skipped, failed,
    )
    return document


# --------------------------------------------------------------------------- #
# Verification (shared with scripts/validation/validate_assets.py and the tests)
# --------------------------------------------------------------------------- #

def verify_manifest(assets_dir: Path, manifest: Mapping[str, Any]) -> list[str]:
    """Manifest integrity problems: missing files, hash/size drift, malformed entries."""
    problems: list[str] = []
    for family, rows in manifest.get("families", {}).items():
        if family not in FAMILY_DIRS:
            problems.append(f"manifest: unknown family {family!r}")
            continue
        if not isinstance(rows, dict):
            problems.append(f"manifest: family {family!r} must map paths to entries")
            continue
        for path, entry in rows.items():
            file_path = assets_dir / path
            if not isinstance(entry, dict):
                problems.append(f"manifest: {path} entry must be an object")
                continue
            if not file_path.is_file():
                problems.append(f"manifest: {path} is listed but missing on disk")
                continue
            data = file_path.read_bytes()
            digest = sha256_hex(data)
            if entry.get("sha256") != digest:
                problems.append(
                    f"manifest: {path} sha256 drifted "
                    f"(manifest {str(entry.get('sha256'))[:12]}…, disk {digest[:12]}…)"
                )
            if entry.get("bytes") != len(data):
                problems.append(f"manifest: {path} byte count drifted ({entry.get('bytes')} vs {len(data)})")
    return problems


def manifest_orphans(assets_dir: Path, manifest: Mapping[str, Any], families: Sequence[str] | None = None) -> list[str]:
    """Files on disk under the family dirs that the manifest does not claim."""
    claimed = {
        path
        for rows in manifest.get("families", {}).values()
        if isinstance(rows, dict)
        for path in rows
    }
    orphans: list[str] = []
    for family in tuple(families) if families is not None else tuple(FAMILY_DIRS):
        directory = assets_dir / FAMILY_DIRS[family]
        if not directory.is_dir():
            continue
        for file_path in sorted(directory.iterdir()):
            if file_path.name == "manifest.json" or not file_path.is_file():
                continue
            relative = f"{FAMILY_DIRS[family]}/{file_path.name}"
            if relative not in claimed:
                orphans.append(relative)
    return orphans


# --------------------------------------------------------------------------- #
# CLI
# --------------------------------------------------------------------------- #

def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Build the bundled image datasets from API icon URLs.")
    parser.add_argument("--stage", choices=STAGES, default="all", help="image family to build (default: all)")
    parser.add_argument("--fetch", action="store_true", help="fetch payloads from the Rone hosts (CI)")
    parser.add_argument("--input-dir", help="replay captured API responses instead (e.g. test/api)")
    parser.add_argument("--assets-dir", default=str(ASSETS), help="bundled assets directory")
    parser.add_argument("--dry-run", action="store_true", help="report what would change; write nothing")
    args = parser.parse_args(argv)

    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    if args.fetch and args.input_dir:
        parser.error("--fetch and --input-dir are mutually exclusive")
    if not args.fetch and not args.input_dir:
        parser.error("choose --fetch (live) or --input-dir <captures> (replay)")

    assets_dir = Path(args.assets_dir)
    families = tuple(FAMILY_DIRS) if args.stage == "all" else (args.stage,)

    def run() -> int:
        source = CapturedSource(Path(args.input_dir)) if args.input_dir else LiveSource()
        manifest = load_manifest(manifest_path(assets_dir))
        catalog_ids = _catalog_item_ids(assets_dir / "catalog" / "items.json") if "items" in families else None
        targets = collect_targets(source, families, catalog_item_ids=catalog_ids)
        LOGGER.info("image targets: %d (%s)", len(targets), ", ".join(families))
        document = build(
            targets,
            assets_dir,
            transport=image_http_get,
            dry_run=args.dry_run,
            manifest=manifest,
        )
        if args.dry_run:
            return 0
        # Self-check before the post-build validator runs: a manifest that disagrees
        # with the bytes on disk, or a leftover file no entry claims, used to surface
        # only after every stage had already finished (Worker (Main) #47693006311).
        problems = verify_manifest(assets_dir, document)
        orphans = manifest_orphans(assets_dir, document, families=families)
        # items/portraits/ holds a curated legacy set that predates the manifest, so an
        # unclaimed file there is a warning; every other family is fully producer-owned,
        # and an unclaimed file is a stale leftover that breaks the post-build validator.
        hard_orphans = [o for o in orphans if not o.startswith("items/")]
        for soft in (o for o in orphans if o.startswith("items/")):
            LOGGER.warning("%s is not in the manifest (curated legacy file?)", soft)
        if problems or hard_orphans:
            for problem in problems[:5]:
                LOGGER.error("%s", problem)
            for orphan in hard_orphans[:5]:
                LOGGER.error("unclaimed file under a family directory: %s", orphan)
            raise RoneError(
                f"image output failed its own check: {len(problems)} manifest problem(s), "
                f"{len(hard_orphans)} unclaimed file(s)"
            )
        return 0

    try:
        return run()
    except RoneError as exc:
        LOGGER.error("%s", exc)
        return 1


if __name__ == "__main__":
    sys.exit(main())
