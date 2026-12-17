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
  - One spelling per relation: a record storing the same relation under two names
    fails when the values agree, warns when they disagree; an item relation key
    whose ids belong to the other catalogue is reported
  - Guide hero picks resolve to the hero catalogue by name; Roam picks and candidate pool match lane labels
  - heroes/ranking.json tier snapshot and rankings block resolve against the hero catalogue
  - Rone enrichment keys when present: measured winRateDelta maps, combos, skillOrder,
    skill ids/tags, and daily trend series whose patchTrend matches the series
  - Academy datasets when present (academy/reference.json, academy/equipment.json,
    heroes/academy.json): envelope stamps, reference-table ids and names, equipment rows,
    sidecar key set and roster parity, build references and fractions, duration buckets
  - DatasetStore.kt's download manifest matches the files on disk (guide types included)
  - Patch-change IDs cross-checked against the hero/item rosters by name
    (a wrong ID makes the Patch screen link to the wrong entity)
  - heroes/items/patch versions agree on the patch number
  - the five lane emblems both widget shapes render are present, readable and large enough
  - Provider credit: the sentence Rone's terms require is defined once
    (scripts/datasets/rone_assets.py), taken from there by every producer, carried by every
    generated attribution field, and printed verbatim by the app's one consolidated
    credit block (Settings -> Data status & troubleshooting); no other string resource
    may name the provider, because every other screen links to that block instead
  - Shared guide facts (objectives, objective_timers, battle_spells) identical across the
    five lanes: the overlay reads them per lane, so a drift changes the tracker by role
  - Warns when a guide declares meta.latest=true but is pinned to an older patch

Run: python3 -m support.scripts.validation.validate_assets
     (MLBB_ASSETS_DIR / MLBB_STRINGS_XML select another tree)
