"""Guard the package layout: every script is a pipeline step, and nothing is a command line.

The rule this file exists to protect: `support/scripts/` has no dispatcher. A module that does work is a
*step* — it ends with `if __name__ == "__main__": raise SystemExit(run())` so a workflow can run it
as `python3 -m support.scripts.<group>.<module>`, and it takes its inputs from arguments-with-defaults and
environment variables instead of flags. A module that only offers helpers carries no guard, and is
listed below; adding one means choosing which of the two it is.
"""

from __future__ import annotations

import importlib
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SCRIPTS = ROOT / "support/scripts"
WORKFLOWS = ROOT / ".github/workflows"

GUARD = 'if __name__ == "__main__":\n    raise SystemExit(run())'

# Steps a workflow runs, by module path. Each must be callable as `python3 -m support.scripts.<path>`.
WORKFLOW_STEPS = (
    "validation.validate_assets",
    "datasets.build_hero_rankings",
    "datasets.build_hero_enrichment",
    "datasets.build_academy_assets",
    "datasets.build_image_assets",
    "delivery.deploy_private_dataset",
    "delivery.private_dataset_publish",
    "security.hardening_lanes",
    "security.asset_digests",
    "security.pin_signer",
    "ci.ci_summary",
    "ci.android_build_changes",
    "ci.pr_changes",
)

# Steps without a workflow call site: run by hand, still steps (guard, no flags).
MANUAL_STEPS = (
    "datasets.fetch_api_testdata",
    "datasets.sync_attribution",
    "datasets.reconcile_talent_recommendations",
    "delivery.dataset_retention_plan",
    # The public dataset mirror was retired on 2026-12-14 (support/docs/main/pipeline.md §4); the
    # script stays runnable by hand, and no workflow may call it again.
    "delivery.sync_cdn_assets",
    "probes.delivery_probes",
    "probes.storage_probes",
)

# Helper modules. No guard, no argv, imported by the steps above.
LIBRARIES = (
    "datasets.rone_client",
    "datasets.rone_assets",
    # build_academy_assets.py's family modules (Batch 5): config/constants, the three
    # pure-projector groups, the payload sources and the pipeline stages.
    "datasets.academy_config",
    "datasets.academy_equipment_projectors",
    "datasets.academy_hero_projectors",
    "datasets.academy_reference_projectors",
    "datasets.academy_sources",
    "datasets.academy_stages",
    # build_hero_enrichment.py's family modules (Batch 5): config/constants, the pure
    # projections, the payload sources and the writing stages.
    "datasets.enrichment_config",
    "datasets.enrichment_projections",
    "datasets.enrichment_stages",
    "datasets.image_bytes",
    "datasets.image_config",
    "datasets.image_download",
    "datasets.image_sources",
    "datasets.image_targets",
    "datasets.image_verification",
    "datasets.ranking_calc",
    "datasets.ranking_merge",
    "security.hardening_apk",
    "delivery.private_dataset_contract",
    "delivery.dataset_plan",
    "delivery.dataset_publish_core",
    "delivery.dataset_publisher",
    "delivery.dataset_upload",
    "probes.delivery_probe_config",
    "probes.delivery_probe_endpoint",
    "probes.delivery_probe_live",
    "probes.storage_probe_access",
    "probes.storage_probe_http",
    "probes.storage_probe_publisher",
    "probes.storage_probe_staging",
    "delivery.private_dataset_staging",
    "legacy.mirror_release_assets",
    # validate_assets.py's check families, split by contract (Batch 5): each runs its
    # module body as an import side effect, in the step's declared order.
    "validation.asset_check_state",
    "validation.check_academy",
    "validation.check_catalog",
    "validation.check_dataset_manifest",
    "validation.check_guides",
    "validation.check_patches",
    "validation.check_presentation",
    "validation.check_ranking",
    "validation.check_relations",
)


def operational_modules() -> list[Path]:
    return sorted(
        path for path in SCRIPTS.rglob("*.py")
        if "tests" not in path.parts and path.name != "__init__.py"
    )


