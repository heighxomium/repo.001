"""Guard the per-stage dispatch contract in `release.yml`.

Every stage (`assets`, `ci`, `build`, `release`) can be run on its own from a workflow
dispatch, and a dispatched stage must not require another job to have succeeded: `needs:`
orders the run, it does not gate it. The pull-request pipeline keeps its gates, so a broken
dataset still stops the app stages there.

These assertions are text-based — the toolchain is the Python standard library, so there is
no YAML parser here — and they pin the shape a reader can check by eye in the workflow.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github/workflows/release.yml"
VERSION_ACTION = ROOT / ".github/actions/release-version/action.yml"

STAGES = ("assets", "ci", "build", "release")


def workflow_text() -> str:
    return WORKFLOW.read_text(encoding="utf-8")


def job_block(name: str) -> str:
    """One job's slice of the workflow, from its key to the next job key."""
    text = workflow_text()
    start = text.index(f"\n  {name}:\n")
    following = re.search(r"\n  [a-z0-9_-]+:\n", text[start + len(name) + 5:])
    end = start + len(name) + 5 + following.start() + 1 if following else len(text)
    return text[start:end]


def job_if(name: str) -> str:
    """The job-level `if` expression with its folded newlines collapsed to spaces."""
    block = job_block(name)
    folded = re.search(r"\n    if: >-\n((?:      .*\n)+)", block)
    if folded:
        return " ".join(folded.group(1).split())
    single = re.search(r"\n    if: (.+)\n", block)
    return single.group(1).strip() if single else ""


class DispatchInputTests(unittest.TestCase):
    def test_every_stage_has_its_own_dispatch_input(self):
        text = workflow_text()
        for name in ("update_datasets", "run_ci", "run_build", "publish_release"):
            with self.subTest(input=name):
                self.assertRegex(
                    text,
                    rf"\n      {name}:\n(?:        .*\n)+?        default: false\n",
                    "a stage input must exist and default to off",
                )
        # The combined flag is gone: an input that promised two stages at once is how a
        # single stage stopped being dispatchable.
        for retired in ("ci_and_sync_cdn:", "ci_and_build:"):
            with self.subTest(retired=retired):
                self.assertNotIn(retired, text)

    def test_a_dispatch_runs_the_stage_its_input_names(self):
        self.assertIn("inputs.run_ci", job_if("ci"), "ci runs from its own input")
        build_if = job_if("build")
        self.assertIn("inputs.run_build", build_if, "build runs from its own input")
        self.assertIn("inputs.publish_release", build_if, "a publish pulls its pre-flight build in")
        self.assertIn("inputs.publish_release", job_if("release"), "release runs from its own input")


class DispatchIndependenceTests(unittest.TestCase):
    def test_no_dispatched_stage_reads_another_jobs_result(self):
        for stage in STAGES:
            job_if_text = job_if(stage)
            if not job_if_text:
                # `assets` has no job-level condition at all, so it always runs.
                with self.subTest(stage=stage):
                    self.assertIn("\n    steps:\n", job_block(stage))
                continue
            with self.subTest(stage=stage):
                self.assertTrue(
                    job_if_text.startswith("always() &&"),
                    "always() is what lets a job run when its `needs` job was skipped or red",
                )
                dispatch_clause = job_if_text.split("workflow_dispatch", 1)
                if len(dispatch_clause) == 1:
                    # `release` is dispatch-only, so its whole condition must be independent.
                    self.assertNotIn("needs.", job_if_text)
                else:
                    self.assertNotIn(
                        "needs.",
                        dispatch_clause[1],
                        "the dispatch branch must not depend on another job's result",
                    )

    def test_the_pull_request_pipeline_keeps_its_gates(self):
        # Independence is a dispatch rule, not a licence to remove the PR gates.
        self.assertIn("github.event_name == 'pull_request' && needs.assets.result == 'success'", job_if("ci"))
        self.assertIn("github.event_name == 'pull_request' && needs.ci.result == 'success'", job_if("build"))

    def test_needs_is_ordering_not_a_gate(self):
        # Every downstream job still names its predecessor, so the pipeline order is visible;
        # just no condition reads that predecessor's result on the dispatch path.
        for stage, predecessor in (("ci", "assets"), ("build", "ci"), ("release", "build")):
            with self.subTest(stage=stage):
                self.assertRegex(job_block(stage), rf"\n    needs: {predecessor}\n")


class PublishStageTests(unittest.TestCase):
    def test_the_release_stage_proves_its_own_bytes(self):
        release = job_block("release")
        self.assertIn("Build the artifacts to publish", release)
        self.assertIn("python3 -m scripts.security.hardening_lanes", release)
        self.assertIn("gh release create", release)
        self.assertLess(
            release.index("python3 -m scripts.security.hardening_lanes"),
            release.index("gh release create"),
        )
        # No output of another job is read: the version is recomputed in the job.
        self.assertNotIn("needs.build.outputs", release)

    def test_one_version_formula_shared_by_build_and_release(self):
        text = workflow_text()
        self.assertEqual(
            text.count("uses: ./.github/actions/release-version"),
            2,
            "build and release must both use the shared action",
        )
        self.assertTrue(VERSION_ACTION.is_file())
        action = VERSION_ACTION.read_text(encoding="utf-8")
        self.assertIn('version="v.$(date -u +%Y).$(date -u +%m%d)', action)
        self.assertIn("code=$(( 10#$(date -u +%y%m%d) * 1000 + run ))", action)
        self.assertIn("value: ${{ steps.compute.outputs.version }}", action)
        self.assertIn("value: ${{ steps.compute.outputs.code }}", action)
        # The formula lives in the action, not copied into the workflow.
        self.assertNotIn("date -u +%Y", text)
        # The tag and the publication build read the one value the job computed.
        release = job_block("release")
        self.assertEqual(release.count("VERSION: ${{ steps.version.outputs.version }}"), 2)
        self.assertIn('gh release create "$VERSION"', release)


if __name__ == "__main__":
    unittest.main()
