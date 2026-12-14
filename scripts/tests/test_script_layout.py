"""Guard the package layout, the single command line, and repository-relative resources.

The rule this file exists to protect: `scripts/` holds libraries and exactly one entry point,
`python3 -m scripts <command>`. No module may carry a `__main__` block or import `argparse`, because
a second command surface is how a flag drifts away from the workflows that use it.
"""

from __future__ import annotations

import argparse
import importlib
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

COMMANDS = [
    "build-academy-assets", "build-hero-enrichment", "build-hero-rankings", "build-image-assets",
    "ci-summary", "deploy-private-dataset", "fetch-api-testdata", "hardening-lanes",
    "mirror-release-assets", "probe-delivery", "probe-storage", "publish-private-dataset",
    "review", "sync-attribution", "sync-cdn-assets", "validate-assets",
]


def operational_modules() -> list[Path]:
    return sorted(
        path for path in (ROOT / "scripts").rglob("*.py")
        if "tests" not in path.parts and path.name not in {"__init__.py", "__main__.py"}
    )


class ScriptLayoutTests(unittest.TestCase):
    def test_root_contains_only_the_entry_point_and_package_marker(self):
        self.assertEqual(
            sorted(p.name for p in (ROOT / "scripts").glob("*.py")), ["__init__.py", "__main__.py"]
        )

    def test_group_packages_exist(self):
        for group in ("datasets", "delivery", "validation", "security", "ci", "probes", "legacy"):
            with self.subTest(group=group):
                self.assertTrue((ROOT / "scripts" / group / "__init__.py").is_file())

    def test_no_module_is_a_command_line(self):
        """The dispatcher is the only place that reads argv or defines a flag."""
        for path in operational_modules():
            source = path.read_text(encoding="utf-8")
            with self.subTest(module=path.relative_to(ROOT).as_posix()):
                self.assertNotIn(
                    'if __name__ == "__main__"', source,
                    "modules are libraries; run them through `python3 -m scripts <command>`",
                )
                self.assertNotIn(
                    "import argparse", source, "argument parsing belongs in scripts/__main__.py"
                )

    def test_resource_roots_still_point_to_the_repository(self):
        # Import only inert modules, never the live probes.
        for module in (
            "datasets.rone_client", "datasets.build_hero_rankings", "datasets.build_hero_enrichment",
            "datasets.build_academy_assets", "datasets.fetch_api_testdata", "datasets.sync_attribution",
            "delivery.sync_cdn_assets",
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

    def test_every_command_is_reachable_and_prints_usage(self):
        from scripts import __main__ as entry

        parser = entry.build_parser()
        declared = next(
            action for action in parser._actions if isinstance(action, argparse._SubParsersAction)
        ).choices
        self.assertEqual(sorted(declared), sorted(COMMANDS))
        for name in COMMANDS:
            with self.subTest(command=name):
                result = subprocess.run(
                    [sys.executable, "-m", "scripts", name, "--help"], cwd=ROOT,
                    capture_output=True, text=True, timeout=60,
                )
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn("usage:", result.stdout)

    def test_a_command_is_required(self):
        result = subprocess.run(
            [sys.executable, "-m", "scripts"], cwd=ROOT, capture_output=True, text=True, timeout=60
        )
        self.assertEqual(result.returncode, 2)
        self.assertIn("usage:", result.stderr)

    def test_dispatcher_choices_match_the_modules_that_define_them(self):
        """The dispatcher holds the choices so it can reject a wrong one without importing."""
        from scripts import __main__ as entry
        from scripts.ci import review
        from scripts.datasets import build_academy_assets, build_hero_enrichment, build_image_assets
        from scripts.probes import delivery_probes, storage_probes

        self.assertEqual(entry.ACADEMY_STAGES, build_academy_assets.STAGES)
        self.assertEqual(entry.ENRICHMENT_STAGES, build_hero_enrichment.STAGES)
        self.assertEqual(entry.IMAGE_STAGES, build_image_assets.STAGES)
        self.assertEqual(sorted(entry.STORAGE_PROBES), sorted(storage_probes.PROBES))
        self.assertEqual(sorted(entry.DELIVERY_PROBES), sorted(delivery_probes.PROBES))
        self.assertEqual(sorted(entry.CHECK_IDS), sorted(review.CHECKS))

    def test_top_level_help_has_no_side_effects(self):
        """`--help` lists commands without importing them: no validator run, no network, no writes."""
        result = subprocess.run(
            [sys.executable, "-m", "scripts", "--help"], cwd=ROOT,
            capture_output=True, text=True, timeout=60,
        )
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("validate-assets", result.stdout)
        # The asset validator prints one line per family; its absence proves nothing ran.
        self.assertNotIn("All checks passed", result.stdout + result.stderr)
        self.assertEqual(result.stderr, "")


if __name__ == "__main__":
    unittest.main()
