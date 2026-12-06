#!/usr/bin/env python3
"""Build the Academy reference datasets from the Rone Arena API.

The Heroes API producers (`build_hero_rankings.py`, `build_hero_enrichment.py`)
cover hero-centric data. This producer covers the Academy group, which is
reference data the app previously had no dataset for at all: battle spells,
emblem talents, role/emblem definitions, the equipment catalogue
with stats and passive text, and per-hero recommended builds with pick/win
rates plus a win-rate-by-match-length series.

Four files are written, all registered in `DatasetStore.files`:

  academy/reference.json   spells + talents + roles (+ game version)
  academy/equipment.json   published equipment (id, name, type, stats, passives)
  items/buildpath.json     catalogue recipes from the live upgrade graph (`buildpath` stage)
  heroes/academy.json      per hero: lanes, builds[], durationWinRate[]

`heroes/academy.json` is a hero sidecar: it carries one record per catalogue
hero (install-time validation requires id parity), and the `heroes` stage seeds
bare `{"id": n}` rows on its first run so later runs only fill keys in.

Endpoints deliberately NOT fetched, because the Heroes API stages already
publish the same measurements and a second copy would be redundant:
`/academy/heroes` and `/academy/heroes/catalog` (roster; the catalogue already
has names, titles and lanes — the catalog endpoint is read by the audit stage
only), `/heroes/{id}/stats`, `/counters`, `/teammates` (full ~130-row pairing
matrices; the top/bottom slices are already published by the matchups stage)
and `/heroes/{id}/trends` (published by the trends stage).

`/academy/heroes/{id}/win-rate/timeline` requires `days` and `lane` query
parameters; without them the service returns an error rather than a default.

`/academy/ranks` and `/academy/ranks/{rank_id}` are not fetched: the rank ladder
was removed from the app on request (no screen shows it, so shipping the table
would be unused data), and the detail endpoint returns one unchanged row of the
list anyway.

Every stage is independently runnable, validates what it read, refuses to
write records the target does not contain, and replaces files atomically.
"""
from __future__ import annotations

import argparse
import html
import json
import logging
import re
import sys
from collections.abc import Mapping, Sequence
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:  # package import (scripts.build_academy_assets) used by the unit tests
    from .build_hero_rankings import load_roster
    from .rone_assets import (
        atomic_write_json,
        bump_updated,
        fraction,
        iso_utc,
        load_json_document,
        load_sidecar,
        overlay_by_id,
        positive_int,
        rounded,
    )
    from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages
except ImportError:  # direct script execution: python3 scripts/build_academy_assets.py
    from build_hero_rankings import load_roster
    from rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages

    from rone_assets import (
        atomic_write_json,
        bump_updated,
        fraction,
        iso_utc,
        load_json_document,
        load_sidecar,
        overlay_by_id,
        positive_int,
        rounded,
    )

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
DEFAULT_ROSTER = ASSETS / "catalog/heroes.json"
CATALOG_ITEMS_PATH = ASSETS / "catalog/items.json"
PRICE_PATH = ASSETS / "items/price.json"
BUILDPATH_PATH = ASSETS / "items/buildpath.json"
REFERENCE_PATH = ASSETS / "academy/reference.json"
EQUIPMENT_PATH = ASSETS / "academy/equipment.json"
ACADEMY_PATH = ASSETS / "heroes/academy.json"
STAGES = ("reference", "equipment", "buildpath", "heroes", "audit")
ATTRIBUTION = "Statistics provided by Rone Arena API (arena.rone.dev)."
SCHEMA_VERSION = 1
# The timeline endpoint is lane- and window-scoped and rejects a request without
# both parameters; 7 days matches the canonical ranking slice.
TIMELINE_DAYS = 7

# road_sort_id -> lane slug accepted by the builds/timeline endpoints, and the
# label the app's catalogue already uses for that lane.
LANE_BY_ROAD = {
    1: ("exp", "EXP Lane"),
    2: ("mid", "Mid Lane"),
    3: ("roam", "Roam"),
    4: ("jungle", "Jungle"),
    5: ("gold", "Gold Lane"),
}

LOGGER = logging.getLogger("build_academy_assets")


def _records(payload: Mapping[str, Any], endpoint: str) -> list[Mapping[str, Any]]:
    """Return `data.records`, rejecting a malformed envelope."""
    data = payload.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{endpoint}: response has no data object")
    records = data.get("records")
    if not isinstance(records, list):
        raise RoneError(f"{endpoint}: data.records must be an array")
    return [record for record in records if isinstance(record, dict)]


def _data_of(record: Mapping[str, Any], endpoint: str, index: int) -> Mapping[str, Any]:
    data = record.get("data")
    if not isinstance(data, dict):
        raise RoneError(f"{endpoint}: records[{index}].data must be an object")
    return data


_TAG = re.compile(r"<[^>]+>")
_BR = re.compile(r"<br\s*/?>", re.IGNORECASE)


def _text(value: Any) -> str:
    """Plain text from an upstream string.

    The Academy feed wraps highlighted words in `<font color="...">...</font>` and
    separates stat lines with `<br>`; the app renders these fields as plain `Text`,
    so the markup is removed here (at the producer) rather than shown literally.
    Line breaks become spaces (never glued to the following word), entities are
    unescaped and runs of whitespace collapsed so the shipped JSON is clean
    single-line text.
    """
    if not isinstance(value, str):
        return ""
    without_tags = _TAG.sub("", _BR.sub(" ", value))
    return " ".join(html.unescape(without_tags).split())


def _positive_number(value: Any, field: str) -> int:
    """Positive int from an int or a digit string; upstream mixes both shapes."""
    if type(value) is int:
        return positive_int(value, field)
    if isinstance(value, str) and value.strip().isdigit():
        return positive_int(int(value.strip()), field)
    raise RoneError(f"{field} must be a positive integer")


# --------------------------------------------------------------------------- #
# Pure projections
# --------------------------------------------------------------------------- #

