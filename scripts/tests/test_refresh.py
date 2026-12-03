#!/usr/bin/env python3
"""Tests for the refresh pipeline: the plan, the updater and the tier method.

Run them with the standard library only:

    python3 -m unittest discover -s scripts/tests -t scripts/tests -v

or, more simply:

    python3 scripts/tests/test_refresh.py

What they cover, in the order the pipeline fails:

  - the API shape: the envelope, the ids, the rate units, the coverage
  - the tier method: the bands, the floors, the sample gate, the damping
  - the atomic write and the rollback: a failed run must not touch the file
  - the plan: an unknown key, a field a task may not write, a missing check,
    and the attribution the data requires
"""
import copy
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
sys.path.insert(0, str(ROOT / "scripts"))

import refresh_plan  # noqa: E402
import tier_method  # noqa: E402
import update_hero_rates  # noqa: E402

ASSETS = ROOT / "app" / "src" / "main" / "assets"
PLAN_PATH = ROOT / "scripts" / "refresh.yml"
FIXTURES = HERE / "fixtures"

PARAMS = dict(tier_method.DEFAULT_PARAMS)


def envelope(records, total=None):
    """Build a response in the shape the service answers in."""
    return {
        "code": 0,
        "message": "OK",
        "data": {
            "records": [{"data": record} for record in records],
            "total": len(records) if total is None else total,
        },
        "traceID": None,
    }


def record(hero_id, name, win_rate, pick_rate, ban_rate):
    return {
        "main_hero": {"data": {"name": name}},
        "main_heroid": hero_id,
        "main_hero_win_rate": win_rate,
        "main_hero_appearance_rate": pick_rate,
        "main_hero_ban_rate": ban_rate,
    }


def load_fixture(name):
    return json.loads((FIXTURES / name).read_text(encoding="utf-8"))


# ---------------------------------------------------------------------------
# The API shape
# ---------------------------------------------------------------------------

class TestApiShape(unittest.TestCase):
    """A response that does not look like the documented one is refused."""

    def setUp(self):
        self.payload = load_fixture("rone_rank_response.json")
        self.data, records = update_hero_rates.read_envelope(self.payload)
        self.rates = update_hero_rates.read_records(records)

    def test_the_captured_response_has_the_documented_shape(self):
        self.assertEqual(self.payload["code"], 0)
        self.assertEqual(self.payload["data"]["total"], len(self.payload["data"]["records"]))
        self.assertEqual(len(self.rates), self.payload["data"]["total"])

    def test_every_rate_is_read_as_a_decimal(self):
        for hero_id, rates in self.rates.items():
            for key in ("winRate", "pickRate", "banRate"):
                self.assertGreaterEqual(rates[key], 0.0)
                self.assertLessEqual(rates[key], 1.0)

    def test_the_rates_are_not_converted_to_percentages(self):
        # The service reports 0.58589 for 58.589 %. A run that divided by 100
        # would corrupt every rate in the bundle.
        masha = self.rates[88]
        self.assertEqual(masha["winRate"], 0.58589)
        self.assertLess(masha["winRate"], 1.0)

    def test_the_hero_id_is_the_monton_id_not_the_channel_id(self):
        self.assertIn(88, self.rates)
        self.assertEqual(self.rates[88]["name"], "Masha")

    def test_an_error_code_is_refused(self):
        payload = copy.deepcopy(self.payload)
        payload["code"] = 400
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_envelope(payload)

    def test_a_missing_data_object_is_refused(self):
        payload = copy.deepcopy(self.payload)
        payload["data"] = None
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_envelope(payload)

    def test_an_empty_roster_is_refused(self):
        payload = envelope([])
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_envelope(payload)

    def test_a_record_without_a_hero_id_is_refused(self):
        broken = record(1, "Miya", 0.5, 0.02, 0.1)
        del broken["main_heroid"]
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_records([{"data": broken}])

    def test_a_duplicated_hero_id_is_refused(self):
        rows = [record(1, "Miya", 0.5, 0.02, 0.1),
                record(1, "Miya", 0.5, 0.02, 0.1)]
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_records(rows)

    def test_a_rate_outside_zero_to_one_is_refused(self):
        rows = [record(1, "Miya", 1.4, 0.02, 0.1)]
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_records(rows)

    def test_a_rate_that_is_not_a_number_is_refused(self):
        rows = [record(1, "Miya", "0.5", 0.02, 0.1)]
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.read_records(rows)

    def test_an_incomplete_roster_is_refused(self):
        roster = set(self.rates)
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.validate_coverage(self.rates, roster - {88})

    def test_an_unknown_hero_is_refused(self):
        roster = set(self.rates) - {88}
        with self.assertRaises(update_hero_rates.RunError):
            update_hero_rates.validate_coverage(self.rates, roster)


