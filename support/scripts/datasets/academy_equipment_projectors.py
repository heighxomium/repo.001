"""Pure projections for equipment, recipe tiers and the live-graph buildpath contract."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from .academy_config import (
    EQUIPMENT_CATALOG_OVERRIDES,
    LOGGER,
    RECIPE_COMPONENT_OVERRIDES,
    RECIPE_QUANTITY_OVERRIDES,
    _data_of,
    _records,
    _text,
)
from .academy_reference_projectors import normalize_academy_name, split_stat_tips
from .rone_assets import load_json_document, positive_int
from .rone_client import RoneError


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

    Schema v2 (support/docs/main/data.md): `targetequipid` is a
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


