#!/usr/bin/env python3
"""One-off migration: decompose flat datasets into concern-based files.

Run once from repo root: python3 -m scripts.legacy._migrate_split
Idempotent-ish: refuses to run if target sidecars already exist.
"""
import json
import shutil
import sys
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
A = ROOT / "app" / "src" / "main" / "assets"

HERO_CATALOG = [
    "id", "name", "slug", "title", "role", "secondaryRole", "lane", "lanes",
    "specialty", "difficulty", "description", "image", "portrait", "file",
    "isOP", "isMeta", "releaseYear", "tags", "patchVersion", "patchNotes", "status",
]
HERO_RANKING = [
    "tier", "tierLegacy", "tierPatch", "tierUpdated", "tierSource", "tierSourceUrl",
    "winRate", "pickRate", "banRate", "patchTrend",
]
HERO_LORE = ["lore", "loreSource", "loreSourceUrl"]  # loreFirstParagraph dropped (exact dup)
HERO_SKILLS = ["skills", "recommendedSpells", "recommendedEmblem"]
HERO_SYNERGIES = [
    "counters", "counteredBy", "synergies", "bestPartners",
    "goodAgainst", "badAgainst", "goodWith", "countersReason",
    "counteredBySource", "counteredByUpdated",
    "matchupDataSource", "matchupDataUpdated", "matchupDataWindow",
    "matchupDataRank", "matchupDataSourceUrl", "matchupDataCoverage",
]
HERO_STATS = ["stats"]
HERO_BUILD = ["coreItems", "coreBuild"]

HERO_TOP_CATALOG = [
    "version", "latest", "updated", "patchDate", "patchName", "season", "source",
    "totalHeroes", "patchChanges", "equipmentPatchChanges", "schema", "fixNotes", "laneSource",
]
HERO_TOP_RANKING = ["tierSnapshot"]
HERO_TOP_SYNERGIES = ["matchupData", "matchupDataset"]

ITEM_CATALOG = [
    "id", "name", "slug", "category", "tier", "tags", "status", "image", "portrait",
    "fandomFile", "alias", "patchVersion", "patchChange",
]
ITEM_PRICE = ["price", "sellPrice", "priceType", "priceNote"]
ITEM_BUILDPATH = ["buildPath", "buildPathIds", "buildsInto", "buildTreeVersion"]
ITEM_STATS = ["stats", "statsDetailed"]
ITEM_DESCRIPTION = ["description", "lore", "passive", "active"]
ITEM_MATCHUP = [
    "counters", "counteredBy", "synergiesHeroes", "worksAgainstHeroes",
    "goodAgainstHeroes", "badAgainstHeroes", "goodWithHeroes",
    "goodAgainst", "badAgainst", "goodWith", "recommendedFor",
]
ITEM_TOP_CATALOG = [
    "version", "latest", "updated", "patchDate", "patchName", "season", "source",
    "totalItems", "totalActiveItems", "patchChanges", "notes", "schema",
]
ITEM_TOP_BUILDPATH = ["buildTreeMetadata"]


def load(p: Path) -> Any:
    return json.loads(p.read_text(encoding="utf-8"))


def dump(p: Path, data: Any) -> None:
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def split_records(
    records: list[dict[str, Any]],
    fields: list[str],
    headers: dict[str, Any],
    extra_top: dict[str, Any] | None = None,
) -> dict[str, Any]:
    """One concern file: headers + heroes/items array carrying only `fields` + id."""
    out = dict(headers)
    if extra_top:
        out.update(extra_top)
    out["heroes" if "heroes" in records[0] or "id" in records[0] else "items"] = [
        {k: rec[k] for k in fields if k in rec} for rec in records
    ]
    # key name: decide by container
    return out


def split_items(
    records: list[dict[str, Any]],
    fields: list[str],
    headers: dict[str, Any],
    extra_top: dict[str, Any] | None = None,
) -> dict[str, Any]:
    out = dict(headers)
    if extra_top:
        out.update(extra_top)
    out["items"] = [{k: rec[k] for k in fields if k in rec} for rec in records]
    return out


def split_heroes(
    records: list[dict[str, Any]],
    fields: list[str],
    headers: dict[str, Any],
    extra_top: dict[str, Any] | None = None,
) -> dict[str, Any]:
    out = dict(headers)
    if extra_top:
        out.update(extra_top)
    out["heroes"] = [{k: rec[k] for k in fields if k in rec} for rec in records]
    return out


def guide_paths(role: str, types: list[str]) -> list[str]:
    return [f"guides/{role}/meta.json"] + [
        f"guides/{role}/{t}/{part}" for t in types for part in ("profile.json", "steps.json")
    ]


