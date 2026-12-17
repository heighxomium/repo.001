"""Catalogue contract checks: declared totals, build lists, live-graph recipes and portraits."""

import re

from .asset_check_state import (
    ASSETS,
    check,
    heroes,
    is_positive_json_int,
    item_id_set,
    items,
    parse_positive_item_id,
    warnings,
)

# objects in coreBuild; coreItems accepts numbers and numeric strings. When both
# aliases are supplied, compare their normalized IDs so equivalent formats pass.
hero_build_references = 0
for hero_index, hero in enumerate(heroes):
    hero_name = hero.get("name") or f"record #{hero_index + 1}"
    normalized_arrays = {}
    for field in ("coreBuild", "coreItems"):
        if field not in hero:
            continue
        values = hero[field]
        if not isinstance(values, list):
            check(False, f"heroes.json: {hero_name} {field} must be an array of item IDs")
            continue

        normalized_ids = []
        values_are_valid = True
        for position, value in enumerate(values, start=1):
            item_id = parse_positive_item_id(value, allow_legacy_object=(field == "coreBuild"))
            if item_id is None:
                if field == "coreBuild":
                    expected = "a positive integer/string or an object with a positive itemId"
                else:
                    expected = "a positive integer or numeric string"
                check(False, f"heroes.json: {hero_name} {field}[{position}] is {value!r}; expected {expected}")
                values_are_valid = False
                continue

            hero_build_references += 1
            normalized_ids.append(item_id)
            if item_id not in item_id_set:
                check(False, f"heroes.json: {hero_name} {field}[{position}] references unknown item ID {item_id}")
                values_are_valid = False

        normalized_arrays[field] = (normalized_ids, values_are_valid)

    if "coreBuild" in normalized_arrays and "coreItems" in normalized_arrays:
        core_build, core_build_valid = normalized_arrays["coreBuild"]
        core_items, core_items_valid = normalized_arrays["coreItems"]
        if core_build_valid and core_items_valid and core_build != core_items:
            check(
                False,
                f"heroes.json: {hero_name} coreBuild and coreItems differ; keep the item IDs and order aligned",
            )

print(f"hero build item IDs: checked {hero_build_references} references")

# Item assembly links are also IDs. Check both directions independently; the
# catalogue can contain legacy item records, so any listed item ID may resolve.
item_graph_references = 0
for item_index, item in enumerate(items):
    item_name = item.get("name") or f"record #{item_index + 1}"
    for field in ("buildPathIds", "buildsInto"):
        if field not in item:
            continue
        values = item[field]
        if not isinstance(values, list):
            check(False, f"items.json: {item_name} {field} must be an array of item IDs")
            continue
        for position, value in enumerate(values, start=1):
            item_id = parse_positive_item_id(value)
            if item_id is None:
                check(
                    False,
                    f"items.json: {item_name} {field}[{position}] is {value!r}; "
                    "expected a positive integer or numeric string",
                )
                continue
            item_graph_references += 1
            if item_id not in item_id_set:
                check(False, f"items.json: {item_name} {field}[{position}] references unknown item ID {item_id}")
print(f"item build graph: checked {item_graph_references} references")

