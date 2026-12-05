#!/usr/bin/env python3
"""Validate bundled MLBB Plus JSON assets and portrait paths.

Checks (offline, no network):
  - JSON syntax for the split catalogue/sidecar/patch/guide files (sidecars are
    re-joined onto the catalogue records by id before the cross-field checks)
  - Unique hero/item IDs; declared totals match actual counts
  - Hero coreBuild/coreItems item IDs are valid, resolve in the item catalogue, and match when both are present
  - Item buildPathIds/buildsInto references resolve in the item catalogue
  - Every local image path resolves to a bundled file
  - Matchup arrays: no self-links, no duplicates, all IDs resolve
  - Guide hero picks resolve to the hero catalogue by name; Roam picks and candidate pool match lane labels
  - heroes/ranking.json tier snapshot and rankings block resolve against the hero catalogue
  - DatasetStore.kt's download manifest matches the files on disk (guide types included)
  - Patch-change IDs cross-checked against the hero/item rosters by name
    (a wrong ID makes the Patch screen link to the wrong entity)
  - heroes/items/patch versions agree on the patch number
  - the five lane emblems both widget shapes render are present, readable and large enough
  - Warns when a guide declares meta.latest=true but is pinned to an older patch

Run: python3 scripts/validate_assets.py [--assets-dir PATH]
Exit 0 = pass, 1 = fail (prints each failure; warnings never fail the run).
"""
import argparse
import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_ASSETS = ROOT / "app" / "src" / "main" / "assets"
parser = argparse.ArgumentParser(description="Validate bundled MLBB Plus JSON assets and portrait paths.")
parser.add_argument(
    "--assets-dir",
    type=Path,
    default=DEFAULT_ASSETS,
    help=f"asset directory to validate (default: {DEFAULT_ASSETS})",
)
ASSETS = parser.parse_args().assets_dir.expanduser().resolve()
failures = []
warnings = []

# Logical dataset name -> path relative to assets/ (datasets are split into
# per-concern files; the manifest check below verifies DatasetStore.files
# against the files actually on disk).
ASSET_PATHS = {
    "heroes.json": "catalog/heroes.json",
    "items.json": "catalog/items.json",
    "patch_notes.json": "patches/latest.json",
}

# Concern sidecars re-joined onto the catalogue records by id before the
# cross-field checks run (mirrors JsonLoader.mergedRecords in the app).
# Globbed from disk so a new sidecar is always covered; DatasetStore.kt's
# manifest must list the same files (enforced by the manifest check below).
HERO_SIDECARS = [f"heroes/{p.name}" for p in sorted((ASSETS / "heroes").glob("*.json"))]
ITEM_SIDECARS = [f"items/{p.name}" for p in sorted((ASSETS / "items").glob("*.json"))]


def asset_rel(name):
    if name in ASSET_PATHS:
        return ASSET_PATHS[name]
    return name


def check(cond, msg):
    if not cond:
        failures.append(msg)
        print(f"FAIL: {msg}")


def load(name):
    p = ASSETS / asset_rel(name)
    try:
        data = json.loads(p.read_text(encoding="utf-8"))
    except Exception as e:
        check(False, f"{name}: invalid JSON ({e})")
        return {}
    if not isinstance(data, dict):
        check(False, f"{name}: top-level JSON value must be an object")
        return {}
    return data


def load_records(document, key, filename):
    """Return object records only, reporting missing or malformed containers once."""
    if key not in document:
        check(False, f"{filename}: missing required '{key}' array")
        return []
    raw_records = document[key]
    if not isinstance(raw_records, list):
        check(False, f"{filename}: '{key}' must be an array")
        return []
    records = []
    for index, record in enumerate(raw_records, start=1):
        if not isinstance(record, dict):
            check(False, f"{filename}: '{key}[{index}]' must be an object")
            continue
        records.append(record)
    return records


heroes_doc = load("heroes.json")
items_doc = load("items.json")
patch_doc = load("patch_notes.json")
heroes = load_records(heroes_doc, "heroes", "heroes.json")
items = load_records(items_doc, "items", "items.json")


