#!/usr/bin/env python3
"""Enrich the bundled hero sidecars from the Rone Arena Heroes API.

`build_hero_rankings.py` publishes one slice of one endpoint (the all-ranks /
7-day rank table). This producer covers the rest of the Heroes API and writes
only additive keys into sidecars the app already loads, so the download
manifest, the CDN mirror and `DatasetStore` stay unchanged:

  stage      endpoints                                        writes
  detail     /api/heroes/{id}, /api/heroes/{id}/skill-combos  heroes/skills.json
  matchups   /api/heroes/{id}/stats, /counters                heroes/synergies.json
  trends     /api/heroes/{id}/trends                          heroes/ranking.json (tier snapshot rows)
  audit      /api/heroes, /api/heroes/positions               nothing (report only)
  all        detail + matchups + trends from one source        (the three sidecars above)

Schema v2 (docs/main/data.md): matchup and trend provenance is
hoisted to document-level `matchupMeta` / `trendMeta` blocks instead of being
repeated per hero row; the alias list spellings (`goodAgainst`, `badAgainst`,
`goodWith`, `bestPartners`) and the one-release `legacyMatchup` block are no
longer written (the Kotlin loader synthesises the aliases from
`counters`/`counteredBy`/`synergies`); published rates are rounded to
`rone_assets.RATE_DECIMALS`.

Measured matchup direction was verified against the shipped snapshot rather
than assumed: in `/counters` (camp_type "0") a positive `increase_win_rate`
means the listed hero is one this hero *beats* (it overlaps the existing
`counters` array); a negative delta lists the heroes that beat this hero. In
`/stats` (camp_type "1") a positive delta marks good allies.

Every stage is independently runnable and fails closed: it validates what it
read, refuses to write records the sidecar does not contain, and replaces the
file atomically, so a failed stage leaves the previous asset untouched. The
live API is never a substitute for an authorized snapshot; provider terms
(visible attribution, non-commercial community use) must be satisfied before
distributing generated data.
"""
from __future__ import annotations

import argparse
import json
import logging
import sys
import time
from collections.abc import Callable, Mapping, Sequence
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

try:  # package import (scripts.datasets.build_hero_enrichment) used by the unit tests
    from .build_hero_rankings import load_roster
    from .rone_assets import (
        RONE_ATTRIBUTION,
        TREND_RATE_DECIMALS,
        atomic_write_json,
        bump_updated,
        envelope_records,
        fraction,
        iso_utc,
        load_json_document,
        load_sidecar,
        overlay_by_id,
        positive_int,
        record_ids,
        rounded,
        signed_fraction,
    )
    from .rone_client import (
        API_BASES,
        MIN_REQUEST_INTERVAL_SECONDS,
        RoneError,
        fetch_pages,
    )
except ImportError:  # direct script execution: python3 -m scripts.datasets.build_hero_enrichment
    from build_hero_rankings import load_roster
    from rone_client import (
        API_BASES,
        MIN_REQUEST_INTERVAL_SECONDS,
        RoneError,
        fetch_pages,
    )

    from rone_assets import (
        RONE_ATTRIBUTION,
        TREND_RATE_DECIMALS,
        atomic_write_json,
        bump_updated,
        envelope_records,
        fraction,
        iso_utc,
        load_json_document,
        load_sidecar,
        overlay_by_id,
        positive_int,
        record_ids,
        rounded,
        signed_fraction,
    )

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
DEFAULT_ROSTER = ASSETS / "catalog/heroes.json"
SKILLS_PATH = ASSETS / "heroes/skills.json"
SYNERGIES_PATH = ASSETS / "heroes/synergies.json"
RANKING_PATH = ASSETS / "heroes/ranking.json"
STAGES = ("detail", "matchups", "trends", "audit", "all")
MATCHUP_LIST_SIZE = 5
TREND_WINDOW_DAYS = 7
# Taken from rone_assets rather than restated (see validate_assets.py's credit check).
ATTRIBUTION = RONE_ATTRIBUTION

LOGGER = logging.getLogger("build_hero_enrichment")

