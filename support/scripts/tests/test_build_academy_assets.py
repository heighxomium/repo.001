#!/usr/bin/env python3
"""Unit tests for `build_academy_assets` (Academy reference datasets producer).

Every test is offline: the network source is replaced with stubs, and stage
tests inject temporary paths so no bundled asset is touched.
"""
from __future__ import annotations

import contextlib
import io
import json
import re
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from support.scripts.datasets import build_academy_assets as academy
from support.scripts.datasets.rone_client import RoneError

# --------------------------------------------------------------------------- #
# Response stubs shaped like the live endpoints
# --------------------------------------------------------------------------- #

LANE_TITLES = {"1": "EXP Lane", "2": "Mid Lane", "3": "Roam", "4": "Jungle", "5": "Gold Lane"}


def _envelope(records, total=None):
    return {"code": 0, "message": "OK",
            "data": {"records": records, "total": len(records) if total is None else total}}


def _spell(skill_id, name):
    # The live feed puts a broken reference token in data.skillname and the
    # real name in data.__data.skillname.
    return {"data": {
        "battleskillid": skill_id,
        "skillname": "@__data.skillname1",
        "skillshortdesc": name + " short.",
        "__data": {"skillid": skill_id, "skillname": name, "skilldesc": name + " description."},
    }}


def _talent(skill_id, name, tier=2):
    return {"data": {
        "giftid": 1221, "gifttiers": tier,
        "emblemskill": {"skillid": skill_id, "skillname": name, "skilldesc": name + " description."},
    }}


def _role(emblem_id, title, attr):
    return {"data": {
        "emblem_id": emblem_id, "emblem_title": title,
        "emblem_detail": {"data": {"emblemattr": {"emblemattr": attr}}},
    }}


def _equipment(equip_id, name, tips="", skills=(), equiptype="1", typename="Damage", target=""):
    data = {
        "equipid": equip_id, "equipname": name, "equipicon": "https://example.test/i.png",
        "equiptips": tips, "equiptype": equiptype, "equiptypename": typename, "targetequipid": target,
    }
    for position, skill in enumerate(skills, start=1):
        data[f"equipskill{position}"] = skill
    return {"data": data}


def _lane_record(road_ids):
    return {"data": {"hero": {"data": {"roadsort": [
        {"data": {"road_sort_id": road_id, "road_sort_title": LANE_TITLES.get(road_id, ""),
                  "road_sort_icon": "https://example.test/l.png"}}
        for road_id in road_ids
    ]}}}}


def _build(item_ids, pick, win, rune=20005, talents=(111, 122, 131), spell="Flicker"):
    return {
        "equipid": list(item_ids), "runeid": rune, "skillid": 20100, "new_rune_skill": list(talents),
        "emblem": {"data": {"emblemid": rune, "emblemname": "Assassin",
                             "emblemattr": {
                                 "emblemattr": "+14 Adaptive Penetration\n+10 Adaptive Attack\n+3% Movement Speed\n"
                             }}},
        "battleskill": {"data": {"__data": {"skillname": spell}}},
        "build_pick_rate": pick, "build_win_rate": win,
    }


def _builds_payload(road, builds):
    return _envelope([{"data": {
        "big_rank": "101", "heroid": 122, "real_road": road, "hero_name": "Nolan", "build": list(builds),
    }}])


def _timeline_payload(points, total=0.5025):
    return _envelope([{"data": {
        "big_rank": "101", "heroid": 122, "real_road": 4, "total_win_rate": total,
        "time_win_rate": [{"time_min": lo, "time_max": hi, "win_rate": rate} for lo, hi, rate in points],
    }}])


def _catalog_payload(entries):
    return _envelope([
        {"data": {"hero_id": hero_id, "head": "https://example.test/h.jpg", "hero": {"data": {"name": title}}}}
        for hero_id, title in entries
    ])


def _version_payload(entries):
    return _envelope([{"data": {"game_version": version}, "createdAt": created} for created, version in entries])


class StubSource:
    """Serves fixed payloads and records every per-hero call it receives."""

    def __init__(self):
        self.lane_calls = []
        self.build_calls = []
        self.timeline_calls = []
        self.payloads = {
            "spells": _envelope([_spell(20190, "Vengeance"), _spell(20100, "Flicker")]),
            "emblems": _envelope([_talent(61010, "Weapons Master"), _talent(61020, "Swift", tier=1)]),
            "roles": _envelope([_role(20002, "Tank", "HP +5\nPhysical DEF +2"), _role(20001, "All", "")]),
            "meta_version": _version_payload([(100, "2.1.17"), (300, "2.1.18"), (200, "2.1.16")]),
            "equipment": _envelope([_equipment(10002, "Bud of Hope")]),
            "equipment_expanded": _envelope([
                _equipment(10002, "Bud of Hope", tips="+40 Movement Speed+10 Mana Regen",
                           skills=("Swift: +10% movement speed",), equiptype="5", typename="Roam"),
                _equipment(3573, "Demon Boots - Favor", tips="+40 Movement Speed", equiptype="5",
                           typename="Roam", target="10002"),
            ]),
            "hero_catalog": _catalog_payload([(1, "Miya"), (2, "Tigreal"), (133, "Esper Assassin")]),
        }
        self.lane_payload = _envelope([_lane_record(("4",))])
        self.builds_payload = _builds_payload(
            4, (_build((3009, 3007, 3001), 0.067, 0.534), _build((3009, 3001), 0.182, 0.523)))
        self.timeline_payload = _timeline_payload([(20, None, 0.51), (10, 12, 0.50), (12, 14, 0.52)])
        self.lane_by_hero = {}
        self.builds_by_hero = {}
        self.timeline_by_hero = {}

    def spells(self):
        return self.payloads["spells"]

    def emblems(self):
        return self.payloads["emblems"]

    def roles(self):
        return self.payloads["roles"]

    def meta_version(self):
        return self.payloads["meta_version"]

    def equipment(self):
        return self.payloads["equipment"]

    def equipment_expanded(self):
        return self.payloads["equipment_expanded"]

    def hero_catalog(self):
        return self.payloads["hero_catalog"]

    def hero_lane(self, hero_id):
        self.lane_calls.append(hero_id)
        return self.lane_by_hero.get(hero_id, self.lane_payload)

    def hero_builds(self, hero_id, lane):
        self.build_calls.append((hero_id, lane))
        return self.builds_by_hero.get(hero_id, self.builds_payload)

    def hero_timeline(self, hero_id, lane):
        self.timeline_calls.append((hero_id, lane))
        return self.timeline_by_hero.get(hero_id, self.timeline_payload)