def overlay_sidecars(records, sidecar_paths, container):
    """Merge each concern sidecar's records into the catalogue records by id.

    Checks below (build lists, matchup arrays, portraits, blessings) expect the
    legacy flat record shape; the app's JsonLoader performs the same re-join.
    """
    by_id = {r.get("id"): r for r in records if is_positive_json_int(r.get("id"))}
    for rel in sidecar_paths:
        side_records = load_records(load(rel), container, rel)
        for record in side_records:
            target = by_id.get(record.get("id"))
            if target is None:
                check(False, f"{rel}: {container} id {record.get('id')} missing from the catalogue")
                continue
            for key, value in record.items():
                if key != "id":
                    target[key] = value

# Counts vs declared totals
check(len(heroes) == heroes_doc.get("totalHeroes", len(heroes)),
      f"heroes.json: totalHeroes={heroes_doc.get('totalHeroes')} != {len(heroes)} records")
check(len(items) == items_doc.get("totalItems", len(items)),
      f"items.json: totalItems={items_doc.get('totalItems')} != {len(items)} records")
active = [i for i in items if i.get("status") == "active"]
check(len(active) == items_doc.get("totalActiveItems", len(active)),
      f"items.json: totalActiveItems={items_doc.get('totalActiveItems')} != {len(active)} active")
print(f"heroes: {len(heroes)} (version {heroes_doc.get('version')}, updated {heroes_doc.get('updated')})")
print(f"items: {len(items)} total, {len(active)} active (version {items_doc.get('version')}, updated {items_doc.get('updated')})")
print(f"patch_notes: version {patch_doc.get('version')}, date {patch_doc.get('date')}")

# Dataset IDs must resolve to positive integers. bool is intentionally rejected,
# despite being an int subclass in Python. Build-list entries are normalized in a
# separate helper to match the representations accepted by the Kotlin loader.
def is_positive_json_int(value):
    return type(value) is int and value > 0


def parse_positive_item_id(value, allow_legacy_object=False):
    """Normalize integer, integral-number, or numeric-string IDs; optionally accept itemId objects."""
    if allow_legacy_object and isinstance(value, dict):
        value = value.get("itemId")
    if isinstance(value, bool) or value is None:
        return None
    if type(value) is int:
        item_id = value
    elif type(value) is float:
        if not math.isfinite(value) or not value.is_integer():
            return None
        item_id = int(value)
    elif isinstance(value, str):
        numeric = value.strip()
        if not re.fullmatch(r"[+-]?[0-9]+", numeric):
            return None
        try:
            item_id = int(numeric, 10)
        except ValueError:
            # Python limits extremely long decimal conversions on some versions.
            return None
    else:
        return None
    return item_id if item_id > 0 else None


def collect_record_ids(records, kind):
    """Collect valid IDs without letting malformed/unhashable values crash validation."""
    seen = set()
    duplicates = set()
    for index, record in enumerate(records):
        record_id = record.get("id")
        if not is_positive_json_int(record_id):
            check(False, f"{kind}: record #{index + 1} has invalid id {record_id!r}; expected a positive integer")
            continue
        if record_id in seen:
            duplicates.add(record_id)
        seen.add(record_id)
    check(not duplicates, f"{kind}: duplicate IDs {sorted(duplicates)}")
    return seen


hero_id_set = collect_record_ids(heroes, "heroes.json")
item_id_set = collect_record_ids(items, "items.json")

# Re-join concern sidecars now that catalogue ids are validated; every later
# check (build lists, images, matchups, blessings) reads the merged records.
overlay_sidecars(heroes, HERO_SIDECARS, "heroes")
overlay_sidecars(items, ITEM_SIDECARS, "items")