# Upstream skill ids usually end in the slot they occupy (40 passive, 10/20/30
# skills) — but not universally (95's passive is 9550, 126's is 12670, 133's is
# 13380), so the map is an *ordering hint only*: when every id in a kit maps, the
# kit is sorted into sidecar order by it; otherwise the published order stands
# and slots come from the sidecar's own `type` labels. An unmapped suffix is
# never fatal (R1: it aborted whole runs before).
SKILL_SLOT_BY_SUFFIX = {40: "Passive", 10: "Skill 1", 20: "Skill 2", 30: "Ultimate"}
SKILL_SLOT_ORDER = {"Passive": 0, "Skill 1": 1, "Skill 2": 2, "Ultimate": 3}


def _records(payload: Mapping[str, Any], endpoint: str) -> list[Mapping[str, Any]]:
    """Return `data.records`, rejecting a malformed envelope."""
    return envelope_records(payload, endpoint)


def _single_record(payload: Mapping[str, Any], endpoint: str) -> Mapping[str, Any] | None:
    """Return the one `data` object a per-hero endpoint publishes, or None.

    An empty record list means the service does not publish this hero yet; the
    caller skips that hero instead of failing the whole stage. More than one
    record, or a record without a data object, is a broken response and raises.
    """
    records = _records(payload, endpoint)
    if not records:
        return None
    if len(records) != 1:
        raise RoneError(f"{endpoint}: expected exactly one record, received {len(records)}")
    record = records[0].get("data")
    if not isinstance(record, dict):
        raise RoneError(f"{endpoint}: record.data must be an object")
    return record


# --------------------------------------------------------------------------- #
# Pure projections. No I/O: every function takes a decoded payload and returns
# the keys it wants written onto one sidecar record.
# --------------------------------------------------------------------------- #

def _skill_levels(value: Any) -> list[int]:
    """Read one recommended-skill-order entry; upstream publishes digit strings.

    Real payloads contain more than plain integers (`['2', '3', '1', '0', '2/1']`
    on hero 126): '0' means "no level here" and '2/1' is an alternation hint.
    Every positive integer piece is kept in published order (so '2/1' -> [2, 1]);
    zeros and non-numeric junk are dropped rather than fatal — a whole-stage
    abort over one order hint was root cause #2 of the 2026-12-05 detail failure.
    """
    if isinstance(value, bool) or not isinstance(value, (int, str)):
        return []
    levels: list[int] = []
    for raw_part in str(value).split("/"):
        part = raw_part.strip()
        if not part.lstrip("-").isdigit():
            continue
        level = int(part)
        if level > 0:
            levels.append(level)
    return levels


def project_skills(payload: Mapping[str, Any], existing_skills: Sequence[Mapping[str, Any]]) -> dict[str, Any] | None:
    """Project `/api/heroes/{id}` into skill metadata for one hero.

    Upstream skill entries are matched to the sidecar's existing skill entries
    by position (passive, skill 1, skill 2, ultimate); the sidecar's `type`
    labels stay canonical. When the counts disagree the hero is skipped rather
    than mis-aligned: a description attached to the wrong skill is worse than no
    enrichment. The suffix slot map is only an ordering hint (see the constant).
    """
    endpoint = "/api/heroes/{id}"
    record = _single_record(payload, endpoint)
    if record is None:
        return None
    hero_id = positive_int(record.get("hero_id"), f"{endpoint}: hero_id")
    hero = record.get("hero")
    hero_data = hero.get("data") if isinstance(hero, dict) else None
    if not isinstance(hero_data, dict):
        raise RoneError(f"{endpoint}: missing hero.data for hero {hero_id}")
    skill_lists = hero_data.get("heroskilllist")
    if not isinstance(skill_lists, list) or not skill_lists or not isinstance(skill_lists[0], dict):
        raise RoneError(f"{endpoint}: missing heroskilllist for hero {hero_id}")
    upstream = skill_lists[0].get("skilllist")
    if not isinstance(upstream, list) or not upstream:
        raise RoneError(f"{endpoint}: empty skilllist for hero {hero_id}")

    parsed: list[dict[str, Any]] = []
    for index, skill in enumerate(upstream, start=1):
        if not isinstance(skill, dict):
            raise RoneError(f"{endpoint}: skilllist[{index}] must be an object")
        skill_id = positive_int(skill.get("skillid"), f"{endpoint}: skilllist[{index}].skillid")
        tags = skill.get("skilltag")
        parsed.append({
            "skillId": skill_id,
            # Ordering hint only; the sidecar's own `type` labels are canonical.
            "slot": SKILL_SLOT_BY_SUFFIX.get(skill_id % 100, ""),
            "cdCost": skill.get("skillcd&cost") if isinstance(skill.get("skillcd&cost"), str) else "",
            "tags": [tag["tagname"] for tag in tags if isinstance(tag, dict) and isinstance(tag.get("tagname"), str)]
            if isinstance(tags, list) else [],
        })
    if all(skill["slot"] for skill in parsed):
        # The whole kit follows the suffix convention: sort into sidecar order.
        parsed.sort(key=lambda skill: SKILL_SLOT_ORDER[skill["slot"]])
    else:
        # Kits like 9550/12670/13380 break the convention; published order stands
        # and the positional match below is guarded by the count check.
        LOGGER.debug("%s: hero %d kit has unmapped skillid suffixes; matching by position", endpoint, hero_id)

    levels = hero_data.get("recommendlevel")
    skill_order = [level for entry in levels for level in _skill_levels(entry)] if isinstance(levels, list) else []

    if len(parsed) != len(existing_skills):
        LOGGER.warning(
            "hero %d: upstream publishes %d skills but the sidecar has %d; skipping skill metadata",
            hero_id, len(parsed), len(existing_skills),
        )
        return None
    skills: list[dict[str, Any]] = []
    for current, meta in zip(existing_skills, parsed, strict=True):
        if not isinstance(current, dict):
            raise RoneError(f"{endpoint}: sidecar skill entries must be objects for hero {hero_id}")
        entry = dict(current)
        entry["skillId"] = meta["skillId"]
        entry["cdCost"] = meta["cdCost"]
        entry["tags"] = meta["tags"]
        skills.append(entry)
    update: dict[str, Any] = {"id": hero_id, "skills": skills}
    if skill_order:
        update["skillOrder"] = skill_order
    return update