Exit 0 = pass, 1 = fail (prints each failure; warnings never fail the run).
"""
import ast
import hashlib
import json
import math
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
DEFAULT_ASSETS = ROOT / "app" / "src" / "main" / "assets"
DEFAULT_STRINGS_XML = ROOT / "app" / "src" / "main" / "res" / "values" / "strings.xml"
#: JSON under ``app/src/main/assets`` that is build-time provenance, not a downloadable dataset.
#: ``icons/manifest.json`` is written by build_image_assets.py and the app never reads it (the
#: ``.webp`` files it describes are bundled), so it is not part of ``DatasetStore.allPaths`` and
#: must not be uploaded as a dataset file either. One definition, shared with the publisher.
BUILD_ONLY_ASSET_JSON_PATHS = frozenset({"icons/manifest.json"})


# The checks below run as a module body, so the two inputs arrive through the environment: that is
# what lets `validate` point a fresh interpreter at another tree without a second entry point. An
# import (for BUILD_ONLY_ASSET_JSON_PATHS, or from the publisher) validates the bundled defaults.
ASSETS = Path(os.environ.get("MLBB_ASSETS_DIR") or DEFAULT_ASSETS).expanduser().resolve()
STRINGS_XML = Path(os.environ.get("MLBB_STRINGS_XML") or DEFAULT_STRINGS_XML).expanduser().resolve()
failures = []
warnings = []


def validate(assets_dir: Path | None = None, strings_xml: Path | None = None) -> int:
    """Run every check in a fresh interpreter so module-level state never accumulates.

    The body above runs on import, which is fine for one run per process and wrong for two: the
    counters, the parsed catalogues and `failures` would carry over. A subprocess is also what
    makes an explicit `--assets-dir` safe, because the tree is chosen before any of it executes.
    """
    environment = dict(os.environ)
    if assets_dir is not None:
        environment["MLBB_ASSETS_DIR"] = str(Path(assets_dir).expanduser())
    if strings_xml is not None:
        environment["MLBB_STRINGS_XML"] = str(Path(strings_xml).expanduser())
    command = [sys.executable, "-c", _RUN_CHECKS]
    return subprocess.call(command, env=environment, cwd=str(ROOT))


_RUN_CHECKS = (
    "import sys; from support.scripts.validation import validate_assets as v; "
    "raise SystemExit(1 if v.failures else 0)"
)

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


def asset_rel(name: str) -> str:
    if name in ASSET_PATHS:
        return ASSET_PATHS[name]
    return name


def check(cond: object, msg: str) -> None:
    if not cond:
        failures.append(msg)
        print(f"FAIL: {msg}")


def load(name: str) -> dict:
    """Load one asset, reporting a missing file or invalid JSON as a check failure."""
    p = ASSETS / asset_rel(name)
    try:
        data = json.loads(p.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as e:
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
print(
    f"items: {len(items)} total, {len(active)} active "
    f"(version {items_doc.get('version')}, updated {items_doc.get('updated')})"
)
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

# ---- One spelling per relation (support/docs/main/data.md §3-§4) ----------------------------
# A relation used to be stored twice under two names: canonical `counters` /
# `counteredBy` / `synergies` beside the legacy list spellings `goodAgainst` /
# `badAgainst` / `goodWith` / `bestPartners`, and on the item side `counters` beside
# `goodAgainst`, `synergiesHeroes` beside `goodWithHeroes`. The app now stores one
# spelling and folds the other in at load, so a file carrying both is redundancy at best
# and, when the two disagree, a record whose displayed value depends on which key the
# loader prefers. Identical pairs fail — delete one. Disagreeing pairs warn and are
# listed, because choosing between them needs the source rather than a guess.
RELATION_DUPLICATES = {
    "hero": (("counters", "goodAgainst"), ("counteredBy", "badAgainst"),
             ("synergies", "goodWith"), ("synergies", "bestPartners")),
    "item": (("goodAgainst", "counters"), ("badAgainst", "counteredBy"),
             ("goodWithHeroes", "synergiesHeroes"), ("goodWithHeroes", "goodWith"),
             ("goodAgainstHeroes", "worksAgainstHeroes")),
}
# An item relation key's name states its id space: item-vs-item keys hold item ids,
# item-vs-hero keys hold hero ids. Mixing them silently empties the list at load, because
# an id that resolves in neither catalogue is dropped — which is how 23 items' counter
# lists went unread while the file looked populated.
ITEM_ITEM_SCOPED = ("goodAgainst", "badAgainst", "counters", "counteredBy")
ITEM_HERO_SCOPED = ("goodAgainstHeroes", "badAgainstHeroes", "goodWithHeroes",
                    "worksAgainstHeroes", "synergiesHeroes", "goodWith")

redundant_relations = []
disagreeing_relations = []
for kind, records in (("hero", heroes), ("item", items)):
    for record in records:
        for canonical, legacy in RELATION_DUPLICATES[kind]:
            if canonical not in record or legacy not in record:
                continue
            label = (f"{kind} {record.get('id')} ({record.get('name')}): "
                     f"{canonical} vs {legacy}")
            if record[canonical] == record[legacy]:
                redundant_relations.append(label)
            else:
                disagreeing_relations.append(f"{label}: {record[canonical]} vs {record[legacy]}")
check(not redundant_relations,
      f"{len(redundant_relations)} record(s) store one relation twice under two spellings "
      f"e.g. {redundant_relations[:3]}")
for entry in disagreeing_relations:
    warnings.append(f"relation spellings disagree, resolve against the source - {entry}")

wrong_id_space = []
for item in items:
    for key, own, other, other_name in (
        [(k, item_id_set, hero_id_set, "hero") for k in ITEM_ITEM_SCOPED]
        + [(k, hero_id_set, item_id_set, "item") for k in ITEM_HERO_SCOPED]
    ):
        unresolved = [v for v in (item.get(key) or []) if v not in own]
        if not unresolved:
            continue
        if all(v in other for v in unresolved):
            wrong_id_space.append(
                f"item {item.get('id')} ({item.get('name')}): {key} holds {other_name} ids {unresolved}"
            )
        else:
            check(False, f"item {item.get('id')}: {key} has ids in neither catalogue: {unresolved}")
for entry in wrong_id_space:
    warnings.append(f"relation key id space - {entry}")
print(f"relation spellings: one per relation across {len(heroes)} heroes and {len(items)} items "
      f"({len(redundant_relations)} redundant, {len(disagreeing_relations)} disagreeing, "
      f"{len(wrong_id_space)} wrong id space)")

# Rone enrichment keys. These are produced by scripts/datasets/build_hero_enrichment.py
# and are optional: a generation built before that producer ran must still
# validate, so every check below is conditional on the key being present.
ISO_DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
enriched_counts = {"winRateDelta": 0, "combos": 0, "skillOrder": 0, "trendDays": 0}
for h in heroes:
    name = h.get("name")
    hid = h.get("id")

    if "winRateDelta" in h:
        deltas = h["winRateDelta"]
        if not isinstance(deltas, dict):
            check(False, f"{name}: winRateDelta must be an object keyed by hero ID")
        else:
            enriched_counts["winRateDelta"] += 1
            for key, value in deltas.items():
                if not (isinstance(key, str) and key.isdigit() and int(key) > 0):
                    check(False, f"{name}: winRateDelta key {key!r} must be a positive hero ID")
                    continue
                check(int(key) != hid, f"{name}: self-link in winRateDelta")
                if (
            isinstance(value, bool)
            or not isinstance(value, (int, float))
            or not math.isfinite(value)
            or abs(value) > 1.0
        ):
                    check(False, f"{name}: winRateDelta[{key}] is {value!r}; expected a fraction between -1 and 1")
            # Every measured list entry needs a delta, or the UI cannot explain it.
            for field in ("counters", "counteredBy", "synergies"):
                for other_id in h.get(field) or []:
                    if str(other_id) not in deltas:
                        check(False, f"{name}: {field} lists {other_id} but winRateDelta has no entry for it")

    if "combos" in h:
        combos = h["combos"]
        if not isinstance(combos, list):
            check(False, f"{name}: combos must be an array")
        else:
            enriched_counts["combos"] += 1
            for position, combo in enumerate(combos, start=1):
                if not isinstance(combo, dict):
                    check(False, f"{name}: combos[{position}] must be an object")
                    continue
                check(isinstance(combo.get("title"), str) and combo["title"].strip(),
                      f"{name}: combos[{position}] needs a non-empty title")
                check(isinstance(combo.get("description"), str),
                      f"{name}: combos[{position}] needs a description string")
                skill_ids = combo.get("skillIds")
                if not isinstance(skill_ids, list):
                    check(False, f"{name}: combos[{position}].skillIds must be an array")
                else:
                    for skill_id in skill_ids:
                        check(type(skill_id) is int and skill_id > 0,
                              f"{name}: combos[{position}].skillIds contains {skill_id!r}; expected a positive integer")

    if "skillOrder" in h:
        order = h["skillOrder"]
        enriched_counts["skillOrder"] += 1
        if not isinstance(order, list) or not all(type(level) is int and level > 0 for level in order):
            check(False, f"{name}: skillOrder must be an array of positive integers")

    skills_list = h.get("skills") or []
    # Every hero ships a full kit: a passive plus at least three active skills.
    # A shorter list means the source dropped entries (the 4-active-ability
    # heroes carry a Skill 3 between Skill 2 and the Ultimate), so fail loudly.
    check(len(skills_list) >= 4,
          f"{name}: skills has {len(skills_list)} entries; expected at least 4 (passive + 3 actives)")
    for position, skill in enumerate(skills_list, start=1):
        if not isinstance(skill, dict):
            continue
        check(isinstance(skill.get("name"), str) and skill["name"].strip(),
              f"{name}: skills[{position}].name must be a non-empty string")
        check(isinstance(skill.get("type"), str) and skill["type"].strip(),
              f"{name}: skills[{position}].type must be a non-empty string")
        check(isinstance(skill.get("description"), str) and skill["description"].strip(),
              f"{name}: skills[{position}].description must be a non-empty string")
        if "skillId" in skill:
            check(type(skill["skillId"]) is int and skill["skillId"] > 0,
                  f"{name}: skills[{position}].skillId must be a positive integer")
        if "tags" in skill:
            check(isinstance(skill["tags"], list) and all(isinstance(tag, str) for tag in skill["tags"]),
                  f"{name}: skills[{position}].tags must be an array of strings")
        if "cdCost" in skill:
            check(isinstance(skill["cdCost"], str), f"{name}: skills[{position}].cdCost must be a string")

print("rone enrichment: "
      + ", ".join(f"{count} heroes with {key}" for key, count in enriched_counts.items())
      + " (optional keys, checked when present)")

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
guide_docs_by_role = {}
for role in guide_roles:
    name, doc = load_guide_doc(role)
    guide_docs_by_role[role] = doc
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
                valid_declared_names = [
                hero_name for hero_name in declared_pool
                if isinstance(hero_name, str) and hero_name.strip()
            ]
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
                    check(
                        False,
                        f"{name}: current_roam differs from heroes.json Roam lanes; missing={missing}, extra={extra}",
                    )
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
                check(
                    term in source_text,
                    f"items.json: blessing item {item_id} description missing source term '{term}'",
                )
                check(term in guide_text, f"{name}: blessing '{blessing_id}' effect missing current term '{term}'")
            guide_cooldown = str(guide_blessing.get("cooldown", "")).casefold()
            for term in cooldown_terms:
                check(
                    term in guide_cooldown,
                    f"{name}: blessing '{blessing_id}' cooldown missing current term '{term}'",
                )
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
                    if (
                        isinstance(instruction, str) and
                        instruction.strip() and
                        isinstance(description, str) and
                        description.strip()
                    ):
                        check(
                            instruction == description,
                            f"{name}: role '{guide_role.get('id', 'unknown')}' step #{step_index} "
                            "instruction/description differ",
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

# ---- Shared objective facts must agree across lanes --------------------------------
# Turtle and Lord timers, the Turtle cap and the battle-spell table are properties of the
# map and the game, not of a lane — and the overlay reads them per lane
# (Guides.kt parseObjectiveTimers -> GuideModel), so one lane drifting means the tracker
# counts a different number of Turtles depending on which role the player picked. That is
# what happened when the Roam guide's 2026-12-04 source audit corrected the Turtle maximum
# to four and retracted two universal claims: the four lanes derived from Roam before the
# audit carried the retracted text until 2026-12-09. Lane-specific blocks (types, steps,
# mechanics, global rules, provenance) are deliberately not compared.
SHARED_GUIDE_BLOCKS = (
    ("objectives", lambda doc: doc.get("objectives")),
    ("meta.objective_timers", lambda doc: (doc.get("meta") or {}).get("objective_timers")),
    ("battle_spells", lambda doc: doc.get("battle_spells")),
    # Lane-agnostic prose about the step schema ("Each role has steps aligned to real
    # objective spawns..."): it drifted in all four re-aligned lanes before 2026-12-09.
    ("meta.how_to_use", lambda doc: (doc.get("meta") or {}).get("how_to_use")),
)


def leaf_diff(first, second, limit=4):
    """Up to `limit` leaf paths where two JSON values differ, for an actionable message."""
    def flatten(value, prefix=""):
        out = {}
        if isinstance(value, dict):
            for key, item in value.items():
                out.update(flatten(item, f"{prefix}.{key}" if prefix else str(key)))
        elif isinstance(value, list):
            for index, item in enumerate(value):
                out.update(flatten(item, f"{prefix}[{index}]"))
        else:
            out[prefix] = value
        return out

    left, right = flatten(first), flatten(second)
    paths = [k for k in sorted(set(left) | set(right)) if left.get(k) != right.get(k)]
    return paths[:limit]


if len(guide_roles) > 1:
    for label, pick in SHARED_GUIDE_BLOCKS:
        variants = {}
        for role in sorted(guide_roles):
            variants.setdefault(json.dumps(pick(guide_docs_by_role[role]), sort_keys=True), []).append(role)
        if len(variants) > 1:
            groups = list(variants.values())
            differing = leaf_diff(
                pick(guide_docs_by_role[groups[0][0]]), pick(guide_docs_by_role[groups[1][0]])
            )
            check(False,
                  f"guide {label} disagrees across lanes ({' vs '.join('+'.join(g) for g in groups)}); "
                  f"differing fields: {differing}")
    print(f"guide shared facts: {len(SHARED_GUIDE_BLOCKS)} block(s) identical across {len(guide_roles)} lanes")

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
    # Build-time provenance, not a downloadable dataset file: icons/manifest.json is
    # written by build_image_assets.py and recorded here, and the app never reads it
    # (the .webp bytes it describes are bundled, not downloaded). It is therefore not
    # part of DatasetStore.allPaths, so it must not count as an unlisted dataset.
    BUILD_ONLY_ASSET_JSON = BUILD_ONLY_ASSET_JSON_PATHS
    disk_paths = {
        p.relative_to(ASSETS).as_posix()
        for p in ASSETS.rglob("*.json")
        if p.relative_to(ASSETS).as_posix() not in BUILD_ONLY_ASSET_JSON
    }
    only_disk = sorted(disk_paths - kt_paths)
    only_kotlin = sorted(kt_paths - disk_paths)
    # Only the exact provenance file is exempt; any *other* JSON under icons/ is a
    # dataset the updater would try to download, so it must still be declared.
    stray_icons_json = sorted(
        p for p in disk_paths if p.startswith("icons/") and p.endswith(".json")
    )
    check(not stray_icons_json,
          f"unexpected JSON under assets/icons/ (only {sorted(BUILD_ONLY_ASSET_JSON)} may live there): "
          f"{stray_icons_json[:5]}")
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

# Fallback patch-version parity with Models.kt (release builds carry no bundled JSON, so
# Models.kt keeps compile-time fallbacks; fail here when patches/latest.json moves past them).
kt_models = ROOT / "app" / "src" / "main" / "java" / "com" / "mlbb" / "plus" / "ui" / "model" / "Models.kt"
if kt_models.is_file() and ASSETS == DEFAULT_ASSETS:
    models_text = kt_models.read_text(encoding="utf-8")
    m_patch = re.search(r'const val FALLBACK_PATCH_VERSION = "([^"]+)"', models_text)
    check(m_patch is not None, "Models.kt is missing FALLBACK_PATCH_VERSION")
    if m_patch is not None:
        check(
            m_patch.group(1) == pv.split("-")[0],
            f"Models.kt FALLBACK_PATCH_VERSION '{m_patch.group(1)}' does not match "
            f"patches/latest.json '{pv}'",
        )
    adv_raw = patch_doc.get("advancedServer")
    adv_ver = str(adv_raw.get("version", "")).strip() if isinstance(adv_raw, dict) else ""
    if adv_ver:
        m_adv = re.search(r'const val FALLBACK_ADVANCED_PATCH_VERSION = "([^"]+)"', models_text)
        check(m_adv is not None, "Models.kt is missing FALLBACK_ADVANCED_PATCH_VERSION")
        if m_adv is not None:
            check(
                m_adv.group(1) == adv_ver.split("-")[0],
                f"Models.kt FALLBACK_ADVANCED_PATCH_VERSION '{m_adv.group(1)}' does not match "
                f"patches/latest.json advancedServer.version '{adv_ver}'",
            )

# Soft check: warn when patch_notes.json references a skill that cannot be resolved
# against heroes/skills.json (by exact normalized name or unique slot type).
skills_path = ASSETS / "heroes" / "skills.json"
if skills_path.is_file() and ASSETS == DEFAULT_ASSETS:
    skills_doc = load("heroes/skills.json")
    raw_skill_heroes = skills_doc.get("heroes", skills_doc)
    skills_by_id = (
        {h.get("id"): h.get("skills", []) for h in raw_skill_heroes if isinstance(h, dict)}
        if isinstance(raw_skill_heroes, list)
        else {}
    )
    for hc in patch_doc.get("heroChanges", []):
        h_skills = skills_by_id.get(hc.get("heroId"), [])
        if not h_skills:
            continue
        for ref in hc.get("skillsAffected", []):
            slot_part, _, name_part = str(ref).partition(":")
            target_name = " ".join(name_part.strip().lower().split())
            target_slot = " ".join(slot_part.strip().lower().split())
            by_name = [
                s for s in h_skills
                if target_name and " ".join(str(s.get("name", "")).strip().lower().split()) == target_name
            ]
            by_slot = [
                s for s in h_skills
                if " ".join(str(s.get("type", "")).strip().lower().split()) == target_slot
            ]
            if len(by_name) != 1 and len(by_slot) != 1:
                warnings.append(
                    f"patch_notes.json: hero {hc.get('heroId')} skill ref '{ref}' "
                    "did not uniquely match heroes/skills.json"
                )

# Canonical tier vocabulary; must stay in step with build_hero_rankings.TIER_ORDER.
RANKING_TIERS = ("S+", "S", "A", "B", "C")

# heroes/ranking.json = tier snapshot + generated Rone `rankings` block (merge
# target of scripts/datasets/build_hero_rankings.py). Schema v2 folds the block's rows
# into the tier snapshot; pre-merge files still carry `rankings.heroes[]`, so
# both shapes are accepted and checked.
ranking_doc = load("heroes/ranking.json")
rone = ranking_doc.get("rankings")
ranked_count = 0
if not isinstance(rone, dict):
    check(False, "heroes/ranking.json: missing 'rankings' object")
else:
    rone_heroes = rone.get("heroes")
    if rone_heroes is None:
        pass  # schema v2: counted from the merged snapshot rows below
    elif not isinstance(rone_heroes, list) or not rone_heroes:
        check(False, "heroes/ranking.json rankings: 'heroes' must be a non-empty array when present")
    else:
        rone_ids = {h.get("heroId") for h in rone_heroes if isinstance(h, dict)}
        unknown = sorted(x for x in rone_ids if x not in hero_id_set)
        check(not unknown, f"heroes/ranking.json rankings reference unknown hero IDs {unknown[:5]}")
        ranked_count = len(rone_heroes)
    check(isinstance(rone.get("version"), str) and rone["version"].startswith("rone-all-7d-"),
          "heroes/ranking.json rankings: version is missing or malformed")
snapshot = ranking_doc.get("heroes")
if not isinstance(snapshot, list) or not snapshot:
    check(False, "heroes/ranking.json: tier snapshot 'heroes' must be a non-empty array")
else:
    snapshot_ids = {h.get("id") for h in snapshot if isinstance(h, dict)}
    unknown = sorted(x for x in snapshot_ids if x not in hero_id_set)
    check(not unknown, f"heroes/ranking.json tier snapshot references unknown hero IDs {unknown[:5]}")
    # The tier vocabulary is canonical in build_hero_rankings.TIER_ORDER. A stray value
    # ("B+", "s", "") would otherwise validate cleanly, ship, and render as a phantom
    # section in the app (HeroesScreen groups by the raw label).
    bad_tiers = sorted({
        repr(row.get("tier"))
        for row in snapshot
        if isinstance(row, dict) and row.get("tier") not in RANKING_TIERS
    })
    check(not bad_tiers,
          f"heroes/ranking.json tier snapshot has tiers outside {list(RANKING_TIERS)}: "
          f"{bad_tiers[:5]}")
    # Schema v2 merged rank fields (score/adjustedScore/lowSample/compositeRank/
    # winRateRank) on the snapshot rows; pre-merge files keep them under
    # rankings.heroes[] instead and leave these rows bare.
    merged_rows = 0
    for row in snapshot:
        if not isinstance(row, dict) or not isinstance(row.get("compositeRank"), int) \
                or isinstance(row.get("compositeRank"), bool):
            continue
        merged_rows += 1
        hero_row_id = row.get("id")
        for field in ("score", "adjustedScore"):
            value = row.get(field)
            ok = not isinstance(value, bool) and isinstance(value, (int, float)) and math.isfinite(value)
            check(ok, f"heroes/ranking.json: hero {hero_row_id} {field} must be a finite number")
        for field in ("compositeRank", "winRateRank"):
            value = row.get(field)
            ok = isinstance(value, int) and not isinstance(value, bool) and value > 0
            check(ok, f"heroes/ranking.json: hero {hero_row_id} {field} must be a positive integer")
        check(isinstance(row.get("lowSample"), bool),
              f"heroes/ranking.json: hero {hero_row_id} lowSample must be a boolean")
    if isinstance(rone, dict) and rone.get("heroes") is None:
        check(merged_rows >= 100,
              f"heroes/ranking.json: schema v2 expects merged rank fields on the snapshot rows (found {merged_rows})")
        ranked_count = merged_rows
    # Daily trend points written by scripts/datasets/build_hero_enrichment.py --stage trends.
    # `patchTrend` shipped as a 0.0 placeholder before that producer existed, so
    # the field is only cross-checked for rows that carry a trend series.
    trend_rows = 0
    for row in snapshot:
        if not isinstance(row, dict) or "trendDays" not in row:
            continue
        trend_rows += 1
        row_id = row.get("id")
        days = row["trendDays"]
        if not isinstance(days, list) or not days:
            check(False, f"heroes/ranking.json: trendDays for hero {row_id} must be a non-empty array")
            continue
        dates = []
        usable = True
        for position, point in enumerate(days, start=1):
            if not isinstance(point, dict):
                check(False, f"heroes/ranking.json: hero {row_id} trendDays[{position}] must be an object")
                usable = False
                continue
            date = point.get("date")
            if not (isinstance(date, str) and ISO_DATE_RE.match(date)):
                check(False, f"heroes/ranking.json: hero {row_id} trendDays[{position}].date must be YYYY-MM-DD")
                usable = False
            else:
                dates.append(date)
            for field in ("winRate", "pickRate", "banRate"):
                value = point.get(field)
                ok = (
        not isinstance(value, bool)
        and isinstance(value, (int, float))
        and math.isfinite(value)
        and 0.0 <= value <= 1.0
    )
                check(ok, f"heroes/ranking.json: hero {row_id} trendDays[{position}].{field} must be a 0-1 fraction")
                if not ok:
                    usable = False
        check(dates == sorted(dates) and len(set(dates)) == len(dates),
              f"heroes/ranking.json: hero {row_id} trendDays dates must be unique and ascending")
        trend = row.get("patchTrend")
        trend_ok = (
        not isinstance(trend, bool)
        and isinstance(trend, (int, float))
        and math.isfinite(trend)
        and -1.0 <= trend <= 1.0
    )
        check(trend_ok, f"heroes/ranking.json: hero {row_id} patchTrend must be a fraction between -1 and 1")
        if usable and trend_ok and len(days) >= 2:
            expected = days[-1]["winRate"] - days[0]["winRate"]
            check(
                abs(trend - expected) <= 1e-6,
                f"heroes/ranking.json: hero {row_id} patchTrend {trend} "
                f"does not match its trend series ({expected:.6f})",
            )
check(str(ranking_doc.get("version", "")).split("-")[0] == pv.split("-")[0],
      f"version mismatch: heroes/ranking.json '{ranking_doc.get('version')}' vs patch_notes.json '{pv}'")
print(
    f"hero rankings: {ranked_count} ranked, "
    f"{len(snapshot) if isinstance(snapshot, list) else 0} tier-snapshot entries checked, "
    f"{trend_rows} with trend series"
)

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

# Lane emblems. Both overlay shapes and Patch Notes render these via LaneIcon:
# the card's tracker row (22 dp cells), mini's lane pentagon (28 dp inside 44 dp),
# and patch hero/lane badges. laneAssetName() lives in ui/components/LaneIcon.kt;
# add a lane there and forget the file, and cells drop to a letter.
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
    check(f.is_file(), f"assets/lanes/{stem}.webp missing: lane '{key}' would fall back to a letter")
    if f.is_file():
        edge = webp_edge(f)
        check(edge > 0, f"assets/lanes/{stem}.webp is not readable as WebP")
        if 0 < edge < LANE_MIN_EDGE:
            warnings.append(
                f"assets/lanes/{stem}.webp is only {edge}px; the card's 20 dp cell and mini's 28 dp emblem "
                "want the 200px enhancement (recipe in support/docs/main/icons.md)"
            )
print(f"lane emblems: {len(LANE_EMBLEMS)} checked against assets/lanes/")

# Image datasets (support/docs/main/data.md "Media datasets"; produced by
# scripts/datasets/build_image_assets.py). icons/manifest.json exists only after the image
# task first runs; until then every derived icon path falls back to the app's
# tinted tile and there is nothing to verify. Once the manifest exists its
# integrity is strict (sha256/bytes drift fails), while a referenced icon the
# fetch never delivered only warns - one dropped download must not block a
# release, matching the left-untouched semantics of the producers.
manifest_rel = "icons/manifest.json"
manifest_file = ASSETS / "icons" / "manifest.json"
MEDIA_FAMILY_DIRS = {
    "skills": "icons/skills",
    "spells": "icons/spells",
    "talents": "icons/talents",
    "emblems": "icons/emblems",
    "equipment": "icons/equipment",
    "items": "items/portraits",
}
if manifest_file.is_file():
    manifest = load(manifest_rel)
    check(manifest.get("schemaVersion") == 1, f"{manifest_rel}: schemaVersion must be 1")
    families = manifest.get("families")
    check(isinstance(families, dict), f"{manifest_rel}: families must be an object")
    manifest_problems = []
    manifest_files = 0
    claimed = set()
    if isinstance(families, dict):
        for family, rows in families.items():
            if family not in MEDIA_FAMILY_DIRS:
                manifest_problems.append(f"unknown family {family!r}")
                continue
            if not isinstance(rows, dict):
                manifest_problems.append(f"family {family!r} must map paths to entries")
                continue
            for rel_path, entry in rows.items():
                claimed.add(rel_path)
                manifest_files += 1
                f = ASSETS / rel_path
                if not isinstance(entry, dict):
                    manifest_problems.append(f"{rel_path}: entry must be an object")
                    continue
                if not f.is_file():
                    manifest_problems.append(f"{rel_path}: listed in the manifest but missing on disk")
                    continue
                blob = f.read_bytes()
                digest = hashlib.sha256(blob).hexdigest()
                if entry.get("sha256") != digest:
                    manifest_problems.append(f"{rel_path}: sha256 drifted from the manifest")
                if entry.get("bytes") != len(blob):
                    manifest_problems.append(f"{rel_path}: byte count drifted from the manifest")
    check(not manifest_problems,
          f"{manifest_rel}: {len(manifest_problems)} integrity problems e.g. {manifest_problems[:3]}")
    # Unclaimed files: hard failure under icons/ (every icon there is produced),
    # warning under items/portraits (the original curated set may predate the manifest).
    orphan_problems = []
    for directory in sorted(set(MEDIA_FAMILY_DIRS.values())):
        base = ASSETS / directory
        if not base.is_dir():
            continue
        for f in sorted(base.iterdir()):
            if not f.is_file() or f.name == "manifest.json":
                continue
            rel = f"{directory}/{f.name}"
            if rel not in claimed:
                orphan_problems.append(rel)
    hard_orphans = [o for o in orphan_problems if not o.startswith("items/")]
    check(not hard_orphans, f"{manifest_rel}: unclaimed files under icons/ e.g. {hard_orphans[:3]}")
    for soft in (o for o in orphan_problems if o.startswith("items/")):
        warnings.append(f"{soft} is not in icons/manifest.json (curated legacy file?)")
    # Derived icon references (support/docs/main/data.md, "Media datasets"): the datasets
    # carry only ids, and the app maps id -> icons/<family>/<id>.webp.
    icon_refs = []
    for h in heroes:
        for skill in (h.get("skills") or []):
            if isinstance(skill, dict) and isinstance(skill.get("skillId"), int) and skill["skillId"] > 0:
                icon_refs.append((f"icons/skills/{skill['skillId']}.webp",
                                  f"{h.get('name')} skill {skill.get('name')!r}"))
    for table, directory in (("spells", "icons/spells"), ("talents", "icons/talents"), ("roles", "icons/emblems")):
        for row_id in sorted(academy_ids.get(table, ())):
            icon_refs.append((f"{directory}/{row_id}.webp", f"{table} id {row_id}"))
    for equip_id in sorted(academy_equipment_ids):
        # Academy equipment ids live in icons/equipment/; items/portraits/ is keyed by catalogue id.
        icon_refs.append((f"icons/equipment/{equip_id}.webp", f"equipment id {equip_id}"))
    missing_icons = [f"{label} -> {rel}" for rel, label in icon_refs if not (ASSETS / rel).is_file()]
    if missing_icons:
        warnings.append(
            f"{len(missing_icons)} of {len(icon_refs)} derived icon paths are unfetched "
            f"(app falls back to tiles) e.g. {missing_icons[:3]}"
        )
    print(f"image datasets: {manifest_files} manifest files verified, "
          f"{len(icon_refs)} derived icon paths ({len(missing_icons)} unfetched)")
else:
    print("image datasets: manifest absent (image generation not built yet)")

# ---- Provider credit (support/docs/main/links.md §4) ---------------------------------------
# Rone's hosted-API terms require a visible credit wherever its data is shown — in the
# app, the overlay or a published dataset — and prescribe the sentence. It is therefore
# defined exactly once, in scripts/datasets/rone_assets.py, and this check is what keeps it that
# way: producers must take it from there instead of restating it, every generated credit
# field in the assets must carry it, no superseded wording may survive anywhere in them,
# and the app's own string resource must print the same words. The constant is read with
# `ast` rather than imported so the validator stays dependency-free and runnable against
# any asset tree.
def read_module_constant(source: Path, name: str):
    """Return a module-level constant's literal value, or None if absent/unliteral."""
    if not source.is_file():
        return None
    try:
        tree = ast.parse(source.read_text(encoding="utf-8"))
    except (OSError, SyntaxError) as e:
        check(False, f"{source.name}: cannot parse for the provider credit ({e})")
        return None
    for node in tree.body:
        if isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name) and target.id == name:
                    try:
                        return ast.literal_eval(node.value)
                    except ValueError:
                        return None
    return None