# --------------------------------------------------------------------------- #
# Projections
# --------------------------------------------------------------------------- #

class ProjectionTests(unittest.TestCase):
    def test_spells_read_nested_name_and_sort_by_id(self):
        spells = academy.project_spells(_envelope([_spell(20190, "Vengeance"), _spell(20100, "Flicker")]))
        self.assertEqual([spell["id"] for spell in spells], [20100, 20190])
        self.assertEqual(spells[0]["name"], "Flicker")  # never the "@__data.skillname1" token
        self.assertEqual(spells[0]["shortDescription"], "Flicker short.")
        self.assertEqual(spells[0]["description"], "Flicker description.")
        self.assertEqual(set(spells[0]), {"id", "name", "shortDescription", "description"})

    def test_spells_require_nested_data_and_at_least_one_row(self):
        with self.assertRaises(RoneError):
            academy.project_spells(_envelope([{"data": {"skillname": "X"}}]))
        with self.assertRaises(RoneError):
            academy.project_spells(_envelope([]))

    def test_talents_read_emblemskill(self):
        talents = academy.project_talents(
            _envelope([_talent(61020, "Swift", tier=1), _talent(61010, "Weapons Master")])
        )
        self.assertEqual([talent["id"] for talent in talents], [61010, 61020])
        self.assertEqual(talents[0]["name"], "Weapons Master")
        self.assertEqual(talents[0]["tier"], 2)
        self.assertEqual(talents[0]["giftId"], 1221)
        self.assertEqual(talents[1]["tier"], 1)

    def test_roles_split_attributes_and_require_title(self):
        roles = academy.project_roles(
            _envelope([_role(20002, "Tank", "HP +5\nPhysical DEF +2"), _role(20001, "All", "")])
        )
        self.assertEqual([role["id"] for role in roles], [20001, 20002])
        self.assertEqual(roles[1]["attributes"], ["HP +5", "Physical DEF +2"])
        self.assertEqual(roles[0]["attributes"], [])
        with self.assertRaises(RoneError):
            academy.project_roles(_envelope([_role(20001, "  ", "")]))

    def test_game_version_picks_newest_record(self):
        payload = _version_payload([(100, "2.1.17"), (300, "2.1.18"), (200, "2.1.16")])
        self.assertEqual(academy.project_game_version(payload), "2.1.18")
        with self.assertRaises(RoneError):
            academy.project_game_version(_version_payload([(100, "")]))

    def test_text_strips_upstream_markup(self):
        # The Academy feed wraps highlighted words in <font> tags and separates stat
        # lines with <br>; the app renders these fields as plain Text, so the producer
        # must ship plain text (the refreshed bundle carried 65 <font> tags).
        self.assertEqual(academy._text('<font color="ffe63c">Blessing</font>: Accumulate 1000 Gold'),
                         "Blessing: Accumulate 1000 Gold")
        self.assertEqual(academy._text("+40 Movement Speed<br>"), "+40 Movement Speed")
        self.assertEqual(academy._text("word1<br>word2"), "word1 word2")
        self.assertEqual(academy._text("word1<br/>word2"), "word1 word2")
        self.assertEqual(academy._text("Swift: +10% movement speed"), "Swift: +10% movement speed")
        self.assertEqual(academy._text('<font color="A4AAC7">During the first 5 minutes</font> &amp; more\n  lines'),
                         "During the first 5 minutes & more lines")
        self.assertEqual(academy._text(None), "")
        self.assertEqual(academy._text(42), "")
        self.assertEqual(academy._text("  spaced   out  "), "spaced out")

    def test_equipment_passives_and_stats_are_plain_text(self):
        equipment = academy.project_equipment(
            _envelope([_equipment(10002, "Bud of Hope")]),
            _envelope([_equipment(10002, "Bud of Hope",
                                  tips="+40 Movement Speed<br>+10 Mana Regen",
                                  skills=('<font color="ffe63c">Swift</font>: +10% movement speed',))]),
        )
        entry = equipment[0]
        self.assertEqual(entry["stats"], ["+40 Movement Speed", "+10 Mana Regen"])
        self.assertEqual(entry["passives"], ["Swift: +10% movement speed"])

    def test_split_stat_tips(self):
        self.assertEqual(academy.split_stat_tips("+40 Movement Speed+10 Mana Regen"),
                         ["+40 Movement Speed", "+10 Mana Regen"])
        self.assertEqual(academy.split_stat_tips("+40 Movement Speed +10 Mana Regen"),
                         ["+40 Movement Speed", "+10 Mana Regen"])
        self.assertEqual(academy.split_stat_tips("+30 Magic Power+5% CD Reduction+15 Attack"),
                         ["+30 Magic Power", "+5% CD Reduction", "+15 Attack"])
        self.assertEqual(academy.split_stat_tips("+40 Movement Speed"), ["+40 Movement Speed"])
        self.assertEqual(academy.split_stat_tips("Berserk"), ["Berserk"])
        self.assertEqual(academy.split_stat_tips("  "), [])
        self.assertEqual(academy.split_stat_tips(None), [])

    def test_equipment_merges_both_feeds_with_expanded_fields(self):
        equipment = academy.project_equipment(
            _envelope([_equipment(10002, "Bud of Hope"), _equipment(1002, "Leather Jerkin")]),
            _envelope([
                _equipment(10002, "Bud of Hope", tips="+40 Movement Speed+10 Mana Regen",
                           skills=("Swift: +10% movement speed", "\n: "), equiptype="5", typename="Roam"),
                _equipment(3573, "Demon Boots - Favor", tips="+40 Movement Speed", equiptype="5",
                           typename="Roam", target="10002"),
            ]),
        )
        self.assertEqual([entry["id"] for entry in equipment], [1002, 3573, 10002])
        by_id = {entry["id"]: entry for entry in equipment}
        self.assertEqual(by_id[10002]["name"], "Bud of Hope")
        self.assertEqual(by_id[10002]["stats"], ["+40 Movement Speed", "+10 Mana Regen"])
        self.assertEqual(by_id[10002]["passives"], ["Swift: +10% movement speed"])
        self.assertEqual(by_id[10002]["type"], "5")
        self.assertEqual(by_id[10002]["typeName"], "Roam")
        # `targetequipid` is a semicolon-delimited builds-INTO list (checked
        # against the curated trees): 3573 upgrades into 10002 here, so the
        # derived reverse edge points 10002 back at 3573.
        self.assertEqual(by_id[3573]["buildsIntoIds"], [10002])
        self.assertEqual(by_id[3573]["buildsFromIds"], [])
        self.assertEqual(by_id[3573]["buildsFromId"], 0)
        self.assertEqual(by_id[10002]["buildsIntoIds"], [])
        self.assertEqual(by_id[10002]["buildsFromIds"], [3573])
        self.assertEqual(by_id[10002]["buildsFromId"], 3573)
        # A catalogue-only entry is still usable as a name lookup.
        self.assertEqual(by_id[1002]["name"], "Leather Jerkin")
        self.assertEqual(by_id[1002]["stats"], [])
        self.assertEqual(by_id[1002]["typeName"], "")
        for entry in equipment:
            self.assertEqual(set(entry), {"id", "name", "type", "typeName", "stats", "passives",
                                          "buildsIntoIds", "buildsFromIds", "buildsFromId", "catalogId"})
            self.assertEqual(entry["catalogId"], 0)

    def test_equipment_splits_multi_target_lists_and_reverses_them(self):
        equipment = academy.project_equipment(
            _envelope([]),
            _envelope([
                _equipment(1513, "Roaming Boots - Favor", target="3513;3523;3573"),
                _equipment(3573, "Demon Boots - Favor"),
                _equipment(3523, "Demon Boots - Encourage"),
                _equipment(3513, "Demon Boots - Conceal"),
            ]),
        )
        by_id = {entry["id"]: entry for entry in equipment}
        self.assertEqual(by_id[1513]["buildsIntoIds"], [3513, 3523, 3573])
        self.assertEqual(by_id[1513]["buildsFromIds"], [])
        self.assertEqual(by_id[3573]["buildsFromIds"], [1513])
        self.assertEqual(by_id[3573]["buildsFromId"], 1513)

    def test_equipment_joins_the_item_catalogue_by_name(self):
        equipment = academy.project_equipment(
            _envelope([]),
            _envelope([
                _equipment(3015, "Athena's Shield"),
                _equipment(3573, "Demon Boots - Favor"),
            ]),
            # A stale join entry must lose against the verified override.
            catalog_item_ids={"athenashield": 9999},
        )
        by_id = {entry["id"]: entry for entry in equipment}
        self.assertEqual(by_id[3015]["catalogId"], 3015)
        self.assertEqual(by_id[3573]["catalogId"], 0)

    def test_equipment_rejects_nameless_entries(self):
        with self.assertRaises(RoneError):
            academy.project_equipment(_envelope([{"data": {"equipid": 7}}]), _envelope([]))
        with self.assertRaises(RoneError):
            academy.project_equipment(_envelope([]), _envelope([]))

    def test_equipment_non_digit_target_is_ignored(self):
        equipment = academy.project_equipment(_envelope([]), _envelope([_equipment(3573, "Boots", target="abc")]))
        self.assertEqual(equipment[0]["buildsIntoIds"], [])
        self.assertEqual(equipment[0]["buildsFromId"], 0)

    def test_hero_lanes_map_road_ids_and_skip_blanks(self):
        self.assertEqual(academy.project_hero_lanes(_envelope([_lane_record(("4",))])), [("jungle", "Jungle")])
        self.assertEqual(academy.project_hero_lanes(_envelope([_lane_record(("4", ""))])), [("jungle", "Jungle")])
        self.assertEqual(academy.project_hero_lanes(_envelope([_lane_record(("4", "4"))])), [("jungle", "Jungle")])
        self.assertEqual(academy.project_hero_lanes(_envelope([_lane_record(("1", "4"))])),
                         [("exp", "EXP Lane"), ("jungle", "Jungle")])
        self.assertEqual(academy.project_hero_lanes(_envelope([])), [])

    def test_builds_are_sorted_by_pick_rate_and_tagged_with_lane(self):
        payload = _builds_payload(4, (_build((1, 2, 3), 0.067, 0.534), _build((4, 5), 0.182, 0.523)))
        builds = academy.project_builds(payload, "Jungle")
        self.assertEqual([build["pickRate"] for build in builds], [0.182, 0.067])
        self.assertEqual(builds[0]["lane"], "Jungle")
        self.assertEqual(builds[0]["itemIds"], [4, 5])
        self.assertEqual(builds[0]["winRate"], 0.523)
        self.assertEqual(builds[0]["emblemId"], 20005)
        self.assertEqual(builds[0]["emblemName"], "Assassin")
        self.assertEqual(builds[0]["emblemAttributes"],
                         ["+14 Adaptive Penetration", "+10 Adaptive Attack", "+3% Movement Speed"])
        self.assertEqual(builds[0]["talentIds"], [111, 122, 131])
        self.assertEqual(builds[0]["spellId"], 20100)
        self.assertEqual(builds[0]["spellName"], "Flicker")
        self.assertEqual(academy.project_builds(_envelope([]), "jungle"), [])

    def test_builds_tolerate_missing_optional_fields(self):
        builds = academy.project_builds(_builds_payload(4, [{"equipid": [1]}]), "Mid")
        self.assertEqual(builds, [{
            "lane": "Mid", "itemIds": [1], "emblemId": 0, "emblemName": "", "emblemAttributes": [],
                                   "talentIds": [], "spellId": 0, "spellName": "", "pickRate": 0.0, "winRate": 0.0}])

    def test_builds_reject_malformed_rows(self):
        with self.assertRaises(RoneError):
            academy.project_builds(_envelope([{"data": {"build": "none"}}]), "jungle")
        with self.assertRaises(RoneError):
            academy.project_builds(_envelope([{"data": {"build": ["none"]}}]), "jungle")
        with self.assertRaises(RoneError):
            academy.project_builds(_envelope([{"data": {"build": [{"equipid": [0]}]}}]), "jungle")

    def test_duration_win_rate_sorts_buckets_and_keeps_open_end(self):
        payload = _timeline_payload([(20, None, 0.51), (10, 12, 0.50), (12, 14, 0.52)])
        projected = academy.project_duration_win_rate(payload)
        self.assertEqual(projected["durationTotalWinRate"], 0.5025)
        self.assertEqual([point["minutesFrom"] for point in projected["durationWinRate"]], [10, 12, 20])
        self.assertEqual(projected["durationWinRate"][0], {"minutesFrom": 10, "minutesTo": 12, "winRate": 0.50})
        self.assertIsNone(projected["durationWinRate"][-1]["minutesTo"])
        self.assertIsNone(academy.project_duration_win_rate(_envelope([])))

    def test_duration_win_rate_rejects_missing_series(self):
        with self.assertRaises(RoneError):
            academy.project_duration_win_rate(_envelope([{"data": {"total_win_rate": 0.5}}]))
        with self.assertRaises(RoneError):
            academy.project_duration_win_rate(
                _envelope([{"data": {"time_win_rate": [{"time_min": "10", "win_rate": 0.5}]}}])
            )

    def test_hero_titles_keyed_by_hero_id(self):
        titles = academy.project_hero_titles(_catalog_payload([(133, "Esper Assassin"), (1, "Miya")]))
        self.assertEqual(titles, {133: "Esper Assassin", 1: "Miya"})
        with self.assertRaises(RoneError):
            academy.project_hero_titles(_envelope([]))

    def test_records_reject_malformed_envelopes(self):
        with self.assertRaises(RoneError):
            academy._records({"data": None}, "/x")
        with self.assertRaises(RoneError):
            academy._records({"data": {"records": {}}}, "/x")
        self.assertEqual(academy._records({"data": {"records": ["junk", {"data": {}}]}}, "/x"), [{"data": {}}])