def project_combos(payload: Mapping[str, Any]) -> dict[str, Any] | None:
    """Project `/api/heroes/{id}/skill-combos` into a combo list for one hero."""
    endpoint = "/api/heroes/{id}/skill-combos"
    combos: list[dict[str, Any]] = []
    hero_id: int | None = None
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = record.get("data")
        if not isinstance(data, dict):
            raise RoneError(f"{endpoint}: records[{index}].data must be an object")
        record_hero_id = positive_int(data.get("hero_id"), f"{endpoint}: records[{index}].data.hero_id")
        hero_id = record_hero_id if hero_id is None else hero_id
        if record_hero_id != hero_id:
            raise RoneError(f"{endpoint}: records belong to different heroes")
        skill_ids: list[int] = []
        raw_skills = data.get("skill_id")
        if isinstance(raw_skills, list):
            for position, skill in enumerate(raw_skills, start=1):
                inner = skill.get("data") if isinstance(skill, dict) else None
                if not isinstance(inner, dict):
                    raise RoneError(f"{endpoint}: records[{index}].skill_id[{position}].data must be an object")
                skill_ids.append(positive_int(inner.get("skillid"), f"{endpoint}: skill_id[{position}].skillid"))
        combos.append({
            "title": data.get("title") if isinstance(data.get("title"), str) else "",
            "description": data.get("desc") if isinstance(data.get("desc"), str) else "",
            "skillIds": skill_ids,
        })
    if hero_id is None:
        return None
    return {"id": hero_id, "combos": combos}


def _pairing_rows(record: Mapping[str, Any], key: str, endpoint: str) -> list[tuple[int, float]]:
    """Read one pairing table (`sub_hero` / `sub_hero_last`) as (hero id, delta) rows."""
    rows = record.get(key)
    if not isinstance(rows, list):
        raise RoneError(f"{endpoint}: missing {key} array")
    parsed: list[tuple[int, float]] = []
    for index, row in enumerate(rows, start=1):
        if not isinstance(row, dict):
            raise RoneError(f"{endpoint}: {key}[{index}] must be an object")
        hero_id = positive_int(row.get("heroid"), f"{endpoint}: {key}[{index}].heroid")
        delta = signed_fraction(row.get("increase_win_rate"), f"{endpoint}: {key}[{index}].increase_win_rate")
        parsed.append((hero_id, delta))
    return parsed


