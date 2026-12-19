"""The writing stages (detail, matchups, trends) and the roster audit."""

from __future__ import annotations

import json
from collections.abc import Callable, Mapping, Sequence
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from .enrichment_config import (
    ATTRIBUTION,
    DEFAULT_ROSTER,
    LOGGER,
    RANKING_PATH,
    SKILLS_PATH,
    SYNERGIES_PATH,
    TREND_WINDOW_DAYS,
)
from .enrichment_projections import (
    project_combos,
    project_matchups,
    project_positions,
    project_roster,
    project_skills,
    project_trends,
)
from .rone_assets import (
    TREND_RATE_DECIMALS,
    atomic_write_json,
    bump_updated,
    iso_utc,
    load_json_document,
    load_sidecar,
    overlay_by_id,
    record_ids,
    rounded,
)
from .rone_client import RoneError

# --------------------------------------------------------------------------- #
# Stages
# --------------------------------------------------------------------------- #

def _write_sidecar(
    path: Path,
    updates: Mapping[int, Mapping[str, Any]],
    *,
    label: str,
    dry_run: bool,
    extra_doc: Mapping[str, Any] | None = None,
    normalize: Callable[[dict[str, Any]], dict[str, Any]] | None = None,
) -> int:
    """Overlay validated updates onto a sidecar and replace it atomically.

    [normalize] rewrites every merged record (schema migrations such as alias
    removal, hoisting and rate rounding) and [extra_doc] adds document-level
    blocks; either counts as a change, so a normalization-only run still writes
    the file once and is then stable.
    """
    document, records = load_sidecar(path)
    merged, changed = overlay_by_id(records, updates, what=str(path))
    if normalize is not None:
        normalized: list[dict[str, Any]] = []
        for record in merged:
            next_record = normalize(record)
            if next_record != record:
                changed = max(changed, 1)
            normalized.append(next_record)
        merged = normalized
    if not changed:
        LOGGER.info("%s: no records changed; %s left untouched", label, path.name)
        return 0
    payload = bump_updated(document, iso_utc(datetime.now(timezone.utc)), changed)
    payload["heroes"] = merged
    if extra_doc:
        payload.update(extra_doc)
    if dry_run:
        LOGGER.info("%s: dry run, %d records would change in %s", label, changed, path.name)
        return changed
    atomic_write_json(path, payload)
    LOGGER.info("%s: wrote %d changed records to %s", label, changed, path.name)
    return changed


def stage_detail(
    source: Any,
    roster_ids: Sequence[int],
    *,
    skills_path: Path = SKILLS_PATH,
    dry_run: bool = False,
) -> int:
    """skills.json: skill ids, cooldowns, tags, recommended order and combos.

    One hero failing to fetch or parse is skipped with a warning (R7); only a
    run where every hero failed aborts. This replaces the old behaviour where a
    single malformed payload aborted the stage and left the sidecar untouched
    (the 2026-12-05 run-#302 detail failure).
    """
    _document, records = load_sidecar(skills_path)
    skills_by_id = {
        record["id"]: record.get("skills") if isinstance(record.get("skills"), list) else []
        for record in records
    }
    updates: dict[int, dict[str, Any]] = {}
    unpublished = 0
    failed = 0
    for hero_id in roster_ids:
        try:
            skills_update = project_skills(source.hero_detail(hero_id), skills_by_id.get(hero_id, []))
            combos_update = project_combos(source.hero_skill_combos(hero_id))
        except RoneError as exc:
            failed += 1
            LOGGER.warning("detail: hero %d skipped: %s", hero_id, exc)
            continue
        if skills_update is None and combos_update is None:
            unpublished += 1
            continue
        merged: dict[str, Any] = {}
        for update in (skills_update, combos_update):
            if update is not None:
                merged.update(update)
        updates[hero_id] = merged
    LOGGER.info(
        "detail: %d hero(es) enriched, %d unpublished/skipped, %d failed",
        len(updates), unpublished, failed,
    )
    if failed and not updates:
        raise RoneError(f"detail: all {failed} hero fetch(es) failed; nothing to write")
    return _write_sidecar(skills_path, updates, label="detail", dry_run=dry_run)