# The loader accepts numeric IDs, numeric strings, and legacy {itemId: ...}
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
            check(False, f"heroes.json: {hero_name} coreBuild and coreItems differ; keep the item IDs and order aligned")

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
                check(False, f"items.json: {item_name} {field}[{position}] is {value!r}; expected a positive integer or numeric string")
                continue
            item_graph_references += 1
            if item_id not in item_id_set:
                check(False, f"items.json: {item_name} {field}[{position}] references unknown item ID {item_id}")
print(f"item build graph: checked {item_graph_references} references")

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

# Matchup integrity: no self-links, no dups, all resolve
for h in heroes:
    hid = h.get("id")
    for f in ("goodAgainst", "badAgainst", "goodWith", "counters", "counteredBy", "synergies", "bestPartners"):
        arr = h.get(f) or []
        check(hid not in arr, f"{h.get('name')}: self-link in {f}")
        check(len(arr) == len(set(arr)), f"{h.get('name')}: duplicate IDs in {f}")
        for x in arr:
            check(x in hero_id_set, f"{h.get('name')}: unresolved ID {x} in {f}")
print("matchup arrays: no self-links/dups/unresolved (checked)")

# Guides: types, steps, picks resolve
hero_names = {
    h["name"].casefold() for h in heroes
    if isinstance(h.get("name"), str) and h["name"].strip()
}
hero_name_to_id = {
    h["name"].casefold(): h.get("id") for h in heroes
    if isinstance(h.get("name"), str) and h["name"].strip()
}
hero_by_name = {
    h["name"].casefold(): h for h in heroes
    if isinstance(h.get("name"), str) and h["name"].strip()
}
roam_lane_names = {
    h["name"]
    for h in heroes
    if isinstance(h.get("name"), str) and h["name"].strip()
    and any(isinstance(lane, str) and lane.strip().casefold() == "roam"
            for lane in (h.get("lanes") or [h.get("lane")]))
}
roam_lane_name_keys = {name.casefold() for name in roam_lane_names}
item_name_to_id = {i.get("name", "").casefold(): i.get("id") for i in items}


def load_guide_doc(role):
    """Rebuild the legacy single-file guide doc from guides/<role>/ layout.

    meta.json holds meta/blessings/battle_spells/… plus the ordered "types"
    index; each type directory contributes profile.json + steps.json merged
    into one roles[] entry (the shape every check below expects).
    """
    name = f"{role}_guide.json"
    meta_doc = load(f"guides/{role}/meta.json")
    types = meta_doc.get("types", [])
    if not isinstance(types, list) or not types:
        check(False, f"{name}: meta.json is missing the 'types' index")
        types = []
    roles = []
    for type_id in types:
        if not isinstance(type_id, str) or not type_id:
            check(False, f"{name}: invalid type id {type_id!r}")
            continue
        profile = load(f"guides/{role}/{type_id}/profile.json")
        steps_doc = load(f"guides/{role}/{type_id}/steps.json")
        if not isinstance(profile, dict):
            continue
        merged = dict(profile)
        merged["steps"] = steps_doc.get("steps", []) if isinstance(steps_doc, dict) else []
        roles.append(merged)
    doc = dict(meta_doc)
    doc["roles"] = roles
    return name, doc