def project_matchups(
    stats_payload: Mapping[str, Any],
    counters_payload: Mapping[str, Any],
) -> dict[str, Any] | None:
    """Project `/stats` (allies) and `/counters` (enemies) into matchup arrays.

    Direction is asserted, not assumed: the ally table must be camp_type "1"
    and the enemy table camp_type "0", the positive rows of the enemy table are
    the heroes this hero beats, and the negative rows are the heroes that beat
    this hero. A payload that does not match that shape fails the stage.
    """
    stats_endpoint = "/api/heroes/{id}/stats"
    counters_endpoint = "/api/heroes/{id}/counters"
    ally_record = _single_record(stats_payload, stats_endpoint)
    enemy_record = _single_record(counters_payload, counters_endpoint)
    if ally_record is None or enemy_record is None:
        return None
    hero_id = positive_int(ally_record.get("main_heroid"), f"{stats_endpoint}: main_heroid")
    if enemy_record.get("main_heroid") != hero_id:
        raise RoneError("stats and counters payloads describe different heroes")
    if str(ally_record.get("camp_type")) != "1":
        raise RoneError(f"{stats_endpoint}: expected the ally table (camp_type 1)")
    if str(enemy_record.get("camp_type")) != "0":
        raise RoneError(f"{counters_endpoint}: expected the enemy table (camp_type 0)")

    allies = _pairing_rows(ally_record, "sub_hero", stats_endpoint)
    beaten = [row for row in _pairing_rows(enemy_record, "sub_hero", counters_endpoint) if row[1] > 0]
    loses_to = [row for row in _pairing_rows(enemy_record, "sub_hero_last", counters_endpoint) if row[1] < 0]
    if not beaten or not loses_to:
        raise RoneError(f"{counters_endpoint}: expected both a beaten and a loses-to pairing table")

    beaten.sort(key=lambda row: (-row[1], row[0]))
    loses_to.sort(key=lambda row: (row[1], row[0]))
    allies.sort(key=lambda row: (-row[1], row[0]))
    deltas = {str(pair_id): rounded(delta) for pair_id, delta in beaten + loses_to + allies}

    # Schema v2: the three measured lists are the only spelling written. The alias
    # names a generation used to carry (goodAgainst/badAgainst/goodWith/bestPartners)
    # are folded into these three by JsonLoader, which keeps a downloaded older
    # generation readable without storing one relation twice; validate_assets.py
    # fails on a record that writes both. Provenance is hoisted to the
    # document-level `matchupMeta` block by stage_matchups.
    return {
        "id": hero_id,
        "counters": [pair_id for pair_id, _ in beaten[:MATCHUP_LIST_SIZE]],
        "counteredBy": [pair_id for pair_id, _ in loses_to[:MATCHUP_LIST_SIZE]],
        "synergies": [pair_id for pair_id, _ in allies[:MATCHUP_LIST_SIZE]],
        "winRateDelta": deltas,
    }


def project_trends(payload: Mapping[str, Any]) -> dict[str, Any] | None:
    """Project `/api/heroes/{id}/trends` into daily points plus a real `patchTrend`.

    `patchTrend` has shipped as a `0.0` placeholder with no producer; it is the
    change in win rate across the published window, as a signed fraction.
    """
    endpoint = "/api/heroes/{id}/trends"
    record = _single_record(payload, endpoint)
    if record is None:
        return None
    hero_id = positive_int(record.get("main_heroid"), f"{endpoint}: main_heroid")
    raw_points = record.get("win_rate")
    if not isinstance(raw_points, list) or not raw_points:
        raise RoneError(f"{endpoint}: missing win_rate array for hero {hero_id}")
    points: list[dict[str, Any]] = []
    for index, point in enumerate(raw_points, start=1):
        if not isinstance(point, dict):
            raise RoneError(f"{endpoint}: win_rate[{index}] must be an object")
        date = point.get("date")
        if not isinstance(date, str) or len(date) != 10:
            raise RoneError(f"{endpoint}: win_rate[{index}].date must be an ISO date")
        points.append({
            "date": date,
            "winRate": rounded(
                fraction(point.get("win_rate"), f"{endpoint}: win_rate[{index}].win_rate"),
                TREND_RATE_DECIMALS,
            ),
            "pickRate": rounded(
                fraction(point.get("app_rate"), f"{endpoint}: win_rate[{index}].app_rate"),
                TREND_RATE_DECIMALS,
            ),
            "banRate": rounded(
                fraction(point.get("ban_rate"), f"{endpoint}: win_rate[{index}].ban_rate"),
                TREND_RATE_DECIMALS,
            ),
        })
    points.sort(key=lambda point: point["date"])
    if len({point["date"] for point in points}) != len(points):
        raise RoneError(f"{endpoint}: duplicate dates for hero {hero_id}")
    if len(points) > TREND_WINDOW_DAYS:
        points = points[-TREND_WINDOW_DAYS:]
    # Derived from the rounded series so `validate_assets`' consistency check
    # (patchTrend == last - first of the stored points) holds exactly.
    patch_trend = rounded(points[-1]["winRate"] - points[0]["winRate"], TREND_RATE_DECIMALS)
    # Schema v2: trendUpdated/trendWindow/trendAttribution are hoisted to the
    # document-level `trendMeta` block by stage_trends.
    return {
        "id": hero_id,
        "trendDays": points,
        "patchTrend": patch_trend,
    }


