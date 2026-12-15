"""Offline tests for the `ci` job summary renderer (scripts/ci/ci_summary.py).

The renderer exists because artifact storage is exhausted on this repository, so it is
the only channel through which a run's test, lint and APK facts reach a reader. Two
properties matter most and are pinned here:

* it is honest about absence — a job that died before Gradle produced reports must say
  so rather than print a confident "0 failures";
* it can never decide the job's outcome — `main` returns 0 with nothing on disk, and a
  truncated XML file is skipped instead of raising.

The workflow wiring is pinned too, because the whole point is that the summary step
runs even when the build failed, that both Gradle jobs (`ci` and `build`) end with it,
and that it is now the only thing `build` reports: the artifact upload and its dispatch
input were removed on 2026-12-15.
"""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from support.scripts.ci import ci_summary as summary
from support.scripts.ci.ci_summary import (
    APK_DIR,
    LINT_REPORT,
    TEST_RESULTS,
    collect_apks,
    collect_lint,
    collect_test_results,
    human_size,
    render_markdown,
)

JUNIT_SUITE = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.mlbb.plus.ui.screens.HeroesListSectionsTest" tests="4" skipped="1"
           failures="1" errors="0" time="2.5">
  <testcase name="aRowShowsTheRate" classname="com.mlbb.plus.ui.screens.HeroesListSectionsTest" time="0.5"/>
  <testcase name="aSectionHeaderShowsTheBandLabelAndItsSize"
            classname="com.mlbb.plus.ui.screens.HeroesListSectionsTest" time="1.0">
    <failure message="Failed: assertExists." type="java.lang.AssertionError">stack</failure>
  </testcase>
  <testcase name="anIgnoredCase" classname="com.mlbb.plus.ui.screens.HeroesListSectionsTest" time="0.0">
    <skipped/>
  </testcase>
  <testcase name="anotherRow" classname="com.mlbb.plus.ui.screens.HeroesListSectionsTest" time="1.0"/>
</testsuite>
"""

JUNIT_WRAPPED = """<?xml version="1.0" encoding="UTF-8"?>
<testsuites>
  <testsuite name="com.mlbb.plus.ui.model.TypedDataContractTest" tests="2" failures="0" errors="1" time="0.25">
    <testcase name="tiersMatch" classname="com.mlbb.plus.ui.model.TypedDataContractTest" time="0.1"/>
    <testcase name="statusMatches" classname="com.mlbb.plus.ui.model.TypedDataContractTest" time="0.15">
      <error message="boom" type="java.lang.IllegalStateException">stack</error>
    </testcase>
  </testsuite>
</testsuites>
"""

LINT_XML = """<?xml version="1.0" encoding="UTF-8"?>
<issues>
  <issue id="NewApi" severity="Error" message="Call requires API level 33" category="Correctness"/>
  <issue id="NewApi" severity="Error" message="Call requires API level 34" category="Correctness"/>
  <issue id="UnusedResources" severity="Warning" message="The resource R.string.x is not used"/>
  <issue id="GradleDependency" severity="Warning" message="A newer version is available"/>