def _matchup_meta(generated_at: str) -> dict[str, Any]:
    """Document-level provenance for synergies.json (schema v2 hoisting).

    Keys keep the historical per-row names so `mergedRecords` can copy them
    onto rows as defaults; `matchupDataSourceUrl` is a template — `{id}` is the
    hero id.
    """
    return {
        "matchupMeta": {
            "matchupDataSource": "Rone Arena API measured win-rate deltas",
            "matchupDataUpdated": generated_at[:10],
            "matchupDataWindow": "Trailing 7 days",
            "matchupDataRank": "All ranks",
            "matchupDataRateUnits": "fraction",
            "counteredBySource": "Rone Arena API /counters",
            "matchupDataSourceUrl": "https://arena.rone.dev/api/heroes/{id}/counters",
            "matchupAttribution": ATTRIBUTION,
        }
    }


# Schema v2 record key sets (closed): anything else on a row is legacy and is
# dropped on write. The loader synthesises the alias list spellings from the
# measured trio, and `matchupMeta`/`trendMeta`/`snapshotMeta` carry provenance.
# The rank-only fields (`score` … `winRateRank`) are folded into these rows by
# scripts/datasets/build_hero_rankings.py's schema-v2 merge and must survive this stage.
MATCHUP_ROW_KEYS = {"id", "counters", "counteredBy", "synergies", "winRateDelta", "countersReason"}
TREND_ROW_KEYS = {"id", "tier", "tierLegacy", "tierPatch", "winRate", "pickRate", "banRate", "patchTrend", "trendDays",
                  "score", "adjustedScore", "lowSample", "compositeRank", "winRateRank"}


def _normalize_matchup_record(record: dict[str, Any]) -> dict[str, Any]:
    """One schema-v2 synergies record: measured lists + rounded deltas only."""
    row = {key: value for key, value in record.items() if key in MATCHUP_ROW_KEYS}
    deltas = row.get("winRateDelta")
    if isinstance(deltas, dict):
        row["winRateDelta"] = {
            key: rounded(value) if isinstance(value, (int, float)) and not isinstance(value, bool) else value
            for key, value in deltas.items()
        }
    return row


def _normalize_trend_record(record: dict[str, Any]) -> dict[str, Any]:
    """One schema-v2 snapshot row: rounded rates, consistent patchTrend.

    Trend series points use TREND_RATE_DECIMALS so the derived patchTrend (their
    first-to-last difference) survives; level rates use RATE_DECIMALS.
    """
    row = {key: value for key, value in record.items() if key in TREND_ROW_KEYS}
    for key in ("winRate", "pickRate", "banRate"):
        value = row.get(key)
        if isinstance(value, (int, float)) and not isinstance(value, bool):
            row[key] = rounded(value)
    days = row.get("trendDays")
    if isinstance(days, list) and days:
        points = []
        for point in days:
            if not isinstance(point, dict):
                points.append(point)
                continue
            next_point = dict(point)
            for key in ("winRate", "pickRate", "banRate"):
                value = next_point.get(key)
                if isinstance(value, (int, float)) and not isinstance(value, bool):
                    next_point[key] = rounded(value, TREND_RATE_DECIMALS)
            points.append(next_point)
        row["trendDays"] = points
        # Keep the derived value consistent with the rounded series, which is
        # exactly what validate_assets checks.
        if len(points) >= 2 and isinstance(row.get("patchTrend"), (int, float)):
            first, last = points[0], points[-1]
            first_win = first.get("winRate") if isinstance(first, dict) else None
            last_win = last.get("winRate") if isinstance(last, dict) else None
            if isinstance(first_win, (int, float)) and isinstance(last_win, (int, float)):
                row["patchTrend"] = rounded(last_win - first_win, TREND_RATE_DECIMALS)
    return row


