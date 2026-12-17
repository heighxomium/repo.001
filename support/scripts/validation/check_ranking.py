"""Ranking contract checks: the tier snapshot, the merged Rone block and trend series."""

import math

from .asset_check_state import check, hero_id_set, load
from .check_patches import pv
from .check_relations import ISO_DATE_RE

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