def project_spells(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/spells`.

    The display name lives at `data.__data.skillname`; the sibling
    `data.skillname` is a broken reference token (`"@__data.skillname1"`), so the
    nested value is authoritative and the token is never written.
    """
    endpoint = "/api/academy/spells"
    spells: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        inner = data.get("__data")
        if not isinstance(inner, dict):
            raise RoneError(f"{endpoint}: records[{index}].data.__data must be an object")
        spell_id = positive_int(inner.get("skillid"), f"{endpoint}: records[{index}].skillid")
        spells.append({
            "id": spell_id,
            "name": _text(inner.get("skillname")),
            "shortDescription": _text(data.get("skillshortdesc")),
            "description": _text(inner.get("skilldesc")),
        })
    if not spells:
        raise RoneError(f"{endpoint}: no spells returned")
    return sorted(spells, key=lambda spell: spell["id"])


def project_talents(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/emblems`, which publishes emblem talents (not trees)."""
    endpoint = "/api/academy/emblems"
    talents: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        skill = data.get("emblemskill")
        if not isinstance(skill, dict):
            raise RoneError(f"{endpoint}: records[{index}].data.emblemskill must be an object")
        talents.append({
            "id": positive_int(skill.get("skillid"), f"{endpoint}: records[{index}].skillid"),
            "name": _text(skill.get("skillname")),
            "description": _text(skill.get("skilldesc")),
            "tier": data.get("gifttiers") if type(data.get("gifttiers")) is int else 0,
            "giftId": data.get("giftid") if type(data.get("giftid")) is int else 0,
        })
    if not talents:
        raise RoneError(f"{endpoint}: no emblem talents returned")
    return sorted(talents, key=lambda talent: talent["id"])


def project_roles(payload: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Project `/academy/roles`: one role per emblem, with its attribute text."""
    endpoint = "/api/academy/roles"
    roles: list[dict[str, Any]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        detail = data.get("emblem_detail")
        detail_data = detail.get("data") if isinstance(detail, dict) else None
        attributes: list[str] = []
        if isinstance(detail_data, dict):
            emblem_attr = detail_data.get("emblemattr")
            attr_text = emblem_attr.get("emblemattr") if isinstance(emblem_attr, dict) else None
            if isinstance(attr_text, str):
                attributes = [line.strip() for line in attr_text.splitlines() if line.strip()]
        name = _text(data.get("emblem_title"))
        if not name:
            raise RoneError(f"{endpoint}: records[{index}] has no emblem_title")
        roles.append({
            "id": positive_int(data.get("emblem_id"), f"{endpoint}: records[{index}].emblem_id"),
            "name": name,
            "attributes": attributes,
        })
    if not roles:
        raise RoneError(f"{endpoint}: no roles returned")
    return sorted(roles, key=lambda role: role["id"])


def project_game_version(payload: Mapping[str, Any]) -> str:
    """Return the newest `game_version` from `/academy/meta/version`."""
    endpoint = "/api/academy/meta/version"
    versions: list[tuple[int, str]] = []
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        version = _text(data.get("game_version"))
        if not version:
            continue
        created = record.get("createdAt")
        versions.append((created if type(created) is int else 0, version))
    if not versions:
        raise RoneError(f"{endpoint}: no game_version entries returned")
    versions.sort()
    return versions[-1][1]


_TIP_SPLIT = re.compile(r"(?=\+\d)")


def split_stat_tips(value: Any) -> list[str]:
    """Split upstream's concatenated stat text into one entry per stat.

    `equiptips` arrives as `"+40 Movement Speed+10 Mana Regen"` with no separator,
    so every `+` that introduces a number starts a new stat — whether or not a
    space precedes it. Text without any `+<digit>` is kept whole rather than
    dropped.
    """
    text = _text(value)
    if not text:
        return []
    parts = [part.strip() for part in _TIP_SPLIT.split(text) if part.strip()]
    return parts or [text]


def normalize_academy_name(value: str) -> str:
    """Case-, punctuation- and article-insensitive name key.

    Python port of the Kotlin `normalizeAcademyName` join: fold case, drop a
    possessive `'s` suffix and a standalone "the", and glue the remaining
    words together ("Haas's Claws" == "Haas' Claws" == "haasclaws"). The two
    sides of the join must keep matching rules or items silently stop resolving.
    """
    text = value.strip().lower()
    text = re.sub(r"'s(?![\w])", "", text)
    parts = re.split(r"[^\w]+", text)
    return "".join(part for part in parts if part and part != "the")


# Renames the pure name-join cannot see: published name key -> catalogue item
# id. Verified entries only (do not guess): Athena's Shield -> Valkyrie's Shield
# (catalog/items.json patchChanges), Magic/Demon Boots -> Magic/Demon Shoes (same
# boot stats in the expanded feed), and Floryn's exclusive Lanterns (plain feed).
EQUIPMENT_CATALOG_OVERRIDES: dict[str, int] = {
    "athenashield": 3015,
    "magicboots": 5004,
    "demonboots": 5007,
    "lanternofhope": 5201,
    "shimmeringlantern": 5202,
}

# Reviewed corrections to upstream's `targetequipid` reverse edges, keyed by
# Academy equipment id -> direct component Academy ids. Cursed Helmet (3201,
# 1910g) inherits a transitive Vitality Crystal (1201) edge alongside Ares Belt
# (2201) and Molten Essence (2202): keeping 1201 prices the direct components at
# 2020g > 1910g, which is impossible in the shop. Dropping the redundant leaf
# gives 1720g <= 1910g and matches the published recipe.
RECIPE_COMPONENT_OVERRIDES: dict[int, tuple[int, ...]] = {
    3201: (1203, 2201, 2202),
}

# Reviewed component quantities where a recipe needs >1 of a component and the
# curated record did not already agree on the exact component set (the API's
# `targetequipid` is a unique-id set and never publishes counts). Keyed by
# catalogue item id -> {component catalogue id: quantity}. Empty until verified
# against the in-game shop; unverified counts ship as quantity=1, verified=false
# and render no `xN` badge.
RECIPE_QUANTITY_OVERRIDES: dict[int, dict[int, int]] = {}


def resolve_catalog_id(published_name: str, catalog_item_ids: Mapping[str, int] | None) -> int:
    """Catalogue item id for an Academy equipment name (reviewed rename wins), or 0."""
    key = normalize_academy_name(published_name)
    override = EQUIPMENT_CATALOG_OVERRIDES.get(key)
    if override is not None:
        return override
    if catalog_item_ids is not None:
        return catalog_item_ids.get(key, 0)
    return 0


def _catalog_item_ids(catalog_items_path: Path) -> dict[str, int]:
    """`{normalize_academy_name(name): id}` for the app's active shop items."""
    mapping: dict[str, int] = {}
    for item in _catalog_items(catalog_items_path):
        if str(item.get("status", "active")).lower() != "active":
            continue
        name = _text(item.get("name"))
        item_id = positive_int(item.get("id"), f"{catalog_items_path} item id")
        if name:
            mapping[normalize_academy_name(name)] = item_id
    return mapping


def _catalog_items(catalog_items_path: Path) -> list[Mapping[str, Any]]:
    """Validated item records from `catalog/items.json` (active and retired)."""
    document = load_json_document(catalog_items_path, "item catalogue")
    items = document.get("items")
    if not isinstance(items, list) or not items:
        raise RoneError(f"{catalog_items_path} must contain a non-empty items array")
    for index, item in enumerate(items, start=1):
        if not isinstance(item, dict):
            raise RoneError(f"{catalog_items_path} items[{index}] must be an object")
        positive_int(item.get("id"), f"{catalog_items_path} items[{index}].id")
    return items


def project_equipment(
    catalogue_payload: Mapping[str, Any],
    expanded_payload: Mapping[str, Any],
    *,
    catalog_item_ids: Mapping[str, int] | None = None,
) -> list[dict[str, Any]]:
    """Project `/equipment` and `/equipment/expanded` into one equipment list.

    The two endpoints disagree in size (184 vs 152 records) and the expanded
    feed carries everything except the icon, so records are joined on `equipid`
    with the expanded fields winning. Entries only present in the plain feed
    (name only) are kept: a build's item ids are resolved through this table by
    id, so a name-only record still lets the app label the item.

    Schema v2 (canvas.12062026.md Part 3, T1): `targetequipid` is a
    semicolon-delimited list of the items this one **builds into** (checked
    against the curated build trees) — it used to be stored as a scalar
    `buildsFromId`, semantically inverted, and every `;`-bearing value parsed
    to 0, so the "Upgrade of …" badge could never render. Now the row carries
    `buildsIntoIds` (published targets), `buildsFromIds` (derived reverse
    edges) and the legacy scalar `buildsFromId` = its first component;
    `catalogId` is the catalogue item this row name-joins to (with the override
    table for renames), or 0 when unresolved.
    """
    catalogue_endpoint = "/api/academy/equipment"
    expanded_endpoint = "/api/academy/equipment/expanded"
    merged: dict[int, dict[str, Any]] = {}

    for index, record in enumerate(_records(catalogue_payload, catalogue_endpoint), start=1):
        data = _data_of(record, catalogue_endpoint, index)
        equip_id = positive_int(data.get("equipid"), f"{catalogue_endpoint}: records[{index}].equipid")
        merged[equip_id] = {"id": equip_id, "name": _text(data.get("equipname"))}

    for index, record in enumerate(_records(expanded_payload, expanded_endpoint), start=1):
        data = _data_of(record, expanded_endpoint, index)
        equip_id = positive_int(data.get("equipid"), f"{expanded_endpoint}: records[{index}].equipid")
        entry = merged.setdefault(equip_id, {"id": equip_id, "name": ""})
        entry["name"] = _text(data.get("equipname")) or entry["name"]
        entry["type"] = _text(data.get("equiptype"))
        entry["typeName"] = _text(data.get("equiptypename"))
        entry["stats"] = split_stat_tips(data.get("equiptips"))
        # equipskill1..7 are the passive/active text blocks; empty slots arrive as
        # "\n: " and are dropped. equipskilldesc repeats the slots joined together,
        # so it is not written twice.
        entry["passives"] = [
            skill for position in range(1, 8)
            if (skill := _text(data.get(f"equipskill{position}"))).strip(":").strip()
        ]
        # "2207;3212" / "3206;" → [2207, 3212] / [3206]; junk and zeros dropped.
        targets: list[int] = []
        for raw_piece in _text(data.get("targetequipid")).split(";"):
            piece = raw_piece.strip()
            if piece.isdigit() and int(piece) > 0 and int(piece) not in targets:
                targets.append(int(piece))
        entry["buildsIntoIds"] = targets

    if not merged:
        raise RoneError("equipment endpoints returned no records")
    # Reverse edges: row R lists T in buildsIntoIds, so T builds from R.
    reverse: dict[int, list[int]] = {equip_id: [] for equip_id in merged}
    for equip_id, entry in merged.items():
        for target in entry.get("buildsIntoIds", []):
            if target in reverse and equip_id not in reverse[target]:
                reverse[target].append(equip_id)
    for entry in merged.values():
        if not entry["name"]:
            raise RoneError(f"equipment id {entry['id']} has no name in either feed")
        entry.setdefault("type", "")
        entry.setdefault("typeName", "")
        entry.setdefault("stats", [])
        entry.setdefault("passives", [])
        entry.setdefault("buildsIntoIds", [])
        entry["buildsFromIds"] = sorted(reverse.get(entry["id"], []))
        # Legacy scalar retained for old loaders: the primary component, or 0.
        entry["buildsFromId"] = entry["buildsFromIds"][0] if entry["buildsFromIds"] else 0
        entry["catalogId"] = resolve_catalog_id(entry["name"], catalog_item_ids)
    return [merged[key] for key in sorted(merged)]


def _legacy_component_counts(
    existing_row: Mapping[str, Any], catalog_name_to_id: Mapping[str, int],
) -> dict[int, int] | None:
    """Counts from an existing sidecar row, or None when any component is unresolved.

    Reads `buildComponents` first (current schema) and falls back to repeated
    `buildPath` names (pre-livegraph schema). Unresolved legacy names such as
    "Pirate's Dagger" return None so their counts are never carried onto a new recipe.
    """
    components = existing_row.get("buildComponents")
    if isinstance(components, list):
        counts: dict[int, int] = {}
        for entry in components:
            if (
                not isinstance(entry, dict)
                or type(entry.get("id")) is not int
                or type(entry.get("quantity")) is not int
            ):
                return None
            if entry["id"] <= 0 or entry["quantity"] <= 0 or entry.get("quantityVerified") is not True:
                return None
            counts[entry["id"]] = counts.get(entry["id"], 0) + entry["quantity"]
        return counts
    names = existing_row.get("buildPath")
    if not isinstance(names, list):
        return None
    counts = {}
    for raw in names:
        if not isinstance(raw, str) or not raw.strip():
            continue
        comp_id = catalog_name_to_id.get(normalize_academy_name(raw))
        if comp_id is None:
            return None
        counts[comp_id] = counts.get(comp_id, 0) + 1
    return counts


def project_recipe_tiers(
    catalog_items: Sequence[Mapping[str, Any]],
    components_by_id: Mapping[int, Sequence[Mapping[str, Any]]],
    builds_into_by_id: Mapping[int, Sequence[int]],
) -> dict[int, int]:
    """Shop recipe tier per catalogue item: 1 = base, 2 = intermediate/boots, 3 = finished; 0 = untiered.

    Matches the in-game shop chevrons: consumables, retired blessings and hero-exclusive
    specials stay 0 (no tier badge). An Attack/Magic/Defense item with components and no
    upgrade targets is a finished Tier-3 item even when its recipe is shallow (e.g. Sky
    Piercer, Oracle and Winter Crown build straight from tier-1 parts). Otherwise depth
    is 1 + max(component tier), capped at 3; upgraded boots land at 2. Cycles stop at 3.
    """
    untiered = {
        int(item["id"])
        for item in catalog_items
        if str(item.get("status", "active")).lower() != "active"
        or str(item.get("category", "")).casefold() == "consumable"
        or "floryn-exclusive" in (item.get("tags") or [])
    }
    equipment_categories = {
        int(item["id"])
        for item in catalog_items
        if str(item.get("category", "")).casefold() in {"attack", "magic", "defense"}
    }
    finished = {
        item_id
        for item_id in equipment_categories - untiered
        if components_by_id.get(item_id) and not builds_into_by_id.get(item_id)
    }
    memo: dict[int, int] = {}

    def depth(item_id: int, visiting: frozenset[int]) -> int:
        if item_id in untiered:
            return 0
        if item_id in finished:
            return 3
        if item_id in memo:
            return memo[item_id]
        if item_id in visiting:
            return 3
        components = components_by_id.get(item_id) or []
        if not components:
            result = 1
        else:
            child_depths = [depth(int(comp["id"]), visiting | {item_id}) for comp in components]
            non_zero = [d for d in child_depths if d > 0]
            result = min(3, 1 + max(non_zero)) if non_zero else 0
        memo[item_id] = result
        return result

    return {int(item["id"]): depth(int(item["id"]), frozenset()) for item in catalog_items}


def project_buildpath_updates(
    equipment_rows: Sequence[Mapping[str, Any]],
    catalog_items: Sequence[Mapping[str, Any]],
    prices_by_id: Mapping[int, int | None],
    existing_rows: Mapping[int, Mapping[str, Any]],
) -> dict[int, dict[str, Any]]:
    """Project the live Academy upgrade graph onto catalogue item ids.

    Component sets come from the live `buildsFromIds` graph (with reviewed
    `RECIPE_COMPONENT_OVERRIDES`); a row whose live components do not all resolve
    to active catalogue items is left untouched rather than silently truncated.
    Quantities carry forward from the previous sidecar only when both graphs name
    the exact same component-id set (and every legacy name resolved); otherwise
    only `RECIPE_QUANTITY_OVERRIDES` may set a verified count > 1. Direct component
    cost above the item's shop price is rejected as an impossible recipe.
    """
    equipment_by_id = {int(row["id"]): row for row in equipment_rows}
    equipment_by_catalog: dict[int, Mapping[str, Any]] = {}
    for row in equipment_rows:
        catalog_id = row.get("catalogId") or 0
        if catalog_id > 0 and catalog_id not in equipment_by_catalog:
            equipment_by_catalog[int(catalog_id)] = row

    active_items = [item for item in catalog_items if str(item.get("status", "active")).lower() == "active"]
    active_ids = {int(item["id"]) for item in active_items}
    for key, target in EQUIPMENT_CATALOG_OVERRIDES.items():
        if target not in active_ids:
            raise RoneError(f"EQUIPMENT_CATALOG_OVERRIDES[{key!r}] -> {target} is not an active catalogue item")
    name_to_id = {normalize_academy_name(str(item["name"])): int(item["id"]) for item in active_items}
    item_names = {int(item["id"]): _text(item.get("name")) for item in catalog_items}

    components_by_id: dict[int, list[dict[str, Any]]] = {}
    for item in catalog_items:
        item_id = int(item["id"])
        if item_id not in active_ids:
            components_by_id[item_id] = []
            continue
        equipment = equipment_by_catalog.get(item_id)
        if equipment is None:
            # Plain-feed-only special items (e.g. Floryn's Lanterns) publish no recipe upstream.
            components_by_id[item_id] = []
            continue
        equip_id = int(equipment["id"])
        academy_sources = RECIPE_COMPONENT_OVERRIDES.get(equip_id, tuple(equipment.get("buildsFromIds") or ()))
        resolved_ids: list[int] = []
        unresolved = False
        for source_id in academy_sources:
            source_row = equipment_by_id.get(source_id)
            if source_row is None:
                raise RoneError(f"{equipment['name']} (academy {equip_id}): unknown component academy id {source_id}")
            comp_catalog_id = int(source_row.get("catalogId") or 0)
            if comp_catalog_id not in active_ids:
                unresolved = True
                break
            if comp_catalog_id not in resolved_ids:
                resolved_ids.append(comp_catalog_id)
        if unresolved:
            LOGGER.warning(
                "%s (%d): live components do not all resolve to active catalogue items; keeping existing row",
                item_names.get(item_id), item_id,
            )
            continue
        if item_id in resolved_ids:
            raise RoneError(f"{item_names.get(item_id)} ({item_id}) has a self-referencing live recipe")

        prior_counts = _legacy_component_counts(existing_rows.get(item_id, {}), name_to_id)
        same_component_set = prior_counts is not None and set(prior_counts) == set(resolved_ids)
        overrides = RECIPE_QUANTITY_OVERRIDES.get(item_id, {})
        unknown_overrides = set(overrides) - set(resolved_ids)
        if unknown_overrides:
            raise RoneError(
                f"RECIPE_QUANTITY_OVERRIDES[{item_id}] names non-components {sorted(unknown_overrides)}"
            )
        entries: list[dict[str, Any]] = []
        for comp_id in sorted(resolved_ids):
            if comp_id in overrides:
                quantity = positive_int(overrides[comp_id], f"RECIPE_QUANTITY_OVERRIDES[{item_id}][{comp_id}]")
                verified = True
            elif same_component_set and prior_counts is not None:
                quantity = prior_counts[comp_id]
                verified = True
            else:
                quantity = 1
                verified = False
            entries.append({"id": comp_id, "quantity": quantity, "quantityVerified": verified})

        price = prices_by_id.get(item_id)
        if price and price > 0 and all(prices_by_id.get(comp["id"]) for comp in entries):
            component_total = sum(int(prices_by_id[comp["id"]] or 0) * comp["quantity"] for comp in entries)
            if component_total > price:
                raise RoneError(
                    f"{item_names.get(item_id)} ({item_id}): components cost {component_total}g > item price {price}g"
                )
        components_by_id[item_id] = entries

    reverse: dict[int, list[int]] = {int(item["id"]): [] for item in catalog_items}
    for item_id, entries in components_by_id.items():
        for comp in entries:
            target_list = reverse.get(comp["id"])
            if target_list is not None and item_id not in target_list:
                target_list.append(item_id)
    tiers = project_recipe_tiers(catalog_items, components_by_id, reverse)

    updates: dict[int, dict[str, Any]] = {}
    for item in catalog_items:
        item_id = int(item["id"])
        if item_id not in components_by_id:
            continue
        entries = components_by_id[item_id]
        expanded_ids = [comp["id"] for comp in entries for _ in range(comp["quantity"])]
        updates[item_id] = {
            "id": item_id,
            "buildComponents": entries,
            "buildPath": [item_names[comp_id] for comp_id in expanded_ids],
            "buildPathIds": expanded_ids,
            "buildsInto": sorted(reverse.get(item_id, [])),
            "recipeTier": tiers[item_id],
        }
    return updates


def project_hero_lanes(payload: Mapping[str, Any]) -> list[tuple[str, str]]:
    """Project `/academy/heroes/{id}/lane` into (lane slug, lane label) pairs."""
    endpoint = "/api/academy/heroes/{id}/lane"
    records = _records(payload, endpoint)
    if not records:
        return []
    data = _data_of(records[0], endpoint, 1)
    hero = data.get("hero")
    hero_data = hero.get("data") if isinstance(hero, dict) else None
    roadsort = hero_data.get("roadsort") if isinstance(hero_data, dict) else None
    lanes: list[tuple[str, str]] = []
    for entry in roadsort if isinstance(roadsort, list) else []:
        inner = entry.get("data") if isinstance(entry, dict) else None
        road_id = inner.get("road_sort_id") if isinstance(inner, dict) else None
        if not isinstance(road_id, str) or not road_id.isdigit():
            continue
        mapped = LANE_BY_ROAD.get(int(road_id))
        if mapped is not None and mapped not in lanes:
            lanes.append(mapped)
    return lanes


def _lines(value: Any) -> list[str]:
    """Non-empty trimmed lines of a multi-line upstream text block."""
    if not isinstance(value, str):
        return []
    return [line.strip() for line in value.splitlines() if line.strip()]


def project_builds(payload: Mapping[str, Any], lane: str) -> list[dict[str, Any]]:
    """Project `/academy/heroes/{id}/builds?lane=...` into build records.

    [lane] is the display label the caller queried ("Jungle"). Item ids are
    stored as published: some reference equipment the app's own catalogue does
    not carry, and the loader resolves what it can rather than the producer
    dropping the build. `talentIds` (`new_rune_skill`) use an id space no
    Academy endpoint names, so they are kept as opaque ids for a future mapping.
    """
    endpoint = "/api/academy/heroes/{id}/builds"
    records = _records(payload, endpoint)
    if not records:
        return []
    data = _data_of(records[0], endpoint, 1)
    raw_builds = data.get("build")
    if not isinstance(raw_builds, list):
        raise RoneError(f"{endpoint}: missing build array")
    builds: list[dict[str, Any]] = []
    for index, build in enumerate(raw_builds, start=1):
        if not isinstance(build, dict):
            raise RoneError(f"{endpoint}: build[{index}] must be an object")
        emblem = build.get("emblem")
        emblem_data = emblem.get("data") if isinstance(emblem, dict) else None
        emblem_attr = emblem_data.get("emblemattr") if isinstance(emblem_data, dict) else None
        spell = build.get("battleskill")
        spell_data = spell.get("data") if isinstance(spell, dict) else None
        spell_inner = spell_data.get("__data") if isinstance(spell_data, dict) else None
        item_ids = build.get("equipid")
        builds.append({
            "lane": lane,
            "itemIds": [positive_int(value, f"{endpoint}: build[{index}].equipid") for value in item_ids]
            if isinstance(item_ids, list) else [],
            "emblemId": positive_int(build.get("runeid"), f"{endpoint}: build[{index}].runeid")
            if type(build.get("runeid")) is int else 0,
            "emblemName": _text(emblem_data.get("emblemname")) if isinstance(emblem_data, dict) else "",
            "emblemAttributes": _lines(
                emblem_attr.get("emblemattr") if isinstance(emblem_attr, dict) else None
            ),
            "talentIds": [
                positive_int(value, f"{endpoint}: build[{index}].new_rune_skill")
                for value in build["new_rune_skill"]
            ]
            if isinstance(build.get("new_rune_skill"), list)
            else [],
            "spellId": positive_int(build.get("skillid"), f"{endpoint}: build[{index}].skillid")
            if type(build.get("skillid")) is int else 0,
            "spellName": _text(spell_inner.get("skillname")) if isinstance(spell_inner, dict) else "",
            "pickRate": rounded(fraction(build.get("build_pick_rate"), f"{endpoint}: build[{index}].build_pick_rate"))
            if build.get("build_pick_rate") is not None else 0.0,
            "winRate": rounded(fraction(build.get("build_win_rate"), f"{endpoint}: build[{index}].build_win_rate"))
            if build.get("build_win_rate") is not None else 0.0,
        })
    builds.sort(key=lambda build: (-build["pickRate"], build["winRate"]))
    return builds


def project_duration_win_rate(payload: Mapping[str, Any]) -> dict[str, Any] | None:
    """Project `/academy/heroes/{id}/win-rate/timeline`.

    Buckets arrive newest-window-last (`10-12` .. `20+`); they are sorted by
    start minute so the UI can plot them without reordering.
    """
    endpoint = "/api/academy/heroes/{id}/win-rate/timeline"
    records = _records(payload, endpoint)
    if not records:
        return None
    data = _data_of(records[0], endpoint, 1)
    raw_points = data.get("time_win_rate")
    if not isinstance(raw_points, list) or not raw_points:
        raise RoneError(f"{endpoint}: missing time_win_rate array")
    points: list[dict[str, Any]] = []
    for index, point in enumerate(raw_points, start=1):
        if not isinstance(point, dict):
            raise RoneError(f"{endpoint}: time_win_rate[{index}] must be an object")
        minutes_from = point.get("time_min")
        if type(minutes_from) is not int:
            raise RoneError(f"{endpoint}: time_win_rate[{index}].time_min must be an integer")
        minutes_to = point.get("time_max")
        points.append({
            "minutesFrom": minutes_from,
            "minutesTo": minutes_to if type(minutes_to) is int else None,
            "winRate": rounded(fraction(point.get("win_rate"), f"{endpoint}: time_win_rate[{index}].win_rate")),
        })
    points.sort(key=lambda point: point["minutesFrom"])
    return {
        "durationWinRate": points,
        "durationTotalWinRate": rounded(fraction(data.get("total_win_rate"), f"{endpoint}: total_win_rate"))
        if data.get("total_win_rate") is not None else None,
    }


def project_hero_titles(payload: Mapping[str, Any]) -> dict[int, str]:
    """Project `/academy/heroes/catalog` into {hero id: hero title}.

    `hero.data.name` on this endpoint is the hero's *title* ("Esper Assassin"
    for hero 133), not its display name, so it is stored as `title`.
    """
    endpoint = "/api/academy/heroes/catalog"
    titles: dict[int, str] = {}
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        hero_id = positive_int(data.get("hero_id"), f"{endpoint}: records[{index}].hero_id")
        hero = data.get("hero")
        hero_data = hero.get("data") if isinstance(hero, dict) else None
        title = _text(hero_data.get("name")) if isinstance(hero_data, dict) else ""
        if title:
            titles[hero_id] = title
    if not titles:
        raise RoneError(f"{endpoint}: no hero titles returned")
    return titles


# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

def merge_pages(pages: Sequence[Mapping[str, Any]], path: str) -> Mapping[str, Any]:
    """One payload carrying every page's records, for [LiveSource._get].

    ``fetch_pages`` has already validated the advertised total and each page's
    row count; this keeps the first page's envelope and concatenates the
    records in order. Taking only the first page silently truncated every
    paginated collection -- the equipment feed (184 rows) landed at 24 and the
    emblem feed (26 rows) at 20, which starved the app's name-based item
    resolution. A single-page response is returned untouched.
    """
    if len(pages) == 1:
        return pages[0]
    records: list[Any] = []
    for index, page in enumerate(pages, start=1):
        data = page.get("data")
        if not isinstance(data, dict) or not isinstance(data.get("records"), list):
            raise RoneError(f"{path}: page {index} has no data.records to merge")
        records.extend(data["records"])
    first = pages[0]
    merged_data = dict(first.get("data") or {})
    merged_data["records"] = records
    merged = dict(first)
    merged["data"] = merged_data
    return merged


class LiveSource:
    """Fetches from the documented Rone hosts, throttled inside the rate limit.

    ``clock``, ``sleeper`` and ``fetcher`` are injectable so the throttle can be
    unit-tested without a network or a real pause.
    """

    def __init__(
        self,
        base_url: str = API_BASES[0],
        *,
        clock: Any = None,
        sleeper: Any = None,
        fetcher: Any = None,
    ) -> None:
        import time

        self.base_url = base_url
        self._clock = clock if clock is not None else time.monotonic
        self._sleep = sleeper if sleeper is not None else time.sleep
        self._fetch = fetcher if fetcher is not None else fetch_pages
        self._last_request = 0.0

    def _get(self, path: str, params: Mapping[str, Any] | None = None) -> Mapping[str, Any]:
        now = self._clock()
        wait = self._last_request + MIN_REQUEST_INTERVAL_SECONDS - now
        if wait > 0:
            self._sleep(wait)
        self._last_request = self._clock()
        pages = self._fetch(path, dict(params or {}), base_url=self.base_url)
        return merge_pages(pages, path)

    def spells(self) -> Mapping[str, Any]:
        return self._get("/api/academy/spells")

    def emblems(self) -> Mapping[str, Any]:
        return self._get("/api/academy/emblems")

    def roles(self) -> Mapping[str, Any]:
        return self._get("/api/academy/roles")

    def meta_version(self) -> Mapping[str, Any]:
        return self._get("/api/academy/meta/version")

    def equipment(self) -> Mapping[str, Any]:
        return self._get("/api/academy/equipment")

    def equipment_expanded(self) -> Mapping[str, Any]:
        return self._get("/api/academy/equipment/expanded")

    def hero_catalog(self) -> Mapping[str, Any]:
        return self._get("/api/academy/heroes/catalog")

    def hero_lane(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/lane")

    def hero_builds(self, hero_id: int, lane: str) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/builds", {"lane": lane})

    def hero_timeline(self, hero_id: int, lane: str) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/win-rate/timeline", {"lane": lane, "days": TIMELINE_DAYS})


class CapturedSource:
    """Reads captured responses from a directory, for offline builds.

    Two layouts are accepted (S4 — `test/` as the fixture source): the flat
    capture layout (`<name>-<hero id>[-<lane>].json`), and the `test/` route
    layout where the path *is* the route (`meta/version.json`,
    `heroes/126/builds__lane_jungle.json`, …). A missing per-hero capture
    yields `None`, so a partial capture set still builds the heroes it covers;
    a missing collection capture is an error.
    """

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    def _read(self, *names: str) -> Mapping[str, Any]:
        payload = self._read_optional(*names)
        if payload is None:
            raise RoneError(f"no captured response for {' or '.join(names)} in {self.directory}")
        return payload

    def _read_optional(self, *names: str) -> Mapping[str, Any] | None:
        for name in names:
            path = self.directory / name
            if path.is_file():
                return load_json_document(path, "captured response")
        return None

    def spells(self) -> Mapping[str, Any]:
        return self._read("spells.json", "academy/spells.json")

    def emblems(self) -> Mapping[str, Any]:
        return self._read("emblems.json", "academy/emblems.json")

    def roles(self) -> Mapping[str, Any]:
        return self._read("roles.json", "academy/roles.json")

    def meta_version(self) -> Mapping[str, Any]:
        return self._read("meta-version.json", "meta/version.json", "academy/meta/version.json")

    def equipment(self) -> Mapping[str, Any]:
        return self._read("equipment.json", "academy/equipment.json")

    def equipment_expanded(self) -> Mapping[str, Any]:
        return self._read("equipment-expanded.json", "equipment/expanded.json", "academy/equipment/expanded.json")

    def hero_catalog(self) -> Mapping[str, Any]:
        return self._read("hero-catalog.json", "heroes/catalog.json", "academy/heroes/catalog.json")

    def hero_lane(self, hero_id: int) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-lane-{hero_id}.json", f"heroes/{hero_id}/lane.json", f"academy/heroes/{hero_id}/lane.json"
        )

    def hero_builds(self, hero_id: int, lane: str) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-builds-{hero_id}-{lane}.json",
            f"heroes/{hero_id}/builds__lane_{lane}.json",
            f"academy/heroes/{hero_id}/builds__lane_{lane}.json",
        )

    def hero_timeline(self, hero_id: int, lane: str) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-timeline-{hero_id}-{lane}.json",
            f"heroes/{hero_id}/win-rate/timeline__days{TIMELINE_DAYS}_lane_{lane}.json",
            f"academy/heroes/{hero_id}/win-rate/timeline__days{TIMELINE_DAYS}_lane_{lane}.json",
        )


