#!/usr/bin/env python3
"""Validate bundled MLBB Plus JSON assets and portrait paths.

Checks (offline, no network):
  - JSON syntax for heroes/items/patch_notes + five guide files
  - Unique hero/item IDs; declared totals match actual counts
  - Every local image path resolves to a bundled file
  - Matchup arrays: no self-links, no duplicates, all IDs resolve
  - Guide hero picks resolve to heroes.json by name
  - Patch-change IDs cross-checked against the hero/item rosters by name
    (a wrong ID makes the Patch screen link to the wrong entity)
  - heroes/items/patch_notes versions agree on the patch number
  - the five lane emblems both widget shapes render are present, readable and large enough
  - Warns when a guide declares meta.latest=true but is pinned to an older patch

Run: python3 scripts/validate_assets.py
Exit 0 = pass, 1 = fail (prints each failure; warnings never fail the run).
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"
failures = []
warnings = []


def check(cond, msg):
    if not cond:
        failures.append(msg)
        print(f"FAIL: {msg}")


def load(name):
    p = ASSETS / name
    try:
        return json.loads(p.read_text(encoding="utf-8"))
    except Exception as e:
        check(False, f"{name}: invalid JSON ({e})")
        return {}


heroes_doc = load("heroes.json")
items_doc = load("items.json")
patch_doc = load("patch_notes.json")
heroes = heroes_doc.get("heroes", [])
items = items_doc.get("items", [])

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

# Unique IDs
hero_ids = [h.get("id") for h in heroes]
check(len(hero_ids) == len(set(hero_ids)), "heroes.json: duplicate hero IDs")
item_ids = [i.get("id") for i in items]
check(len(item_ids) == len(set(item_ids)), "items.json: duplicate item IDs")
hero_id_set = set(hero_ids)
# Every build entry must name an item the catalogue has. The hero screen skips unknown IDs without a
# message, so a dangling one only shows up as a missing build slot.
item_id_set = set(item_ids)
dangling_build = sorted({
    (h.get("id"), v)
    for h in heroes
    for field in ("coreBuild", "coreItems")
    for v in (h.get(field) or [])
    if isinstance(v, int) and v not in item_id_set
})
check(not dangling_build,
      f"heroes.json: build entries reference items not in items.json: {dangling_build[:10]}")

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
hero_names = {h.get("name", "").lower() for h in heroes}
hero_name_to_id = {h.get("name", "").lower(): h.get("id") for h in heroes}
item_name_to_id = {i.get("name", "").lower(): i.get("id") for i in items}
total_types = total_steps = 0
for role in ("roam", "jungle", "mid", "gold", "exp"):
    name = f"{role}_guide.json"
    doc = load(name)
    meta = doc.get("meta", {})
    roles = doc.get("roles", [])
    steps = sum(len(r.get("steps", [])) for r in roles)
    total_types += len(roles)
    total_steps += steps
    print(f"{name}: patch {meta.get('patch')}, updated {meta.get('updated')}, types {len(roles)}, steps {steps}")
    for r in roles:
        for hp in r.get("heroes", []):
            pname = hp.get("name", "") if isinstance(hp, dict) else str(hp)
            check(pname.lower() in hero_names, f"{name}: unlinked pick '{pname}'")
    # A guide that claims latest=true while pinned to an older patch hides real staleness
    # in Settings (badge) and misleads the overlay label. Warn, do not fail: refreshing
    # guide content is a data task, not a broken reference.
    live = str(patch_doc.get("version", ""))
    gpatch = str(meta.get("patch", ""))
    if meta.get("latest") and gpatch and gpatch != live:
        warnings.append(f"{name}: meta.latest=true but patch={gpatch} != live patch {live}")
print(f"guides total: {total_types} types, {total_steps} steps")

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

# Content checks a data refresh can break. scripts/refresh_plan.py runs the same
# rules against the plan's own scope; these live here as well so that the gate
# every pull request runs is a gate on its own.
TIERS = ("S+", "S", "A", "B", "C")

# Rates are stored as fractions: 0.50 means 50 %. The API reports them that
# way, and a run that divided by 100 again would put every rate out of range.
bad_rates = []
for h in heroes:
    for key in ("winRate", "pickRate", "banRate"):
        value = h.get(key)
        if not isinstance(value, (int, float)) or isinstance(value, bool):
            bad_rates.append(f"{h.get('name')}.{key}={value!r}")
        elif not 0.0 <= float(value) <= 1.0:
            bad_rates.append(f"{h.get('name')}.{key}={value!r}")
check(not bad_rates,
      f"heroes.json: {len(bad_rates)} rate(s) are not a fraction in [0, 1]: {bad_rates[:5]}")
print(f"hero rates: {len(heroes) * 3} values checked, all fractions in [0, 1]"
      if not bad_rates else "hero rates: FAILED")

# A tier must be one the UI knows how to draw, and the meta flag must follow
# the tier exactly: the Home "meta heroes" and Patch "meta heroes by lane"
# cards read isMeta, not a list of their own.
bad_tier = [f"{h.get('name')}={h.get('tier')!r}" for h in heroes if h.get("tier") not in TIERS]
check(not bad_tier, f"heroes.json: {len(bad_tier)} hero(es) with an unknown tier: {bad_tier[:5]}")
bad_meta = [h.get("name") for h in heroes
            if bool(h.get("isMeta")) != (h.get("tier") == "S+")]
check(not bad_meta,
      f"heroes.json: isMeta disagrees with tier S+ for {len(bad_meta)} hero(es): {bad_meta[:5]}")
declared_counts = (heroes_doc.get("tierSnapshot") or {}).get("counts") or {}
actual_counts = {}
for h in heroes:
    actual_counts[h.get("tier")] = actual_counts.get(h.get("tier"), 0) + 1
check(declared_counts == actual_counts,
      f"heroes.json: tierSnapshot.counts {declared_counts} does not match the real "
      f"distribution {actual_counts}")
print(f"tiers: {actual_counts}")

# Shop prices: a refresh never writes them, but a hand edit can break the shop
# screen, and the check belongs with the other content gates.
bad_price = []
for i in items:
    if i.get("priceType") == "granted":
        continue
    price, sell = i.get("price"), i.get("sellPrice")
    if not isinstance(price, int) or price <= 0:
        bad_price.append(f"{i.get('name')} price={price!r}")
    elif isinstance(sell, int) and sell > price:
        bad_price.append(f"{i.get('name')} sellPrice={sell!r} > price={price!r}")
check(not bad_price, f"items.json: {len(bad_price)} item(s) with an implausible price: {bad_price[:5]}")

# Lane emblems. Both shapes of the widget render these: the card's tracker row (22 dp cells) and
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
