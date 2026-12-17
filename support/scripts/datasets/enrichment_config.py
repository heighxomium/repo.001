"""Paths, stage names and payload helpers shared by every enrichment stage."""

from __future__ import annotations

import logging
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .rone_assets import RONE_ATTRIBUTION, envelope_records
from .rone_client import RoneError

ROOT = Path(__file__).resolve().parents[3]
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