SCRIPTS_DIR = ROOT / "support/scripts" / "datasets"
rone_credit = read_module_constant(SCRIPTS_DIR / "rone_assets.py", "RONE_ATTRIBUTION")
legacy_credits = tuple(read_module_constant(SCRIPTS_DIR / "rone_assets.py", "LEGACY_RONE_ATTRIBUTIONS") or ())
if not isinstance(rone_credit, str) or not rone_credit.strip():
    check(False, "support/scripts/datasets/rone_assets.py must define RONE_ATTRIBUTION as a non-empty string")
    rone_credit = ""
else:
    # The three elements the terms prescribe: the provider, its domain, and Moonton's
    # copyright in the game data. Dropping any of them silently would break compliance
    # while every other check stayed green.
    for element in ("Rone Arena API", "arena.rone.dev", "Game data \u00a9 Moonton."):
        check(element in rone_credit, f"RONE_ATTRIBUTION lost a required element: {element!r}")
for producer in ("build_academy_assets.py", "build_hero_enrichment.py", "build_hero_rankings.py"):
    source = SCRIPTS_DIR / producer
    text = source.read_text(encoding="utf-8") if source.is_file() else ""
    check(bool(text), f"{producer} is missing; it stamps the provider credit into its datasets")
    check("RONE_ATTRIBUTION" in text,
          f"{producer} must take the provider credit from rone_assets.RONE_ATTRIBUTION")
    for restated in (rone_credit, *legacy_credits):
        check(restated not in text,
              f"{producer} restates the provider credit literally instead of importing it")
