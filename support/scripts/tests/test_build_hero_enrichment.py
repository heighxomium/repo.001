#!/usr/bin/env python3
"""Offline tests for the Rone hero enrichment producer.

Fixtures are trimmed copies of real captured responses (hero 122, Nolan), so
the projections are checked against the service's actual nesting rather than
against an invented shape. No test touches the network.
"""
from __future__ import annotations

import contextlib
import io
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

if str(Path(__file__).resolve().parents[3]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from support.scripts.datasets import build_hero_enrichment as enrichment
from support.scripts.datasets.build_hero_enrichment import (
    CapturedSource,
    RoneError,
    _matchup_meta,
    project_combos,
    project_matchups,
    project_positions,
    project_roster,
    project_skills,
    project_trends,
    stage_detail,
    stage_matchups,
    stage_trends,
)

ASSETS = Path(__file__).resolve().parents[3] / "app/src/main/assets"
STAMP = "2026-12-05T21:22:08Z"
NOLAN_SKILLS = [
    {"name": "Dimensional Rift", "type": "Passive", "description": "Curated passive text."},
    {"name": "Expansion", "type": "Skill 1", "description": "Curated skill 1 text."},
    {"name": "Gauge", "type": "Skill 2", "description": "Curated skill 2 text."},
    {"name": "Fracture", "type": "Ultimate", "description": "Curated ultimate text."},
]


def detail_payload(hero_id: int = 122) -> dict[str, object]:
    """Trimmed `/api/heroes/{id}` response: one hero, four skills, relation prose."""
    return {
        "code": 0,
        "message": "OK",
        "data": {
            "records": [{
                "data": {
                    "hero_id": hero_id,
                    "hero": {"data": {
                        "heroid": hero_id,
                        "name": "Nolan",
                        "difficulty": "60",
                        "speciality": ["Chase", "Burst"],
                        "recommendlevel": ["3", "1", "2"],
                        "recommendlevellabel": "3-1-2",
                        "heroskilllist": [{"skilllistid": f"{hero_id}1", "skilllist": [
                            {"skillid": 12240, "skillname": "Dimensional Rift", "skilldesc": "Rifts pull enemies.",
                             "skillcd&cost": "", "skilltag": [{"tagid": 33, "tagname": "Damage"}]},
                            {"skillid": 12210, "skillname": "Expansion", "skilldesc": "Rectangular cut.",
                             "skillcd&cost": "CD: 2.5   Energy Cost: 25",
                             "skilltag": [{"tagid": 32, "tagname": "AOE"}]},
                            {"skillid": 12220, "skillname": "Gauge", "skilldesc": "Charge and slash.",
                             "skillcd&cost": "CD: 2.5   Energy Cost: 25",
                             "skilltag": [{"tagid": 81, "tagname": "Mobility"}]},
                            {"skillid": 12230, "skillname": "Fracture", "skilldesc": "Three slashes.",
                             "skillcd&cost": "CD: 21", "skilltag": [{"tagid": 31, "tagname": "Burst"}]},
                        ]}],
                    }},
                    "relation": {
                        "assist": {"desc": "Works with initiating tanks.", "target_hero_id": [6, 41, 0]},
                        "strong": {"desc": "Beats squishy heroes.", "target_hero_id": [60, 15, 0]},
                        "weak": {"desc": "Loses to bruisers.", "target_hero_id": [72, 117]},
                    },
                },
            }],
            "total": 1,
        },
        "traceID": None,
    }


def combos_payload(hero_id: int = 122) -> dict[str, object]:
    return {
        "code": 0,
        "data": {"records": [
            {
                "data": {
                    "hero_id": hero_id,
                    "title": "TEAMFIGHT COMBOS",
                    "desc": "Engage with skill 2, then ultimate.",
                    "skill_id": [
                        {"data": {"skillid": 12220}},
                        {"data": {"skillid": 12200}},
                        {"data": {"skillid": 12210}},
                        {"data": {"skillid": 12220}},
                        {"data": {"skillid": 12230}},
                    ],
                }
            },
            {
                "data": {
                    "hero_id": hero_id,
                    "title": "LANING COMBOS",
                    "desc": "Catch with skill 2, activate the rift.",
                    "skill_id": [
                        {"data": {"skillid": 12220}},
                        {"data": {"skillid": 12200}},
                        {"data": {"skillid": 12210}},
                        {"data": {"skillid": 12220}},
                        {"data": {"skillid": 12210}},
                    ],
                }
            },
        ], "total": 2},
    }


def pairing(camp_type: str, hero_id: int = 122) -> dict[str, object]:
    """Trimmed `/stats` (camp_type 1) or `/counters` (camp_type 0) response."""
    ally_rows = [
        {"heroid": 118, "increase_win_rate": 0.039315, "hero_win_rate": 0.511273},
        {"heroid": 101, "increase_win_rate": 0.023131, "hero_win_rate": 0.512915},
        {"heroid": 110, "increase_win_rate": 0.017991, "hero_win_rate": 0.439749},
        {"heroid": 125, "increase_win_rate": 0.017774, "hero_win_rate": 0.495277},
        {"heroid": 81, "increase_win_rate": 0.015805, "hero_win_rate": 0.471561},
    ]
    ally_worst = [
        {"heroid": 69, "increase_win_rate": -0.164405},
        {"heroid": 84, "increase_win_rate": -0.138353},
        {"heroid": 21, "increase_win_rate": -0.121675},
        {"heroid": 3, "increase_win_rate": -0.093459},
        {"heroid": 30, "increase_win_rate": -0.089395},
    ]
    beaten = [
        {"heroid": 34, "increase_win_rate": 0.041764},
        {"heroid": 112, "increase_win_rate": 0.025478},
        {"heroid": 83, "increase_win_rate": 0.024444},
        {"heroid": 11, "increase_win_rate": 0.022846},
        {"heroid": 121, "increase_win_rate": 0.021795},
    ]
    loses_to = [
        {"heroid": 24, "increase_win_rate": -0.04112},
        {"heroid": 3, "increase_win_rate": -0.038912},
        {"heroid": 21, "increase_win_rate": -0.020241},
        {"heroid": 51, "increase_win_rate": -0.019302},
        {"heroid": 35, "increase_win_rate": -0.019278},
    ]
    data = {
        "bigrank": "101",
        "camp_type": camp_type,
        "main_hero": {"data": {"name": "Nolan"}},
        "main_hero_appearance_rate": 0.017945,
        "main_hero_ban_rate": 0.376807,
        "main_hero_win_rate": 0.502417,
        "main_heroid": hero_id,
        "match_type": "1",
        "sub_hero": ally_rows if camp_type == "1" else beaten,
        "sub_hero_last": ally_worst if camp_type == "1" else loses_to,
    }
    return {"code": 0, "data": {"records": [{"data": data}], "total": 1}}


def trends_payload(hero_id: int = 122) -> dict[str, object]:
    """Trimmed `/trends` response: newest first, as the service publishes it."""
    rows = [
        {"app_rate": 0.017945, "ban_rate": 0.376807, "date": "2026-12-04", "win_rate": 0.502417},
        {"app_rate": 0.017795, "ban_rate": 0.374442, "date": "2026-12-03", "win_rate": 0.502395},
        {"app_rate": 0.017831, "ban_rate": 0.365558, "date": "2026-11-28", "win_rate": 0.502366},
    ]
    return {"code": 0, "data": {"records": [{"data": {
        "bigrank": "101", "camp_type": "1", "main_heroid": hero_id, "match_type": "1", "win_rate": rows,
    }}], "total": 1}}


def positions_payload() -> dict[str, object]:
    return {"code": 0, "data": {"records": [
        {"id": 1, "data": {"hero_id": 122, "relation": {}, "hero": {"data": {
            "name": "Nolan",
            "roadsort": [{"data": {"road_sort_id": "4", "road_sort_title": "Jungle"}}],
            "sortid": [{"data": {"sort_id": "3", "sort_title": "assassin"}}],
        }}}},
        {"id": 2, "data": {"hero_id": 104, "relation": {}, "hero": {"data": {
            "name": "Gloo",
            "roadsort": [{"data": {"road_sort_title": "Roam"}}, {"data": {"road_sort_title": "Exp Lane"}}],
            "sortid": [{"data": {"sort_title": "tank"}}],
        }}}},
    ], "total": 2}}


def heroes_payload() -> dict[str, object]:
    return {"code": 0, "data": {"records": [
        {"data": {"hero_id": 122, "hero": {"data": {"name": "Nolan"}}}},
        {"data": {"hero_id": 999, "hero": {"data": {"name": "Brand New Hero"}}}},
    ], "total": 2}}


class FakeSource:
    """Canned responses for a single hero; stands in for the network."""

    def __init__(self) -> None:
        self.detail = detail_payload()
        self.combos = combos_payload()
        self.stats = pairing("1")
        self.counters = pairing("0")
        self.trends = trends_payload()
        self.requests = 0

    def hero_detail(self, hero_id: int) -> dict[str, object]:
        self.requests += 1
        return self.detail

    def hero_skill_combos(self, hero_id: int) -> dict[str, object]:
        self.requests += 1
        return self.combos

    def hero_stats(self, hero_id: int) -> dict[str, object]:
        self.requests += 1
        return self.stats

    def hero_counters(self, hero_id: int) -> dict[str, object]:
        self.requests += 1
        return self.counters

    def hero_trends(self, hero_id: int) -> dict[str, object]:
        self.requests += 1
        return self.trends

    def positions(self) -> dict[str, object]:
        return positions_payload()

    def heroes(self) -> dict[str, object]:
        return heroes_payload()


class SkillsProjectionTests(unittest.TestCase):
    def test_attaches_ids_cooldowns_tags_and_recommended_order(self) -> None:
        update = project_skills(detail_payload(), NOLAN_SKILLS)
        self.assertEqual(update["id"], 122)
        self.assertEqual(update["skillOrder"], [3, 1, 2])
        self.assertEqual([skill["skillId"] for skill in update["skills"]], [12240, 12210, 12220, 12230])
        self.assertEqual(update["skills"][1]["cdCost"], "CD: 2.5   Energy Cost: 25")
        self.assertEqual(update["skills"][2]["tags"], ["Mobility"])
        # Curated copy is preserved; only new keys are added.
        self.assertEqual(update["skills"][0]["description"], "Curated passive text.")

    def test_skips_a_hero_whose_skill_count_disagrees(self) -> None:
        self.assertIsNone(project_skills(detail_payload(), NOLAN_SKILLS[:3]))

    def test_an_unpublished_hero_is_skipped_not_an_error(self) -> None:
        """A hero the service does not publish yet must not fail the other 132."""
        self.assertIsNone(project_skills({"code": 0, "data": {"records": [], "total": 0}}, NOLAN_SKILLS))

    def test_rejects_a_payload_with_more_than_one_record(self) -> None:
        payload = detail_payload()
        payload["data"]["records"] = payload["data"]["records"] * 2
        payload["data"]["total"] = 2
        with self.assertRaisesRegex(RoneError, "exactly one record"):
            project_skills(payload, NOLAN_SKILLS)

    def test_an_unpublished_hero_keeps_its_existing_matchup_lists(self) -> None:
        empty = {"code": 0, "data": {"records": [], "total": 0}}
        self.assertIsNone(project_matchups(empty, pairing("0")))
        self.assertIsNone(project_matchups(pairing("1"), empty))
        self.assertIsNone(project_trends(empty))

    def test_an_unknown_skill_suffix_falls_back_to_declaration_order(self) -> None:
        payload = detail_payload()
        payload["data"]["records"][0]["data"]["hero"]["data"]["heroskilllist"][0]["skilllist"][0]["skillid"] = 12299
        update = project_skills(payload, NOLAN_SKILLS)
        self.assertIsNotNone(update)
        # One unmapped suffix disables the ordering hint for the whole kit (real
        # kits like 9550/12670/13380 need this); the upstream declaration order
        # is matched to the sidecar positionally instead.
        self.assertEqual(update["skills"][0]["skillId"], 12299)
        self.assertEqual(update["skillOrder"], [3, 1, 2])

    def test_empty_upstream_skilltag_preserves_existing_tags(self) -> None:
        payload = detail_payload()
        for skill in payload["data"]["records"][0]["data"]["hero"]["data"]["heroskilllist"][0]["skilllist"]:
            skill["skilltag"] = []
        existing = [dict(skill, tags=["Buff", "AOE"] if idx == 1 else []) for idx, skill in enumerate(NOLAN_SKILLS)]
        update = project_skills(payload, existing)
        self.assertIsNotNone(update)
        self.assertEqual(update["skills"][1]["tags"], ["Buff", "AOE"])
        self.assertEqual(update["skills"][0]["tags"], [])


class CombosProjectionTests(unittest.TestCase):
    def test_projects_titles_descriptions_and_skill_sequences(self) -> None:
        update = project_combos(combos_payload())
        self.assertEqual(update["id"], 122)
        self.assertEqual([combo["title"] for combo in update["combos"]], ["TEAMFIGHT COMBOS", "LANING COMBOS"])
        self.assertEqual(update["combos"][0]["skillIds"], [12220, 12200, 12210, 12220, 12230])
        self.assertIn("skill 2", update["combos"][1]["description"])

    def test_an_empty_combo_list_is_missing_data_not_an_error(self) -> None:
        self.assertIsNone(project_combos({"code": 0, "data": {"records": [], "total": 0}}))


class MatchupsProjectionTests(unittest.TestCase):
    def test_measured_direction_matches_the_shipped_snapshot(self) -> None:
        update = project_matchups(pairing("1"), pairing("0"))
        # Enemy table, positive delta: heroes Nolan beats (overlaps the old `counters`).
        self.assertEqual(update["counters"], [34, 112, 83, 11, 121])
        # Enemy table, negative delta: heroes that beat Nolan (overlaps `counteredBy`).
        self.assertEqual(update["counteredBy"], [24, 3, 21, 51, 35])
        # Ally table, positive delta: good partners, strongest first.
        self.assertEqual(update["synergies"], [118, 101, 110, 125, 81])
        # The alias list spellings (goodWith/bestPartners/goodAgainst/badAgainst)
        # are synthesised by Models.kt's loader from this trio — they are no
        # longer stored.

    def test_deltas_are_signed_fractions_keyed_by_hero_id(self) -> None:
        deltas = project_matchups(pairing("1"), pairing("0"))["winRateDelta"]
        # Published at RATE_DECIMALS (0.01 pp precision).
        self.assertEqual(deltas["34"], round(0.041764, 4))
        self.assertEqual(deltas["24"], round(-0.04112, 4))
        self.assertEqual(deltas["118"], round(0.039315, 4))
        self.assertTrue(all(abs(value) <= 1.0 for value in deltas.values()))

    def test_refuses_payloads_whose_camp_type_disagrees(self) -> None:
        with self.assertRaisesRegex(RoneError, "ally table"):
            project_matchups(pairing("0"), pairing("0"))
        with self.assertRaisesRegex(RoneError, "enemy table"):
            project_matchups(pairing("1"), pairing("1"))

    def test_refuses_payloads_for_different_heroes(self) -> None:
        with self.assertRaisesRegex(RoneError, "different heroes"):
            project_matchups(pairing("1", hero_id=122), pairing("0", hero_id=45))

    def test_refuses_a_missing_pairing_table(self) -> None:
        payload = pairing("0")
        payload["data"]["records"][0]["data"].pop("sub_hero_last")
        with self.assertRaisesRegex(RoneError, "sub_hero_last"):
            project_matchups(pairing("1"), payload)

    def test_provenance_lives_in_matchup_meta_not_rows(self) -> None:
        update = project_matchups(pairing("1"), pairing("0"))
        self.assertEqual(set(update), {"id", "counters", "counteredBy", "synergies", "winRateDelta"})
        meta = _matchup_meta("2026-12-05T21:22:08Z")["matchupMeta"]
        self.assertIn("Rone Arena API", meta["matchupDataSource"])
        self.assertEqual(meta["matchupDataRank"], "All ranks")
        self.assertEqual(meta["matchupDataRateUnits"], "fraction")
        self.assertEqual(meta["matchupDataUpdated"], "2026-12-05")
        self.assertTrue(meta["matchupDataSourceUrl"].endswith("/api/heroes/{id}/counters"))
        self.assertIn("arena.rone.dev", meta["matchupAttribution"])

    def test_filters_unknown_pairing_ids_before_slicing_and_deltas(self) -> None:
        known = {34, 112, 83, 11, 121, 3, 21, 51, 35, 118, 101, 110, 125, 81}
        stats_payload = pairing("1")
        counters_payload = pairing("0")
        counters_payload["data"]["records"][0]["data"]["sub_hero_last"].append(
            {"heroid": 134, "increase_win_rate": -0.09}
        )
        update = project_matchups(stats_payload, counters_payload, known_ids=known)
        self.assertNotIn(134, update["counteredBy"])
        self.assertNotIn("134", update["winRateDelta"])
        self.assertNotIn(24, update["counteredBy"])
        self.assertNotIn("24", update["winRateDelta"])
        self.assertEqual(update["counteredBy"], [3, 21, 51, 35])


class TrendsProjectionTests(unittest.TestCase):
    def test_sorts_ascending_and_derives_a_real_patch_trend(self) -> None:
        update = project_trends(trends_payload())
        self.assertEqual(update["id"], 122)
        self.assertEqual([point["date"] for point in update["trendDays"]],
                         ["2026-11-28", "2026-12-03", "2026-12-04"])
        # Series points publish at TREND_RATE_DECIMALS so the derived difference
        # (patchTrend) survives; both sides round the same way.
        self.assertEqual(update["patchTrend"], round(round(0.502417, 5) - round(0.502366, 5), 5))
        self.assertNotEqual(update["patchTrend"], 0.0)
        self.assertEqual(update["trendDays"][-1]["pickRate"], round(0.017945, 5))
        self.assertEqual(update["trendDays"][-1]["banRate"], round(0.376807, 5))

    def test_keeps_only_the_trailing_window(self) -> None:
        payload = trends_payload()
        rows = payload["data"]["records"][0]["data"]["win_rate"]
        for day in range(1, 9):
            rows.append({"date": f"2026-11-{day:02d}", "win_rate": 0.5, "app_rate": 0.01, "ban_rate": 0.1})
        update = project_trends(payload)
        self.assertEqual(len(update["trendDays"]), enrichment.TREND_WINDOW_DAYS)

    def test_rejects_duplicate_dates_and_percent_rates(self) -> None:
        payload = trends_payload()
        payload["data"]["records"][0]["data"]["win_rate"][1]["date"] = "2026-11-28"
        with self.assertRaisesRegex(RoneError, "duplicate dates"):
            project_trends(payload)
        payload = trends_payload()
        payload["data"]["records"][0]["data"]["win_rate"][0]["win_rate"] = 50.2
        with self.assertRaisesRegex(RoneError, "between 0 and 1"):
            project_trends(payload)


class AuditProjectionTests(unittest.TestCase):
    def test_positions_exposes_lane_and_role_labels(self) -> None:
        positions = project_positions(positions_payload())
        self.assertEqual(positions[122], {"lanes": ["Jungle"], "roles": ["assassin"]})
        self.assertEqual(positions[104]["lanes"], ["Roam", "Exp Lane"])

    def test_roster_maps_ids_to_names(self) -> None:
        self.assertEqual(project_roster(heroes_payload()), {122: "Nolan", 999: "Brand New Hero"})


class StageTests(unittest.TestCase):
    """Stages run against temp copies of the real sidecars, so the merge and
    the atomic write are exercised on the actual shipped documents."""

    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())
        for name, target in (("skills", enrichment.SKILLS_PATH), ("synergies", enrichment.SYNERGIES_PATH),
                             ("ranking", enrichment.RANKING_PATH)):
            copy = self.tmp / f"{name}.json"
            shutil.copyfile(target, copy)
            setattr(self, f"{name}_path", copy)

    def tearDown(self) -> None:
        shutil.rmtree(self.tmp, ignore_errors=True)

    @staticmethod
    def _record(document: dict, hero_id: int) -> dict:
        return next(record for record in document["heroes"] if record["id"] == hero_id)

    def test_detail_stage_adds_combos_and_skill_metadata_without_touching_other_keys(self) -> None:
        before = json.loads(self.skills_path.read_text(encoding="utf-8"))
        changed = stage_detail(FakeSource(), (122,), skills_path=self.skills_path)
        self.assertEqual(changed, 1)
        document = json.loads(self.skills_path.read_text(encoding="utf-8"))
        nolan = self._record(document, 122)
        self.assertEqual(len(nolan["combos"]), 2)
        self.assertEqual(nolan["skillOrder"], [3, 1, 2])
        self.assertIn("recommendedSpells", nolan, "existing keys must survive the overlay")
        self.assertTrue(all("skillId" in skill for skill in nolan["skills"]))
        # A hero outside the requested set is left exactly as the document had it — the
        # sidecar may be the unenriched seed or one a real `update_assets` run enriched.
        self.assertEqual(self._record(document, 1), self._record(before, 1))

    def test_matchups_stage_replaces_lists_and_normalizes_the_record(self) -> None:
        before = json.loads(self.synergies_path.read_text(encoding="utf-8"))
        stage_matchups(FakeSource(), (122,), synergies_path=self.synergies_path)
        document = json.loads(self.synergies_path.read_text(encoding="utf-8"))
        nolan = self._record(document, 122)
        self.assertEqual(nolan["counters"], [34, 112, 83, 11, 121])
        self.assertEqual(nolan["counteredBy"], [24, 3, 21, 51, 35])
        self.assertEqual(nolan["synergies"], [118, 101, 110, 125, 81])
        # Schema v2: the alias spellings, `legacyMatchup` and per-row provenance
        # are gone; provenance lives once in the document's `matchupMeta`.
        for key in ("goodAgainst", "badAgainst", "goodWith", "bestPartners", "legacyMatchup",
                    "matchupDataSource", "counteredBySource", "matchupDataSourceUrl", "matchupAttribution"):
            self.assertNotIn(key, nolan)
        self.assertEqual(set(nolan),
                         {"id", "counters", "counteredBy", "synergies", "winRateDelta", "countersReason"})
        meta = document["matchupMeta"]
        self.assertIn("Rone Arena API", meta["matchupDataSource"])
        self.assertIn("arena.rone.dev", meta["matchupAttribution"])
        # A hero outside the requested set keeps its measured lists; its row is
        # only normalized to the schema.
        self.assertEqual(self._record(document, 1)["counters"], self._record(before, 1)["counters"])
        self.assertNotIn("goodAgainst", self._record(document, 1))

    def test_trends_stage_writes_into_the_tier_snapshot_and_preserves_rankings(self) -> None:
        stage_trends(FakeSource(), (122,), ranking_path=self.ranking_path)
        document = json.loads(self.ranking_path.read_text(encoding="utf-8"))
        self.assertIn("rankings", document, "the generated rankings block must survive")
        self.assertIn("tierSnapshot", document)
        nolan = self._record(document, 122)
        self.assertEqual(len(nolan["trendDays"]), 3)
        self.assertNotEqual(nolan["patchTrend"], 0.0, "the placeholder must be replaced")
        # Provenance lives in the document's trendMeta/snapshotMeta blocks; the
        # stage stamps its own run date (date-only, like every `updated`).
        self.assertEqual(document["updated"], document["trendMeta"]["trendUpdated"])
        self.assertRegex(document["trendMeta"]["trendUpdated"], r"^\d{4}-\d{2}-\d{2}$")
        self.assertEqual(nolan.get("trendUpdated"), None)

    def test_dry_run_changes_nothing_on_disk(self) -> None:
        before = self.skills_path.read_text(encoding="utf-8")
        changed = stage_detail(FakeSource(), (122,), skills_path=self.skills_path, dry_run=True)
        self.assertEqual(changed, 1)
        self.assertEqual(self.skills_path.read_text(encoding="utf-8"), before)

    def test_a_stage_refuses_to_write_a_hero_the_sidecar_does_not_contain(self) -> None:
        before = self.skills_path.read_text(encoding="utf-8")
        with self.assertRaisesRegex(RoneError, "unknown hero ids"):
            stage_detail(FakeSource(), (999,), skills_path=self.skills_path)
        self.assertEqual(self.skills_path.read_text(encoding="utf-8"), before)

    def test_a_stage_that_changes_nothing_leaves_updated_alone(self) -> None:
        before = json.loads(self.skills_path.read_text(encoding="utf-8"))

        class RepeatSource(FakeSource):
            """Returns the sidecar's current state, so nothing changes."""

            def hero_detail(self, hero_id: int) -> dict[str, object]:
                return {"code": 0, "data": {"records": [], "total": 0}}

            def hero_skill_combos(self, hero_id: int) -> dict[str, object]:
                return {"code": 0, "data": {"records": [], "total": 0}}

        self.assertEqual(stage_detail(RepeatSource(), (122,), skills_path=self.skills_path), 0)
        self.assertEqual(json.loads(self.skills_path.read_text(encoding="utf-8")), before)

    def test_captured_source_reads_named_files_and_fails_loudly_when_missing(self) -> None:
        capture_dir = self.tmp / "captured"
        capture_dir.mkdir()
        (capture_dir / "detail-122.json").write_text(json.dumps(detail_payload()), encoding="utf-8")
        source = CapturedSource(capture_dir)
        self.assertEqual(source.hero_detail(122)["data"]["total"], 1)
        with self.assertRaisesRegex(RoneError, "no captured response"):
            source.hero_trends(122)