</issues>
"""


class SummaryHarness(unittest.TestCase):
    def setUp(self) -> None:
        self.temp_dir = tempfile.TemporaryDirectory(prefix="ci-summary-")
        self.addCleanup(self.temp_dir.cleanup)
        self.root = Path(self.temp_dir.name)

    def write_results(self, *documents: str) -> Path:
        directory = self.root / TEST_RESULTS
        directory.mkdir(parents=True, exist_ok=True)
        for index, document in enumerate(documents):
            (directory / f"TEST-suite{index}.xml").write_text(document, encoding="utf-8")
        return directory

    def write_lint(self, document: str = LINT_XML) -> Path:
        report = self.root / LINT_REPORT
        report.parent.mkdir(parents=True, exist_ok=True)
        report.write_text(document, encoding="utf-8")
        return report

    def write_apk(self, name: str = "app-debug.apk", size: int = 19_300_000) -> Path:
        apk_dir = self.root / APK_DIR
        apk_dir.mkdir(parents=True, exist_ok=True)
        (apk_dir / name).write_bytes(b"\0" * size)
        return apk_dir / name


class TestResultParsingTests(SummaryHarness):
    def test_totals_come_from_the_suite_attributes(self):
        totals = collect_test_results(self.write_results(JUNIT_SUITE))
        self.assertIsNotNone(totals)
        assert totals is not None
        self.assertEqual(totals.tests, 4)
        self.assertEqual(totals.failures, 1)
        self.assertEqual(totals.errors, 0)
        self.assertEqual(totals.skipped, 1)
        self.assertAlmostEqual(totals.seconds, 2.5)

    def test_a_testsuites_wrapper_is_unwrapped(self):
        totals = collect_test_results(self.write_results(JUNIT_WRAPPED))
        assert totals is not None
        self.assertEqual([c.name for c in totals.classes], ["com.mlbb.plus.ui.model.TypedDataContractTest"])
        self.assertEqual(totals.errors, 1)

    def test_failed_test_names_are_collected_for_failures_and_errors(self):
        totals = collect_test_results(self.write_results(JUNIT_SUITE, JUNIT_WRAPPED))
        assert totals is not None
        self.assertEqual(
            totals.failed_names,
            [
                "com.mlbb.plus.ui.screens.HeroesListSectionsTest.aSectionHeaderShowsTheBandLabelAndItsSize",
                "com.mlbb.plus.ui.model.TypedDataContractTest.statusMatches",
            ],
        )

    def test_an_unparseable_report_is_skipped_not_fatal(self):
        directory = self.write_results(JUNIT_SUITE)
        (directory / "TEST-truncated.xml").write_text("<testsuite name='x' tests='9'", encoding="utf-8")
        totals = collect_test_results(directory)
        assert totals is not None
        self.assertEqual(totals.tests, 4, "the truncated file must not contribute or abort the run")

    def test_malformed_numbers_fall_back_to_zero(self):
        directory = self.write_results(
            '<testsuite name="broken" tests="not-a-number" failures="" time="abc"><testcase name="t"/></testsuite>'
        )
        totals = collect_test_results(directory)
        assert totals is not None
        self.assertEqual((totals.tests, totals.failures, totals.seconds), (0, 0, 0.0))

    def test_a_missing_results_directory_is_reported_as_absent(self):
        self.assertIsNone(collect_test_results(self.root / TEST_RESULTS))


class LintParsingTests(SummaryHarness):
    def test_findings_are_grouped_by_severity_and_issue(self):
        lint = collect_lint(self.write_lint())
        assert lint is not None
        self.assertEqual(lint.total, 4)
        self.assertEqual(lint.by_severity, {"Error": 2, "Warning": 2})
        self.assertEqual(lint.by_issue, {"NewApi": 2, "UnusedResources": 1, "GradleDependency": 1})

    def test_a_missing_or_unparseable_report_is_reported_as_absent(self):
        self.assertIsNone(collect_lint(self.root / LINT_REPORT))
        self.assertIsNone(collect_lint(self.write_lint("<issues><issue id='x'")))


class ApkTests(SummaryHarness):
    def test_apks_are_listed_with_their_size(self):
        self.write_apk("app-debug.apk", 2_500_000)
        self.assertEqual(collect_apks(self.root / APK_DIR), [("app-debug.apk", 2_500_000)])

    def test_no_apk_directory_means_no_rows(self):
        self.assertEqual(collect_apks(self.root / APK_DIR), [])

    def test_human_size_units(self):
        self.assertEqual(human_size(512), "512 B")
        self.assertEqual(human_size(2048), "2.0 KB")
        self.assertEqual(human_size(19_300_000), "18.4 MB")


class RenderTests(SummaryHarness):
    def test_a_full_run_renders_totals_lint_and_the_apk(self):
        markdown = render_markdown(
            collect_test_results(self.write_results(JUNIT_SUITE, JUNIT_WRAPPED)),
            collect_lint(self.write_lint()),
            [("app-debug.apk", 19_300_000)],
        )
        self.assertIn("## CI diagnostics", markdown)
        self.assertIn("6 tests, 1 failed, 1 errored, 1 skipped", markdown)
        self.assertIn("`NewApi` | 2", markdown)
        self.assertIn("`app-debug.apk` — 18.4 MB", markdown)
        self.assertIn("Slowest classes:", markdown)

    def test_absent_inputs_are_said_to_be_absent(self):
        markdown = render_markdown(None, None, [])
        self.assertIn("no `testDebugUnitTest` results", markdown)
        self.assertIn("no `lint-results-debug.xml`", markdown)
        self.assertIn("not built", markdown)
        self.assertNotIn("0 tests, 0 failed", markdown)

    def test_a_clean_lint_report_is_distinguished_from_a_missing_one(self):
        self.assertIn("0 findings", render_markdown(None, collect_lint(self.write_lint("<issues/>")), []))

    def test_table_cells_cannot_break_the_markdown(self):
        markdown = render_markdown(
            collect_test_results(
                self.write_results('<testsuite name="a|b" tests="1" time="1.0"><testcase name="c"/></testsuite>')
            ),
            None,
            [],
        )
        self.assertIn(r"`a\|b`", markdown)

    def test_failed_tests_are_listed_before_the_slowest_classes(self):
        markdown = render_markdown(collect_test_results(self.write_results(JUNIT_SUITE)), None, [])
        self.assertIn("Failed tests:", markdown)
        self.assertLess(markdown.index("Failed tests:"), markdown.index("Slowest classes:"))


class MainContractTests(SummaryHarness):
    def test_main_returns_zero_with_nothing_on_disk(self):
        output = self.root / "summary.md"
        self.assertEqual(summary.run(self.root, output), 0)
        self.assertIn("## CI diagnostics", output.read_text(encoding="utf-8"))

    def test_main_creates_a_missing_output_parent(self):
        output = self.root / "nested" / "dir" / "summary.md"
        self.assertEqual(summary.run(self.root, output), 0)
        self.assertTrue(output.is_file())

    def test_main_returns_zero_when_a_run_failed(self):
        """A red build must stay red for its own reasons, not for the summary's."""
        self.write_results(JUNIT_SUITE)
        output = self.root / "summary.md"
        self.assertEqual(summary.run(self.root, output), 0)
        self.assertIn("1 failed", output.read_text(encoding="utf-8"))


