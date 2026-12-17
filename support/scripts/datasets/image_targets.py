"""Payload extraction (shapes mirror the text producers' strict navigation): decoded
pages to the icon targets each family owns."""

from __future__ import annotations

from collections.abc import Callable, Iterable, Mapping, Sequence
from typing import Any
from urllib.parse import parse_qsl, urlencode, urlparse, urlunparse

from .build_academy_assets import _catalog_item_ids, resolve_catalog_id
from .image_config import (
    ALLOWED_IMAGE_HOSTS,
    ASSETS,
    FAMILY_DIRS,
    FAMILY_EDGE_PX,
    LOGGER,
    PROXY_HOSTS,
    IconTarget,
)
from .image_sources import CapturedSource, LiveSource
from .rone_assets import positive_int
from .rone_client import RoneError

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