# --------------------------------------------------------------------------- #
# Stages (temporary paths only)
# --------------------------------------------------------------------------- #

class StageTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.source = StubSource()

    def _sidecar(self, name, heroes):
        path = self.root / name
        path.write_text(json.dumps({"version": "x", "updated": "2020-01-01", "heroes": heroes}), encoding="utf-8")
        return path

    def test_reference_stage_writes_a_complete_document(self):
        path = self.root / "academy" / "reference.json"
        self.assertEqual(academy.stage_reference(self.source, reference_path=path), 1)
        document = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(document["schemaVersion"], 1)
        self.assertEqual(document["gameVersion"], "2.1.18")
        self.assertEqual([spell["name"] for spell in document["spells"]], ["Flicker", "Vengeance"])
        self.assertEqual([talent["name"] for talent in document["talents"]], ["Weapons Master", "Swift"])
        self.assertEqual([role["name"] for role in document["roles"]], ["All", "Tank"])
        self.assertNotIn("ranks", document)  # the rank ladder was removed from the app on request
        self.assertIn("arena.rone.dev", document["attribution"])
        self.assertEqual(document["updated"], document["generatedAt"][:10])
        self.assertEqual(document["version"], "academy-" + document["updated"])
        self.assertEqual(document["provider"], "Rone Arena API")

    def test_reference_stage_dry_run_writes_nothing(self):
        path = self.root / "reference.json"
        self.assertEqual(academy.stage_reference(self.source, reference_path=path, dry_run=True), 0)
        self.assertFalse(path.exists())

    def test_equipment_stage_writes_merged_catalogue(self):
        path = self.root / "equipment.json"
        self.assertEqual(academy.stage_equipment(self.source, equipment_path=path), 1)
        document = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual([entry["id"] for entry in document["equipment"]], [3573, 10002])
        self.assertEqual(document["equipment"][0]["typeName"], "Roam")
        self.assertEqual(document["schemaVersion"], 1)
        self.assertEqual(academy.stage_equipment(self.source, equipment_path=path, dry_run=True), 0)

    def _heroes(self, path):
        return json.loads(path.read_text(encoding="utf-8"))["heroes"]

    def test_heroes_stage_seeds_a_new_sidecar_with_every_roster_hero(self):
        path = self.root / "academy.json"
        self.source.lane_by_hero[2] = _envelope([])  # hero 2 publishes no lanes
        self.source.lane_by_hero[3] = None  # hero 3 has no capture at all
        self.assertEqual(academy.stage_heroes(self.source, (1, 2, 3), academy_path=path), 1)
        heroes = self._heroes(path)
        self.assertEqual([hero["id"] for hero in heroes], [1, 2, 3])  # full roster, so install validation passes
        hero = heroes[0]
        self.assertEqual(hero["academyLanes"], ["Jungle"])
        self.assertEqual(len(hero["builds"]), 2)
        self.assertEqual(hero["builds"][0]["lane"], "Jungle")
        self.assertEqual([point["minutesFrom"] for point in hero["durationWinRate"]], [10, 12, 20])
        self.assertEqual(hero["durationLane"], "Jungle")
        self.assertEqual(hero["durationTotalWinRate"], 0.5025)
        self.assertEqual(heroes[1], {"id": 2})
        self.assertEqual(heroes[2], {"id": 3})
        document = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(document["version"], "academy-" + document["updated"])
        self.assertEqual(academy.ATTRIBUTION, document["attribution"])
        self.assertEqual(self.source.build_calls, [(1, "jungle")])
        self.assertEqual(self.source.timeline_calls, [(1, "jungle")])

    def test_heroes_stage_versions_a_fresh_sidecar_with_the_catalogue_patch(self):
        path = self.root / "stamped.json"
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=path, patch="2.2.23"), 1)
        stamped = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(stamped["version"], "2.2.23-academy-" + stamped["updated"])
        # An existing file keeps whatever version it was seeded with.
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=path, patch="9.9.9"), 0)
        self.assertEqual(json.loads(path.read_text(encoding="utf-8"))["version"], stamped["version"])

    def test_catalogue_patch_reads_the_roster_version_prefix(self):
        roster = self.root / "heroes.json"
        roster.write_text(json.dumps({"version": "2.2.23-tier-2026-11-23", "heroes": [{"id": 1}]}), encoding="utf-8")
        self.assertEqual(academy.catalogue_patch(roster), "2.2.23")
        roster.write_text(json.dumps({"heroes": [{"id": 1}]}), encoding="utf-8")
        self.assertEqual(academy.catalogue_patch(roster), "")

    def test_heroes_stage_fills_an_existing_sidecar_and_preserves_other_keys(self):
        path = self._sidecar("academy.json", [{"id": 1, "kept": True}, {"id": 2}])
        self.source.lane_by_hero[2] = None  # no data for hero 2: its record stays as it was
        self.assertEqual(academy.stage_heroes(self.source, (1, 2), academy_path=path), 1)
        document = json.loads(path.read_text(encoding="utf-8"))
        heroes = {hero["id"]: hero for hero in document["heroes"]}
        self.assertTrue(heroes[1]["kept"])
        self.assertEqual(heroes[1]["builds"][0]["lane"], "Jungle")
        self.assertEqual(heroes[2], {"id": 2})
        self.assertEqual(document["version"], "x")
        self.assertNotEqual(document["updated"], "2020-01-01")  # advanced by bump_updated

    def test_heroes_stage_tolerates_missing_build_or_timeline_captures(self):
        path = self.root / "academy.json"
        self.source.builds_by_hero[1] = None
        self.source.timeline_by_hero[1] = None
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=path), 1)
        hero = self._heroes(path)[0]
        self.assertEqual(hero["academyLanes"], ["Jungle"])
        self.assertEqual(hero["builds"], [])
        self.assertNotIn("durationWinRate", hero)

    def test_heroes_stage_dry_run_leaves_file_untouched(self):
        path = self._sidecar("academy.json", [{"id": 1}])
        before = path.read_bytes()
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=path, dry_run=True), 1)
        self.assertEqual(path.read_bytes(), before)
        absent = self.root / "absent.json"
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=absent, dry_run=True), 1)
        self.assertFalse(absent.exists())

    def test_heroes_stage_without_data_leaves_file_untouched(self):
        path = self._sidecar("academy.json", [{"id": 1}])
        before = path.read_bytes()
        self.source.lane_by_hero[1] = None
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=path), 0)
        self.assertEqual(path.read_bytes(), before)
        absent = self.root / "absent.json"
        self.assertEqual(academy.stage_heroes(self.source, (1,), academy_path=absent), 0)
        self.assertFalse(absent.exists())

    def test_audit_reports_roster_coverage_and_lane_mismatches(self):
        roster = self.root / "heroes.json"
        roster.write_text(json.dumps({"version": "c", "heroes": [
            {"id": 1, "name": "Miya", "lane": "Mid Lane"},
            {"id": 2, "name": "Tigreal", "lanes": ["Roam", "Jungle"]},
        ]}), encoding="utf-8")
        self.source.lane_by_hero[1] = _envelope([_lane_record(("4",))])  # Jungle vs Mid Lane
        self.source.lane_by_hero[2] = _envelope([_lane_record(("4",))])  # Jungle is listed
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            self.assertEqual(academy.stage_audit(self.source, roster), 0)
        report = json.loads(out.getvalue())
        self.assertEqual(report["roster"], {"catalogue": 2, "academyTitles": 3})
        self.assertEqual(report["heroesWithoutAcademyTitle"], [])
        self.assertEqual(report["academyHeroIdsNotInCatalogue"], [133])
        self.assertEqual(len(report["laneMismatches"]), 1)
        self.assertIn("hero 1", report["laneMismatches"][0])
        self.assertEqual(report["academyGameVersion"], "2.1.18")
        self.assertEqual(report["catalogueVersion"], "c")
        self.assertIn("arena.rone.dev", report["attribution"])


# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

class SourceTests(unittest.TestCase):
    def test_live_source_throttles_and_passes_base(self):
        calls, sleeps = [], []
        clock = iter([100.0, 100.0, 100.15, 100.15, 100.3, 100.3])

        def fetcher(path, params, *, base_url):
            calls.append((path, params, base_url))
            return [{"data": {"records": []}}]

        source = academy.LiveSource("https://example.test", clock=lambda: next(clock),
                                    sleeper=sleeps.append, fetcher=fetcher)
        source.spells()
        source.hero_builds(122, "jungle")
        source.hero_timeline(122, "jungle")
        self.assertEqual(calls, [
            ("/api/academy/spells", {}, "https://example.test"),
            ("/api/academy/heroes/122/builds", {"lane": "jungle"}, "https://example.test"),
            ("/api/academy/heroes/122/win-rate/timeline", {"lane": "jungle", "days": 7}, "https://example.test"),
        ])
        # Each later request began 0.15 s after the previous one and was padded to the 0.2 s floor.
        self.assertEqual(len(sleeps), 2)
        for slept in sleeps:
            self.assertAlmostEqual(slept, academy.MIN_REQUEST_INTERVAL_SECONDS - 0.15)

    def test_live_source_merges_every_page_of_a_paginated_collection(self):
        """Pages 2+ must not be dropped: the equipment feed is 184 rows over ~10 pages.

        Taking only the first page is what shipped a 24-row equipment table and a
        20-talent reference table, which left most build item ids unresolved.
        """
        pages = (
            {"code": 0, "data": {"total": 5, "records": [{"data": {"equipid": 1}}]}},
            {"code": 0, "data": {"total": 5, "records": [{"data": {"equipid": 2}}, {"data": {"equipid": 3}}]}},
            {"code": 0, "data": {"total": 5, "records": [{"data": {"equipid": 4}}, {"data": {"equipid": 5}}]}},
        )

        def fetcher(path, params, *, base_url):
            self.assertEqual(path, "/api/academy/equipment")
            return pages

        source = academy.LiveSource("https://example.test", clock=lambda: 0.0,
                                    sleeper=lambda _s: None, fetcher=fetcher)
        merged = source.equipment()

        self.assertEqual(
            [row["data"]["equipid"] for row in merged["data"]["records"]],
            [1, 2, 3, 4, 5],
        )
        self.assertEqual(merged["data"]["total"], 5)
        self.assertEqual(merged["code"], 0)

    def test_merge_pages_passes_a_single_page_through_unchanged(self):
        only = {"code": 0, "data": {"total": 1, "records": [{"data": {"equipid": 7}}]}}
        self.assertIs(academy.merge_pages((only,), "/api/academy/equipment"), only)

    def test_merge_pages_rejects_a_page_without_records(self):
        pages = (
            {"code": 0, "data": {"total": 2, "records": [{"data": {"equipid": 1}}]}},
            {"code": 0, "data": {"total": 2}},
        )
        with self.assertRaises(RoneError):
            academy.merge_pages(pages, "/api/academy/equipment")

    def test_captured_source_reads_named_files_and_fails_closed(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / "meta-version.json").write_text(json.dumps(_version_payload([(1, "9.9.9")])), encoding="utf-8")
            (directory / "hero-builds-122-jungle.json").write_text(json.dumps(_builds_payload(4, [])), encoding="utf-8")
            source = academy.CapturedSource(directory)
            self.assertEqual(source.meta_version()["data"]["records"][0]["data"]["game_version"], "9.9.9")
            self.assertEqual(source.hero_builds(122, "jungle")["data"]["records"][0]["data"]["real_road"], 4)
            with self.assertRaises(RoneError):
                source.spells()
            # A missing per-hero capture is "no data", not an error, so a partial set still builds.
            self.assertIsNone(source.hero_builds(999, "jungle"))
            self.assertIsNone(source.hero_timeline(122, "jungle"))