total_types = total_steps = 0
guide_roles = (
    sorted(p.name for p in (ASSETS / "guides").iterdir() if p.is_dir())
    if (ASSETS / "guides").is_dir() else []
)
check(guide_roles, "guides/ has no role directories")
meta_types_by_role = {}
for role in guide_roles:
    name, doc = load_guide_doc(role)
    raw_types = doc.get("types")
    meta_types_by_role[role] = list(raw_types) if isinstance(raw_types, list) else []
    meta = doc.get("meta", {})
    if not isinstance(meta, dict):
        check(False, f"{name}: 'meta' must be an object")
        meta = {}
    raw_roles = doc.get("roles", [])
    if not isinstance(raw_roles, list):
        check(False, f"{name}: 'roles' must be an array")
        raw_roles = []
    roles = []
    for index, guide_role in enumerate(raw_roles, start=1):
        if not isinstance(guide_role, dict):
            check(False, f"{name}: 'roles[{index}]' must be an object")
            continue
        roles.append(guide_role)

    steps = 0
    for index, guide_role in enumerate(roles, start=1):
        role_steps = guide_role.get("steps", [])
        if not isinstance(role_steps, list):
            check(False, f"{name}: role #{index} 'steps' must be an array")
            continue
        steps += len(role_steps)
    total_types += len(roles)
    total_steps += steps
    print(f"{name}: patch {meta.get('patch')}, updated {meta.get('updated')}, types {len(roles)}, steps {steps}")

    if role == "roam":
        pool_rule = meta.get("hero_pool_rule")
        if not isinstance(pool_rule, dict):
            check(False, f"{name}: meta.hero_pool_rule must be an object")
        else:
            declared_pool = pool_rule.get("current_roam")
            if not isinstance(declared_pool, list):
                check(False, f"{name}: meta.hero_pool_rule.current_roam must be an array")
            else:
                valid_declared_names = [hero_name for hero_name in declared_pool if isinstance(hero_name, str) and hero_name.strip()]
                if len(valid_declared_names) != len(declared_pool):
                    check(False, f"{name}: current_roam must contain only non-empty hero names")
                normalized_declared = [hero_name.casefold() for hero_name in valid_declared_names]
                seen_names = set()
                duplicate_names = set()
                for hero_name in normalized_declared:
                    if hero_name in seen_names:
                        duplicate_names.add(hero_name)
                    seen_names.add(hero_name)
                check(not duplicate_names, f"{name}: current_roam has duplicate hero names {sorted(duplicate_names)}")
                declared_set = set(normalized_declared)
                if declared_set != roam_lane_name_keys:
                    missing = sorted(roam_lane_name_keys - declared_set)
                    extra = sorted(declared_set - roam_lane_name_keys)
                    check(False, f"{name}: current_roam differs from heroes.json Roam lanes; missing={missing}, extra={extra}")
                if pool_rule.get("current_roam_count") != len(declared_pool):
                    check(False, f"{name}: current_roam_count does not match current_roam length")

        # Blessing descriptions are duplicated in the guide for offline display. Keep them
        # aligned with the bundled item records so known values do not silently drift
        # between the catalog and the guide.
        blessing_specs = {
            "conceal": (4106, ("40% movement speed", "5 seconds"), ("60-second",)),
            "encourage": (4111, ("20 extra hybrid defense",), ()),
            "favor": (4112, ("every 15 seconds", "400 extra hp", "within 5 units"), ("15-second",)),
            "dire_hit": (4107, ("force while moving", "20 stacks", "true damage"), ()),
        }
        guide_blessings = doc.get("blessings", [])
        if not isinstance(guide_blessings, list):
            check(False, f"{name}: blessings must be an array")
            guide_blessings = []
        guide_blessing_by_id = {
            blessing.get("id"): blessing for blessing in guide_blessings if isinstance(blessing, dict)
        }
        item_by_id = {item.get("id"): item for item in items if isinstance(item, dict)}
        for blessing_id, (item_id, effect_terms, cooldown_terms) in blessing_specs.items():
            guide_blessing = guide_blessing_by_id.get(blessing_id)
            catalog_item = item_by_id.get(item_id)
            check(guide_blessing is not None, f"{name}: missing blessing '{blessing_id}'")
            check(catalog_item is not None, f"{name}: missing canonical item ID {item_id} for blessing '{blessing_id}'")
            if guide_blessing is None or catalog_item is None:
                continue
            source_effect = catalog_item.get("active") or catalog_item.get("passive") or {}
            source_text = str(source_effect.get("description", "")).casefold()
            guide_text = str(guide_blessing.get("effect", "")).casefold()
            for term in effect_terms:
                check(term in source_text, f"items.json: blessing item {item_id} description missing source term '{term}'")
                check(term in guide_text, f"{name}: blessing '{blessing_id}' effect missing current term '{term}'")
            guide_cooldown = str(guide_blessing.get("cooldown", "")).casefold()
            for term in cooldown_terms:
                check(term in guide_cooldown, f"{name}: blessing '{blessing_id}' cooldown missing current term '{term}'")
            unlock_text = str(source_effect.get("description", "")).casefold()
            if "1000 gold" in unlock_text:
                check("1000 gold" in str(guide_blessing.get("unlock", "")).casefold(),
                      f"{name}: blessing '{blessing_id}' unlock differs from current item data")

    for guide_role in roles:
        if role == "roam":
            role_steps = guide_role.get("steps", [])
            if isinstance(role_steps, list):
                for step_index, step in enumerate(role_steps, start=1):
                    if not isinstance(step, dict):
                        continue
                    instruction = step.get("instruction")
                    description = step.get("description")
                    if isinstance(instruction, str) and instruction.strip() and isinstance(description, str) and description.strip():
                        check(
                            instruction == description,
                            f"{name}: role '{guide_role.get('id', 'unknown')}' step #{step_index} instruction/description differ",
                        )
        picks = guide_role.get("heroes", [])
        if not isinstance(picks, list):
            check(False, f"{name}: {guide_role.get('id', 'role')} heroes must be an array")
            continue
        for hp in picks:
            if isinstance(hp, dict):
                pname = hp.get("name", "")
            elif isinstance(hp, str):
                pname = hp
            else:
                check(False, f"{name}: malformed hero pick {hp!r}")
                continue
            normalized_name = pname.casefold() if isinstance(pname, str) else ""
            check(normalized_name in hero_names, f"{name}: unlinked pick '{pname}'")
            if role == "roam" and normalized_name in hero_by_name:
                hero_record = hero_by_name[normalized_name]
                lanes = hero_record.get("lanes") or [hero_record.get("lane")]
                in_roam_lane = isinstance(lanes, list) and any(
                    isinstance(lane, str) and lane.strip().casefold() == "roam" for lane in lanes
                )
                check(in_roam_lane, f"{name}: pick '{pname}' is not tagged Roam in heroes.json")

    # A guide that claims latest=true while pinned to an older patch hides real staleness
    # in Settings (badge) and misleads the overlay label. Warn, do not fail: refreshing
    # guide content is a data task, not a broken reference.
    live = str(patch_doc.get("version", ""))
    gpatch = str(meta.get("patch", ""))
    if meta.get("latest") and gpatch and gpatch != live:
        warnings.append(f"{name}: meta.latest=true but patch={gpatch} != live patch {live}")
