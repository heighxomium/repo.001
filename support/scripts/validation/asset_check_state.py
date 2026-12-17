"""Shared inputs, catalogue loading and check primitives for the asset validator.

Every check family is a module body that runs on import, so this module runs first: it owns
the environment-selected tree, the failure/warning buckets and the merged catalogue records
the later families read."""

import json
import math
import os
import re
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

