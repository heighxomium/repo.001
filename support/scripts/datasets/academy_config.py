"""Paths, constants and envelope helpers shared by every Academy producer stage."""

from __future__ import annotations

import html
import logging
import re
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .rone_assets import RONE_ATTRIBUTION, envelope_record_data, envelope_records

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / "app/src/main/assets"
DEFAULT_ROSTER = ASSETS / "catalog/heroes.json"
CATALOG_ITEMS_PATH = ASSETS / "catalog/items.json"
PRICE_PATH = ASSETS / "items/price.json"
BUILDPATH_PATH = ASSETS / "items/buildpath.json"
REFERENCE_PATH = ASSETS / "academy/reference.json"
EQUIPMENT_PATH = ASSETS / "academy/equipment.json"
ACADEMY_PATH = ASSETS / "heroes/academy.json"
STAGES = ("reference", "equipment", "buildpath", "heroes", "audit")
# Taken from rone_assets rather than restated: the terms prescribe the sentence, and
# validate_assets.py fails when a producer, an asset or the app's string drifts from it.
ATTRIBUTION = RONE_ATTRIBUTION
SCHEMA_VERSION = 1
# The timeline endpoint is lane- and window-scoped and rejects a request without
# both parameters; 7 days matches the canonical ranking slice.
TIMELINE_DAYS = 7

# road_sort_id -> lane slug accepted by the builds/timeline endpoints, and the
# label the app's catalogue already uses for that lane.
LANE_BY_ROAD = {
    1: ("exp", "EXP Lane"),
    2: ("mid", "Mid Lane"),
    3: ("roam", "Roam"),
    4: ("jungle", "Jungle"),
    5: ("gold", "Gold Lane"),
}

LOGGER = logging.getLogger("build_academy_assets")


def _records(payload: Mapping[str, Any], endpoint: str) -> list[Mapping[str, Any]]:
    """Return `data.records`, rejecting a malformed envelope."""
    return envelope_records(payload, endpoint)


def _data_of(record: Mapping[str, Any], endpoint: str, index: int) -> Mapping[str, Any]:
    return envelope_record_data(record, f"{endpoint}: records[{index}]")


_TAG = re.compile(r"<[^>]+>")
_BR = re.compile(r"<br\s*/?>", re.IGNORECASE)


def _text(value: Any) -> str:
    """Plain text from an upstream string.

    The Academy feed wraps highlighted words in `<font color="...">...</font>` and
    separates stat lines with `<br>`; the app renders these fields as plain `Text`,
    so the markup is removed here (at the producer) rather than shown literally.
    Line breaks become spaces (never glued to the following word), entities are
    unescaped and runs of whitespace collapsed so the shipped JSON is clean
    single-line text.
    """
    if not isinstance(value, str):
        return ""
    without_tags = _TAG.sub("", _BR.sub(" ", value))
    return " ".join(html.unescape(without_tags).split())

# Renames the pure name-join cannot see: published name key -> catalogue item
# id. Verified entries only (do not guess): Athena's Shield -> Valkyrie's Shield
# (catalog/items.json patchChanges), Magic/Demon Boots -> Magic/Demon Shoes (same
# boot stats in the expanded feed), and Floryn's exclusive Lanterns (plain feed).
EQUIPMENT_CATALOG_OVERRIDES: dict[str, int] = {
    "athenashield": 3015,
    "magicboots": 5004,
    "demonboots": 5007,
    "lanternofhope": 5201,
    "shimmeringlantern": 5202,
}

# Reviewed corrections to upstream's `targetequipid` reverse edges, keyed by
# Academy equipment id -> direct component Academy ids. Cursed Helmet (3201,
# 1910g) inherits a transitive Vitality Crystal (1201) edge alongside Ares Belt
# (2201) and Molten Essence (2202): keeping 1201 prices the direct components at
# 2020g > 1910g, which is impossible in the shop. Dropping the redundant leaf
# gives 1720g <= 1910g and matches the published recipe.
RECIPE_COMPONENT_OVERRIDES: dict[int, tuple[int, ...]] = {
    3201: (1203, 2201, 2202),
}

# Reviewed component quantities where a recipe needs >1 of a component and the
# curated record did not already agree on the exact component set (the API's
# `targetequipid` is a unique-id set and never publishes counts). Keyed by
# catalogue item id -> {component catalogue id: quantity}. Empty until verified
# against the in-game shop; unverified counts ship as quantity=1, verified=false
# and render no `xN` badge.
RECIPE_QUANTITY_OVERRIDES: dict[int, dict[int, int]] = {}