class WorkflowWiringTests(unittest.TestCase):
    """The renderer is only useful if the job actually calls it on every outcome."""

    def setUp(self) -> None:
        self.workflow = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")

    def test_both_gradle_jobs_summarise_on_every_outcome(self):
        """`ci` and `build` each end with the renderer, so each step is bounded by the stage
        banner that follows its job rather than by another step — `build`, now the last
        job, is bounded by the end of the file."""
        banner = "  # ---------------------------------------------------------------------------"
        for name in ("Summarise unit tests and lint", "Summarise tests, lint and the debug APK"):
            start = self.workflow.index(f"      - name: {name}")
            end = self.workflow.index(banner, start) if banner in self.workflow[start:] else len(self.workflow)
            step = self.workflow[start:end]
            self.assertIn("if: always()", step, name)
            self.assertIn("python3 -m support.scripts.ci.ci_summary", step, name)
            self.assertIn('"$GITHUB_STEP_SUMMARY"', step, name)
        self.assertEqual(self.workflow.count("python3 -m support.scripts.ci.ci_summary"), 2)

    def test_no_artifact_is_uploaded_anywhere(self):
        """Removed on 2026-12-15: the storage quota is exhausted, so every upload failed
        with `Failed to CreateArtifact` and annotated a green job. Release publishing
        reads app/build/outputs directly, so nothing needs an artifact."""
        self.assertNotIn("actions/upload-artifact", self.workflow)
        self.assertNotIn("actions/download-artifact", self.workflow)
        self.assertNotIn("upload-artifact@", self.workflow)

    def test_the_dead_upload_input_is_gone(self):
        """A dispatch input that controls no step is drift, not an option."""
        self.assertNotIn("upload_ci_artifacts", self.workflow)

    def test_the_four_stage_inputs_are_the_only_dispatch_inputs(self):
        """One input per stage, and nothing else: a fifth box must be a deliberate stage."""
        block = self.workflow[self.workflow.index("\n    inputs:") :]
        block = block[: block.index("\npermissions:")]
        names = [
            line.strip()[:-1]
            for line in block.splitlines()
            if line.startswith("      ")
            and not line.startswith("       ")
            and line.rstrip().endswith(":")
        ]
        self.assertEqual(names, ["update_datasets", "run_ci", "run_build", "publish_release"])


if __name__ == "__main__":
    unittest.main()