# --------------------------------------------------------------------------- #
# CLI
# --------------------------------------------------------------------------- #

class ScriptTests(unittest.TestCase):
    def test_missing_capture_exits_non_zero_without_writing(self):
        with tempfile.TemporaryDirectory() as tmp:
            assets = Path(tmp) / "assets"
            (assets / "catalog").mkdir(parents=True)
            (assets / "catalog" / "heroes.json").write_text(json.dumps({"heroes": [{"id": 1}]}), encoding="utf-8")
            with self.assertLogs(academy.LOGGER, level="ERROR") as logs:
                code = academy.run(stage="reference", input_dir=Path(tmp) / "captures",
                                   assets_dir=assets)
            self.assertEqual(code, 1)
            self.assertIn("aborted", logs.output[0])
            self.assertFalse((assets / "academy").exists())

    def test_captured_heroes_stage_seeds_the_sidecar_in_assets_dir(self):
        with tempfile.TemporaryDirectory() as tmp:
            assets = Path(tmp) / "assets"
            (assets / "catalog").mkdir(parents=True)
            (assets / "catalog" / "heroes.json").write_text(
                json.dumps({"heroes": [{"id": 1}, {"id": 2}]}), encoding="utf-8"
            )
            captures = Path(tmp) / "captures"
            captures.mkdir()
            (captures / "hero-lane-1.json").write_text(json.dumps(_envelope([_lane_record(("4",))])), encoding="utf-8")
            (captures / "hero-builds-1-jungle.json").write_text(
                json.dumps(_builds_payload(4, [_build((1, 2), 0.1, 0.52)])), encoding="utf-8")
            code = academy.run(stage="heroes", input_dir=captures, assets_dir=assets)
            self.assertEqual(code, 0)
            heroes = json.loads((assets / "heroes" / "academy.json").read_text(encoding="utf-8"))["heroes"]
            self.assertEqual([hero["id"] for hero in heroes], [1, 2])
            self.assertEqual(heroes[0]["builds"][0]["itemIds"], [1, 2])
            document = json.loads((assets / "heroes" / "academy.json").read_text(encoding="utf-8"))
            self.assertTrue(document["version"].startswith("academy-"))  # the stub roster has no version
            self.assertEqual(heroes[0]["builds"][0]["lane"], "Jungle")
            self.assertNotIn("builds", heroes[1])