# --------------------------------------------------------------------------- #
# Stages
# --------------------------------------------------------------------------- #

def _envelope(generated_at: str, endpoint: str, **extra: Any) -> dict[str, Any]:
    document = {
        "schemaVersion": SCHEMA_VERSION,
        "version": f"academy-{generated_at[:10]}",
        "updated": generated_at[:10],
        "generatedAt": generated_at,
        "provider": "Rone Arena API",
        "sourceEndpoint": endpoint,
        "attribution": ATTRIBUTION,
    }
    document.update(extra)
    return document


def stage_reference(source: Any, *, reference_path: Path = REFERENCE_PATH, dry_run: bool = False) -> int:
    """academy/reference.json: spells, emblem talents, roles and the game version."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    document = _envelope(
        generated_at,
        "https://arena.rone.dev/api/academy/{spells,emblems,roles,meta/version}",
        gameVersion=project_game_version(source.meta_version()),
        spells=project_spells(source.spells()),
        talents=project_talents(source.emblems()),
        roles=project_roles(source.roles()),
    )
    _validate_reference(document)
    if dry_run:
        LOGGER.info(
            "reference: dry run, %d spells, %d talents, %d roles",
            len(document["spells"]), len(document["talents"]), len(document["roles"]),
        )
        return 0
    atomic_write_json(reference_path, document)
    LOGGER.info(
        "reference: wrote %d spells, %d talents, %d roles to %s",
        len(document["spells"]), len(document["talents"]), len(document["roles"]),
        reference_path,
    )
    return 1


def _validate_reference(document: Mapping[str, Any]) -> None:
    """Fail closed on an empty or self-inconsistent reference document."""
    for key in ("spells", "talents", "roles"):
        section = document.get(key)
        if not isinstance(section, list) or not section:
            raise RoneError(f"academy/reference.json: '{key}' must be a non-empty array")
        ids = [entry["id"] for entry in section if "id" in entry]
        if ids and len(ids) != len(set(ids)):
            raise RoneError(f"academy/reference.json: duplicate ids in '{key}'")
    if not _text(document.get("gameVersion")):
        raise RoneError("academy/reference.json: gameVersion is required")


def stage_equipment(
    source: Any,
    *,
    equipment_path: Path = EQUIPMENT_PATH,
    catalog_items_path: Path = CATALOG_ITEMS_PATH,
    dry_run: bool = False,
) -> int:
    """academy/equipment.json: the full published equipment catalogue."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    active_ids = set(_catalog_item_ids(catalog_items_path).values())
    for key, target in EQUIPMENT_CATALOG_OVERRIDES.items():
        if target not in active_ids:
            raise RoneError(f"EQUIPMENT_CATALOG_OVERRIDES[{key!r}] -> {target} is not an active catalogue item")
    catalog_item_ids = _catalog_item_ids(catalog_items_path)
    equipment = project_equipment(
        source.equipment(), source.equipment_expanded(), catalog_item_ids=catalog_item_ids
    )
    document = _envelope(
        generated_at,
        "https://arena.rone.dev/api/academy/equipment",
        equipment=equipment,
    )
    ids = [entry["id"] for entry in equipment]
    if len(ids) != len(set(ids)):
        raise RoneError("academy/equipment.json: duplicate equipment ids")
    if dry_run:
        LOGGER.info("equipment: dry run, %d entries", len(equipment))
        return 0
    atomic_write_json(equipment_path, document)
    LOGGER.info("equipment: wrote %d entries to %s", len(equipment), equipment_path)
    return 1