class CliTests(unittest.TestCase):
    """main() wiring: captured responses in, written sidecar out, exit codes."""

    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())
        self.assets = self.tmp / "assets"
        (self.assets / "catalog").mkdir(parents=True)
        (self.assets / "heroes").mkdir(parents=True)
        # A one-hero roster keeps every stage to a single request set.
        (self.assets / "catalog/heroes.json").write_text(
            json.dumps({"version": "2.2.23", "heroes": [{"id": 122, "name": "Nolan"}]}), encoding="utf-8")
        for name in ("skills", "synergies", "ranking"):
            shutil.copyfile(ASSETS / "heroes" / f"{name}.json", self.assets / "heroes" / f"{name}.json")
        self.captures = self.tmp / "captures"
        self.captures.mkdir()
        for name, payload in (
            ("detail-122", detail_payload()), ("skill-combos-122", combos_payload()),
            ("stats-122", pairing("1")), ("counters-122", pairing("0")),
            ("trends-122", trends_payload()), ("heroes", heroes_payload()),
            ("positions", positions_payload()),
        ):
            (self.captures / f"{name}.json").write_text(json.dumps(payload), encoding="utf-8")

    def tearDown(self) -> None:
        shutil.rmtree(self.tmp, ignore_errors=True)

    def _run(self, stage: str = "all", **kwargs) -> tuple[int, str]:
        stdout = io.StringIO()
        with contextlib.redirect_stdout(stdout):
            code = enrichment.run(stage=stage, **kwargs)
        return code, stdout.getvalue()

    def _from_captures(self, stage: str, **kwargs) -> tuple[int, str]:
        return self._run(stage, input_dir=self.captures, assets_dir=self.assets, **kwargs)

    def _record(self, name: str, hero_id: int = 122) -> dict:
        document = json.loads((self.assets / "heroes" / f"{name}.json").read_text(encoding="utf-8"))
        return next(record for record in document["heroes"] if record["id"] == hero_id)

    def test_every_stage_runs_offline_from_captured_responses(self) -> None:
        for stage in ("detail", "matchups", "trends"):
            with self.subTest(stage=stage):
                code, _ = self._from_captures(stage)
                self.assertEqual(code, 0)
        self.assertEqual(len(self._record("skills")["combos"]), 2)
        self.assertEqual(self._record("skills")["skillOrder"], [3, 1, 2])
        self.assertEqual(self._record("synergies")["counters"], [34, 112, 83, 11, 121])
        # Schema v2: per-row legacy blocks are gone; meta blocks carry provenance.
        self.assertNotIn("legacyMatchup", self._record("synergies"))
        self.assertIn(
            "matchupMeta",
            json.loads((self.assets / "heroes" / "synergies.json").read_text(encoding="utf-8")),
        )
        self.assertNotEqual(self._record("ranking")["patchTrend"], 0.0)

    def test_audit_reports_roster_findings_and_writes_nothing(self) -> None:
        before = {
            path.name: path.read_bytes()
            for path in (self.assets / "heroes").glob("*.json")
        }
        code, stdout = self._from_captures("audit")
        self.assertEqual(code, 0)
        report = json.loads(stdout)
        self.assertEqual(report["roster"], {"catalogue": 1, "upstream": 2})
        self.assertEqual(report["newUpstreamHeroIds"], [999])
        self.assertIn("arena.rone.dev", report["attribution"])
        self.assertEqual(
            {path.name: path.read_bytes() for path in (self.assets / "heroes").glob("*.json")}, before
        )

    def test_a_missing_capture_fails_with_a_non_zero_exit_code(self) -> None:
        empty = self.tmp / "empty-captures"
        empty.mkdir()
        code, _ = self._run("trends", input_dir=empty, assets_dir=self.assets)
        self.assertEqual(code, 1)

    def test_a_missing_capture_directory_is_a_failed_run_not_a_crash(self) -> None:
        # There is no "choose a source" flag any more: the script fetches, or replays a
        # capture directory it was given. A capture directory that does not exist is a
        # failed stage, reported as exit 1, not a usage error.
        code, _ = self._run("trends", input_dir=self.tmp / "nope", assets_dir=self.assets)
        self.assertEqual(code, 1)


if __name__ == "__main__":
    unittest.main()