credit_fields = []
superseded = []
for path in sorted(ASSETS.rglob("*.json")):
    rel = path.relative_to(ASSETS).as_posix()
    try:
        document = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError):
        continue  # the JSON-syntax checks above already report this file
    stack = [(document, "")]
    while stack:
        node, node_path = stack.pop()
        if isinstance(node, dict):
            for key, value in node.items():
                child = f"{node_path}.{key}" if node_path else str(key)
                if isinstance(value, str):
                    if key.lower().endswith("attribution"):
                        credit_fields.append((rel, child, value.strip()))
                    if value.strip() in legacy_credits:
                        superseded.append(f"{rel} :: {child}")
                else:
                    stack.append((value, child))
        elif isinstance(node, list):
            for index, value in enumerate(node):
                child = f"{node_path}[{index}]"
                # A string inside a list is a leaf here, not a node to descend into:
                # pushing it would drop it silently and let a superseded credit survive
                # in, say, a changelog or notes array.
                if isinstance(value, str):
                    if value.strip() in legacy_credits:
                        superseded.append(f"{rel} :: {child}")
                else:
                    stack.append((value, child))
if rone_credit:
    for rel, field_path, value in credit_fields:
        # Only a field that names the provider is held to the prescribed sentence: an
        # attribution field crediting another source (the wiki, MLBBDex) is a different
        # obligation and must not be overwritten with Rone's wording.
        if "rone" in value.lower():
            check(value == rone_credit,
                  f"{rel} :: {field_path} names Rone but is not the required credit sentence "
                  f"(run scripts/datasets/sync_attribution.py)")