def _catalog_prices(price_path: Path) -> dict[int, int | None]:
    """`{catalogue item id: shop price or None}` from `items/price.json`."""
    _document, records = load_sidecar(price_path, "items")
    prices: dict[int, int | None] = {}
    for record in records:
        item_id = positive_int(record.get("id"), f"{price_path} item id")
        value = record.get("price")
        if value is not None and type(value) is not int:
            raise RoneError(f"{price_path}: item {item_id} price must be an integer or null")
        prices[item_id] = value
    return prices


def stage_buildpath(
    source: Any,
    *,
    buildpath_path: Path = BUILDPATH_PATH,
    catalog_items_path: Path = CATALOG_ITEMS_PATH,
    price_path: Path = PRICE_PATH,
    patch: str = "",
    dry_run: bool = False,
) -> int:
    """`items/buildpath.json`: live Academy recipes joined to catalogue item ids."""
    generated_at = iso_utc(datetime.now(timezone.utc))
    catalog_items = _catalog_items(catalog_items_path)
    catalog_item_ids = _catalog_item_ids(catalog_items_path)
    equipment = project_equipment(
        source.equipment(), source.equipment_expanded(), catalog_item_ids=catalog_item_ids
    )
    document, records = load_sidecar(buildpath_path, "items")
    updates = project_buildpath_updates(
        equipment,
        catalog_items,
        _catalog_prices(price_path),
        {int(record["id"]): record for record in records},
    )
    merged, changed = overlay_by_id(list(records), updates, what=str(buildpath_path))
    if not changed:
        LOGGER.info("buildpath: nothing to write; %s left untouched", buildpath_path.name)
        return 0
    payload = dict(bump_updated(document, generated_at, changed))
    prefix = f"{patch}-" if patch else ""
    payload["version"] = f"{prefix}livegraph-{generated_at[:10]}"
    metadata = dict(payload.get("buildTreeMetadata") or {})
    metadata.update({
        "updated": generated_at[:10],
        "method": (
            "buildComponents is projected from the live Academy targetequipid reverse graph joined "
            "by catalogId (plus reviewed overrides); buildsInto is its exact reverse edge. "
            "quantityVerified is true only when an override or an identical prior component set "
            "verifies the count; unverified counts default to 1 and render no xN badge."
        ),
        "source": "Rone Arena API /api/academy/equipment/expanded",
    })
    if patch:
        metadata["patch"] = patch
    payload["buildTreeMetadata"] = metadata
    payload["items"] = merged
    if dry_run:
        LOGGER.info("buildpath: dry run, %d records would change in %s", changed, buildpath_path.name)
        return changed
    atomic_write_json(buildpath_path, payload)
    LOGGER.info("buildpath: wrote %d changed records to %s", changed, buildpath_path)
    return changed


