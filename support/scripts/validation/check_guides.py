"""Guide checks: per-role docs, hero picks, blessings, shared cross-lane facts."""

import json

from .asset_check_state import (
    ASSETS,
    check,
    heroes,
    items,
    load,
    patch_doc,
    warnings,
)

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