def main() -> None:
    # ---------- guard: refuse double-run ----------
    if (A / "heroes" / "lore.json").exists():
        sys.exit("targets already exist — migration already ran?")

    # ---------- 1. portraits -> portraits/ subdirs ----------
    for sub in ("heroes", "items"):
        src = A / sub
        dst = src / "portraits"
        webs = sorted(src.glob("*.webp"))
        if not webs:
            sys.exit(f"no portraits found in {src}")
        dst.mkdir(exist_ok=True)
        for w in webs:
            shutil.move(str(w), str(dst / w.name))
        print(f"moved {len(webs)} portraits -> {sub}/portraits/")

    # ---------- 2. load sources ----------
    heroes_doc = load(A / "catalog" / "heroes.json")
    items_doc = load(A / "catalog" / "items.json")
    rankings_doc = load(A / "rankings" / "hero_rankings.json")
    patch_doc = load(A / "patches" / "patch_notes.json")
    heroes = heroes_doc["heroes"]
    items = items_doc["items"]

    # ---------- 3. rewrite image paths for the portrait move ----------
    for rec in heroes:
        for k in ("image", "portrait"):
            v = rec.get(k) or ""
            if v.startswith("heroes/") and "/portraits/" not in v:
                rec[k] = v.replace("heroes/", "heroes/portraits/", 1)
    for rec in items:
        v = rec.get("image") or ""
        if v.startswith("items/") and "/portraits/" not in v:
            rec["image"] = v.replace("items/", "items/portraits/", 1)
    print("rewrote image paths for portraits/ move")

    # ---------- 4. heroes split ----------
    version = heroes_doc.get("version", "")
    updated = heroes_doc.get("updated", "")
    headers = {"version": version, "updated": updated}

    catalog_h = {k: heroes_doc[k] for k in HERO_TOP_CATALOG if k in heroes_doc}
    catalog_h["heroes"] = [{k: r[k] for k in HERO_CATALOG if k in r} for r in heroes]
    dump(A / "catalog" / "heroes.json", catalog_h)

    ranking_h = dict(headers)
    ranking_h.update({k: heroes_doc[k] for k in HERO_TOP_RANKING if k in heroes_doc})
    ranking_h["heroes"] = [{k: r[k] for k in HERO_RANKING if k in r} | {"id": r["id"]} for r in heroes]
    # merge Rone snapshot as nested block (its winRate/tier conflict with the tier snapshot)
    ranking_h["rankings"] = dict(rankings_doc.items())
    dump(A / "heroes" / "ranking.json", ranking_h)

    lore_h = dict(headers)
    lore_h["heroes"] = [{k: r[k] for k in HERO_LORE if k in r} | {"id": r["id"]} for r in heroes]
    dump(A / "heroes" / "lore.json", lore_h)

    skills_h = dict(headers)
    skills_h["heroes"] = [{k: r[k] for k in HERO_SKILLS if k in r} | {"id": r["id"]} for r in heroes]
    dump(A / "heroes" / "skills.json", skills_h)

    syn_h = dict(headers)
    syn_h.update({k: heroes_doc[k] for k in HERO_TOP_SYNERGIES if k in heroes_doc})
    syn_h["heroes"] = [{k: r[k] for k in HERO_SYNERGIES if k in r} | {"id": r["id"]} for r in heroes]
    dump(A / "heroes" / "synergies.json", syn_h)

    stats_h = dict(headers)
    stats_h["heroes"] = [{k: r[k] for k in HERO_STATS if k in r} | {"id": r["id"]} for r in heroes]
    dump(A / "heroes" / "stats.json", stats_h)

    build_h = dict(headers)
    build_h["heroes"] = [{k: r[k] for k in HERO_BUILD if k in r} | {"id": r["id"]} for r in heroes]
    dump(A / "heroes" / "build.json", build_h)
    print("split heroes -> catalog + 6 sidecars")

    # ---------- 5. items split ----------
    iversion = items_doc.get("version", "")
    iupdated = items_doc.get("updated", "")
    iheaders = {"version": iversion, "updated": iupdated}

    catalog_i = {k: items_doc[k] for k in ITEM_TOP_CATALOG if k in items_doc}
    catalog_i["items"] = [{k: r[k] for k in ITEM_CATALOG if k in r} for r in items]
    dump(A / "catalog" / "items.json", catalog_i)

    price_h = dict(iheaders)
    price_h["items"] = [{k: r[k] for k in ITEM_PRICE if k in r} | {"id": r["id"]} for r in items]
    dump(A / "items" / "price.json", price_h)

    bp_h = dict(iheaders)
    bp_h.update({k: items_doc[k] for k in ITEM_TOP_BUILDPATH if k in items_doc})
    bp_h["items"] = [{k: r[k] for k in ITEM_BUILDPATH if k in r} | {"id": r["id"]} for r in items]
    dump(A / "items" / "buildpath.json", bp_h)

    istats_h = dict(iheaders)
    istats_h["items"] = [{k: r[k] for k in ITEM_STATS if k in r} | {"id": r["id"]} for r in items]
    dump(A / "items" / "stats.json", istats_h)

    desc_h = dict(iheaders)
    desc_h["items"] = [{k: r[k] for k in ITEM_DESCRIPTION if k in r} | {"id": r["id"]} for r in items]
    dump(A / "items" / "description.json", desc_h)

    imatch_h = dict(iheaders)
    imatch_h["items"] = [{k: r[k] for k in ITEM_MATCHUP if k in r} | {"id": r["id"]} for r in items]
    dump(A / "items" / "matchup.json", imatch_h)
    print("split items -> catalog + 5 sidecars")

    # ---------- 6. patch_notes -> patches/latest.json ----------
    (A / "patches" / "latest.json").write_text(
        json.dumps(patch_doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    (A / "patches" / "patch_notes.json").unlink()
    print("patch_notes.json -> patches/latest.json")

    # ---------- 7. guides -> role/type/{profile,steps} ----------
    role_files = {
        "roam": "roam_guide.json",
        "jungle": "jungle_guide.json",
        "mid": "mid_guide.json",
        "gold": "gold_guide.json",
        "exp": "exp_guide.json",
    }
    for role, fname in role_files.items():
        g = load(A / "guides" / fname)
        roles = g.pop("roles")
        types = [r["id"] for r in roles]
        # re-insert remaining top-level keys preserving order, then types index
        meta_out = {"version": g.get("meta", {}).get("version", ""), "updated": g.get("meta", {}).get("updated", "")}
        meta_out.update(g)
        meta_out["types"] = types
        dump(A / "guides" / role / "meta.json", meta_out)
        for rec in roles:
            tid = rec["id"]
            steps = rec.pop("steps")
            profile = dict(headers)
            profile.update(rec)
            dump(A / "guides" / role / tid / "profile.json", profile)
            steps_doc = dict(headers)
            steps_doc["steps"] = steps
            dump(A / "guides" / role / tid / "steps.json", steps_doc)
        (A / "guides" / fname).unlink()
        print(f"guide {role}: meta + {len(types)} type dirs")

    # ---------- 8. delete merged-away rankings dir ----------
    (A / "rankings" / "hero_rankings.json").unlink()
    (A / "rankings").rmdir()
    print("rankings/ removed (merged into heroes/ranking.json)")

    # ---------- 9. verify: no stray flat json, all files parse ----------
    flat = list(A.glob("*.json"))
    assert not flat, f"flat json remains: {flat}"
    all_json = sorted(A.rglob("*.json"))
    for p in all_json:
        load(p)
    print(f"OK: {len(all_json)} json files, all parse")

    # ---------- 10. verify: reassembly matches original (minus drops) ----------
    # heroes: catalog + sidecars must cover every original field exactly once
    original_hero_fields = set()
    # reload originals from git? we overwrote them — use in-memory `heroes`
    for r in heroes:
        original_hero_fields |= set(r.keys())
    assigned = set(HERO_CATALOG) | set(HERO_RANKING) | set(HERO_LORE) | set(
        HERO_SKILLS) | set(HERO_SYNERGIES) | set(HERO_STATS) | set(HERO_BUILD)
    missing = original_hero_fields - assigned - {"loreFirstParagraph"}
    extra = assigned - original_hero_fields
    assert not missing, f"hero fields unassigned: {missing}"
    assert not extra, f"hero fields not in source: {extra}"

    original_item_fields = set()
    for r in items:
        original_item_fields |= set(r.keys())
    iassigned = set(ITEM_CATALOG) | set(ITEM_PRICE) | set(ITEM_BUILDPATH) | set(
        ITEM_STATS) | set(ITEM_DESCRIPTION) | set(ITEM_MATCHUP)
    imissing = original_item_fields - iassigned
    iextra = iassigned - original_item_fields
    assert not imissing, f"item fields unassigned: {imissing}"
    assert not iextra, f"item fields not in source: {iextra}"
    print("field-partition verification passed")


if __name__ == "__main__":
    main()
