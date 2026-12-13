"""Guard package entry points and repository-relative resources after script grouping."""

from __future__ import annotations

import importlib
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ScriptLayoutTests(unittest.TestCase):
    def test_root_contains_no_operational_python_scripts(self):
        self.assertEqual(sorted(p.name for p in (ROOT / "scripts").glob("*.py")), ["__init__.py"])

    def test_group_packages_exist(self):
        for group in ("datasets", "delivery", "validation", "security", "ci", "probes", "legacy"):
            with self.subTest(group=group):
                self.assertTrue((ROOT / "scripts" / group / "__init__.py").is_file())

    def test_resource_roots_still_point_to_the_repository(self):
        # Import only inert modules, never operational live probes or the legacy migration.
        for module in (
            "datasets.rone_client", "datasets.build_hero_rankings", "datasets.build_hero_enrichment",
            "datasets.build_academy_assets", "datasets.fetch_api_testdata", "datasets.sync_attribution",
            "delivery.sync_cdn_assets", "delivery.build_private_dataset_function",
            "delivery.deploy_private_dataset", "security.hardening_lanes",
        ):
            with self.subTest(module=module):
                loaded = importlib.import_module(f"scripts.{module}")
                self.assertEqual(loaded.ROOT, ROOT)
        from scripts.delivery import private_dataset_contract as contract

        self.assertEqual(contract.CONTRACT_PATH, ROOT / "scripts/testdata/private-dataset/contract.json")
        self.assertTrue(contract.CONTRACT_PATH.is_file())
        self.assertTrue(contract.FIXTURE_ROOT.is_dir())
        self.assertTrue(contract.expected_bundled_paths())

    def test_documented_cli_help_is_offline_and_exits_successfully(self):
        # These argparse CLIs parse --help before any fetch/publication/build operation.
        for module in (
            "datasets.build_hero_rankings", "datasets.build_hero_enrichment",
            "datasets.build_academy_assets", "datasets.build_image_assets",
            "datasets.fetch_api_testdata", "datasets.sync_attribution",
            "delivery.sync_cdn_assets", "delivery.publish_private_dataset",
            "security.hardening_lanes", "ci.ci_summary", "validation.validate_assets",
        ):
            with self.subTest(module=module):
                result = subprocess.run(
                    [sys.executable, "-m", f"scripts.{module}", "--help"], cwd=ROOT,
                    capture_output=True, text=True, timeout=20,
                )
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn("usage:", result.stdout)


if __name__ == "__main__":
    unittest.main()
