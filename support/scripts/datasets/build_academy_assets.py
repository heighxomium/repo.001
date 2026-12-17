#!/usr/bin/env python3
"""Build the Academy reference datasets from the Rone Arena API.

The Heroes API producers (`build_hero_rankings.py`, `build_hero_enrichment.py`)
cover hero-centric data. This producer covers the Academy group, which is
reference data the app previously had no dataset for at all: battle spells,
emblem talents, role/emblem definitions, the equipment catalogue
with stats and passive text, and per-hero recommended builds with pick/win
rates plus a win-rate-by-match-length series.

Four files are written, all registered in `DatasetStore.files`:

  academy/reference.json   spells + talents + roles (+ game version)
  academy/equipment.json   published equipment (id, name, type, stats, passives)
  items/buildpath.json     catalogue recipes from the live upgrade graph (`buildpath` stage)
  heroes/academy.json      per hero: lanes, builds[], durationWinRate[]

`heroes/academy.json` is a hero sidecar: it carries one record per catalogue
hero (install-time validation requires id parity), and the `heroes` stage seeds
bare `{"id": n}` rows on its first run so later runs only fill keys in.

Endpoints deliberately NOT fetched, because the Heroes API stages already
publish the same measurements and a second copy would be redundant:
`/academy/heroes` and `/academy/heroes/catalog` (roster; the catalogue already
has names, titles and lanes — the catalog endpoint is read by the audit stage
only), `/heroes/{id}/stats`, `/counters`, `/teammates` (full ~130-row pairing
matrices; the top/bottom slices are already published by the matchups stage)
and `/heroes/{id}/trends` (published by the trends stage).

`/academy/heroes/{id}/win-rate/timeline` requires `days` and `lane` query
parameters; without them the service returns an error rather than a default.

`/academy/ranks` and `/academy/ranks/{rank_id}` are not fetched: the rank ladder
was removed from the app on request (no screen shows it, so shipping the table
would be unused data), and the detail endpoint returns one unchanged row of the
list anyway.

Every stage is independently runnable, validates what it read, refuses to
write records the target does not contain, and replaces files atomically.
"""
from __future__ import annotations

import logging
from pathlib import Path
from typing import Any

from .academy_config import (
    ACADEMY_PATH,
    ASSETS,
    ATTRIBUTION,
    BUILDPATH_PATH,
    CATALOG_ITEMS_PATH,
    EQUIPMENT_PATH,
    LOGGER,
    PRICE_PATH,
    RECIPE_COMPONENT_OVERRIDES,
    RECIPE_QUANTITY_OVERRIDES,
    REFERENCE_PATH,
    ROOT,
    SCHEMA_VERSION,
    STAGES,
    TIMELINE_DAYS,
    _records,
    _text,
)
from .academy_equipment_projectors import (
    EQUIPMENT_CATALOG_OVERRIDES,
    _catalog_item_ids,
    _catalog_items,
    project_buildpath_updates,
    project_equipment,
    resolve_catalog_id,
)
from .academy_hero_projectors import (
    project_builds,
    project_duration_win_rate,
    project_hero_lanes,
    project_hero_titles,
)
from .academy_reference_projectors import (
    normalize_academy_name,
    project_game_version,
    project_roles,
    project_spells,
    project_talents,
    split_stat_tips,
)
from .academy_sources import CapturedSource, LiveSource, merge_pages
from .academy_stages import (
    _catalog_prices,
    catalogue_patch,
    stage_audit,
    stage_buildpath,
    stage_equipment,
    stage_heroes,
    stage_reference,
)
from .build_hero_rankings import load_roster
from .rone_assets import RONE_ATTRIBUTION, load_sidecar
from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError

# The producer's public surface: everything tests and sibling steps import from here.
__all__ = [
    "ACADEMY_PATH",
    "ASSETS",
    "ATTRIBUTION",
    "BUILDPATH_PATH",
    "CATALOG_ITEMS_PATH",
    "EQUIPMENT_CATALOG_OVERRIDES",
    "EQUIPMENT_PATH",
    "LOGGER",
    "MIN_REQUEST_INTERVAL_SECONDS",
    "PRICE_PATH",
    "RECIPE_COMPONENT_OVERRIDES",
    "RECIPE_QUANTITY_OVERRIDES",
    "REFERENCE_PATH",
    "RONE_ATTRIBUTION",
    "ROOT",
    "SCHEMA_VERSION",
    "STAGES",
    "TIMELINE_DAYS",
    "CapturedSource",
    "LiveSource",
    "_catalog_item_ids",
    "_catalog_items",
    "_catalog_prices",
    "_records",
    "_text",
    "catalogue_patch",
    "load_sidecar",
    "merge_pages",
    "normalize_academy_name",
    "project_buildpath_updates",
    "project_builds",
    "project_duration_win_rate",
    "project_equipment",
    "project_game_version",
    "project_hero_lanes",
    "project_hero_titles",
    "project_roles",
    "project_spells",
    "project_talents",
    "resolve_catalog_id",
    "run",
    "split_stat_tips",
    "stage_audit",
    "stage_buildpath",
    "stage_equipment",
    "stage_heroes",
    "stage_reference",
]

WRITE_STAGES = ("reference", "equipment", "buildpath", "heroes")


def run(stage: str = "all", input_dir: Path | None = None, api_base: str = API_BASES[0],
        assets_dir: Path = ASSETS, roster: Path | None = None, dry_run: bool = False) -> int:
    """Build the Academy datasets from the Academy API: the script's whole job, in pipeline order.

    ``all`` runs the four writing stages from one source instance and finishes with the
    catalogue audit, which writes nothing and whose failure is a warning rather than a failed
    run. ``input_dir`` replays captured responses instead of fetching; ``dry_run`` reports
    without writing.
    """
    logging.basicConfig(level=logging.INFO, format="%(levelname)s: %(message)s")
    roster = roster if roster is not None else assets_dir / "catalog/heroes.json"
    stages = WRITE_STAGES if stage == "all" else (stage,)
    try:
        roster_ids = load_roster(roster)
        patch = catalogue_patch(roster)
        source: Any = CapturedSource(input_dir) if input_dir is not None else LiveSource(api_base)
        academy_dir = assets_dir / "academy"
        for current in stages:
            if current == "reference":
                stage_reference(source, reference_path=academy_dir / "reference.json", dry_run=dry_run)
            elif current == "equipment":
                stage_equipment(
                    source,
                    equipment_path=academy_dir / "equipment.json",
                    catalog_items_path=assets_dir / "catalog/items.json",
                    dry_run=dry_run,
                )
            elif current == "buildpath":
                stage_buildpath(
                    source,
                    buildpath_path=assets_dir / "items/buildpath.json",
                    catalog_items_path=assets_dir / "catalog/items.json",
                    price_path=assets_dir / "items/price.json",
                    patch=patch,
                    dry_run=dry_run,
                )
            elif current == "heroes":
                stage_heroes(
                    source, roster_ids, academy_path=assets_dir / "heroes/academy.json",
                    dry_run=dry_run, patch=patch,
                )
            elif current == "audit":
                return stage_audit(source, roster)
            else:
                raise ValueError(f"unknown stage: {current}")
        if stage == "all":
            try:
                stage_audit(source, roster)
            except RoneError as exc:
                LOGGER.warning("academy roster audit failed; it writes no files: %s", exc)
    except RoneError as exc:
        LOGGER.error("%s stage aborted: %s", stage, exc)
        return 1
    return 0

if __name__ == "__main__":
    raise SystemExit(run())