print(f"guides total: {total_types} types, {total_steps} steps")

# Download-manifest sync: DatasetStore.files is both the updater's download list and
# (via validateDataset's 1 + 2*types size rule) coupled to each meta.json "types" index.
# A data-only change that adds a file without a matching manifest edit therefore bricks
# every in-app update on-device while CI stays green — so CI compares the manifest,
# expanded from DatasetStore.kt source, against the files actually on disk here.
kt_manifest = ROOT / "app" / "src" / "main" / "java" / "com" / "mlbb" / "plus" / "ui" / "model" / "DatasetStore.kt"
if not kt_manifest.is_file():
    check(False, f"Kotlin manifest not found: {kt_manifest}")
else:
    kt_source = kt_manifest.read_text(encoding="utf-8")
    kt_guide_types = {
        m.group(1): re.findall(r'"([^"]+)"', m.group(2))
        for m in re.finditer(r'guidePaths\("(\w+)",\s*listOf\((.*?)\)\)', kt_source, re.S)
    }
    kt_paths = set()
    for literal in re.findall(r'"([^"]+)"', kt_source):
        if "$" in literal or "/" not in literal or not literal.endswith(".json"):
            continue
        if re.fullmatch(r"[A-Za-z0-9_./-]+", literal):
            kt_paths.add(literal)
    for role, type_ids in kt_guide_types.items():
        kt_paths.add(f"guides/{role}/meta.json")
        for type_id in type_ids:
            kt_paths.add(f"guides/{role}/{type_id}/profile.json")
            kt_paths.add(f"guides/{role}/{type_id}/steps.json")
    disk_paths = {p.relative_to(ASSETS).as_posix() for p in ASSETS.rglob("*.json")}
    only_disk = sorted(disk_paths - kt_paths)
    only_kotlin = sorted(kt_paths - disk_paths)
    check(
        not only_disk and not only_kotlin,
        "DatasetStore.kt manifest does not match the files on disk "
        f"(on disk but not in Kotlin: {only_disk}; in Kotlin but not on disk: {only_kotlin})",
    )
    if not only_disk and not only_kotlin:
        print(f"kotlin manifest: {len(kt_paths)} paths match disk")
    for role in guide_roles:
        meta_types = meta_types_by_role.get(role, [])
        if not meta_types:
            continue  # already reported by load_guide_doc
        disk_types = sorted(p.name for p in (ASSETS / "guides" / role).iterdir() if p.is_dir())
        check(
            disk_types == sorted(str(t) for t in meta_types),
            f"{role}_guide.json: meta types {sorted(str(t) for t in meta_types)} != guide directories {disk_types}",
        )