def catalogue_patch(roster_path: Path) -> str:
    """The catalogue's patch label, e.g. "2.2.23" from version "2.2.23-tier-2026-11-23"."""
    document = load_json_document(roster_path, "hero catalogue")
    version = document.get("version")
    return _text(version).split("-")[0] if isinstance(version, str) else ""


def _load_or_seed_sidecar(
    path: Path, roster_ids: Sequence[int], generated_at: str, patch: str = "",
) -> tuple[dict[str, Any], list[dict[str, Any]]]:
    """Load the academy sidecar, or seed it with one bare record per roster hero.

    Install-time validation requires every hero sidecar to cover the whole
    catalogue roster, so a first run seeds `{"id": n}` rows that this and later
    runs fill in. The seeded `version` follows the sidecar convention
    (`<catalogue patch>-academy-<date>`); `updated` is the generation date.
    """
    if path.is_file():
        return load_sidecar(path)
    prefix = f"{patch}-" if patch else ""
    document = {
        "version": f"{prefix}academy-{generated_at[:10]}",
        "updated": generated_at[:10],
        "provider": "Rone Arena API",
        "attribution": ATTRIBUTION,
        "heroes": [{"id": hero_id} for hero_id in roster_ids],
    }
    return document, document["heroes"]


def stage_heroes(
    source: Any, roster_ids: Sequence[int], *, academy_path: Path = ACADEMY_PATH, dry_run: bool = False,
    patch: str = "",
) -> int:
    """heroes/academy.json: lanes, measured builds and the duration win-rate series.

    One lane lookup per hero decides which lanes to query; builds are fetched
    for every published lane and the timeline for the first one (the endpoint is
    lane-scoped and the first lane is the hero's primary). Heroes the source has
    no data for keep whatever record they already have.
    """
    generated_at = iso_utc(datetime.now(timezone.utc))
    document, records = _load_or_seed_sidecar(academy_path, roster_ids, generated_at, patch)
    updates: dict[int, dict[str, Any]] = {}
    for hero_id in roster_ids:
        lane_payload = source.hero_lane(hero_id)
        if lane_payload is None:
            continue
        lanes = project_hero_lanes(lane_payload)
        if not lanes:
            continue
        builds: list[dict[str, Any]] = []
        for lane_slug, lane_label in lanes:
            payload = source.hero_builds(hero_id, lane_slug)
            if payload is not None:
                builds.extend(project_builds(payload, lane_label))
        # Keys are prefixed where the catalogue record already has one: sidecar keys overlay
        # catalogue keys in the loader, so a bare `lanes` would shadow heroes.json's own lanes.
        update: dict[str, Any] = {
            "id": hero_id,
            "academyLanes": [label for _slug, label in lanes],
            "builds": builds,
        }
        timeline_payload = source.hero_timeline(hero_id, lanes[0][0])
        if timeline_payload is not None:
            projected = project_duration_win_rate(timeline_payload)
            if projected is not None:
                update.update(projected)
                update["durationLane"] = lanes[0][1]
        updates[hero_id] = update
    return _write_sidecar(
        academy_path,
        document,
        records,
        updates,
        label="heroes",
        generated_at=generated_at,
        dry_run=dry_run,
    )


