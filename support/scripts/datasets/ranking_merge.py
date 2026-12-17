"""Schema-v2 merge: fold a fresh rankings document into ranking.json while
preserving the tier-snapshot siblings, plus the input loader run() shares."""

from __future__ import annotations

import json
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .rone_assets import positive_int as _positive_int
from .rone_client import RoneError

# The step's historical name for the shared client error; same class, one except.
RankingBuildError = RoneError

RANKING_SIBLING_KEYS = ("version", "updated", "tierSnapshot", "heroes")

# Row keys the block's `heroes[]` rows fold into the tier snapshot (schema v2 —
# "merge the duplicated ranking rows", support/docs/main/data.md): rates and tier
# overwrite the snapshot's values (the app already displayed the block's fresher
# ones through the loader overlay), and the rank-only fields join them.
MERGED_RANKING_FIELDS = ("winRate", "pickRate", "banRate", "tier", "score", "adjustedScore",
                         "lowSample", "compositeRank", "winRateRank")


def merge_ranking_document(existing: Mapping[str, Any], rankings: Mapping[str, Any]) -> dict[str, Any]:
    """Place a fresh Rone doc under `rankings`, folding its rows into the snapshot.

    Schema v2: `rankings.heroes[]` duplicated the snapshot's rate/tier fields, so
    the block's rows merge into `heroes[]` by hero id and the published block
    keeps its metadata only (`schemaVersion` 2). Generations that still carry
    `rankings.heroes[]` (schema v1) keep loading — the app's loader overlays
    either shape. The incoming rows must already be validated
    ([validate_asset] runs first in the write path).

    Top-level `updated` drives the app's per-file staleness check for this
    file, so it advances to the generation date (never backwards); otherwise an
    older in-app override would keep shadowing the regenerated snapshot.
    """
    if not isinstance(existing, Mapping):
        raise RankingBuildError("existing heroes/ranking.json must be a JSON object")
    missing = [key for key in RANKING_SIBLING_KEYS if key not in existing]
    if missing:
        raise RankingBuildError(
            f"existing heroes/ranking.json is missing {', '.join(missing)}; refusing to overwrite the tier snapshot"
        )
    if not isinstance(existing.get("heroes"), list) or not existing["heroes"]:
        raise RankingBuildError("existing heroes/ranking.json tier snapshot heroes must be a non-empty array")
    block_rows = rankings.get("heroes")
    if not isinstance(block_rows, list) or not block_rows:
        raise RankingBuildError("rankings document has no heroes to merge into the tier snapshot")
    merged_rows: dict[int, dict[str, Any]] = {}
    order: list[int] = []
    for index, row in enumerate(existing["heroes"], start=1):
        if not isinstance(row, dict):
            raise RankingBuildError(f"existing heroes/ranking.json heroes[{index}] must be an object")
        hero_id = _positive_int(row.get("id"), f"existing heroes[{index}].id")
        if hero_id in merged_rows:
            raise RankingBuildError(f"existing heroes/ranking.json has duplicate hero id {hero_id}")
        merged_rows[hero_id] = dict(row)
        order.append(hero_id)
    for index, rank in enumerate(block_rows, start=1):
        if not isinstance(rank, dict):
            raise RankingBuildError(f"rankings heroes[{index}] must be an object")
        hero_id = _positive_int(rank.get("heroId"), f"rankings heroes[{index}].heroId")
        target = merged_rows.get(hero_id)
        if target is None:
            raise RankingBuildError(
                f"rankings heroes[{index}] references hero id {hero_id} missing from the tier snapshot"
            )
        for field in MERGED_RANKING_FIELDS:
            if field in rank:
                target[field] = rank[field]
    merged = dict(existing)
    merged["heroes"] = [merged_rows[hero_id] for hero_id in order]
    block = {key: value for key, value in rankings.items() if key != "heroes"}
    block["schemaVersion"] = 2
    merged["rankings"] = block
    generated_at = rankings.get("generatedAt")
    if isinstance(generated_at, str) and len(generated_at) >= 10:
        stamp = generated_at[:10]
        current = merged.get("updated")
        merged["updated"] = stamp if not (isinstance(current, str) and current > stamp) else current
    return merged


def _load_input(path: Path) -> tuple[Mapping[str, Any], ...]:
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RankingBuildError(f"cannot read source JSON {path}: {exc}") from exc
    pages = payload if isinstance(payload, list) else [payload]
    if any(not isinstance(page, dict) for page in pages):
        raise RankingBuildError("source JSON must be one response object or an array of response objects")
    return tuple(pages)