def _hoist_snapshot_meta(records: Sequence[Mapping[str, Any]]) -> dict[str, Any]:
    """Collect the tier-provenance constants repeated on every snapshot row."""
    meta: dict[str, Any] = {}
    for key in ("tierSource", "tierSourceUrl", "tierUpdated"):
        for record in records:
            value = record.get(key)
            if isinstance(value, str) and value:
                meta[key] = value
                break
    return {"snapshotMeta": meta} if meta else {}


def stage_matchups(
    source: Any,
    roster_ids: Sequence[int],
    *,
    synergies_path: Path = SYNERGIES_PATH,
    dry_run: bool = False,
) -> int:
    """synergies.json: measured matchup arrays, deltas and hoisted provenance.

    One hero failing to fetch or parse is skipped with a warning (R7); only a
    run where every hero failed aborts.
    """
    generated_at = iso_utc(datetime.now(timezone.utc))
    document = load_json_document(synergies_path, "synergies document")
    records = document.get("heroes")
    if not isinstance(records, list) or not records:
        raise RoneError("heroes/synergies.json heroes must be a non-empty array")
    known_ids = set(record_ids(records, "heroes/synergies.json heroes"))
    updates: dict[int, dict[str, Any]] = {}
    unpublished = 0
    failed = 0
    for hero_id in roster_ids:
        try:
            update = project_matchups(
                source.hero_stats(hero_id),
                source.hero_counters(hero_id),
                known_ids=known_ids,
            )
        except RoneError as exc:
            failed += 1
            LOGGER.warning("matchups: hero %d skipped: %s", hero_id, exc)
            continue
        if update is None:
            unpublished += 1
            LOGGER.warning("hero %d: no published matchup tables; keeping the existing lists", hero_id)
            continue
        if update["id"] != hero_id:
            raise RoneError(f"requested hero {hero_id} but received matchups for {update['id']}")
        updates[hero_id] = update
    LOGGER.info(
        "matchups: %d hero(es) enriched, %d unpublished, %d failed",
        len(updates), unpublished, failed,
    )
    if failed and not updates:
        raise RoneError(f"matchups: all {failed} hero fetch(es) failed; nothing to write")
    return _write_sidecar(
        synergies_path,
        updates,
        label="matchups",
        dry_run=dry_run,
        extra_doc=_matchup_meta(generated_at),
        normalize=_normalize_matchup_record,
    )


def stage_trends(
    source: Any,
    roster_ids: Sequence[int],
    *,
    ranking_path: Path = RANKING_PATH,
    dry_run: bool = False,
) -> int:
    """ranking.json tier-snapshot rows: daily trend points and a real patchTrend.

    Schema v2: trend/tier provenance is hoisted to `trendMeta`/`snapshotMeta`
    document blocks and every snapshot row is normalized (rounded rates,
    consistent patchTrend). One hero failing to fetch is skipped with a warning
    (R7); only a run where every hero failed aborts.
    """
    generated_at = iso_utc(datetime.now(timezone.utc))
    document = load_json_document(ranking_path, "ranking document")
    records = document.get("heroes")
    if not isinstance(records, list) or not records:
        raise RoneError("heroes/ranking.json tier snapshot heroes must be a non-empty array")
    record_ids(records, "heroes/ranking.json heroes")
    updates: dict[int, dict[str, Any]] = {}
    unpublished = 0
    failed = 0
    for hero_id in roster_ids:
        try:
            update = project_trends(source.hero_trends(hero_id))
        except RoneError as exc:
            failed += 1
            LOGGER.warning("trends: hero %d skipped: %s", hero_id, exc)
            continue
        if update is None:
            unpublished += 1
            continue
        updates[hero_id] = update
    LOGGER.info(
        "trends: %d hero(es) enriched, %d unpublished, %d failed",
        len(updates), unpublished, failed,
    )
    if failed and not updates:
        raise RoneError(f"trends: all {failed} hero fetch(es) failed; nothing to write")
    merged, changed = overlay_by_id(list(records), updates, what="heroes/ranking.json heroes")
    normalized: list[dict[str, Any]] = []
    for record in merged:
        next_record = _normalize_trend_record(record)
        if next_record != record:
            changed = max(changed, 1)
        normalized.append(next_record)
    if not changed:
        LOGGER.info("trends: no records changed; ranking.json left untouched")
        return 0
    payload = dict(bump_updated(document, iso_utc(datetime.now(timezone.utc)), changed))
    payload["heroes"] = normalized
    payload.update(_hoist_snapshot_meta(records))
    payload["trendMeta"] = {
        "trendUpdated": generated_at[:10],
        "trendWindow": f"{TREND_WINDOW_DAYS}d",
        "trendAttribution": ATTRIBUTION,
    }
    if dry_run:
        LOGGER.info("trends: dry run, %d records would change in ranking.json", changed)
        return changed
    atomic_write_json(ranking_path, payload)
    LOGGER.info("trends: wrote %d changed records to ranking.json", changed)
    return changed