# ---------------------------------------------------------------------------
# The tier method
# ---------------------------------------------------------------------------

class TestTierMethod(unittest.TestCase):
    """The bands, the floors, the gate and the damping."""

    def build(self, count=100, seed=0):
        """A roster with a known spread of scores."""
        records = []
        for index in range(count):
            win = 0.60 - 0.0015 * index
            pick = 0.05
            ban = 0.05
            records.append({"id": index + 1, "winRate": win,
                            "pickRate": pick, "banRate": ban})
        return records

    def test_the_bands_split_the_roster_by_population(self):
        records = self.build(100)
        result = tier_method.compute(records, {}, PARAMS)
        counts = tier_method.counts(result["tiers"])
        self.assertEqual(counts["S+"], 10)
        self.assertEqual(counts["S"], 15)
        self.assertEqual(counts["A"], 30)
        self.assertEqual(counts["B"], 25)
        self.assertEqual(counts["C"], 20)

    def test_the_score_uses_the_ban_rate_as_reported(self):
        # score = 100 * shrunk win rate + 0.25 * 100 * ban rate. The ban rate
        # is the share of appearances that ended in a ban, and it is not
        # scaled by the appearance rate.
        records = [{"id": 1, "winRate": 0.50, "pickRate": 0.05, "banRate": 0.40},
                   {"id": 2, "winRate": 0.50, "pickRate": 0.05, "banRate": 0.00}]
        scored, _mean = tier_method.score_records(records, PARAMS)
        expected = 100 * scored[0]["winRateAdj"] + 0.25 * 100 * 0.40
        self.assertAlmostEqual(scored[0]["score"], expected, places=9)
        # The ban rate contributes exactly a quarter of its own size, and
        # nothing about the appearance rate scales it down.
        self.assertAlmostEqual(scored[0]["score"] - scored[1]["score"], 10.0, places=9)

    def test_a_rare_hero_with_a_high_ban_rate_is_not_demoted_by_its_rarity(self):
        rare = {"id": 1, "winRate": 0.50, "pickRate": 0.006, "banRate": 0.45}
        scored, _mean = tier_method.score_records([dict(rare)], PARAMS)
        self.assertGreater(scored[0]["score"], 60)

    def test_the_shrinkage_pulls_a_hero_toward_the_mean(self):
        records = [{"id": 1, "winRate": 0.80, "pickRate": 0.001, "banRate": 0.0},
                   {"id": 2, "winRate": 0.50, "pickRate": 0.10, "banRate": 0.0}]
        scored, mean = tier_method.score_records(records, PARAMS)
        self.assertLess(scored[0]["winRateAdj"], 0.80)
        self.assertGreater(scored[0]["winRateAdj"], mean)

    def test_a_hero_measured_at_the_prior_is_pulled_halfway_to_the_mean(self):
        # shrinkPriorAppearance is the appearance rate at which the win rate
        # is pulled halfway toward the roster mean.
        prior = PARAMS["shrinkPriorAppearance"]
        records = [{"id": 1, "winRate": 0.80, "pickRate": prior, "banRate": 0.0},
                   {"id": 2, "winRate": 0.50, "pickRate": 0.10, "banRate": 0.0}]
        scored, mean = tier_method.score_records(records, PARAMS)
        self.assertAlmostEqual(scored[0]["winRateAdj"],
                               (0.80 + mean) / 2, places=9)

    def test_the_floors_veto_a_tier_downward(self):
        # A roster where every hero scores below the S+ floor must show no
        # S+ at all, however the population is banded.
        records = [{"id": index + 1, "winRate": 0.50, "pickRate": 0.05,
                    "banRate": 0.0} for index in range(10)]
        result = tier_method.compute(records, {}, PARAMS)
        self.assertNotIn("S+", set(result["tiers"].values()))
        self.assertNotIn("S", set(result["tiers"].values()))

    def test_the_floors_never_promote_a_hero(self):
        # A hero with a great score but a tiny band still cannot be pushed
        # into a tier the floors do not allow.
        records = [{"id": 1, "winRate": 0.90, "pickRate": 0.05, "banRate": 0.0},
                   {"id": 2, "winRate": 0.10, "pickRate": 0.05, "banRate": 0.0}]
        result = tier_method.compute(records, {}, PARAMS)
        self.assertEqual(result["tiers"][2], "C")

    def test_the_gate_keeps_the_previous_tier_of_a_thin_sample(self):
        records = [{"id": 1, "winRate": 0.60, "pickRate": 0.001, "banRate": 0.0},
                   {"id": 2, "winRate": 0.55, "pickRate": 0.05, "banRate": 0.0},
                   {"id": 3, "winRate": 0.50, "pickRate": 0.05, "banRate": 0.0}]
        previous = {1: "S+", 2: "A", 3: "B"}
        result = tier_method.compute(records, previous, PARAMS)
        self.assertEqual(result["tiers"][1], "S+")
        self.assertIn(1, result["gated"])

    def test_the_gate_keeps_a_thin_sample_out_of_the_bands(self):
        # A thin hero with a huge score must not take an S+ slot away from
        # the heroes whose numbers are stable.
        records = [{"id": 1, "winRate": 0.99, "pickRate": 0.001, "banRate": 0.0}]
        records += [{"id": index + 2, "winRate": 0.60 - 0.001 * index,
                     "pickRate": 0.05, "banRate": 0.0} for index in range(20)]
        previous = {1: "C"}
        result = tier_method.compute(records, previous, PARAMS)
        self.assertEqual(result["tiers"][1], "C")
        # The gated hero takes no slot in the bands at all, so the hero with
        # the next best numbers gets the S+ the thin hero never had.
        self.assertNotIn(1, result["banded"])
        self.assertEqual(result["tiers"][2], "S+")

    def test_the_damping_holds_a_tier_change_that_misses_the_margin(self):
        params = dict(PARAMS)
        params["hysteresis"] = 5.0
        records = [{"id": index + 1, "winRate": 0.60 - 0.0015 * index,
                    "pickRate": 0.05, "banRate": 0.0} for index in range(20)]
        previous = {record["id"]: "A" for record in records}
        result = tier_method.compute(records, previous, params)
        # The hero the bands would promote has not cleared the cut-off by the
        # margin, so it keeps the tier it had.
        self.assertEqual(result["tiers"][1], "A")
        self.assertIn(1, result["held"])

    def test_the_damping_releases_a_change_that_clears_the_margin(self):
        params = dict(PARAMS)
        params["hysteresis"] = 0.0
        records = [{"id": index + 1, "winRate": 0.60 - 0.0015 * index,
                    "pickRate": 0.05, "banRate": 0.0} for index in range(20)]
        previous = {record["id"]: "A" for record in records}
        result = tier_method.compute(records, previous, params)
        self.assertEqual(result["tiers"][1], "S+")
        self.assertNotIn(1, result["held"])

    def test_a_higher_score_never_gets_a_worse_tier(self):
        records = self.build(120)
        result = tier_method.compute(records, {}, PARAMS)
        rows = sorted((record["score"], tier_method.TIER_RANK[result["tiers"][record["id"]]])
                      for record in result["records"])
        for earlier, later in zip(rows, rows[1:]):
            # A lower score must never carry a better tier.
            self.assertGreaterEqual(earlier[1], later[1])

    def test_a_broken_parameter_set_is_refused(self):
        for broken in ({"bands": {"S+": 0.5, "S": 0.2}},):
            with self.assertRaises(tier_method.TierError):
                tier_method.validate_params(broken)


