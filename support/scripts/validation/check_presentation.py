"""Presentation contract checks: lane emblems, the icon manifest and the provider credit."""

import ast
import hashlib
import json
import xml.etree.ElementTree as ET
from pathlib import Path

from .asset_check_state import (
    ASSETS,
    ROOT,
    STRINGS_XML,
    check,
    heroes,
    load,
    warnings,
)
from .check_academy import academy_equipment_ids, academy_ids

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
    "wallpapers": "heroes/wallpapers",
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
        if isinstance(h.get("id"), int) and h["id"] > 0:
            icon_refs.append((f"heroes/wallpapers/{h['id']}.webp", f"{h.get('name')} wallpaper"))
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
