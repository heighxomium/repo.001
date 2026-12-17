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

Schema v2 (support/docs/main/data.md): matchup and trend provenance is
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

import logging
import time
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .build_hero_rankings import load_roster
from .enrichment_config import (
    ASSETS,
    ATTRIBUTION,
    LOGGER,
    RANKING_PATH,
    ROOT,
    SKILLS_PATH,
    STAGES,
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
from .enrichment_stages import (
    _matchup_meta,
    stage_audit,
    stage_detail,
    stage_matchups,
    stage_trends,
)
from .rone_assets import RONE_ATTRIBUTION, load_json_document
from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages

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
      (`support/test/api/heroes/126/stats.json` ↔ `/api/heroes/126/stats`): per-hero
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


# The producer's public surface: everything tests and sibling steps import from here.
__all__ = [
    "ATTRIBUTION",
    "RANKING_PATH",
    "RONE_ATTRIBUTION",
    "ROOT",
    "SKILLS_PATH",
    "STAGES",
    "SYNERGIES_PATH",
    "TREND_WINDOW_DAYS",
    "CapturedSource",
    "LiveSource",
    "RoneError",
    "_matchup_meta",
    "fetch_pages",
    "project_combos",
    "project_matchups",
    "project_positions",
    "project_roster",
    "project_skills",
    "project_trends",
    "run",
    "stage_audit",
    "stage_detail",
    "stage_matchups",
    "stage_trends",
]

WRITE_STAGES = ("detail", "matchups", "trends")


def run(stage: str = "all", input_dir: Path | None = None, api_base: str = API_BASES[0],
        assets_dir: Path = ASSETS, roster: Path | None = None, dry_run: bool = False) -> int:
    """Enrich the sidecars from the Rone API: the script's whole job, in pipeline order.

    ``all`` runs the three writing stages from one source instance — one throttle/retry state,
    one summary per stage — and finishes with the roster audit, which writes nothing and whose
    failure is a warning rather than a failed run. ``input_dir`` replays captured responses
    instead of fetching (tests, offline comparisons); ``dry_run`` reports without writing.
    """
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    roster = roster if roster is not None else assets_dir / "catalog/heroes.json"
    stages = WRITE_STAGES if stage == "all" else (stage,)
    try:
        roster_ids = load_roster(roster)
        source = CapturedSource(input_dir) if input_dir is not None else LiveSource(api_base)
        if stage == "audit":
            return stage_audit(source, roster)
        heroes_dir = assets_dir / "heroes"
        for current in stages:
            if current == "detail":
                stage_detail(source, roster_ids, skills_path=heroes_dir / "skills.json", dry_run=dry_run)
            elif current == "matchups":
                stage_matchups(
                    source, roster_ids, synergies_path=heroes_dir / "synergies.json",
                    dry_run=dry_run,
                )
            elif current == "trends":
                stage_trends(source, roster_ids, ranking_path=heroes_dir / "ranking.json", dry_run=dry_run)
            else:
                raise ValueError(f"unknown stage: {current}")
        if stage == "all":
            try:
                stage_audit(source, roster)
            except RoneError as exc:
                LOGGER.warning("roster/lane audit failed; it writes no files: %s", exc)
    except RoneError as exc:
        LOGGER.error("%s stage aborted: %s", stage, exc)
        return 1
    return 0

if __name__ == "__main__":
    raise SystemExit(run())