def _is_rate(value: object) -> bool:
    """True for a finite numeric rate; bool is an int subclass and is never a rate."""
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def _normalize_academy_record(record: dict[str, Any]) -> dict[str, Any]:
    """Round every published rate on one academy row to RATE_DECIMALS."""
    row = dict(record)
    builds = row.get("builds")
    if isinstance(builds, list):
        row["builds"] = [
            {**build, **{key: rounded(build[key]) for key in ("pickRate", "winRate") if _is_rate(build.get(key))}}
            if isinstance(build, dict)
            else build
            for build in builds
        ]
    buckets = row.get("durationWinRate")
    if isinstance(buckets, list):
        normalized_buckets = []
        for bucket in buckets:
            if isinstance(bucket, dict) and _is_rate(bucket.get("winRate")):
                normalized_buckets.append({**bucket, "winRate": rounded(bucket["winRate"])})
            else:
                normalized_buckets.append(bucket)
        row["durationWinRate"] = normalized_buckets
    total = row.get("durationTotalWinRate")
    if _is_rate(total):
        row["durationTotalWinRate"] = rounded(total)
    return row


def _write_sidecar(
    path: Path,
    document: Mapping[str, Any],
    records: Sequence[Mapping[str, Any]],
    updates: Mapping[int, Mapping[str, Any]],
    *,
    label: str,
    generated_at: str,
    dry_run: bool,
) -> int:
    original = [dict(record) for record in records]
    merged, _ = overlay_by_id(list(records), updates, what=str(path))
    normalized = [_normalize_academy_record(record) for record in merged]
    changed = sum(1 for before, after in zip(original, normalized, strict=True) if before != after)
    if not changed:
        LOGGER.info("%s: nothing to write; %s left untouched", label, path.name)
        return 0
    payload = dict(bump_updated(document, generated_at, changed))
    payload["heroes"] = normalized
    if dry_run:
        LOGGER.info("%s: dry run, %d records would change in %s", label, changed, path.name)
        return changed
    atomic_write_json(path, payload)
    LOGGER.info("%s: wrote %d changed records to %s", label, changed, path.name)
    return changed


