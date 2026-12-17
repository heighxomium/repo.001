"""Pure projections for the per-hero sidecar: lanes, builds, duration series and titles."""

from __future__ import annotations

from collections.abc import Mapping
from typing import Any

from .academy_config import LANE_BY_ROAD, _data_of, _records, _text
from .rone_assets import fraction, positive_int, rounded
from .rone_client import RoneError


def project_hero_lanes(payload: Mapping[str, Any]) -> list[tuple[str, str]]:
    """Project `/academy/heroes/{id}/lane` into (lane slug, lane label) pairs."""
    endpoint = "/api/academy/heroes/{id}/lane"
    records = _records(payload, endpoint)
    if not records:
        return []
    data = _data_of(records[0], endpoint, 1)
    hero = data.get("hero")
    hero_data = hero.get("data") if isinstance(hero, dict) else None
    roadsort = hero_data.get("roadsort") if isinstance(hero_data, dict) else None
    lanes: list[tuple[str, str]] = []
    for entry in roadsort if isinstance(roadsort, list) else []:
        inner = entry.get("data") if isinstance(entry, dict) else None
        road_id = inner.get("road_sort_id") if isinstance(inner, dict) else None
        if not isinstance(road_id, str) or not road_id.isdigit():
            continue
        mapped = LANE_BY_ROAD.get(int(road_id))
        if mapped is not None and mapped not in lanes:
            lanes.append(mapped)
    return lanes


def _lines(value: Any) -> list[str]:
    """Non-empty trimmed lines of a multi-line upstream text block."""
    if not isinstance(value, str):
        return []
    return [line.strip() for line in value.splitlines() if line.strip()]


def project_builds(payload: Mapping[str, Any], lane: str) -> list[dict[str, Any]]:
    """Project `/academy/heroes/{id}/builds?lane=...` into build records.

    [lane] is the display label the caller queried ("Jungle"). Item ids are
    stored as published: some reference equipment the app's own catalogue does
    not carry, and the loader resolves what it can rather than the producer
    dropping the build. `talentIds` (`new_rune_skill`) use an id space no
    Academy endpoint names, so they are kept as opaque ids for a future mapping.
    """
    endpoint = "/api/academy/heroes/{id}/builds"
    records = _records(payload, endpoint)
    if not records:
        return []
    data = _data_of(records[0], endpoint, 1)
    raw_builds = data.get("build")
    if not isinstance(raw_builds, list):
        raise RoneError(f"{endpoint}: missing build array")
    builds: list[dict[str, Any]] = []
    for index, build in enumerate(raw_builds, start=1):
        if not isinstance(build, dict):
            raise RoneError(f"{endpoint}: build[{index}] must be an object")
        emblem = build.get("emblem")
        emblem_data = emblem.get("data") if isinstance(emblem, dict) else None
        emblem_attr = emblem_data.get("emblemattr") if isinstance(emblem_data, dict) else None
        spell = build.get("battleskill")
        spell_data = spell.get("data") if isinstance(spell, dict) else None
        spell_inner = spell_data.get("__data") if isinstance(spell_data, dict) else None
        item_ids = build.get("equipid")
        builds.append({
            "lane": lane,
            "itemIds": [positive_int(value, f"{endpoint}: build[{index}].equipid") for value in item_ids]
            if isinstance(item_ids, list) else [],
            "emblemId": positive_int(build.get("runeid"), f"{endpoint}: build[{index}].runeid")
            if type(build.get("runeid")) is int else 0,
            "emblemName": _text(emblem_data.get("emblemname")) if isinstance(emblem_data, dict) else "",
            "emblemAttributes": _lines(
                emblem_attr.get("emblemattr") if isinstance(emblem_attr, dict) else None
            ),
            "talentIds": [
                positive_int(value, f"{endpoint}: build[{index}].new_rune_skill")
                for value in build["new_rune_skill"]
            ]
            if isinstance(build.get("new_rune_skill"), list)
            else [],
            "spellId": positive_int(build.get("skillid"), f"{endpoint}: build[{index}].skillid")
            if type(build.get("skillid")) is int else 0,
            "spellName": _text(spell_inner.get("skillname")) if isinstance(spell_inner, dict) else "",
            "pickRate": rounded(fraction(build.get("build_pick_rate"), f"{endpoint}: build[{index}].build_pick_rate"))
            if build.get("build_pick_rate") is not None else 0.0,
            "winRate": rounded(fraction(build.get("build_win_rate"), f"{endpoint}: build[{index}].build_win_rate"))
            if build.get("build_win_rate") is not None else 0.0,
        })
    builds.sort(key=lambda build: (-build["pickRate"], build["winRate"]))
    return builds


def project_duration_win_rate(payload: Mapping[str, Any]) -> dict[str, Any] | None:
    """Project `/academy/heroes/{id}/win-rate/timeline`.

    Buckets arrive newest-window-last (`10-12` .. `20+`); they are sorted by
    start minute so the UI can plot them without reordering.
    """
    endpoint = "/api/academy/heroes/{id}/win-rate/timeline"
    records = _records(payload, endpoint)
    if not records:
        return None
    data = _data_of(records[0], endpoint, 1)
    raw_points = data.get("time_win_rate")
    if not isinstance(raw_points, list) or not raw_points:
        raise RoneError(f"{endpoint}: missing time_win_rate array")
    points: list[dict[str, Any]] = []
    for index, point in enumerate(raw_points, start=1):
        if not isinstance(point, dict):
            raise RoneError(f"{endpoint}: time_win_rate[{index}] must be an object")
        minutes_from = point.get("time_min")
        if type(minutes_from) is not int:
            raise RoneError(f"{endpoint}: time_win_rate[{index}].time_min must be an integer")
        minutes_to = point.get("time_max")
        points.append({
            "minutesFrom": minutes_from,
            "minutesTo": minutes_to if type(minutes_to) is int else None,
            "winRate": rounded(fraction(point.get("win_rate"), f"{endpoint}: time_win_rate[{index}].win_rate")),
        })
    points.sort(key=lambda point: point["minutesFrom"])
    return {
        "durationWinRate": points,
        "durationTotalWinRate": rounded(fraction(data.get("total_win_rate"), f"{endpoint}: total_win_rate"))
        if data.get("total_win_rate") is not None else None,
    }


def project_hero_titles(payload: Mapping[str, Any]) -> dict[int, str]:
    """Project `/academy/heroes/catalog` into {hero id: hero title}.

    `hero.data.name` on this endpoint is the hero's *title* ("Esper Assassin"
    for hero 133), not its display name, so it is stored as `title`.
    """
    endpoint = "/api/academy/heroes/catalog"
    titles: dict[int, str] = {}
    for index, record in enumerate(_records(payload, endpoint), start=1):
        data = _data_of(record, endpoint, index)
        hero_id = positive_int(data.get("hero_id"), f"{endpoint}: records[{index}].hero_id")
        hero = data.get("hero")
        hero_data = hero.get("data") if isinstance(hero, dict) else None
        title = _text(hero_data.get("name")) if isinstance(hero_data, dict) else ""
        if title:
            titles[hero_id] = title
    if not titles:
        raise RoneError(f"{endpoint}: no hero titles returned")
    return titles