class BuildpathProjectionTests(unittest.TestCase):
    """Live upgrade-graph -> catalogue buildpath contract (item-tree remediation)."""

    @classmethod
    def setUpClass(cls):
        source = academy.CapturedSource(academy.ROOT / "support" / "test" / "api")
        cls.catalog_items = academy._catalog_items(academy.CATALOG_ITEMS_PATH)
        cls.equipment = academy.project_equipment(
            source.equipment(), source.equipment_expanded(),
            catalog_item_ids=academy._catalog_item_ids(academy.CATALOG_ITEMS_PATH),
        )
        cls.prices = academy._catalog_prices(academy.PRICE_PATH)
        _doc, prior = academy.load_sidecar(academy.BUILDPATH_PATH, "items")
        cls.prior_rows = {int(r["id"]): r for r in prior}
        cls.updates = academy.project_buildpath_updates(
            cls.equipment, cls.catalog_items, cls.prices, cls.prior_rows,
        )

    def test_live_component_sets_replace_stale_curated_recipes(self):
        # Corrosion Scythe (1011): curated said Dagger + Vampire Mallet; live is Regular Spear + Swift Crossbow.
        self.assertEqual(
            [c["id"] for c in self.updates[1011]["buildComponents"]], [1107, 1111],
        )
        # Genius Wand (2003): curated had Boots (5101); live is Magic Wand + Exotic Veil.
        genius_ids = [c["id"] for c in self.updates[2003]["buildComponents"]]
        self.assertEqual(genius_ids, [2105, 2106])
        self.assertNotIn(5101, genius_ids)
        # Sky Piercer (1016): curated had removed Blade of Despair Fragment + Boots; live is Expert Gloves.
        self.assertEqual([c["id"] for c in self.updates[1016]["buildComponents"]], [6101])
        self.assertNotIn("Blade of Despair Fragment", self.updates[1016]["buildPath"])

    def test_former_dead_end_tier_two_items_gain_live_builds_into(self):
        self.assertEqual(self.updates[1107]["buildsInto"], [1002, 1005, 1011, 1012, 1015])
        self.assertEqual(self.updates[3110]["buildsInto"], [3002])
        self.assertEqual(self.updates[3109]["buildsInto"], [3003])
        self.assertEqual(self.updates[2110]["buildsInto"], [1008, 6001])

    def test_quantities_carry_forward_only_when_component_set_matches(self):
        # Blade of Despair -> Legion Sword x2 verified (both graphs name {1106}).
        self.assertEqual(
            self.updates[1001]["buildComponents"],
            [{"id": 1106, "quantity": 2, "quantityVerified": True}],
        )
        # Guardian Helmet changed from 2x Vitality Crystal to Ares Belt: old x2 must NOT carry over.
        self.assertEqual(
            self.updates[3008]["buildComponents"],
            [{"id": 3107, "quantity": 1, "quantityVerified": False}],
        )

    def test_cursed_helmet_override_drops_redundant_over_price_transitive_edge(self):
        cursed = self.updates[3012]
        self.assertEqual([c["id"] for c in cursed["buildComponents"]], [3103, 3107, 3108])
        # Without the reviewed override, upstream's transitive 1201 edge prices components
        # at 2020g > 1910g; project_buildpath_updates must refuse to write that recipe.
        academy.RECIPE_COMPONENT_OVERRIDES[3201] = (1201, 1203, 2201, 2202)
        try:
            with self.assertRaisesRegex(RoneError, "components cost 2020g > item price 1910g"):
                academy.project_buildpath_updates(self.equipment, self.catalog_items, self.prices, {})
        finally:
            academy.RECIPE_COMPONENT_OVERRIDES[3201] = (1203, 2201, 2202)

    def test_recipe_tiers_match_shop_chevrons(self):
        self.assertEqual(self.updates[1101]["recipeTier"], 1)  # Dagger
        self.assertEqual(self.updates[1106]["recipeTier"], 2)  # Legion Sword
        self.assertEqual(self.updates[5002]["recipeTier"], 2)  # Warrior Boots
        self.assertEqual(self.updates[1001]["recipeTier"], 3)  # Blade of Despair
        self.assertEqual(self.updates[1016]["recipeTier"], 3)  # Sky Piercer (shallow but finished)
        self.assertEqual(self.updates[2006]["recipeTier"], 3)  # Winter Crown
        self.assertEqual(self.updates[9101]["recipeTier"], 0)  # Power Potion (consumable)
        self.assertEqual(self.updates[5201]["recipeTier"], 0)  # Lantern of Hope (special)
        self.assertEqual(self.updates[4106]["recipeTier"], 0)  # Retired blessing

    def test_rename_and_special_overrides_join_active_items(self):
        by_id = {int(e["id"]): e for e in self.equipment}
        self.assertEqual(by_id[2303]["catalogId"], 5004)   # Magic Boots -> Magic Shoes
        self.assertEqual(by_id[2308]["catalogId"], 5007)   # Demon Boots -> Demon Shoes
        self.assertEqual(by_id[3205]["catalogId"], 3015)   # Athena's Shield -> Valkyrie's Shield
        self.assertEqual(by_id[10001]["catalogId"], 5201)  # Lantern of Hope
        self.assertEqual(by_id[10000]["catalogId"], 5202)  # Shimmering Lantern

    def test_quantity_override_must_name_a_real_component(self):
        academy.RECIPE_QUANTITY_OVERRIDES[1004] = {1101: 2}  # Dagger is not a Malefic Roar component
        try:
            with self.assertRaisesRegex(RoneError, "non-components"):
                academy.project_buildpath_updates(self.equipment, self.catalog_items, self.prices, {})
        finally:
            academy.RECIPE_QUANTITY_OVERRIDES.clear()

    def test_stage_buildpath_writes_and_is_idempotent(self):
        class _EquipmentOnly:
            def __init__(self, inner):
                self.inner = inner

            def equipment(self):
                return self.inner.equipment()

            def equipment_expanded(self):
                return self.inner.equipment_expanded()

        source = _EquipmentOnly(academy.CapturedSource(academy.ROOT / "support" / "test" / "api"))
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / "buildpath.json"
            target.write_text(academy.BUILDPATH_PATH.read_text(encoding="utf-8"), encoding="utf-8")
            first = academy.stage_buildpath(
                source, buildpath_path=target, patch="2.2.23",
            )
            self.assertEqual(first, 0)  # bundled file already matches the captured live graph
            # Force one stale row so the stage repairs it, then converges on the second run.
            doc = json.loads(target.read_text(encoding="utf-8"))
            for row in doc["items"]:
                if row["id"] == 1011:
                    row["buildComponents"] = [{"id": 1101, "quantity": 1, "quantityVerified": False}]
            target.write_text(json.dumps(doc), encoding="utf-8")
            self.assertGreater(academy.stage_buildpath(source, buildpath_path=target, patch="2.2.23"), 0)
            self.assertEqual(academy.stage_buildpath(source, buildpath_path=target, patch="2.2.23"), 0)
            written = json.loads(target.read_text(encoding="utf-8"))
            self.assertEqual(written["version"].split("-")[0], "2.2.23")


