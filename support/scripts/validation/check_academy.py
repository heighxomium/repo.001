"""Academy dataset checks: envelopes, reference tables, equipment rows and the hero sidecar."""

import math

from .asset_check_state import (
    check,
    hero_id_set,
    heroes,
    is_positive_json_int,
    item_id_set,
    items,
    load,
    load_records,
    warnings,
)
from .check_relations import ISO_DATE_RE

# Academy datasets (scripts/datasets/build_academy_assets.py). Two collection files plus one hero
# sidecar; the sidecar's records were already overlaid onto `heroes` above (HERO_SIDECARS globs
# heroes/*.json), so its per-hero keys are checked on the merged records here. Nothing is
# required to be present per hero: a hero the endpoints publish nothing for keeps a bare record.
academy_reference = load("academy/reference.json")
academy_equipment_doc = load("academy/equipment.json")


def is_fraction(value: object) -> bool:
    """True for a finite JSON number in [0, 1]; bool is never a fraction."""
    return (
        not isinstance(value, bool)
        and isinstance(value, (int, float))
        and math.isfinite(value)
        and 0.0 <= value <= 1.0
    )


def check_academy_envelope(doc, rel):
    check(isinstance(doc.get("version"), str) and doc["version"].startswith("academy-"),
          f"{rel}: version must be stamped 'academy-<date>'")
    check(
        isinstance(doc.get("updated"), str) and ISO_DATE_RE.match(doc.get("updated", "")),
        f"{rel}: updated must be YYYY-MM-DD",
    )
    check("Rone Arena API" in str(doc.get("attribution", "")), f"{rel}: attribution must credit the Rone Arena API")


check_academy_envelope(academy_reference, "academy/reference.json")
check_academy_envelope(academy_equipment_doc, "academy/equipment.json")
check(isinstance(academy_reference.get("gameVersion"), str) and academy_reference["gameVersion"].strip() != "",
      "academy/reference.json: gameVersion is required")

ACADEMY_REFERENCE_TABLES = {"spells": "id", "talents": "id", "roles": "id"}
academy_ids = {}
for table, id_key in ACADEMY_REFERENCE_TABLES.items():
    rows = load_records(academy_reference, table, "academy/reference.json")
    check(rows != [], f"academy/reference.json: '{table}' must not be empty")
    seen = set()
    for index, row in enumerate(rows, start=1):
        name = row.get("name")
        check(
            isinstance(name, str) and name.strip() != "",
            f"academy/reference.json: {table}[{index}].name must be a non-empty string",
        )
        if id_key:
            value = row.get(id_key)
            ok = is_positive_json_int(value)
            check(ok, f"academy/reference.json: {table}[{index}].{id_key} must be a positive integer")
            if ok:
                check(value not in seen, f"academy/reference.json: duplicate {table} id {value}")
                seen.add(value)
        if table in ("spells", "talents"):
            check(
                isinstance(row.get("description"), str),
                f"academy/reference.json: {table}[{index}].description must be a string",
            )
        if table == "roles":
            attrs = row.get("attributes")
            check(isinstance(attrs, list) and all(isinstance(a, str) for a in attrs),
                  f"academy/reference.json: roles[{index}].attributes must be an array of strings")
    academy_ids[table] = seen
# The rank ladder (/academy/ranks) was removed from the app on request. A file that still
# carries it is from an older producer run: harmless to the app (never read), but stale.
if "ranks" in academy_reference:
    warnings.append("academy/reference.json still carries a 'ranks' table; the app no longer reads it - "
                    "regenerate with build_academy_assets.py --stage reference")