check(not superseded, f"{len(superseded)} superseded provider credit(s) remain: {superseded[:3]}")
strings_xml = STRINGS_XML
# The credit is consolidated (owner decision 2026-12-11): one block in Settings → Data status &
# troubleshooting names the providers, and every screen that renders provider data carries an
# "API source" link that opens it instead of printing a credit inline. support/docs/main/links.md §4
# records how that departs from the terms' "visible credit wherever its data is shown" wording.
credit_block = (
    "settings_data_sources_credit",
    "settings_data_sources_rone",
    "settings_data_sources_other",
)
if rone_credit and strings_xml.is_file():
    string_resources = {
        node.get("name"): (node.text or "").strip()
        for node in ET.parse(strings_xml).getroot().iter("string")
    }
    check(string_resources.get("settings_data_sources_credit") == rone_credit,
          "strings.xml settings_data_sources_credit must print the required provider credit "
          "verbatim (support/docs/main/links.md §4)")
    # Naming the provider is not enough: the block has to say what each source supplies, or a
    # reader who follows the link learns less than the inline lines used to tell them.
    rone_scope = string_resources.get("settings_data_sources_rone", "")
    for element in ("Rone Arena API", "all ranks", "trailing 7 days"):
        check(element in rone_scope,
              f"strings.xml settings_data_sources_rone lost a required element: {element!r}")
    other_scope = string_resources.get("settings_data_sources_other", "")
    for element in ("MLBBDex", "Mobile Legends Wiki", "CC BY-SA"):
        check(element in other_scope,
              f"strings.xml settings_data_sources_other lost a required source: {element!r}")
    # The link is the only route to the credit now, so its label has to exist.
    check(bool(string_resources.get("api_source_link")),
          "strings.xml is missing api_source_link, the label of the link that opens the credit")
    # And the consolidation has to hold: no other string resource may name the provider. A
    # stray one would put a second, drifting credit back on a screen the block replaced.
    stray = sorted(
        name for name, value in string_resources.items()
        if name not in credit_block and "rone" in value.lower()
    )
    check(not stray,
          f"strings.xml names the provider outside the consolidated credit block: {stray} "
          "(link to Settings → Data status & troubleshooting instead)")
print(f"provider credit: {len(credit_fields)} generated field(s), 3 producers and "
      f"{len(credit_block) + 1} strings.xml resource(s) checked")

for w in warnings:
    print(f"WARN: {w}")

if failures:
    print(f"\n{len(failures)} failure(s), {len(warnings)} warning(s)")
    _FAILED = True
else:
    print(f"\nAll checks passed ({len(warnings)} warning(s)).")

def run() -> int:
    """The step: validate the bundled tree and report the outcome as an exit code."""
    return validate()


if __name__ == "__main__":
    raise SystemExit(run())
