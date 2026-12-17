#!/usr/bin/env python3
"""Validate bundled MLBB Plus JSON assets and portrait paths.

Checks (offline, no network):
  - JSON syntax for the split catalogue/sidecar/patch/guide files (sidecars are
    re-joined onto the catalogue records by id before the cross-field checks)
  - Unique hero/item IDs; declared totals match actual counts
  - Hero coreBuild/coreItems item IDs are valid, resolve in the item catalogue, and match when both are present
  - Item buildPathIds/buildsInto references resolve in the item catalogue
  - Every local image path resolves to a bundled file
  - Matchup arrays: no self-links, no duplicates, all IDs resolve
  - One spelling per relation: a record storing the same relation under two names
    fails when the values agree, warns when they disagree; an item relation key
    whose ids belong to the other catalogue is reported
  - Guide hero picks resolve to the hero catalogue by name; Roam picks and candidate pool match lane labels
  - heroes/ranking.json tier snapshot and rankings block resolve against the hero catalogue
  - Rone enrichment keys when present: measured winRateDelta maps, combos, skillOrder,
    skill ids/tags, and daily trend series whose patchTrend matches the series
  - Academy datasets when present (academy/reference.json, academy/equipment.json,
    heroes/academy.json): envelope stamps, reference-table ids and names, equipment rows,
    sidecar key set and roster parity, build references and fractions, duration buckets
  - DatasetStore.kt's download manifest matches the files on disk (guide types included)
  - Patch-change IDs cross-checked against the hero/item rosters by name
    (a wrong ID makes the Patch screen link to the wrong entity)
  - heroes/items/patch versions agree on the patch number
  - the five lane emblems both widget shapes render are present, readable and large enough
  - Provider credit: the sentence Rone's terms require is defined once
    (scripts/datasets/rone_assets.py), taken from there by every producer, carried by every
    generated attribution field, and printed verbatim by the app's one consolidated
    credit block (Settings -> Data status & troubleshooting); no other string resource
    may name the provider, because every other screen links to that block instead
  - Shared guide facts (objectives, objective_timers, battle_spells) identical across the
    five lanes: the overlay reads them per lane, so a drift changes the tracker by role
  - Warns when a guide declares meta.latest=true but is pinned to an older patch

Run: python3 -m support.scripts.validation.validate_assets
     (MLBB_ASSETS_DIR / MLBB_STRINGS_XML select another tree)
Exit 0 = pass, 1 = fail (prints each failure; warnings never fail the run).
"""
# ruff: noqa: I001 -- the relative-import block below is ordered by execution
# (each check family runs its module body on import), not alphabetically.
import os
import subprocess
import sys
from pathlib import Path

from .asset_check_state import (
    BUILD_ONLY_ASSET_JSON_PATHS,  # noqa: F401 -- re-exported for the publisher
    ROOT,
    failures,
    warnings,
)

# The check families below run as import side effects, in contract order: catalogue,
# relations/enrichment, guides, manifest, patches, academy, presentation (lane emblems,
# icon manifest, provider credit) -- then the summary at the bottom of this file.
from . import check_catalog  # noqa: F401
from . import check_relations  # noqa: F401
from . import check_guides  # noqa: F401
from . import check_dataset_manifest  # noqa: F401
from . import check_patches  # noqa: F401
from . import check_ranking  # noqa: F401
from . import check_academy  # noqa: F401
from . import check_presentation  # noqa: F401

def validate(assets_dir: Path | None = None, strings_xml: Path | None = None) -> int:
    """Run every check in a fresh interpreter so module-level state never accumulates.

    The body above runs on import, which is fine for one run per process and wrong for two: the
    counters, the parsed catalogues and `failures` would carry over. A subprocess is also what
    makes an explicit `--assets-dir` safe, because the tree is chosen before any of it executes.
    """
    environment = dict(os.environ)
    if assets_dir is not None:
        environment["MLBB_ASSETS_DIR"] = str(Path(assets_dir).expanduser())
    if strings_xml is not None:
        environment["MLBB_STRINGS_XML"] = str(Path(strings_xml).expanduser())
    command = [sys.executable, "-c", _RUN_CHECKS]
    return subprocess.call(command, env=environment, cwd=str(ROOT))

_RUN_CHECKS = (
    "import sys; from support.scripts.validation import validate_assets as v; "
    "raise SystemExit(1 if v.failures else 0)"
)


for w in warnings:
    print(f"WARN: {w}")

if failures:
    print(f"\n{len(failures)} failure(s), {len(warnings)} warning(s)")
    _FAILED = True
else:
    print(f"\nAll checks passed ({len(warnings)} warning(s)).")

def run() -> int:
    """The step: validate the bundled tree and report the outcome as an exit code."""
    return validate()


if __name__ == "__main__":
    raise SystemExit(run())