# ---------------------------------------------------------------------------
# The atomic write and the rollback
# ---------------------------------------------------------------------------

class TestAtomicWrite(unittest.TestCase):
    """The bundle is never left half written, and a failed run changes nothing."""

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="mlbb-refresh-test-"))
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)

    def test_the_file_is_replaced_and_the_temporary_file_is_removed(self):
        target = self.tmp / "heroes.json"
        target.write_text('{"old": true}\n', encoding="utf-8")
        update_hero_rates.write_atomically({"new": True}, target)
        self.assertEqual(json.loads(target.read_text(encoding="utf-8")), {"new": True})
        self.assertFalse(target.with_suffix(".json.tmp").exists())
        self.assertEqual([p.name for p in self.tmp.iterdir()], ["heroes.json"])

    def test_a_failed_write_leaves_the_previous_file_untouched(self):
        target = self.tmp / "heroes.json"
        original = '{"heroes": [{"id": 1}]}\n'
        target.write_text(original, encoding="utf-8")

        class Unserializable(object):
            pass

        with self.assertRaises(TypeError):
            update_hero_rates.write_atomically({"bad": Unserializable()}, target)
        self.assertEqual(target.read_text(encoding="utf-8"), original)
        self.assertFalse(target.with_suffix(".json.tmp").exists())

    def test_a_run_against_a_broken_response_leaves_the_file_untouched(self):
        source = self.tmp / "heroes.json"
        original = json.loads((ASSETS / "heroes.json").read_text(encoding="utf-8"))
        source.write_text(json.dumps(original), encoding="utf-8")
        before = source.read_bytes()

        broken = self.tmp / "broken.json"
        broken.write_text(json.dumps(envelope([record(1, "Miya", 9.0, 0.02, 0.1)])),
                          encoding="utf-8")
        code = update_hero_rates.main([
            "--input", str(broken), "--heroes", str(source),
            "--plan", str(PLAN_PATH)])
        self.assertEqual(code, 1)
        self.assertEqual(source.read_bytes(), before)

    def test_a_run_that_cannot_cover_the_roster_leaves_the_file_untouched(self):
        source = self.tmp / "heroes.json"
        original = json.loads((ASSETS / "heroes.json").read_text(encoding="utf-8"))
        source.write_text(json.dumps(original), encoding="utf-8")
        before = source.read_bytes()

        partial = self.tmp / "partial.json"
        partial.write_text(json.dumps(envelope([record(1, "Miya", 0.5, 0.02, 0.1)])),
                           encoding="utf-8")
        code = update_hero_rates.main([
            "--input", str(partial), "--heroes", str(source),
            "--plan", str(PLAN_PATH)])
        self.assertEqual(code, 1)
        self.assertEqual(source.read_bytes(), before)