# Cross-file referential integrity for patch changes.
# The Patch screen links each change row by ID, so a wrong ID opens the wrong hero/item.
for c in patch_doc.get("heroChanges", []):
    cid, cname = c.get("heroId"), (c.get("heroName") or "")
    expected = hero_name_to_id.get(cname.lower())
    check(expected is not None, f"patch_notes.json: heroChange '{cname}' not in heroes.json roster")
    check(expected == cid,
          f"patch_notes.json: heroChange '{cname}' heroId={cid} but heroes.json says {expected} "
          f"(id {cid} is '{[h.get('name') for h in heroes if h.get('id') == cid]}')")
for c in patch_doc.get("itemChanges", []):
    cid, cname = c.get("itemId"), (c.get("itemName") or "")
    expected = item_name_to_id.get(cname.lower())
    check(expected is not None, f"patch_notes.json: itemChange '{cname}' not in items.json catalogue")
    check(expected == cid, f"patch_notes.json: itemChange '{cname}' itemId={cid} but items.json says {expected}")
for c in heroes_doc.get("patchChanges", []):
    cid, cname = c.get("id"), (c.get("hero") or "")
    expected = hero_name_to_id.get(cname.lower())
    check(expected == cid, f"heroes.json: patchChanges '{cname}' id={cid} but roster says {expected}")
print(f"patch change IDs: cross-checked vs rosters "
      f"({len(patch_doc.get('heroChanges', []))} + {len(heroes_doc.get('patchChanges', []))} hero, "
      f"{len(patch_doc.get('itemChanges', []))} item)")

# Version consistency: heroes.json is the authoritative patch manifest, so its version
# must start with the same patch number as patch_notes.json (it may add a data stamp).
hv = str(heroes_doc.get("version", ""))
pv = str(patch_doc.get("version", ""))
check(hv.split("-")[0] == pv.split("-")[0],
      f"version mismatch: heroes.json '{hv}' vs patch_notes.json '{pv}'")
check(str(items_doc.get("version", "")).split("-")[0] == pv.split("-")[0],
      f"version mismatch: items.json '{items_doc.get('version')}' vs patch_notes.json '{pv}'")

# heroes/ranking.json = tier snapshot + generated Rone `rankings` block (merge
# target of scripts/build_hero_rankings.py). Both hero arrays must resolve.
ranking_doc = load("heroes/ranking.json")
rone = ranking_doc.get("rankings")
if not isinstance(rone, dict):
    check(False, "heroes/ranking.json: missing 'rankings' object")