def project_positions(payload: Mapping[str, Any]) -> dict[int, dict[str, list[str]]]:
    """Project `/api/heroes/positions` into {hero id: {lanes, roles}} labels."""
    endpoint = "/api/heroes/positions"
    positions: dict[int, dict[str, list[str]]] = {}
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = record.get("data")
        if not isinstance(data, dict):
            raise RoneError(f"{endpoint}: records[{index}].data must be an object")
        hero_id = positive_int(data.get("hero_id"), f"{endpoint}: records[{index}].data.hero_id")
        hero = data.get("hero")
        hero_data = hero.get("data") if isinstance(hero, dict) else None
        if not isinstance(hero_data, dict):
            raise RoneError(f"{endpoint}: missing hero.data for hero {hero_id}")
        lanes = _nested_titles(hero_data.get("roadsort"), "road_sort_title", endpoint, hero_id)
        roles = _nested_titles(hero_data.get("sortid"), "sort_title", endpoint, hero_id)
        positions[hero_id] = {"lanes": lanes, "roles": roles}
    if not positions:
        raise RoneError(f"{endpoint}: no hero positions returned")
    return positions


def _nested_titles(entries: Any, title_key: str, endpoint: str, hero_id: int) -> list[str]:
    if not isinstance(entries, list):
        return []
    titles: list[str] = []
    for entry in entries:
        inner = entry.get("data") if isinstance(entry, dict) else None
        title = inner.get(title_key) if isinstance(inner, dict) else None
        if isinstance(title, str) and title and title not in titles:
            titles.append(title)
    if not titles:
        LOGGER.warning("%s: hero %d has no %s labels", endpoint, hero_id, title_key)
    return titles


def project_roster(payload: Mapping[str, Any]) -> dict[int, str]:
    """Project `/api/heroes` into {hero id: name} for roster cross-checks."""
    endpoint = "/api/heroes"
    roster: dict[int, str] = {}
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = record.get("data")
        if not isinstance(data, dict):
            raise RoneError(f"{endpoint}: records[{index}].data must be an object")
        hero_id = positive_int(data.get("hero_id"), f"{endpoint}: records[{index}].data.hero_id")
        hero = data.get("hero")
        hero_data = hero.get("data") if isinstance(hero, dict) else None
        name = hero_data.get("name") if isinstance(hero_data, dict) else None
        roster[hero_id] = name if isinstance(name, str) else ""
    if not roster:
        raise RoneError(f"{endpoint}: no heroes returned")
    return roster


# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

