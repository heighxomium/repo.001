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
    WALLPAPER_QUALITY,
    WALLPAPER_WIDTH_PX,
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


def normalize_wallpaper_url(
    value: str,
    width_px: int = WALLPAPER_WIDTH_PX,
    quality: int = WALLPAPER_QUALITY,
) -> str:
    """Pin wsrv.nl proxy URLs to a landscape-preserving WebP (no square crop)."""
    url = validated_image_url(value)
    parsed = urlparse(url)
    if parsed.hostname not in PROXY_HOSTS:
        return url
    width = positive_int(width_px, "wallpaper width")
    q = positive_int(quality, "wallpaper quality")
    query = [
        (key, val)
        for key, val in parse_qsl(parsed.query, keep_blank_values=True)
        if key not in {"w", "h", "fit", "output", "q"}
    ]
    query.extend([("w", str(width)), ("output", "webp"), ("q", str(q))])
    return urlunparse(parsed._replace(query=urlencode(query)))


_PREFERRED_WALLPAPER_RESOLUTIONS = ("1920x1080", "2560x1440")


def _parse_resolution(value: Any) -> tuple[int, int] | None:
    if not isinstance(value, str):
        return None
    parts = value.lower().strip().split("x")
    if len(parts) != 2 or not all(p.isdigit() for p in parts):
        return None
    width, height = int(parts[0]), int(parts[1])
    return (width, height) if width > 0 and height > 0 else None


def _select_wallpaper_picture(pictures: Any) -> str | None:
    """Pick a landscape wallpaper URL by `resolution`, never array order."""
    if not isinstance(pictures, list):
        return None
    candidates: list[tuple[str, tuple[int, int] | None, str]] = []
    for entry in pictures:
        if not isinstance(entry, dict):
            continue
        raw_url = _icon_url(entry.get("url"))
        if raw_url is None:
            continue
        raw_res = str(entry.get("resolution") or "").lower().strip()
        candidates.append((raw_res, _parse_resolution(raw_res), raw_url))
    for preferred in _PREFERRED_WALLPAPER_RESOLUTIONS:
        for res_key, _, raw_url in candidates:
            if res_key == preferred:
                return raw_url
    for _, dims, raw_url in candidates:
        if dims is not None and dims[0] > dims[1]:
            return raw_url
    return None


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


def _is_default_wallpaper_skin(skin_id: Any) -> bool:
    """True for a hero's default skin (`skin00` or Chinese `...默认`, e.g. hero 133)."""
    if not isinstance(skin_id, str):
        return False
    cleaned = skin_id.strip()
    return cleaned.lower() == "skin00" or cleaned.endswith("默认")


def _single_positive_hero_id(raw_hero_ids: Any) -> int | None:
    """Return the sole positive hero id (ignoring zero padding), or None for multi-hero art."""
    if not isinstance(raw_hero_ids, list):
        return None
    if any(not isinstance(item, int) or isinstance(item, bool) or item < 0 for item in raw_hero_ids):
        return None
    positive = [item for item in raw_hero_ids if item > 0]
    return positive[0] if len(positive) == 1 else None


def extract_wallpapers(
    pages: Iterable[Mapping[str, Any]],
    *,
    hero_id: int | None = None,
) -> list[IconTarget]:
    """/api/heroes/{id}/wallpapers → default-skin landscape art (`heroes/wallpapers/{heroId}.webp`).

    Unwraps each record's `data` object (matching the live Rone API envelope), filters out
    shared multi-hero banners (`skinid == "/"` / multiple non-zero `heroid` entries) and any
    non-default skin (`skinid != "skin00"` and not ending with `"默认"`). Selects the
    landscape image by `resolution` because upstream `pictures[]` ordering is inconsistent.
    """
    targets: list[IconTarget] = []
    seen_heroes: set[int] = set()
    for page in pages:
        for index, record in enumerate(_records_of(page, "/api/heroes/{id}/wallpapers"), start=1):
            try:
                data = _data_of(record, f"/api/heroes/{{id}}/wallpapers: records[{index}]")
            except RoneError as exc:
                LOGGER.warning("hero %s wallpaper record[%d] skipped (%s)", hero_id, index, exc)
                continue
            if not _is_default_wallpaper_skin(data.get("skinid")):
                continue
            raw_hero_id = _single_positive_hero_id(data.get("heroid"))
            if raw_hero_id is None:
                continue
            if hero_id is not None and raw_hero_id != hero_id:
                continue
            if raw_hero_id in seen_heroes:
                continue
            raw_url = _select_wallpaper_picture(data.get("pictures"))
            if raw_url is None:
                LOGGER.warning("hero %d default wallpaper has no landscape image", raw_hero_id)
                continue
            try:
                normalized_url = normalize_wallpaper_url(raw_url)
            except RoneError as exc:
                LOGGER.warning("hero %d default wallpaper URL skipped (%s)", raw_hero_id, exc)
                continue
            seen_heroes.add(raw_hero_id)
            targets.append(
                IconTarget(
                    family="wallpapers",
                    key=raw_hero_id,
                    path=f"{FAMILY_DIRS['wallpapers']}/{raw_hero_id}.webp",
                    source_url=normalized_url,
                )
            )
    if hero_id is not None and hero_id not in seen_heroes and pages:
        LOGGER.warning("hero %d published no default wallpaper (skin00/默认)", hero_id)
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
        "wallpapers": "wallpapers",
    }
    hero_id_cache: list[int] | None = None

    def get_hero_ids() -> list[int]:
        nonlocal hero_id_cache
        if hero_id_cache is None:
            hero_id_cache = source.hero_ids()
        return hero_id_cache

    def fetch_wallpapers() -> list[IconTarget]:
        results: list[IconTarget] = []
        for hid in get_hero_ids():
            try:
                pages = source.hero_wallpapers(hid)
                if pages:
                    results.extend(extract_wallpapers(pages, hero_id=hid))
            except RoneError as exc:
                LOGGER.warning("hero %d wallpapers skipped (%s)", hid, exc)
                continue
        return results

    # One fetch per source name; the manifest is written with sort_keys, so caching
    # cannot change file order or output bytes. Look up methods lazily so single-family
    # callers/stubs only need to implement the source they actually request.
    memo: dict[str, list[Mapping[str, Any]]] = {}

    def pages_for(family: str) -> list[Mapping[str, Any]]:
        name = sources[family]
        if name not in memo:
            if name == "heroes":
                memo[name] = [page for hero_id in get_hero_ids() for page in source.hero_detail(hero_id)]
            elif name == "spells":
                memo[name] = source.spells()
            elif name == "emblems":
                memo[name] = source.emblems()
            elif name == "roles":
                memo[name] = source.roles()
            elif name == "equipment":
                memo[name] = source.equipment()
            else:
                raise RoneError(f"unknown image source: {name}")
        return memo[name]

    for family in wanted:
        if family == "wallpapers":
            family_targets = fetch_wallpapers()
        else:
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

