#!/usr/bin/env python3
"""Regression tests for validate_assets.py's cross-asset and guide-content checks."""
import json
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSET_SOURCE = ROOT / "app" / "src" / "main" / "assets"
VALIDATOR = ROOT / "scripts" / "validate_assets.py"


class ValidateAssetsBuildReferenceTests(unittest.TestCase):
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

    def run_validator(self):
        return subprocess.run(
            [sys.executable, str(VALIDATOR), "--assets-dir", str(self.assets_dir)],
            check=False,
            capture_output=True,
            text=True,
        )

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


if __name__ == "__main__":
    unittest.main()