else:
    rone_heroes = rone.get("heroes")
    if not isinstance(rone_heroes, list) or not rone_heroes:
        check(False, "heroes/ranking.json rankings: 'heroes' must be a non-empty array")
    else:
        rone_ids = {h.get("heroId") for h in rone_heroes if isinstance(h, dict)}
        unknown = sorted(x for x in rone_ids if x not in hero_id_set)
        check(not unknown, f"heroes/ranking.json rankings reference unknown hero IDs {unknown[:5]}")
    check(isinstance(rone.get("version"), str) and rone["version"].startswith("rone-all-7d-"),
          "heroes/ranking.json rankings: version is missing or malformed")
snapshot = ranking_doc.get("heroes")
if not isinstance(snapshot, list) or not snapshot:
    check(False, "heroes/ranking.json: tier snapshot 'heroes' must be a non-empty array")
else:
    snapshot_ids = {h.get("id") for h in snapshot if isinstance(h, dict)}
    unknown = sorted(x for x in snapshot_ids if x not in hero_id_set)
    check(not unknown, f"heroes/ranking.json tier snapshot references unknown hero IDs {unknown[:5]}")
check(str(ranking_doc.get("version", "")).split("-")[0] == pv.split("-")[0],
      f"version mismatch: heroes/ranking.json '{ranking_doc.get('version')}' vs patch_notes.json '{pv}'")
print(f"hero rankings: {len(rone_heroes) if isinstance(rone, dict) and isinstance(rone.get('heroes'), list) else 0} ranked, "
      f"{len(snapshot) if isinstance(snapshot, list) else 0} tier-snapshot entries checked")

# Lane emblems. Both shapes of the widget render these: the card's tracker row (22 dp cells) and
# mini's lane pentagon (a 28 dp emblem inside a 44 dp circle), through the same LaneIcon. The mapping
# lives in laneAssetName() in OverlayWidgets.kt, so the five keys below are the contract between that
# function and the bundle: add a lane there and forget the file, and every cell quietly drops to a letter.
LANE_EMBLEMS = {"ROAM": "roam", "JG": "jungle", "EXP": "exp", "GOLD": "gold", "MID": "mid"}
LANE_MIN_EDGE = 100  # the 50x50 originals went blurry; they were enhanced to 200x200 for both cells


def webp_edge(path):
    """Shorter side of a WebP, read from its header only (no image library). -1 when unreadable."""
    data = path.read_bytes()
    if data[:4] != b"RIFF" or data[8:12] != b"WEBP":
        return -1
    fourcc = data[12:16]
    if fourcc == b"VP8X":
        return min(int.from_bytes(data[24:27], "little"), int.from_bytes(data[27:30], "little")) + 1
    if fourcc == b"VP8L":
        bits = int.from_bytes(data[21:25], "little")
        return min(bits & 0x3FFF, (bits >> 14) & 0x3FFF) + 1
    if fourcc == b"VP8 ":
        return min(int.from_bytes(data[26:28], "little") & 0x3FFF,
                    int.from_bytes(data[28:30], "little") & 0x3FFF)
    return -1


lanes_dir = ASSETS / "lanes"
check(lanes_dir.is_dir(), "assets/lanes/ is missing (the spell tracker and mini both render from it)")
for key, stem in LANE_EMBLEMS.items():
    f = lanes_dir / (stem + ".webp")
    check(f.is_file(), "assets/lanes/%s.webp missing: lane '%s' would fall back to a letter" % (stem, key))
    if f.is_file():
        edge = webp_edge(f)
        check(edge > 0, "assets/lanes/%s.webp is not readable as WebP" % stem)
        if 0 < edge < LANE_MIN_EDGE:
            warnings.append(
                "assets/lanes/%s.webp is only %dpx; the card's 20 dp cell and mini's 28 dp emblem "
                "want the 200px enhancement (recipe in docs/main/icons.md)" % (stem, edge)
            )
print("lane emblems: %d checked against assets/lanes/" % len(LANE_EMBLEMS))

for w in warnings:
    print(f"WARN: {w}")

if failures:
    print(f"\n{len(failures)} failure(s), {len(warnings)} warning(s)")
    sys.exit(1)
print(f"\nAll checks passed ({len(warnings)} warning(s)).")
