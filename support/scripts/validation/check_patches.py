"""Patch contract checks: change-ID referential integrity, version parity and skill refs."""

import re

from .asset_check_state import (
    ASSETS,
    DEFAULT_ASSETS,
    ROOT,
    check,
    heroes,
    heroes_doc,
    items_doc,
    load,
    patch_doc,
    warnings,
)
from .check_guides import hero_name_to_id, item_name_to_id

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