def stage_audit(source: Any, roster_path: Path = DEFAULT_ROSTER) -> int:
    """Report-only: compare the catalogue against `/api/heroes` and `/positions`."""
    catalogue = load_json_document(roster_path, "hero catalogue")
    heroes = catalogue.get("heroes")
    if not isinstance(heroes, list) or not heroes:
        raise RoneError("hero catalogue must contain a non-empty heroes array")
    by_id = {hero.get("id"): hero for hero in heroes if isinstance(hero, dict)}

    upstream = project_roster(source.heroes())
    new_upstream = sorted(set(upstream) - set(by_id))
    missing_upstream = sorted(set(by_id) - set(upstream))
    renamed = sorted(
        (hero_id, by_id[hero_id].get("name"), name)
        for hero_id, name in upstream.items()
        if hero_id in by_id and name and by_id[hero_id].get("name") != name
    )

    positions = project_positions(source.positions())
    lane_mismatches: list[str] = []
    for hero_id, labels in sorted(positions.items()):
        hero = by_id.get(hero_id)
        if not isinstance(hero, dict):
            continue
        catalogue_lanes = hero.get("lanes") if isinstance(hero.get("lanes"), list) else [hero.get("lane")]
        catalogue_lanes = [lane for lane in catalogue_lanes if isinstance(lane, str)]
        if labels["lanes"] and catalogue_lanes and not set(labels["lanes"]) & set(catalogue_lanes):
            lane_mismatches.append(f"hero {hero_id}: catalogue {catalogue_lanes} vs upstream {labels['lanes']}")

    report = {
        "generatedAt": iso_utc(datetime.now(timezone.utc)),
        "attribution": ATTRIBUTION,
        "roster": {"catalogue": len(by_id), "upstream": len(upstream)},
        "newUpstreamHeroIds": new_upstream,
        "missingUpstreamHeroIds": missing_upstream,
        "nameMismatches": [{"heroId": hero_id, "catalogue": old, "upstream": new} for hero_id, old, new in renamed],
        "laneMismatches": lane_mismatches,
    }
    print(json.dumps(report, indent=2, sort_keys=True, ensure_ascii=False))
    if new_upstream:
        LOGGER.warning("%d upstream hero id(s) are absent from the catalogue: %s", len(new_upstream), new_upstream)
    if missing_upstream:
        LOGGER.warning("%d catalogue hero id(s) are absent upstream: %s", len(missing_upstream), missing_upstream)
    if renamed:
        LOGGER.warning("%d hero name(s) differ between catalogue and upstream", len(renamed))
    if lane_mismatches:
        LOGGER.warning("%d hero lane assignment(s) disagree with upstream", len(lane_mismatches))
    return 0

