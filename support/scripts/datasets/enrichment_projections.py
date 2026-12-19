"""Pure projections. No I/O: every function takes a decoded payload and returns
the keys it wants written onto one sidecar record."""

from __future__ import annotations

from collections.abc import Collection, Mapping, Sequence
from typing import Any

from .enrichment_config import (
    LOGGER,
    MATCHUP_LIST_SIZE,
    SKILL_SLOT_BY_SUFFIX,
    SKILL_SLOT_ORDER,
    TREND_WINDOW_DAYS,
    _records,
    _single_record,
)
from .rone_assets import (
    TREND_RATE_DECIMALS,
    fraction,
    positive_int,
    rounded,
    signed_fraction,
)
from .rone_client import RoneError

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
        if meta["tags"] or not entry.get("tags"):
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
    *,
    known_ids: Collection[int] | None = None,
) -> dict[str, Any] | None:
    """Project `/stats` (allies) and `/counters` (enemies) into matchup arrays.

    Direction is asserted, not assumed: the ally table must be camp_type "1"
    and the enemy table camp_type "0", the positive rows of the enemy table are
    the heroes this hero beats, and the negative rows are the heroes that beat
    this hero. A payload that does not match that shape fails the stage. When
    ``known_ids`` is given, upstream pairing IDs not yet in the local catalog
    are dropped with a warning before slicing the top lists and delta map.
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
    if known_ids is not None:
        allowed = set(known_ids)
        unknown = sorted({pair_id for pair_id, _ in allies + beaten + loses_to if pair_id not in allowed})
        if unknown:
            LOGGER.warning("matchups: hero %d ignored unknown pairing ID(s) not yet in catalog: %s", hero_id, unknown)
            allies = [row for row in allies if row[0] in allowed]
            beaten = [row for row in beaten if row[0] in allowed]
            loses_to = [row for row in loses_to if row[0] in allowed]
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