def module_name(path: Path) -> str:
    return path.relative_to(SCRIPTS).with_suffix("").as_posix().replace("/", ".")


class ScriptLayoutTests(unittest.TestCase):
    def test_root_contains_only_the_package_marker(self):
        """There is no `python3 -m support.scripts <command>`: the dispatcher module is gone."""
        self.assertEqual(sorted(p.name for p in SCRIPTS.glob("*.py")), ["__init__.py"])
        self.assertFalse((SCRIPTS / "__main__.py").exists())

    def test_group_packages_exist(self):
        for group in ("datasets", "delivery", "validation", "security", "ci", "probes", "legacy"):
            with self.subTest(group=group):
                self.assertTrue((SCRIPTS / group / "__init__.py").is_file())

    def test_every_step_ends_in_the_step_guard(self):
        for name in (*WORKFLOW_STEPS, *MANUAL_STEPS):
            path = SCRIPTS / Path(name.replace(".", "/") + ".py")
            with self.subTest(step=name):
                self.assertTrue(path.is_file())
                source = path.read_text(encoding="utf-8")
                self.assertTrue(source.rstrip().endswith(GUARD), "a step must end with its guard")
                self.assertIn("\ndef run(", source, "a step exposes one entry point: run()")

    def test_no_module_parses_arguments(self):
        for path in operational_modules():
            source = path.read_text(encoding="utf-8")
            with self.subTest(module=path.relative_to(ROOT).as_posix()):
                self.assertNotIn("import argparse", source, "a step takes no flags")
                self.assertNotIn('if __name__ == "__main__"', source.replace(GUARD, ""), "the guard is the only one")

    def test_only_the_listed_modules_are_libraries(self):
        """A new module must be declared a step or a library; silence is not a third option."""
        steps = {*WORKFLOW_STEPS, *MANUAL_STEPS}
        for path in operational_modules():
            name = module_name(path)
            if name in steps or name in LIBRARIES:
                continue
            self.fail(f"{name} is neither a step nor a listed library")

    def test_the_workflows_call_their_steps_by_module_path(self):
        workflows = {path.name: path.read_text(encoding="utf-8") for path in WORKFLOWS.glob("*.yml")}
        haystack = "\n".join(workflows.values())
        for step in WORKFLOW_STEPS:
            with self.subTest(step=step):
                self.assertIn(f"python3 -m support.scripts.{step}", haystack)

    def test_no_workflow_uses_the_old_subcommand_form(self):
        for path in WORKFLOWS.glob("*.yml"):
            source = path.read_text(encoding="utf-8")
            with self.subTest(workflow=path.name):
                self.assertNotIn("python3 -m support.scripts ", source, "`scripts` has no subcommands")
                self.assertNotIn("python -m scripts ", source)
                self.assertNotIn("support/scripts/__main__", source)

    def test_the_package_is_not_runnable_as_a_command_line(self):
        result = subprocess.run(
            [sys.executable, "-m", "support/scripts"], cwd=ROOT, capture_output=True, text=True, timeout=60
        )
        self.assertNotEqual(result.returncode, 0)

    def test_resource_roots_still_point_to_the_repository(self):
        # Import only inert modules, never the live probes.
        for module in (
            "datasets.rone_client", "datasets.build_hero_rankings", "datasets.build_hero_enrichment",
            "datasets.build_academy_assets", "datasets.fetch_api_testdata", "datasets.sync_attribution",
            "delivery.sync_cdn_assets",
            "delivery.deploy_private_dataset", "security.hardening_lanes",
        ):
            with self.subTest(module=module):
                loaded = importlib.import_module(f"support.scripts.{module}")
                self.assertEqual(loaded.ROOT, ROOT)
        from support.scripts.delivery import private_dataset_contract as contract

        self.assertEqual(contract.CONTRACT_PATH, ROOT / "support/scripts/testdata/private-dataset/contract.json")
        self.assertTrue(contract.CONTRACT_PATH.is_file())
        self.assertTrue(contract.FIXTURE_ROOT.is_dir())
        self.assertTrue(contract.expected_bundled_paths())


if __name__ == "__main__":
    unittest.main()