class LiveSource:
    """Fetches from the documented Rone hosts, throttled inside the rate limit."""

    def __init__(self, base_url: str = API_BASES[0], *, sleeper: Any = time.sleep) -> None:
        self.base_url = base_url
        self._sleep = sleeper
        self._last_request = 0.0

    def _get(self, path: str) -> Mapping[str, Any]:
        now = time.monotonic()
        wait = self._last_request + MIN_REQUEST_INTERVAL_SECONDS - now
        if wait > 0:
            self._sleep(wait)
        self._last_request = time.monotonic()
        pages = fetch_pages(path, {"size": 1000}, base_url=self.base_url)
        return pages[0]

    def hero_detail(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/heroes/{hero_id}")

    def hero_skill_combos(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/heroes/{hero_id}/skill-combos")

    def hero_stats(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/heroes/{hero_id}/stats")

    def hero_counters(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/heroes/{hero_id}/counters")

    def hero_trends(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/heroes/{hero_id}/trends")

    def positions(self) -> Mapping[str, Any]:
        return self._get("/api/heroes/positions")

    def heroes(self) -> Mapping[str, Any]:
        return self._get("/api/heroes")


class CapturedSource:
    """Reads previously captured responses from a directory, for offline builds.

    Two layouts are accepted (S4 — `test/` as the fixture source):

    - flat captures: `<endpoint>-<hero id>.json` (`stats-122.json`) and
      `<endpoint>.json`, as written by earlier offline runs;
    - the `test/` route layout, where the path *is* the route
      (`test/api/heroes/126/stats.json` ↔ `/api/heroes/126/stats`): per-hero
      files live at `<id>/<endpoint>.json` plus the bare detail file `<id>.json`,
      and the roster collection is `roster.json`.

    Captures are captured responses, never hand-edited data.
    """

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    def _read(self, *names: str) -> Mapping[str, Any]:
        for name in names:
            path = self.directory / name
            if path.is_file():
                return load_json_document(path, "captured response")
        raise RoneError(f"no captured response for {' or '.join(names)} in {self.directory}")

    def hero_detail(self, hero_id: int) -> Mapping[str, Any]:
        return self._read(f"detail-{hero_id}.json", f"{hero_id}.json", f"heroes/{hero_id}.json")

    def hero_skill_combos(self, hero_id: int) -> Mapping[str, Any]:
        return self._read(f"skill-combos-{hero_id}.json", f"heroes/{hero_id}/skill-combos.json")

    def hero_stats(self, hero_id: int) -> Mapping[str, Any]:
        return self._read(f"stats-{hero_id}.json", f"heroes/{hero_id}/stats.json")

    def hero_counters(self, hero_id: int) -> Mapping[str, Any]:
        return self._read(f"counters-{hero_id}.json", f"heroes/{hero_id}/counters.json")

    def hero_trends(self, hero_id: int) -> Mapping[str, Any]:
        return self._read(f"trends-{hero_id}.json", f"heroes/{hero_id}/trends.json")

    def positions(self) -> Mapping[str, Any]:
        return self._read("positions.json", "heroes/positions.json")

    def heroes(self) -> Mapping[str, Any]:
        return self._read("heroes.json", "roster.json", "heroes/roster.json")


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
    updates: dict[int, dict[str, Any]] = {}
    unpublished = 0
    failed = 0
    for hero_id in roster_ids:
        try:
            update = project_matchups(source.hero_stats(hero_id), source.hero_counters(hero_id))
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


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--stage", choices=STAGES, required=True, help="which stage to run")
    parser.add_argument("--fetch", action="store_true", help="fetch from the documented Rone hosts")
    parser.add_argument(
        "--input-dir",
        type=Path,
        help="read captured responses from this directory instead of the network",
    )
    parser.add_argument("--api-base", choices=API_BASES, default=API_BASES[0], help="documented Rone HTTPS host")
    parser.add_argument(
        "--assets-dir",
        type=Path,
        default=ASSETS,
        help="asset directory to read and write (default: the bundled app assets)",
    )
    parser.add_argument("--roster", type=Path, help="heroes.json roster (default: <assets-dir>/catalog/heroes.json)")
    parser.add_argument("--dry-run", action="store_true", help="report what would change without writing any file")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    if not args.fetch and args.input_dir is None:
        parser.error("choose a source: --fetch or --input-dir")
    try:
        roster = args.roster if args.roster is not None else args.assets_dir / "catalog/heroes.json"
        roster_ids = load_roster(roster)
        source = LiveSource(args.api_base) if args.fetch else CapturedSource(args.input_dir)
        if args.stage == "audit":
            return stage_audit(source, roster)
        heroes_dir = args.assets_dir / "heroes"
        # `all` runs the three write stages from one source instance (S1): one
        # operator invocation, one throttle/retry state, one summary per stage.
        stages = ("detail", "matchups", "trends") if args.stage == "all" else (args.stage,)
        for stage in stages:
            if stage == "detail":
                stage_detail(source, roster_ids, skills_path=heroes_dir / "skills.json", dry_run=args.dry_run)
            elif stage == "matchups":
                stage_matchups(source, roster_ids, synergies_path=heroes_dir / "synergies.json", dry_run=args.dry_run)
            else:
                stage_trends(source, roster_ids, ranking_path=heroes_dir / "ranking.json", dry_run=args.dry_run)
    except RoneError as exc:
        LOGGER.error("%s stage aborted: %s", args.stage, exc)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