# ---------------------------------------------------------------------------
# A whole run, from the captured response to the written file
# ---------------------------------------------------------------------------

class TestRefreshRun(unittest.TestCase):
    """A run over the captured response writes a file that passes the checks."""

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp(prefix="mlbb-refresh-run-"))
        self.addCleanup(shutil.rmtree, self.tmp, ignore_errors=True)
        self.source = self.tmp / "heroes.json"
        self.source.write_text((ASSETS / "heroes.json").read_text(encoding="utf-8"),
                               encoding="utf-8")

    def test_a_run_writes_the_rates_the_tiers_and_the_provenance(self):
        code = update_hero_rates.main([
            "--input", str(FIXTURES / "rone_rank_response.json"),
            "--heroes", str(self.source), "--plan", str(PLAN_PATH)])
        self.assertEqual(code, 0)
        doc = json.loads(self.source.read_text(encoding="utf-8"))
        payload = load_fixture("rone_rank_response.json")
        expected = {record_["data"]["main_heroid"]: record_["data"]
                    for record_ in payload["data"]["records"]}
        for hero in doc["heroes"]:
            source = expected.get(hero["id"])
            self.assertIsNotNone(source)
            self.assertAlmostEqual(hero["winRate"], source["main_hero_win_rate"], places=5)
            self.assertAlmostEqual(hero["pickRate"], source["main_hero_appearance_rate"],
                                   places=5)
            self.assertAlmostEqual(hero["banRate"], source["main_hero_ban_rate"], places=5)
            self.assertEqual(hero["isMeta"], hero["tier"] == "S+")
        self.assertIn("dataVersion", doc["_meta"])
        self.assertIn("tierMethod", doc["_meta"])

    def test_a_check_run_writes_nothing(self):
        before = self.source.read_bytes()
        code = update_hero_rates.main([
            "--check", "--input", str(FIXTURES / "rone_rank_response.json"),
            "--heroes", str(self.source), "--plan", str(PLAN_PATH)])
        self.assertEqual(code, 0)
        self.assertEqual(self.source.read_bytes(), before)

    def test_a_change_of_dates_alone_is_not_a_change(self):
        # The weekly run must not publish a commit that only moves a date.
        doc = json.loads((ASSETS / "heroes.json").read_text(encoding="utf-8"))
        other = json.loads(json.dumps(doc))
        other["updated"] = "2026-01-01"
        other["version"] = "2.2.23-tier-2026-01-01"
        other["_meta"]["dataVersion"] = "2026-01-01T00:00:00Z"
        other["tierSnapshot"]["updated"] = "2026-01-01"
        other["source"] = other["source"].replace("2026-12-03", "2026-01-01")
        for hero in other["heroes"]:
            hero["tierUpdated"] = "2026-01-01"
        self.assertEqual(update_hero_rates.without_dates(doc),
                         update_hero_rates.without_dates(other))

    def test_the_content_of_a_hero_is_not_touched(self):
        before = json.loads((ASSETS / "heroes.json").read_text(encoding="utf-8"))
        update_hero_rates.main([
            "--input", str(FIXTURES / "rone_rank_response.json"),
            "--heroes", str(self.source), "--plan", str(PLAN_PATH)])
        after = json.loads(self.source.read_text(encoding="utf-8"))
        untouched = ("id", "name", "slug", "description", "lore", "skills",
                     "coreBuild", "portrait", "image", "stats", "tierLegacy",
                     "counters", "counteredBy", "synergies", "bestPartners",
                     "goodAgainst", "badAgainst", "goodWith")
        for old, new in zip(before["heroes"], after["heroes"]):
            for key in untouched:
                self.assertEqual(old.get(key), new.get(key),
                                 "%s changed on %s" % (key, old.get("name")))

    def test_a_second_run_does_not_duplicate_the_source_prose(self):
        # The rate sentence is replaced in place. A run that finds its own
        # sentence must replace it, not append a second copy of it.
        args = ["--input", str(FIXTURES / "rone_rank_response.json"),
                "--heroes", str(self.source), "--plan", str(PLAN_PATH)]
        update_hero_rates.main(args)
        first = json.loads(self.source.read_text(encoding="utf-8"))
        update_hero_rates.main(args)
        second = json.loads(self.source.read_text(encoding="utf-8"))
        self.assertEqual(first["source"], second["source"])
        self.assertEqual(second["source"].count("They shift daily"), 1)

    def test_a_second_run_that_changes_nothing_writes_nothing(self):
        args = ["--input", str(FIXTURES / "rone_rank_response.json"),
                "--heroes", str(self.source), "--plan", str(PLAN_PATH)]
        update_hero_rates.main(args)
        before = self.source.read_bytes()
        code = update_hero_rates.main(args + ["--only-if-changed"])
        self.assertEqual(code, 0)
        self.assertEqual(self.source.read_bytes(), before)

    def test_every_tier_in_the_bundle_follows_the_method(self):
        # The same rule the validator enforces: a hero's tier is either the
        # one the method produces, or one the file records as moved.
        doc = json.loads((ASSETS / "heroes.json").read_text(encoding="utf-8"))
        method = doc["_meta"]["tierMethod"]
        params = {
            "bands": method["bands"],
            "floors": method["floors"],
            "shrinkPriorAppearance": method["shrinkPriorAppearance"],
            "unstableAppearance": method["unstableAppearance"],
            "hysteresis": method["hysteresis"],
        }
        records = [{"id": hero["id"], "winRate": hero["winRate"],
                    "pickRate": hero["pickRate"], "banRate": hero["banRate"]}
                   for hero in doc["heroes"]]
        prepared = tier_method.prepare(records, params)
        moved = set(method["gated"]) | set(method["adjusted"])
        for hero in doc["heroes"]:
            expected = prepared["floored"].get(hero["id"])
            if hero["tier"] != expected:
                self.assertIn(hero["id"], moved,
                              "%s is %s where the method gives %s"
                              % (hero["name"], hero["tier"], expected))