equipment_rows = load_records(academy_equipment_doc, "equipment", "academy/equipment.json")
check(equipment_rows != [], "academy/equipment.json: 'equipment' must not be empty")
academy_equipment_ids = set()
for index, row in enumerate(equipment_rows, start=1):
    equip_id = row.get("id")
    ok = is_positive_json_int(equip_id)
    check(ok, f"academy/equipment.json: equipment[{index}].id must be a positive integer")
    if ok:
        check(equip_id not in academy_equipment_ids, f"academy/equipment.json: duplicate equipment id {equip_id}")
        academy_equipment_ids.add(equip_id)
    check(
        isinstance(row.get("name"), str) and row["name"].strip() != "",
        f"academy/equipment.json: equipment[{index}].name is required",
    )
    for key in ("stats", "passives"):
        check(isinstance(row.get(key), list) and all(isinstance(v, str) for v in row[key]),
              f"academy/equipment.json: equipment[{index}].{key} must be an array of strings")
    builds_from = row.get("buildsFromId")
    check(isinstance(builds_from, int) and not isinstance(builds_from, bool) and builds_from >= 0,
          f"academy/equipment.json: equipment[{index}].buildsFromId must be an integer >= 0")
    if isinstance(builds_from, int) and builds_from > 0:
        check(builds_from in academy_equipment_ids or any(r.get("id") == builds_from for r in equipment_rows),
              f"academy/equipment.json: equipment[{index}].buildsFromId {builds_from} is not in the table")
    # Schema v2 (support/docs/main/data.md): upgrade-graph lists + catalogue
    # join. Optional so a pre-v2 generation still validates.
    for key in ("buildsIntoIds", "buildsFromIds"):
        values = row.get(key)
        if values is None:
            continue
        ok = isinstance(values, list) and all(is_positive_json_int(v) for v in values)
        check(ok, f"academy/equipment.json: equipment[{index}].{key} must be an array of positive integers")
        if ok:
            check(equip_id not in values if isinstance(equip_id, int) else True,
                  f"academy/equipment.json: equipment[{index}].{key} contains a self-link")
            check(len(values) == len(set(values)), f"academy/equipment.json: equipment[{index}].{key} has duplicates")
            for value in values:
                check(value in academy_equipment_ids or any(r.get("id") == value for r in equipment_rows),
                      f"academy/equipment.json: equipment[{index}].{key} references unknown id {value}")
            if key == "buildsFromIds" and values and isinstance(builds_from, int):
                check(
                    builds_from == values[0],
                    f"academy/equipment.json: equipment[{index}].buildsFromId {builds_from} "
                    f"!= buildsFromIds[0] {values[0]}",
                )
    catalog_id = row.get("catalogId")
    if catalog_id is not None:
        ok = isinstance(catalog_id, int) and not isinstance(catalog_id, bool) and catalog_id >= 0
        check(ok, f"academy/equipment.json: equipment[{index}].catalogId must be an integer >= 0 (0 = unresolved)")
        if ok and catalog_id > 0:
            check(catalog_id in item_id_set,
                  f"academy/equipment.json: equipment[{index}].catalogId {catalog_id} is not a catalogue item id")
            joined_item = next((i for i in items if i.get("id") == catalog_id), None)
            upstream_type = str(row.get("typeName") or "").strip()
            # Potions carry their stat type upstream (Attack/Magic/Defense); the app groups them as Consumable.
            is_consumable = joined_item is not None and str(joined_item.get("category", "")).casefold() == "consumable"
            if (
                joined_item is not None and
                joined_item.get("status") == "active" and
                not is_consumable and
                upstream_type in {"Attack", "Magic", "Defense", "Movement"}
            ):
                check(
                    str(joined_item.get("category", "")).casefold() == upstream_type.casefold(),
                    f"catalog/items.json: {joined_item.get('name')} category "
                    f"{joined_item.get('category')!r} != Academy typeName {upstream_type!r}",
                )

# Name join health: the catalogue's item names against the Academy table (the app resolves build
# items by this join), and the heroes' recommended spell/talent names against the reference tables.
item_name_keys = {str(i.get("name", "")).casefold() for i in items}
academy_name_keys = {str(r.get("name", "")).casefold() for r in equipment_rows}
matched_items = len(item_name_keys & academy_name_keys)
print(
    f"academy equipment: {len(equipment_rows)} entries, "
    f"{matched_items}/{len(item_name_keys)} catalogue item names matched"
)

spell_names = {str(r.get("name", "")).casefold() for r in academy_reference.get("spells", []) if isinstance(r, dict)}
talent_names = {str(r.get("name", "")).casefold() for r in academy_reference.get("talents", []) if isinstance(r, dict)}
unresolved_spell_names = set()
unresolved_talent_names = set()
for h in heroes:
    for spell in h.get("recommendedSpells", []) if isinstance(h.get("recommendedSpells"), list) else []:
        if isinstance(spell, str) and spell.casefold() not in spell_names:
            unresolved_spell_names.add(spell)
    emblem = h.get("recommendedEmblem")
    talents = emblem.get("talents") if isinstance(emblem, dict) else None
    for talent in talents if isinstance(talents, list) else []:
        if isinstance(talent, str) and talent.casefold() not in talent_names:
            unresolved_talent_names.add(talent)
if unresolved_spell_names:
    warnings.append(
        f"{len(unresolved_spell_names)} recommended spell names have no Academy spell: "
        f"{sorted(unresolved_spell_names)[:6]}"
    )
if unresolved_talent_names:
    warnings.append(
        f"{len(unresolved_talent_names)} recommended talent names have no Academy talent: "
        f"{sorted(unresolved_talent_names)[:6]}"
    )
print(f"academy reference: {len(academy_ids['spells'])} spells, {len(academy_ids['talents'])} talents, "
      f"{len(academy_ids['roles'])} roles, game version {academy_reference.get('gameVersion')}")

# heroes/academy.json per-hero keys. Keys are a closed set: a sidecar key overlays the catalogue
# record in the app, so a stray `lanes` here would silently shadow heroes.json's own lanes.
ACADEMY_SIDECAR_KEYS = {"id", "academyLanes", "builds", "durationWinRate", "durationTotalWinRate", "durationLane"}
academy_sidecar = load_records(load("heroes/academy.json"), "heroes", "heroes/academy.json")
check({r.get("id") for r in academy_sidecar} == hero_id_set,
      "heroes/academy.json: hero IDs do not match the catalogue roster (install validation requires parity)")
