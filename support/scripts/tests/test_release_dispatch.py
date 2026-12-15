"""Guard the per-stage dispatch contract in `release.yml`.

Every stage (`assets`, `ci`, `build`, `release`) can be run on its own from a workflow
dispatch, and `needs:` orders the run rather than gating it — with one deliberate exception
(2026-12-15, owner decision): `release` refuses to start unless `build` — ticked by default —
succeeded on the same commit. Pull requests run assets and CI; a relevant main-branch
push runs the debug build after assets.

`assets`, `ci` and `build` are checkboxes (defaults off, off, on) and each stage runs from its
own input only. `release` is the one yes/no dropdown, default `yes`, and because a `choice`
value is the string "no"/"yes" every read of it is an explicit `== 'yes'` — a bare
`inputs.publish_release` would be truthy for "no".

These assertions are text-based — the toolchain is the Python standard library, so there is
no YAML parser here — and they pin the shape a reader can check by eye in the workflow.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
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


CHECKBOX_DEFAULTS = {
    "update_datasets": "false",
    "run_ci": "false",
    "run_build": "true",
}


def input_block(text: str, name: str) -> str:
    match = re.search(rf"\n      {name}:\n((?:        .*\n)+)", text)
    if match is None:
        raise AssertionError(f"dispatch input {name} is missing")
    return match.group(1)


class DispatchInputTests(unittest.TestCase):
    def test_the_earlier_stages_are_checkboxes_with_pinned_defaults(self):
        text = workflow_text()
        for name, default in CHECKBOX_DEFAULTS.items():
            with self.subTest(input=name):
                body = input_block(text, name)
                self.assertIn("type: boolean", body)
                self.assertIn(f"default: {default}", body)
                self.assertNotIn("type: choice", body)
        # `build` is what `release` relies on, so it starts checked; the other two do not.
        self.assertIn("default: true", input_block(text, "run_build"))

    def test_the_release_stage_is_the_one_dropdown(self):
        text = workflow_text()
        self.assertEqual(text.count("type: choice"), 1, "only release is a yes/no dropdown")
        body = input_block(text, "publish_release")
        self.assertIn("type: choice", body)
        self.assertIn('          - "no"', body)
        self.assertIn('          - "yes"', body)
        self.assertIn('default: "yes"', body)
        # The combined flag is gone: an input that promised two stages at once is how a
        # single stage stopped being dispatchable.
        for retired in ("ci_and_sync_cdn:", "ci_and_build:"):
            with self.subTest(retired=retired):
                self.assertNotIn(retired, text)

    def test_every_read_of_the_dropdown_is_an_explicit_yes(self):
        """A `choice` value is the string "no"/"yes", so a bare read is truthy for "no"."""
        self.assertNotRegex(
            workflow_text(),
            r"inputs\.publish_release(?! == 'yes')",
            "every read of the release dropdown must be `== 'yes'`",
        )

    def test_a_dispatch_runs_the_stage_its_input_names(self):
        self.assertIn("inputs.run_ci", job_if("ci"), "ci runs from its own input")
        build_if = job_if("build")
        self.assertIn("inputs.run_build", build_if, "build runs from its own input")
        self.assertIn(
            "inputs.publish_release == 'yes'", job_if("release"), "release runs from its own input"
        )
        # `release` no longer drags `build` in: the build checkbox owns that stage, and the
        # release job only waits for it.
        self.assertNotIn("inputs.publish_release", build_if)
        self.assertNotIn("inputs.publish_release", job_if("ci"))
        self.assertNotIn("inputs.run_build", job_if("ci"), "ci is its own box, not a build side effect")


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
                if stage == "release":
                    # The one gated stage: a publish must follow a green `build` (2026-12-15).
                    self.assertIn("needs.build.result == 'success'", job_if_text)
                    continue
                dispatch_clause = job_if_text.split("workflow_dispatch", 1)
                if len(dispatch_clause) == 1:
                    # A dispatch-only stage, so its whole condition must be independent.
                    self.assertNotIn("needs.", job_if_text)
                else:
                    self.assertNotIn(
                        "needs.",
                        dispatch_clause[1],
                        "the dispatch branch must not depend on another job's result",
                    )

    def test_pr_runs_ci_and_only_relevant_main_pushes_build(self):
        self.assertIn("github.event_name == 'pull_request' && needs.assets.result == 'success'", job_if("ci"))
        build = job_if("build")
        self.assertNotIn("github.event_name == 'pull_request'", build)
        self.assertIn("github.event_name == 'push' && github.ref == 'refs/heads/main'", build)
        self.assertIn("needs.assets.result == 'success'", build)
        self.assertIn("needs.android_changes.result != 'success'", build)
        self.assertIn("needs.android_changes.outputs.changed != 'false'", build)
        self.assertIn("github.event.before", job_block("android_changes"))
        self.assertIn("fetch-depth: 0", job_block("android_changes"))

    def test_the_publish_is_the_only_stage_gated_on_a_predecessor(self):
        # Dispatch branches remain independent even though push/PR paths have gates.
        for stage in ("ci", "build"):
            with self.subTest(stage=stage):
                self.assertNotIn("needs.", job_if(stage).split("workflow_dispatch", 1)[1])
        release = job_if("release")
        self.assertIn("needs.build.result == 'success'", release)
        # That gate is a precondition for *trying*, never the evidence: the release job still
        # rebuilds and re-runs the hardening gate on the bytes it uploads.
        block = job_block("release")
        self.assertIn("Build the artifacts to publish", block)
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", block)
        self.assertNotIn("needs.build.outputs", block)

    def test_needs_still_names_the_predecessor(self):
        # Every downstream job still names its predecessor, so the pipeline order is visible.
        for stage, predecessor in (("ci", "assets"), ("release", "build")):
            with self.subTest(stage=stage):
                self.assertRegex(job_block(stage), rf"\n    needs: {predecessor}\n")
        self.assertIn("needs: [assets, ci, android_changes]", job_block("build"))


class PublishStageTests(unittest.TestCase):
    def test_the_release_stage_proves_its_own_bytes(self):
        release = job_block("release")
        self.assertIn("Build the artifacts to publish", release)
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", release)
        self.assertIn("gh release create", release)
        self.assertLess(
            release.index("python3 -m support.scripts.security.hardening_lanes"),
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