class ReleasePipelineContractTests(unittest.TestCase):
    """Cross-layer contract for the release pipeline: release.yml must run every writing
    Academy stage (inside the merged ``update_datasets`` task — canvas §7 folded the
    per-stage checkboxes into one task) before the post-build validation and commit
    exactly the files the producer writes; DatasetStore.kt must list the same files so
    the app downloads what the pipeline commits. A gap in either silently drops a
    regenerated dataset."""

    WORKFLOW = academy.ROOT / ".github" / "workflows" / "release.yml"
    DATASET_STORE = academy.ROOT / "app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt"
    OUTPUT_PATHS = (academy.REFERENCE_PATH, academy.EQUIPMENT_PATH, academy.BUILDPATH_PATH, academy.ACADEMY_PATH)

    def relative_outputs(self):
        return sorted(path.relative_to(academy.ROOT).as_posix() for path in self.OUTPUT_PATHS)

    def test_workflow_runs_every_producer_script_before_validating_and_committing(self):
        """One script per step, in the order their outputs are read, then the gate.

        The workflow no longer spells the stage order out in a `--stage` loop: each producer
        owns its own sequence, so a step is one invocation and the order here is the order the
        datasets are read in.
        """
        text = self.WORKFLOW.read_text(encoding="utf-8")
        job = text[text.index("\n  assets:\n"):text.index("\n  ci:\n")]
        producers = (
            "support.scripts.datasets.build_hero_rankings",
            "support.scripts.datasets.build_hero_enrichment",
            "support.scripts.datasets.build_academy_assets",
            "support.scripts.datasets.build_image_assets",
        )
        validated = job.index("Validate bundled assets (after build)")
        positions = [job.index(f"python3 -m {script}") for script in producers]
        self.assertEqual(positions, sorted(positions), "producers run out of pipeline order")
        self.assertLess(positions[-1], validated)
        self.assertLess(validated, job.index("git add --"))
        # The stage selection lives in the scripts, not in the workflow.
        self.assertNotIn("--stage", job)
        self.assertEqual(job.count("python3 -m support.scripts.datasets."), len(producers))

    def test_workflow_declares_the_merged_dataset_task(self):
        # Academy (and image) updates are part of the merged update_datasets task; it is a
        # checkbox whose default is off — a bare dispatch builds, it does not fetch.
        text = self.WORKFLOW.read_text(encoding="utf-8")
        self.assertRegex(
            text, r"\n      update_datasets:\n(?:        .*\n)+?        default: false\n"
        )

    def test_workflow_commits_every_file_the_producer_writes(self):
        text = self.WORKFLOW.read_text(encoding="utf-8")
        staged: set[str] = set()
        for commit in re.finditer(r"git add -- (?P<paths>.*?)\n\s+if git diff --cached --quiet", text, re.S):
            staged.update(path.strip() for path in commit.group("paths").replace("\\\n", " ").split())
        expected = self.relative_outputs()
        self.assertEqual(sorted(staged & set(expected)), expected)
        # The media commit (canvas §6) stages the image families alongside the
        # item portraits and default hero wallpapers.
        self.assertIn("app/src/main/assets/icons", staged)
        self.assertIn("app/src/main/assets/items/portraits", staged)
        self.assertIn("app/src/main/assets/heroes/wallpapers", staged)
        # Staging is an allow-list: every staged path must exist in the bundled assets
        # so a typo cannot make the commit step fail (`git add` errors on missing
        # paths). icons/ and heroes/wallpapers/ are created on their first successful
        # image run (the commit step mkdir -p's them so `git add` never errors).
        for path in staged - {"app/src/main/assets/icons", "app/src/main/assets/heroes/wallpapers"}:
            self.assertTrue((academy.ROOT / path).exists(), path)

    def test_kotlin_manifest_downloads_every_file_the_producer_writes(self):
        # DatasetStore lists assets/-relative paths; the producer writes under assets/.
        text = self.DATASET_STORE.read_text(encoding="utf-8")
        for path in self.OUTPUT_PATHS:
            rel = path.relative_to(academy.ASSETS).as_posix()
            self.assertTrue(
                f'"{rel}"' in text,
                f'DatasetStore.kt must list "{rel}" (manifest, download, install validation)',
            )


if __name__ == "__main__":
    unittest.main()