# Live-graph recipe contract (build_academy_assets.py --stage buildpath). Optional so a
# pre-livegraph generation still validates; once buildComponents is present it is strict.
if any("buildComponents" in item for item in items):
    merged_items_by_id = {item.get("id"): item for item in items if isinstance(item.get("id"), int)}
    normalized_name_to_id = {
        re.sub(r"[^a-z0-9]", "", str(item.get("name", "")).casefold().replace("'s", "")): item.get("id")
        for item in items
    }
    expected_reverse = {item_id: [] for item_id in merged_items_by_id}
    component_checks = 0
    for item in items:
        item_id = item.get("id")
        item_name = item.get("name") or f"record #{item_id}"
        if "buildComponents" not in item:
            continue
        components = item["buildComponents"]
        if not isinstance(components, list):
            check(False, f"items/buildpath.json: {item_name} buildComponents must be an array")
            continue
        seen_components = set()
        expanded_ids = []
        for position, comp in enumerate(components, start=1):
            label = f"items/buildpath.json: {item_name} buildComponents[{position}]"
            if not isinstance(comp, dict):
                check(False, f"{label} must be an object")
                continue
            comp_id = comp.get("id")
            quantity = comp.get("quantity")
            verified = comp.get("quantityVerified")
            if not is_positive_json_int(comp_id) or comp_id not in item_id_set:
                check(False, f"{label}.id {comp_id!r} does not resolve to a catalogue item")
                continue
            if comp_id == item_id:
                check(False, f"{label} self-references {item_name}")
            if comp_id in seen_components:
                check(False, f"{label} duplicates component id {comp_id}")
            seen_components.add(comp_id)
            if not is_positive_json_int(quantity):
                check(False, f"{label}.quantity must be a positive integer")
                continue
            if type(verified) is not bool:
                check(False, f"{label}.quantityVerified must be a boolean")
            elif quantity > 1 and not verified:
                check(False, f"{label} claims quantity {quantity} without quantityVerified=true")
            if comp_id not in expected_reverse:
                expected_reverse[comp_id] = []
            expected_reverse[comp_id].append(item_id)
            expanded_ids.extend([comp_id] * quantity)
            component_checks += 1

        # Legacy mirrors must carry the same expanded components (no deduplicated buildPathIds).
        legacy_ids = [parse_positive_item_id(v) for v in item.get("buildPathIds", [])]
        check(
            legacy_ids == expanded_ids,
            f"items/buildpath.json: {item_name} buildPathIds {item.get('buildPathIds')} "
            f"!= expanded buildComponents {expanded_ids}",
        )
        # No unresolved ghost component names (Pirate's Dagger / Mana Necklace class bug).
        for raw_name in item.get("buildPath", []):
            if isinstance(raw_name, str) and raw_name.strip():
                key = re.sub(r"[^a-z0-9]", "", raw_name.casefold().replace("'s", ""))
                check(key in normalized_name_to_id,
                      f"items/buildpath.json: {item_name} has unresolved component name {raw_name!r}")

        # Component cost can never exceed the finished item's shop price.
        price = item.get("price")
        comp_prices = [merged_items_by_id[cid].get("price") for cid in seen_components if cid in merged_items_by_id]
        quantities = {
            component["id"]: component["quantity"]
            for component in components
            if isinstance(component, dict)
            and is_positive_json_int(component.get("id"))
            and is_positive_json_int(component.get("quantity"))
        }
        if (
            type(price) is int and
            price > 0 and
            len(comp_prices) == len(seen_components) and
            all(type(p) is int and
            p > 0 for p in comp_prices)
        ):
            total = sum(merged_items_by_id[cid]["price"] * quantities[cid] for cid in seen_components)
            check(total <= price,
                  f"items/buildpath.json: {item_name} components cost {total}g > item price {price}g")

        recipe_tier = item.get("recipeTier")
        check(type(recipe_tier) is int and 0 <= recipe_tier <= 3,
              f"items/buildpath.json: {item_name} recipeTier must be 0..3")
        is_tiered = (item.get("status") == "active"
                     and str(item.get("category", "")).casefold() != "consumable"
                     and "floryn-exclusive" not in (item.get("tags") or []))
        if is_tiered:
            check(
                recipe_tier in (1, 2, 3),
                f"items/buildpath.json: {item_name} active equipment must have recipeTier 1..3",
            )
            if not components:
                check(recipe_tier == 1, f"items/buildpath.json: {item_name} has no components so recipeTier must be 1")
            elif recipe_tier in (1, 2, 3):
                child_tiers = [
            merged_items_by_id[cid].get("recipeTier", 0)
            for cid in seen_components
            if cid in merged_items_by_id
        ]
                if recipe_tier < 3 and child_tiers:
                    check(
                        recipe_tier == 1 + max(child_tiers),
                        f"items/buildpath.json: {item_name} recipeTier {recipe_tier} "
                        f"!= 1 + max(component tiers) {1 + max(child_tiers)}",
                    )
                check(recipe_tier > max(child_tiers, default=0) or recipe_tier == 3,
                      f"items/buildpath.json: {item_name} recipeTier {recipe_tier} must exceed its components' tiers")

    for item in items:
        if "buildsInto" not in item or "buildComponents" not in item:
            continue
        actual_into = sorted(
            parsed
            for parsed in (parse_positive_item_id(v) for v in item.get("buildsInto", []))
            if parsed is not None
        )
        expected_into = sorted(expected_reverse.get(item.get("id"), []))
        check(
            actual_into == expected_into and len(actual_into) == len(set(actual_into)),
            f"items/buildpath.json: {item.get('name')} buildsInto {item.get('buildsInto')} "
            f"!= reverse of buildComponents {expected_into}",
        )
    print(
    f"item live recipes: checked {component_checks} verified component entries "
    "(symmetry, quantities, prices, tiers)"
)

# Image paths resolve (local paths only; http(s) skipped)
def check_images(records, kind):
    missing = []
    for r in records:
        for key in ("image", "portrait"):
            p = (r.get(key) or "").strip()
            if not p or p.startswith(("http://", "https://", "file://", "content://")):
                continue
            if not (ASSETS / p).exists():
                missing.append(f"{r.get('name')} -> {p}")
    check(not missing, f"{kind}: {len(missing)} missing portraits e.g. {missing[:3]}")
    print(f"{kind} portraits: all local paths resolve" if not missing else f"{kind} portraits: {len(missing)} missing")

check_images(heroes, "heroes")
check_images(items, "items")

# Active items with no explicit local path derive `items/portraits/<id>.webp` in AssetImage;
# surface any not yet fetched by build_image_assets.py as a warning (fallback tile renders).
missing_derived_item_icons = [
    f"items/portraits/{item['id']}.webp ({item.get('name')})"
    for item in items
    if item.get("status") == "active"
    and not str(item.get("image") or "").startswith("items/")
    and not (ASSETS / "items" / "portraits" / f"{item['id']}.webp").is_file()
]
if missing_derived_item_icons:
    warnings.append(
        f"{len(missing_derived_item_icons)} active items have no bundled portrait yet "
        f"(run build_image_assets.py --stage items --fetch): {missing_derived_item_icons}"
    )

