"""Relation-spelling, matchup and Rone-enrichment checks over the merged catalogue records."""

import math
import re

from .asset_check_state import (
    check,
    hero_id_set,
    heroes,
    item_id_set,
    items,
    warnings,
)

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