def stage_audit(source: Any, roster_path: Path = DEFAULT_ROSTER) -> int:
    """Report-only: game version, hero titles and lane assignments vs the catalogue."""
    catalogue = load_json_document(roster_path, "hero catalogue")
    heroes = catalogue.get("heroes")
    if not isinstance(heroes, list) or not heroes:
        raise RoneError("hero catalogue must contain a non-empty heroes array")
    by_id = {hero.get("id"): hero for hero in heroes if isinstance(hero, dict)}

    titles = project_hero_titles(source.hero_catalog())
    game_version = project_game_version(source.meta_version())
    missing_titles = sorted(set(by_id) - set(titles))
    new_titles = sorted(set(titles) - set(by_id))

    lane_mismatches: list[str] = []
    for hero_id in sorted(by_id):
        lane_payload = source.hero_lane(hero_id)
        if lane_payload is None:
            continue
        lanes = project_hero_lanes(lane_payload)
        if not lanes:
            continue
        hero = by_id[hero_id]
        catalogue_lanes = hero.get("lanes") if isinstance(hero.get("lanes"), list) else [hero.get("lane")]
        catalogue_lanes = [lane for lane in catalogue_lanes if isinstance(lane, str)]
        upstream = [label for _slug, label in lanes]
        if catalogue_lanes and not set(upstream) & set(catalogue_lanes):
            lane_mismatches.append(f"hero {hero_id}: catalogue {catalogue_lanes} vs upstream {upstream}")

    report = {
        "generatedAt": iso_utc(datetime.now(timezone.utc)),
        "attribution": ATTRIBUTION,
        "academyGameVersion": game_version,
        "catalogueVersion": catalogue.get("version"),
        "roster": {"catalogue": len(by_id), "academyTitles": len(titles)},
        "heroesWithoutAcademyTitle": missing_titles,
        "academyHeroIdsNotInCatalogue": new_titles,
        "laneMismatches": lane_mismatches,
    }
    print(json.dumps(report, indent=2, sort_keys=True, ensure_ascii=False))
    if missing_titles:
        LOGGER.warning("%d catalogue hero(s) have no academy title", len(missing_titles))
    if new_titles:
        LOGGER.warning("%d academy hero id(s) are absent from the catalogue: %s", len(new_titles), new_titles)
    if lane_mismatches:
        LOGGER.warning(
            "%d hero lane assignment(s) disagree with the academy lane endpoint",
            len(lane_mismatches),
        )
    return 0


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description=__doc__,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    parser.add_argument("--stage", choices=STAGES, required=True, help="which stage to run")
    parser.add_argument("--fetch", action="store_true", help="fetch from the documented Rone hosts")
    parser.add_argument(
        "--input-dir",
        type=Path,
        help="read captured responses from this directory instead of the network",
    )
    parser.add_argument("--api-base", choices=API_BASES, default=API_BASES[0], help="documented Rone HTTPS host")
    parser.add_argument(
        "--assets-dir",
        type=Path,
        default=ASSETS,
        help="asset directory to read and write (default: the bundled app assets)",
    )
    parser.add_argument("--roster", type=Path, help="heroes.json roster (default: <assets-dir>/catalog/heroes.json)")
    parser.add_argument("--dry-run", action="store_true", help="report what would change without writing any file")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    if not args.fetch and args.input_dir is None:
        parser.error("choose a source: --fetch or --input-dir")
    try:
        roster = args.roster if args.roster is not None else args.assets_dir / "catalog/heroes.json"
        roster_ids = load_roster(roster)
        patch = catalogue_patch(roster)
        source: Any = LiveSource(args.api_base) if args.fetch else CapturedSource(args.input_dir)
        academy_dir = args.assets_dir / "academy"
        if args.stage == "reference":
            stage_reference(source, reference_path=academy_dir / "reference.json", dry_run=args.dry_run)
        elif args.stage == "equipment":
            stage_equipment(
                source,
                equipment_path=academy_dir / "equipment.json",
                catalog_items_path=args.assets_dir / "catalog/items.json",
                dry_run=args.dry_run,
            )
        elif args.stage == "buildpath":
            stage_buildpath(
                source,
                buildpath_path=args.assets_dir / "items/buildpath.json",
                catalog_items_path=args.assets_dir / "catalog/items.json",
                price_path=args.assets_dir / "items/price.json",
                patch=patch,
                dry_run=args.dry_run,
            )
        elif args.stage == "heroes":
            stage_heroes(
                source, roster_ids, academy_path=args.assets_dir / "heroes/academy.json",
                dry_run=args.dry_run, patch=patch,
            )
        else:
            return stage_audit(source, roster)
    except RoneError as exc:
        LOGGER.error("%s stage aborted: %s", args.stage, exc)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
