#!/usr/bin/env python3
"""Regression tests for validate_assets.py's cross-asset and guide-content checks."""
import ast
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
ASSET_SOURCE = ROOT / "app" / "src" / "main" / "assets"
STRINGS_XML_SOURCE = ROOT / "app" / "src" / "main" / "res" / "values" / "strings.xml"
VALIDATOR = ROOT / "support/scripts" / "validation" / "validate_assets.py"


class _ValidatorHarness(unittest.TestCase):
    """Copies the bundled assets to a temp dir and runs the validator against them."""

    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory(prefix="validate-assets-")
        self.addCleanup(self.temp_dir.cleanup)
        self.assets_dir = Path(self.temp_dir.name) / "assets"
        shutil.copytree(ASSET_SOURCE, self.assets_dir)

    def edit_json(self, rel, edit):
        # Edits target the physical split file that owns the field (mirrors the
        # per-concern layout under assets/ and DatasetStore.files in the app).
        path = self.assets_dir / rel
        data = json.loads(path.read_text(encoding="utf-8"))
        edit(data)
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    def read_json(self, rel):
        """The copy under test: the bundled bytes unless an `edit_json` changed them."""
        return json.loads((self.assets_dir / rel).read_text(encoding="utf-8"))

    def copy_strings_xml(self):
        """A mutable copy of the app's string resources, for the credit-block rules."""
        path = Path(self.temp_dir.name) / "strings.xml"
        path.write_text(STRINGS_XML_SOURCE.read_text(encoding="utf-8"), encoding="utf-8")
        return path

    def run_validator(self, strings_xml=None):
        # The script takes no flags: another tree is selected through the environment, which is
        # how the workflow's single invocation and this one run the same code.
        environment = dict(os.environ, MLBB_ASSETS_DIR=str(self.assets_dir))
        if strings_xml is not None:
            environment["MLBB_STRINGS_XML"] = str(strings_xml)
        command = [sys.executable, "-m", "support.scripts.validation.validate_assets"]
        return subprocess.run(command, cwd=ROOT, env=environment, check=False,
                              capture_output=True, text=True)

    def assert_passes(self, result):
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("All checks passed", result.stdout)
        return result