# ---------------------------------------------------------------------------
# The plan
# ---------------------------------------------------------------------------

class TestPlan(unittest.TestCase):
    """The plan is the contract, and the contract is enforced."""

    def setUp(self):
        self.plan = refresh_plan.load_plan(PLAN_PATH)

    def check(self, plan):
        report = refresh_plan.Report()
        refresh_plan.validate_structure(plan, report)
        return report

    def test_the_shipped_plan_is_valid(self):
        report = self.check(self.plan)
        self.assertEqual(report.errors, [])

    def test_an_unknown_key_is_an_error(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["rates"]["typoed_key"] = True
        report = self.check(plan)
        self.assertTrue(any("typoed_key" in error for error in report.errors))

    def test_a_task_may_not_write_a_field_it_has_no_business_writing(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["rates"]["write"] = ["description"]
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_an_enabled_task_must_name_a_check(self):
        plan = copy.deepcopy(self.plan)
        del plan["datasets"]["heroes"]["tasks"]["rates"]["verify"]
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_rates_task_may_not_change_the_measurement_scope_silently(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["rates"]["params"]["days"] = 30
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_attribution_is_required(self):
        plan = copy.deepcopy(self.plan)
        del plan["attribution"]
        report = self.check(plan)
        self.assertTrue(any("attribution" in error for error in report.errors))

    def test_the_attribution_must_name_the_publisher(self):
        plan = copy.deepcopy(self.plan)
        plan["attribution"]["credit"] = "Data from somewhere."
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_bands_must_increase(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["tier"]["params"]["bands"] = {
            "S+": 0.30, "S": 0.25, "A": 0.55, "B": 0.80}
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_floors_must_decrease(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["tier"]["params"]["floors"] = {
            "S+": 50.0, "S": 53.0, "A": 50.5, "B": 48.0}
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_appearance_rates_must_be_rates(self):
        plan = copy.deepcopy(self.plan)
        plan["datasets"]["heroes"]["tasks"]["tier"]["params"]["unstableAppearance"] = 5
        report = self.check(plan)
        self.assertTrue(report.errors)

    def test_the_checks_run_against_the_bundled_assets(self):
        report = refresh_plan.Report()
        refresh_plan.run_checks(self.plan, report)
        self.assertEqual(report.errors, [])
        self.assertTrue(report.passed)


if __name__ == "__main__":
    unittest.main(verbosity=2)