unknown_build_items = set()
heroes_with_builds = heroes_with_duration = 0
for index, record in enumerate(academy_sidecar, start=1):
    hero_id = record.get("id")
    stray = sorted(set(record) - ACADEMY_SIDECAR_KEYS)
    check(
        not stray,
        f"heroes/academy.json: heroes[{index}] (hero {hero_id}) has keys outside the academy contract {stray}",
    )
    lanes = record.get("academyLanes")
    check(lanes is None or (isinstance(lanes, list) and all(isinstance(x, str) and x.strip() for x in lanes)),
          f"heroes/academy.json: hero {hero_id} academyLanes must be an array of lane labels")
    builds = record.get("builds")
    if builds is not None:
        check(isinstance(builds, list), f"heroes/academy.json: hero {hero_id} builds must be an array")
        if builds:
            heroes_with_builds += 1
        for position, build in enumerate(builds, start=1):
            label = f"heroes/academy.json: hero {hero_id} builds[{position}]"
            check(isinstance(build, dict), f"{label} must be an object")
            if not isinstance(build, dict):
                continue
            check(isinstance(build.get("lane"), str) and build["lane"].strip() != "", f"{label}.lane is required")
            item_ids = build.get("itemIds")
            check(isinstance(item_ids, list) and all(is_positive_json_int(x) for x in item_ids),
                  f"{label}.itemIds must be an array of positive integers")
            check(isinstance(item_ids, list) and len(item_ids) > 0, f"{label}.itemIds must not be empty")
            for rate_key in ("pickRate", "winRate"):
                check(is_fraction(build.get(rate_key)), f"{label}.{rate_key} must be a 0-1 fraction")
            talent_ids = build.get("talentIds")
            check(
                isinstance(talent_ids, list) and all(is_positive_json_int(x) for x in talent_ids),
                f"{label}.talentIds must be an array of positive integers",
            )
            for value in item_ids if isinstance(item_ids, list) else []:
                # The app resolves build items ONLY through the Academy equipment table's
                # published name (AcademyData.catalogItemFor): the two id spaces overlap
                # numerically but mean different items (academy 2008 is Corrosion Scythe,
                # catalogue 2008 is Ice Queen Wand), so a catalogue-only id is unresolved.
                if value not in academy_equipment_ids:
                    unknown_build_items.add(value)
            spell_id = build.get("spellId")
            if is_positive_json_int(spell_id):
                check(spell_id in academy_ids["spells"], f"{label}.spellId {spell_id} is not an Academy spell")
            emblem_id = build.get("emblemId")
            if is_positive_json_int(emblem_id):
                check(emblem_id in academy_ids["roles"], f"{label}.emblemId {emblem_id} is not an Academy role/emblem")
    points = record.get("durationWinRate")
    if points is not None:
        heroes_with_duration += 1
        check(
            isinstance(points, list) and len(points) > 0,
            f"heroes/academy.json: hero {hero_id} durationWinRate must be a non-empty array",
        )
        previous_from = None
        for position, point in enumerate(points if isinstance(points, list) else [], start=1):
            label = f"heroes/academy.json: hero {hero_id} durationWinRate[{position}]"
            check(isinstance(point, dict), f"{label} must be an object")
            if not isinstance(point, dict):
                continue
            minutes_from = point.get("minutesFrom")
            check(isinstance(minutes_from, int) and not isinstance(minutes_from, bool) and minutes_from >= 0,
                  f"{label}.minutesFrom must be an integer >= 0")
            minutes_to = point.get("minutesTo")
            is_last = position == len(points)
            minutes_to_ok = minutes_to is None or (
                isinstance(minutes_to, int)
                and not isinstance(minutes_to, bool)
                and isinstance(minutes_from, int)
                and minutes_to > minutes_from
            )
            check(minutes_to_ok, f"{label}.minutesTo must be an integer above minutesFrom")
            check(minutes_to is not None or is_last, f"{label}: only the last bucket may be open-ended")
            check(is_fraction(point.get("winRate")), f"{label}.winRate must be a 0-1 fraction")
            if isinstance(minutes_from, int) and previous_from is not None:
                check(
                    minutes_from > previous_from,
                    f"{label}.minutesFrom {minutes_from} is not above the previous bucket ({previous_from})",
                )
            if isinstance(minutes_from, int):
                previous_from = minutes_from
        total = record.get("durationTotalWinRate")
        check(
            total is None or is_fraction(total),
            f"heroes/academy.json: hero {hero_id} durationTotalWinRate must be a 0-1 fraction",
        )
        check(isinstance(record.get("durationLane"), str) and record["durationLane"].strip() != "",
              f"heroes/academy.json: hero {hero_id} durationLane is required alongside durationWinRate")
if unknown_build_items:
    warnings.append(
        f"heroes/academy.json: {len(unknown_build_items)} build item ids are not in the Academy equipment "
        f"table (the app resolves build items by the table's published name, never by catalogue id; "
        f"they render as an unknown-item chip): {sorted(unknown_build_items)[:8]}"
    )
print(f"academy heroes: {heroes_with_builds} with measured builds, {heroes_with_duration} with duration series")