class ValidateAssetsBuildReferenceTests(_ValidatorHarness):
    def test_current_assets_pass(self):
        result = self.run_validator()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("All checks passed", result.stdout)

    def test_supported_legacy_build_encodings_pass(self):
        def edit(data):
            hero = data["heroes"][0]
            item_ids = hero["coreBuild"]
            # Mirrors the Kotlin loader's object, numeric, and numeric-string support.
            hero["coreBuild"] = [
                {"itemId": str(item_id)} if index % 3 == 0
                else str(item_id) if index % 3 == 1
                else float(item_id)
                for index, item_id in enumerate(item_ids)
            ]
            hero["coreItems"] = [str(item_id) for item_id in item_ids]

        self.edit_json("heroes/build.json", edit)
        result = self.run_validator()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("All checks passed", result.stdout)

    def test_numeric_string_item_graph_ids_pass(self):
        def edit(data):
            item = next(item for item in data["items"] if item.get("buildPathIds"))
            item["buildPathIds"] = [str(item_id) for item_id in item["buildPathIds"]]

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("All checks passed", result.stdout)

    def test_unverified_multi_quantity_component_is_rejected(self):
        def edit(data):
            row = next(r for r in data["items"] if r["id"] == 1001)
            row["buildComponents"] = [{"id": 1106, "quantity": 2, "quantityVerified": False}]

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("without quantityVerified=true", result.stdout)

    def test_asymmetric_builds_into_is_rejected(self):
        def edit(data):
            row = next(r for r in data["items"] if r["id"] == 1107)  # Regular Spear
            row["buildsInto"] = []

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("!= reverse of buildComponents", result.stdout)

    def test_over_price_recipe_is_rejected(self):
        def edit(data):
            row = next(r for r in data["items"] if r["id"] == 3012)  # Cursed Helmet 1910g
            row["buildComponents"].append({"id": 3101, "quantity": 1, "quantityVerified": False})
            row["buildPathIds"].append(3101)
            row["buildPath"].append("Vitality Crystal")
            next(r for r in data["items"] if r["id"] == 3101)["buildsInto"].append(3012)

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("components cost 2020g > item price 1910g", result.stdout)

    def test_unresolved_ghost_component_name_is_rejected(self):
        def edit(data):
            row = next(r for r in data["items"] if r["id"] == 1004)
            row["buildPath"].append("Pirate's Dagger")

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("unresolved component name", result.stdout)
        self.assertIn("Pirate's Dagger", result.stdout)

    def test_category_mismatch_against_academy_type_is_rejected(self):
        def edit(data):
            row = next(r for r in data["items"] if r["id"] == 4001)  # Fleeting Time is Magic
            row["category"] = "Roam"

        self.edit_json("catalog/items.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("category 'Roam' != Academy typeName 'Magic'", result.stdout)

    def test_malformed_numeric_string_is_rejected(self):
        self.edit_json(
            "heroes/build.json",
            lambda data: data["heroes"][0]["coreItems"].__setitem__(0, "1_002"),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("expected a positive integer or numeric string", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_roam_candidate_pool_must_match_hero_lane_labels(self):
        self.edit_json(
            "guides/roam/meta.json",
            lambda data: data["meta"]["hero_pool_rule"]["current_roam"].pop(),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("current_roam differs from heroes.json Roam lanes", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_roam_role_pick_must_have_roam_lane(self):
        def edit(data):
            data["heroes"][0]["name"] = "Miya"

        self.edit_json("guides/roam/crowd_control/profile.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("pick 'Miya' is not tagged Roam", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_roam_instruction_and_description_must_match(self):
        self.edit_json(
            "guides/roam/crowd_control/steps.json",
            lambda data: data["steps"][0].__setitem__("description", "stale copy"),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("role 'crowd_control' step #1 instruction/description differ", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_roam_blessing_effects_match_current_item_data(self):
        def edit(data):
            favor = next(blessing for blessing in data["blessings"] if blessing["id"] == "favor")
            favor["effect"] = "Every 10 seconds, restore 300 HP."

        self.edit_json("guides/roam/meta.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("blessing 'favor' effect missing current term 'every 15 seconds'", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_unknown_hero_build_item_fails_with_context(self):
        self.edit_json(
            "heroes/build.json",
            lambda data: data["heroes"][0]["coreBuild"].__setitem__(0, 999999),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("references unknown item ID 999999", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_misaligned_mirrors_fail_with_context(self):
        self.edit_json(
            "heroes/build.json",
            lambda data: data["heroes"][0]["coreItems"].__setitem__(0, 1009),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("coreBuild and coreItems differ", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_malformed_build_array_fails_without_crashing(self):
        self.edit_json(
            "heroes/build.json",
            lambda data: data["heroes"][0].__setitem__("coreBuild", "not-an-array"),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("coreBuild must be an array", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_unknown_item_build_graph_reference_fails(self):
        def edit(data):
            item = next(item for item in data["items"] if item.get("buildPathIds"))
            item["buildPathIds"][0] = 999999

        self.edit_json("items/buildpath.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("references unknown item ID 999999", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)


class ValidateAssetsRoneEnrichmentTests(_ValidatorHarness):
    """The optional Rone enrichment keys must be checked when present and
    ignored when absent, so a pre-enrichment generation still validates."""

    HERO = 1  # Miya: present in the catalogue, so every reference resolves.

    def setUp(self):
        # These tests model a *pre-enrichment* generation. The bundled assets are not
        # guaranteed to be one: the first real `update_assets` run (release.yml, 2026-12-05)
        # wrote measured winRateDelta maps and trend series for every hero, which broke
        # the "0 heroes with ..." assertions. Start from the state under test explicitly
        # instead of assuming the bundle is still unenriched.
        super().setUp()
        self.strip_enrichment()

    def strip_enrichment(self):
        """Remove every optional Rone enrichment key from the copied assets."""

        def strip_synergies(data):
            for record in data["heroes"]:
                record.pop("winRateDelta", None)

        def strip_skills(data):
            for record in data["heroes"]:
                record.pop("skillOrder", None)
                record.pop("combos", None)
                for skill in record.get("skills", []):
                    for key in ("skillId", "cdCost", "tags"):
                        skill.pop(key, None)

        def strip_trends(data):
            for row in data.get("heroes", []):
                row.pop("trendDays", None)

        self.edit_json("heroes/synergies.json", strip_synergies)
        self.edit_json("heroes/skills.json", strip_skills)
        self.edit_json("heroes/ranking.json", strip_trends)

    def enrich_synergies(self, mutate=None):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == self.HERO)
            # Canonical spellings only, which is what build_hero_enrichment.py writes: the
            # legacy list spellings are folded into these at load, and a record carrying
            # both is exactly what ValidateAssetsRelationSpellingTests fails.
            record.update({
                "counters": [3, 43],
                "counteredBy": [70],
                "synergies": [104, 39],
                "winRateDelta": {"3": 0.041764, "43": 0.025478, "70": -0.04112, "104": 0.039315, "39": 0.023131},
                "matchupDataSource": "Rone Arena API measured win-rate deltas",
            })
            if mutate:
                mutate(record)

        self.edit_json("heroes/synergies.json", edit)

    def enrich_skills(self, mutate=None):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == self.HERO)
            record["skillOrder"] = [1, 2, 3]
            for position, skill in enumerate(record["skills"], start=1):
                skill["skillId"] = position
                skill["cdCost"] = "CD: 2.5"
                skill["tags"] = ["Burst"]
            record["combos"] = [{"title": "LANING COMBOS", "description": "Trade with skill 1.", "skillIds": [2, 1]}]
            if mutate:
                mutate(record)

        self.edit_json("heroes/skills.json", edit)

    def enrich_trends(self, mutate=None):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == self.HERO)
            record["trendDays"] = [
                {"date": "2026-12-03", "winRate": 0.4951, "pickRate": 0.021, "banRate": 0.039},
                {"date": "2026-12-04", "winRate": 0.4955, "pickRate": 0.0212, "banRate": 0.0401},
            ]
            record["patchTrend"] = round(0.4955 - 0.4951, 6)
            if mutate:
                mutate(record)

        self.edit_json("heroes/ranking.json", edit)

    def test_unenriched_assets_report_zero_enrichment_and_pass(self):
        result = self.assert_passes(self.run_validator())
        self.assertIn("0 heroes with winRateDelta", result.stdout)
        self.assertIn("0 with trend series", result.stdout)

    def test_a_valid_enriched_generation_passes(self):
        self.enrich_synergies()
        self.enrich_skills()
        self.enrich_trends()
        result = self.assert_passes(self.run_validator())
        self.assertIn("1 heroes with winRateDelta", result.stdout)
        self.assertIn("1 heroes with combos", result.stdout)
        self.assertIn("1 heroes with skillOrder", result.stdout)
        self.assertIn("1 with trend series", result.stdout)

    def test_a_listed_matchup_without_a_delta_fails(self):
        self.enrich_synergies(lambda record: record["winRateDelta"].pop("43"))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("counters lists 43 but winRateDelta has no entry for it", result.stdout)
        self.assertNotIn("Traceback", result.stderr)

    def test_an_out_of_range_delta_fails(self):
        self.enrich_synergies(lambda record: record["winRateDelta"].update({"3": 1.5}))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("winRateDelta[3] is 1.5; expected a fraction between -1 and 1", result.stdout)

    def test_a_self_referential_delta_fails(self):
        self.enrich_synergies(lambda record: record["winRateDelta"].update({"1": 0.01}))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("self-link in winRateDelta", result.stdout)

    def test_a_combo_without_a_title_fails(self):
        self.enrich_skills(lambda record: record["combos"][0].update({"title": "  "}))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("combos[1] needs a non-empty title", result.stdout)

    def test_a_malformed_skill_order_fails(self):
        self.enrich_skills(lambda record: record.update({"skillOrder": [1, "2", 3]}))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("skillOrder must be an array of positive integers", result.stdout)

    def test_a_descending_trend_series_fails(self):
        self.enrich_trends(lambda record: record["trendDays"].reverse())
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("trendDays dates must be unique and ascending", result.stdout)

    def test_a_patch_trend_that_contradicts_its_series_fails(self):
        self.enrich_trends(lambda record: record.update({"patchTrend": 0.5}))
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("patchTrend 0.5 does not match its trend series (0.000400)", result.stdout)


class ValidateAssetsAcademyTests(_ValidatorHarness):
    """Academy datasets are optional in a generation but fully checked once present:
    envelope stamps, reference-table integrity, rank-band monotonicity, build references,
    duration-bucket monotonicity, and the closed sidecar key set."""

    def setUp(self):
        super().setUp()
        # The first hero the Academy endpoint measures builds AND a multi-bucket duration
        # series for. The captured seed had exactly one (122); a refreshed generation has
        # all 133. Choosing it from the data keeps the tests valid for both.
        academy = json.loads((self.assets_dir / "heroes" / "academy.json").read_text(encoding="utf-8"))
        self.HERO = next(
            record["id"]
            for record in academy["heroes"]
            if record.get("builds") and len(record.get("durationWinRate") or []) >= 2
        )

    def edit_academy_hero(self, mutate):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == self.HERO)
            mutate(record)

        self.edit_json("heroes/academy.json", edit)

    def test_current_assets_pass(self):
        self.assert_passes(self.run_validator())

    def test_a_missing_sidecar_listed_in_the_kotlin_manifest_fails(self):
        # DatasetStore.kt declares heroes/academy.json, so a generation without it would
        # fail install validation in the app; the release gate must fail first.
        (self.assets_dir / "heroes" / "academy.json").unlink()
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("in Kotlin but not on disk: ['heroes/academy.json']", result.stdout)
        self.assertNotIn("Traceback", result.stdout + result.stderr)

    def test_a_wrong_envelope_stamp_fails(self):
        def edit(data):
            data["version"] = "2.2.23-tier-2026-11-23"

        self.edit_json("academy/reference.json", edit)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1)
        self.assertIn("version must be stamped 'academy-<date>'", result.stdout)

    def test_a_stale_ranks_table_only_warns(self):
        # The rank ladder was removed from the app; a reference file that still carries it is
        # from an older producer run. The app never reads it, so this is a warning, not a failure.
        def edit(data):
            data["ranks"] = [
                {"division": 1, "name": "Warrior", "level": 1, "levelLabel": "III", "rankIdStart": 1, "rankIdEnd": 4}
            ]

        self.edit_json("academy/reference.json", edit)
        result = self.assert_passes(self.run_validator())
        self.assertIn("academy/reference.json still carries a 'ranks' table", result.stdout)

    def test_a_build_with_an_unknown_spell_and_emblem_fails(self):
        def mutate(record):
            record["builds"] = [
                {"lane": "Jungle", "itemIds": [3009], "emblemId": 99999, "talentIds": [], "spellId": 99999,
                 "pickRate": 0.1, "winRate": 0.5}
            ]

        self.edit_academy_hero(mutate)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1)
        self.assertIn("is not an Academy spell", result.stdout)
        self.assertIn("is not an Academy role/emblem", result.stdout)

    def test_an_out_of_range_build_win_rate_fails(self):
        def mutate(record):
            record["builds"][0]["winRate"] = 1.5

        self.edit_academy_hero(mutate)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1)
        self.assertIn("winRate must be a 0-1 fraction", result.stdout)

    def test_a_duration_bucket_out_of_order_fails(self):
        def mutate(record):
            record["durationWinRate"][1]["minutesFrom"] = record["durationWinRate"][0]["minutesFrom"]

        self.edit_academy_hero(mutate)
        self.assertIn("is not above the previous bucket", self.run_validator().stdout)

    def test_only_the_last_duration_bucket_may_be_open_ended(self):
        def mutate(record):
            record["durationWinRate"][0]["minutesTo"] = None

        self.edit_academy_hero(mutate)
        self.assertIn("only the last bucket may be open-ended", self.run_validator().stdout)

    def test_a_stray_sidecar_key_fails(self):
        def mutate(record):
            record["lanes"] = ["Jungle"]

        self.edit_academy_hero(mutate)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1)
        self.assertIn("has keys outside the academy contract ['lanes']", result.stdout)

    @staticmethod
    def unknown_build_item_count(stdout):
        """How many build item ids the validator reported as missing from the equipment table.

        The warning lists only the first eight ids, so the count is the comparable part.
        """
        match = re.search(r"heroes/academy\.json: (\d+) build item ids are not in", stdout)
        return int(match.group(1)) if match else 0

    def append_build_items(self, *item_ids):
        # Append rather than replace: replacing the hero's builds could drop ids that were
        # already unknown, which would make the before/after counts depend on the bundle.
        def mutate(record):
            record["builds"][0]["itemIds"] = list(record["builds"][0]["itemIds"]) + list(item_ids)

        self.edit_academy_hero(mutate)

    def test_a_build_item_missing_from_the_equipment_table_warns_but_passes(self):
        baseline = self.unknown_build_item_count(self.run_validator().stdout)
        self.append_build_items(999999)
        result = self.assert_passes(self.run_validator())
        self.assertIn("are not in the Academy equipment table", result.stdout)
        self.assertIn("never by catalogue id", result.stdout)
        self.assertEqual(baseline + 1, self.unknown_build_item_count(result.stdout))

    def test_a_build_item_the_equipment_table_knows_passes_silently(self):
        baseline = self.unknown_build_item_count(self.run_validator().stdout)
        # 3531 is a roam-boots variant in the bundled equipment table (and in the full
        # 184-row table), so its id resolves by published name and must not warn.
        self.append_build_items(3531, 10001)
        result = self.assert_passes(self.run_validator())
        self.assertEqual(baseline, self.unknown_build_item_count(result.stdout))

    def test_a_catalogue_only_build_item_id_warns(self):
        """The id spaces are separate: a catalogue id the equipment table lacks never resolves."""
        equipment = json.loads((self.assets_dir / "academy" / "equipment.json").read_text(encoding="utf-8"))
        catalogue_ids = {
            row["id"]
            for row in json.loads((self.assets_dir / "catalog" / "items.json").read_text(encoding="utf-8"))["items"]
        }
        academy_ids = {row["id"] for row in equipment["equipment"]}
        catalogue_only = sorted(catalogue_ids - academy_ids)
        if not catalogue_only:
            self.skipTest("the bundled equipment table covers every catalogue id")
        baseline = self.unknown_build_item_count(self.run_validator().stdout)
        self.append_build_items(catalogue_only[0])
        result = self.assert_passes(self.run_validator())
        self.assertEqual(baseline + 1, self.unknown_build_item_count(result.stdout))


class SkillKitTests(_ValidatorHarness):
    """The Skills card must ship every ability of the real kit.

    Four-ability heroes (Fredrinn, Yu Zhong, Sun, Zhask, Popol and Kupa) carry a
    Skill 3 between Skill 2 and the Ultimate; an earlier generation capped every
    hero at four entries, so those heroes only showed three actives in the app.
    """

    FOUR_ABILITY_KITS = {
        117: ["Crystalline Armor", "Piercing Strike", "Brave Assault", "Energy Eruption", "Appraiser's Wrath"],
        95: ["Cursing Touch", "Dragon Tail", "Soul Grip", "Furious Dive", "Black Dragon Form"],
        27: ["Simian God", "Endless Variety", "Swift Exchange", "Instantaneous Move", "Clone Techniques"],
        50: ["Decimation Summon", "Nightmaric Spawn", "Mind Eater", "Hive Clones", "Dominator's Descent"],
        94: ["We Are Friends", "Bite 'em, Kupa!", "Kupa, Help!", "Popol's Surprise", "We Are Angry!"],
    }

    def load_skills(self):
        return json.loads(
            (self.assets_dir / "heroes" / "skills.json").read_text(encoding="utf-8")
        )

    def test_four_ability_kits_ship_five_skill_entries(self):
        heroes = {record["id"]: record for record in self.load_skills()["heroes"]}
        for hero_id, expected_names in self.FOUR_ABILITY_KITS.items():
            skills = heroes[hero_id]["skills"]
            self.assertEqual(
                [skill["name"] for skill in skills], expected_names,
                f"hero {hero_id} skill names",
            )
            self.assertEqual(
                [skill["type"] for skill in skills],
                ["Passive", "Skill 1", "Skill 2", "Skill 3", "Ultimate"],
                f"hero {hero_id} skill types",
            )

    def test_every_hero_ships_a_full_kit(self):
        for record in self.load_skills()["heroes"]:
            self.assertGreaterEqual(
                len(record.get("skills") or []), 4,
                f"hero {record['id']} ships fewer than four skill entries",
            )

    def test_a_blank_skill_name_fails(self):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == 117)
            record["skills"][1]["name"] = " "

        self.edit_json("heroes/skills.json", edit)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("skills[2].name must be a non-empty string", result.stdout)
        self.assertNotIn("Traceback", result.stderr)

    def test_a_truncated_skill_list_fails(self):
        def edit(data):
            record = next(h for h in data["heroes"] if h["id"] == 117)
            record["skills"] = record["skills"][:3]

        self.edit_json("heroes/skills.json", edit)
        result = self.run_validator()
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn("skills has 3 entries; expected at least 4", result.stdout)
        self.assertNotIn("Traceback", result.stderr)


if __name__ == "__main__":
    unittest.main()


class ValidateAssetsRankingTierTests(_ValidatorHarness):
    """The tier vocabulary is canonical in build_hero_rankings.TIER_ORDER."""

    def test_published_vocabulary_passes(self):
        # Guard against the check being written so tightly that a legit future tier fails.
        self.assert_passes(self.run_validator())

    def test_tier_outside_vocabulary_is_rejected(self):
        def edit(data):
            data["heroes"][0]["tier"] = "B+"

        self.edit_json("heroes/ranking.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("tiers outside", result.stdout)
        self.assertIn("'B+'", result.stdout)

    def test_lowercase_tier_is_rejected(self):
        # HeroesScreen upper-cases for display, so "s" renders fine but is still a
        # producer bug worth catching at build time rather than in the UI.
        def edit(data):
            data["heroes"][0]["tier"] = "s"

        self.edit_json("heroes/ranking.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("tiers outside", result.stdout)


def _module_constant(path, name):
    """Read a module-level literal without executing the module (the validator is a script)."""
    tree = ast.parse(path.read_text(encoding="utf-8"))
    for node in tree.body:
        if isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name) and target.id == name:
                    return ast.literal_eval(node.value)
    raise AssertionError(f"{name} not found at module level in {path.name}")


class ValidateAssetsTierVocabularyIsPinnedTests(unittest.TestCase):
    """check_ranking.RANKING_TIERS and build_hero_rankings.TIER_ORDER must agree.

    Two hand-written copies of a vocabulary drift. This pins them so adding a tier to
    the producer without teaching the validator fails here instead of in production.
    (RANKING_TIERS lives with the ranking check family since the Batch 5 split of
    validate_assets.py; the constant is still read with `ast` from source.)
    """

    def test_validator_vocabulary_matches_producer(self):
        producer = _module_constant(ROOT / "support/scripts" / "datasets" / "build_hero_rankings.py", "TIER_ORDER")
        validator = _module_constant(ROOT / "support/scripts" / "validation" / "check_ranking.py", "RANKING_TIERS")
        self.assertEqual(tuple(producer), tuple(validator))

    def test_threshold_tiers_are_a_subset_of_the_vocabulary(self):
        # TIER_THRESHOLDS is the graded ladder; the last tier is the fallback, so the
        # ladder must be exactly the vocabulary minus that fallback, in order.
        producer_path = ROOT / "support/scripts" / "datasets" / "build_hero_rankings.py"
        order = _module_constant(producer_path, "TIER_ORDER")
        thresholds = _module_constant(producer_path, "TIER_THRESHOLDS")
        self.assertEqual(tuple(name for name, _ in thresholds), tuple(order[:-1]))
        self.assertEqual(order[-1], "C")


class ValidateAssetsImageManifestTests(_ValidatorHarness):
    """The image stage's provenance file must not break the dataset-manifest sync.

    Regression for the first live `update_datasets` run (Worker (Main) #47693006311):
    pre-flight passed on a checkout with no `icons/`, then `build_image_assets.py`
    wrote `icons/manifest.json`, and the post-build validation failed with "on disk
    but not in Kotlin: ['icons/manifest.json']" — because DatasetStore.allPaths lists
    only downloadable datasets, and this file is build-time provenance the app never
    reads. The failure was invisible until the image stage first succeeded.
    """

    def _write_manifest(self, families=None):
        path = self.assets_dir / "icons" / "manifest.json"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            json.dumps({"schemaVersion": 1, "updated": "2026-12-07",
                        "families": families or {}}),
            encoding="utf-8",
        )
        return path

    def test_manifest_alone_passes(self):
        # The harness copies the real bundled assets, which since the image stage
        # first succeeded include icons/*.webp. A manifest that claims nothing is
        # therefore only valid on a tree with no icons yet, so clear them first:
        # this test is about the manifest envelope, not about orphan detection.
        shutil.rmtree(self.assets_dir / "icons", ignore_errors=True)
        # The harness also copies the bundled heroes/wallpapers; with no wallpapers
        # family in the fixture manifest they are hard orphans (check_presentation).
        shutil.rmtree(self.assets_dir / "heroes" / "wallpapers", ignore_errors=True)
        self._write_manifest()
        self.assert_passes(self.run_validator())

    def test_manifest_with_claimed_icons_passes(self):
        import hashlib

        # Start from an empty icons/ so the only icon present is the one this test
        # writes and claims. Without this the shipped 816 icons would all count as
        # unclaimed and the test would fail for a reason it is not asserting.
        shutil.rmtree(self.assets_dir / "icons", ignore_errors=True)
        # The harness also copies the bundled heroes/wallpapers; with no wallpapers
        # family in the fixture manifest they are hard orphans (check_presentation).
        shutil.rmtree(self.assets_dir / "heroes" / "wallpapers", ignore_errors=True)
        icon = self.assets_dir / "icons" / "skills" / "901.webp"
        icon.parent.mkdir(parents=True, exist_ok=True)
        blob = b"RIFF\x00\x00\x00\x00WEBPVP8 " + b"\x00" * 40
        icon.write_bytes(blob)
        self._write_manifest({"skills": {"icons/skills/901.webp": {
            "sha256": hashlib.sha256(blob).hexdigest(),
            "bytes": len(blob),
            "source": "https://example.invalid/skills/901.webp",
            "fetchedAt": "2026-12-07",
        }}})
        self.assert_passes(self.run_validator())

    def test_other_json_under_icons_still_fails(self):
        # The exemption is for one provenance file, not for the whole directory:
        # a forgotten dataset there would otherwise slip into the updater unchecked.
        self._write_manifest()
        (self.assets_dir / "icons" / "skills-index.json").write_text("{}", encoding="utf-8")
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("unexpected JSON under assets/icons/", result.stdout)

    def test_manifest_integrity_drift_still_fails(self):
        import hashlib

        icon = self.assets_dir / "icons" / "spells" / "902.webp"
        icon.parent.mkdir(parents=True, exist_ok=True)
        icon.write_bytes(b"RIFF\x00\x00\x00\x00WEBPVP8 " + b"\x01" * 40)
        self._write_manifest({"spells": {"icons/spells/902.webp": {
            "sha256": hashlib.sha256(b"different").hexdigest(),
            "bytes": 48,
            "source": "https://example.invalid/spells/902.webp",
            "fetchedAt": "2026-12-07",
        }}})
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("sha256 drifted", result.stdout)


class ValidateAssetsProviderCreditTests(_ValidatorHarness):
    """The credit Rone's terms require is single-source: rone_assets -> producers -> assets."""

    def test_current_assets_pass_and_report_the_credit_check(self):
        result = self.assert_passes(self.run_validator())
        self.assertIn("provider credit:", result.stdout)

    def test_a_superseded_credit_in_a_generated_field_fails(self):
        from support.scripts.datasets.rone_assets import LEGACY_RONE_ATTRIBUTIONS

        self.edit_json("academy/reference.json", lambda data: data.update(attribution=LEGACY_RONE_ATTRIBUTIONS[0]))
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("academy/reference.json :: attribution names Rone but is not the required credit sentence",
                      result.stdout)

    def test_an_invented_rone_credit_fails(self):
        self.edit_json("academy/reference.json", lambda data: data.update(attribution="Rone Arena API provided this"))
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("is not the required credit sentence", result.stdout)

    def test_a_superseded_sentence_under_any_key_fails(self):
        """The CDN mirror republishes whole files, so a stale sentence anywhere is shipped."""
        from support.scripts.datasets.rone_assets import LEGACY_RONE_ATTRIBUTIONS

        self.edit_json(
            "heroes/synergies.json",
            lambda data: data.setdefault("matchupMeta", {}).setdefault("notes", []).append(LEGACY_RONE_ATTRIBUTIONS[0]),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("superseded provider credit(s) remain", result.stdout)

    def test_another_providers_credit_in_an_attribution_field_is_left_alone(self):
        """Only a field that names Rone is held to Rone's sentence: the wiki credit is a
        different obligation (support/docs/main/links.md §4) and must not be overwritten."""
        self.edit_json(
            "catalog/heroes.json",
            lambda data: data.update(wikiAttribution="Source: Mobile Legends Wiki (Fandom), CC BY-SA"),
        )
        self.assert_passes(self.run_validator())

    def test_the_apps_consolidated_credit_block_passes(self):
        """The real strings.xml: one block in Settings names the providers, nothing else does."""
        result = self.assert_passes(self.run_validator(strings_xml=self.copy_strings_xml()))
        self.assertIn("4 strings.xml resource(s) checked", result.stdout)

    def test_a_second_credit_outside_the_consolidated_block_fails(self):
        """Every screen links to the block instead of printing its own credit, so a stray
        resource naming the provider is a second, drifting copy of it (support/docs/main/links.md §4)."""
        strings_xml = self.copy_strings_xml()
        text = strings_xml.read_text(encoding="utf-8")
        stray = '    <string name="heroes_provenance_credit">Data from Rone Arena API.</string>\n'
        strings_xml.write_text(text.replace("</resources>", stray + "</resources>"), encoding="utf-8")

        result = self.run_validator(strings_xml=strings_xml)
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("names the provider outside the consolidated credit block", result.stdout)
        self.assertIn("heroes_provenance_credit", result.stdout)

    def test_a_drifting_consolidated_credit_fails(self):
        from support.scripts.datasets.rone_assets import RONE_ATTRIBUTION

        strings_xml = self.copy_strings_xml()
        text = strings_xml.read_text(encoding="utf-8")
        strings_xml.write_text(text.replace(RONE_ATTRIBUTION, "Data from Rone Arena API."), encoding="utf-8")

        result = self.run_validator(strings_xml=strings_xml)
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("settings_data_sources_credit must print the required provider credit verbatim", result.stdout)

    def test_a_credit_block_that_drops_a_source_or_the_link_label_fails(self):
        """Naming the provider is not enough: the block says what each source supplies, and the
        link that replaces every inline credit has to have a label."""
        strings_xml = self.copy_strings_xml()
        text = strings_xml.read_text(encoding="utf-8")
        strings_xml.write_text(
            text.replace("MLBBDex", "a tier site").replace(' name="api_source_link"', ' name="renamed_link"'),
            encoding="utf-8",
        )

        result = self.run_validator(strings_xml=strings_xml)
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("settings_data_sources_other lost a required source: 'MLBBDex'", result.stdout)
        self.assertIn("missing api_source_link", result.stdout)

    def test_a_non_attribution_field_is_not_read_as_a_credit(self):
        self.edit_json("academy/reference.json", lambda data: data.update(source="Rone Arena API /api/academy/spells"))
        self.assert_passes(self.run_validator())


class ValidateAssetsGuideSharedFactsTests(_ValidatorHarness):
    """Objective timers, the Turtle cap and the battle-spell table are map facts, not lane
    facts: the overlay reads them per lane, so a drift changes the tracker by role. Four
    lanes carried a pre-audit Turtle cap of 3 against Roam's audited 4 until 2026-12-09."""

    def test_the_bundled_lanes_agree(self):
        result = self.assert_passes(self.run_validator())
        self.assertIn("guide shared facts: 4 block(s) identical across 5 lanes", result.stdout)

    def test_drifting_lane_agnostic_prose_fails(self):
        """`meta.how_to_use` describes the step schema, not the lane: all four re-aligned
        lanes had their own paraphrase of it until 2026-12-09."""
        self.edit_json(
            "guides/mid/meta.json",
            lambda data: data["meta"].update(how_to_use="Follow the steps and use the timer."),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("guide meta.how_to_use disagrees across lanes", result.stdout)
        self.assertIn("mid", result.stdout)

    def test_a_drifting_turtle_cap_fails_and_names_the_fields(self):
        self.edit_json(
            "guides/exp/meta.json",
            lambda data: data["meta"]["objective_timers"]["turtle"].update(max_per_game=3),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("guide meta.objective_timers disagrees across lanes", result.stdout)
        self.assertIn("turtle.max_per_game", result.stdout)

    def test_a_drifting_objectives_block_fails(self):
        self.edit_json("guides/mid/meta.json", lambda data: data["objectives"]["turtle"].update(max_count=3))
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("guide objectives disagrees across lanes", result.stdout)

    def test_a_drifting_spell_cooldown_fails(self):
        self.edit_json(
            "guides/gold/meta.json",
            lambda data: data["battle_spells"]["spells"][0].update(cooldown_seconds=110),
        )
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("guide battle_spells disagrees across lanes", result.stdout)

    def test_a_lane_specific_block_is_not_compared(self):
        """Global rules and mechanics are per-lane by design; only shared facts are pinned."""
        self.edit_json(
            "guides/jungle/meta.json",
            lambda data: data["meta"]["global_rules"].append("Ward the river entrance on the way to a gank."),
        )
        self.assert_passes(self.run_validator())


class ValidateAssetsRelationSpellingTests(_ValidatorHarness):
    """One relation, one spelling. The app folds a legacy spelling into the canonical
    field at load, so a file that carries both is redundancy at best — and when the two
    disagree, which one the player sees depends on the loader's key preference."""

    def _hero_row_with_counters(self, data):
        row = next(r for r in data["heroes"] if r.get("counters"))
        return row

    def test_an_identical_second_spelling_fails(self):
        def edit(data):
            row = self._hero_row_with_counters(data)
            row["goodAgainst"] = list(row["counters"])

        self.edit_json("heroes/synergies.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("store one relation twice under two spellings", result.stdout)

    def test_disagreeing_spellings_warn_without_failing(self):
        """Choosing between them needs the source, so the validator reports rather than guesses."""
        def edit(data):
            row = self._hero_row_with_counters(data)
            row["goodAgainst"] = [next(i for i in row["counters"])] if len(row["counters"]) > 1 else []

        self.edit_json("heroes/synergies.json", edit)
        result = self.assert_passes(self.run_validator())
        self.assertIn("relation spellings disagree", result.stdout)

    def test_an_item_relation_id_in_neither_catalogue_fails(self):
        def edit(data):
            data["items"][0]["goodAgainst"] = [999999]

        self.edit_json("items/matchup.json", edit)
        result = self.run_validator()
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn("has ids in neither catalogue", result.stdout)

    def test_an_item_relation_key_in_the_wrong_id_space_is_reported(self):
        """This is how 23 items' counter lists went unread: `counters` held hero ids, the
        loader preferred the empty `goodAgainst`, and every id dropped at resolve time."""
        def edit(data):
            row = next(r for r in data["items"] if r.get("goodAgainst"))
            row["counters"] = [60, 31]  # hero ids under an item-scoped key

        self.edit_json("items/matchup.json", edit)
        result = self.assert_passes(self.run_validator())
        self.assertIn("relation key id space", result.stdout)
        self.assertIn("holds hero ids", result.stdout)

    def test_a_legacy_only_generation_still_validates(self):
        """The rule is about storing one relation twice, not about which spelling a
        generation uses: the loader folds a legacy-only file into the canonical fields."""
        def edit(data):
            row = self._hero_row_with_counters(data)
            row["goodAgainst"] = row.pop("counters")

        self.edit_json("heroes/synergies.json", edit)
        result = self.assert_passes(self.run_validator())
        self.assertIn("0 redundant", result.stdout)

    def test_the_bundled_generation_carries_no_redundant_spelling(self):
        result = self.assert_passes(self.run_validator())
        self.assertIn("0 redundant", result.stdout)

    def test_the_bundled_generation_has_no_wrong_id_space_or_disagreeing_pair(self):
        """Repo state after the collapse. Five items (1015, 2004, 2006, 4002, 5003) had kept a
        legacy item-scoped `counters` list of *hero* ids that disagreed with `goodAgainstHeroes`.
        In the other 18 rows that carried hero ids, `counters` was byte-identical to
        `goodAgainstHeroes` (and to `worksAgainstHeroes`), which fixes the relation's direction;
        in all five of these, the two canonical spellings agreed with each other and disagreed
        with the legacy list, so the legacy list was an earlier vintage of the same relation,
        not a complementary one — and 5003's listed Tigreal (6), who the same row reports under
        `goodWithHeroes`. They were dropped rather than merged; the ids stay in git history."""
        result = self.assert_passes(self.run_validator())
        self.assertIn("0 redundant, 0 disagreeing, 0 wrong id space", result.stdout)

        rows = {row["id"]: row for row in self.read_json("items/matchup.json")["items"]}
        for item_id in (1015, 2004, 2006, 4002, 5003):
            self.assertNotIn("counters", rows[item_id])
        self.assertNotIn(6, rows[5003]["goodAgainstHeroes"])
        self.assertIn(6, rows[5003]["goodWithHeroes"])
