"""Guard the per-stage dispatch contract in `release.yml`.

Every stage (`assets`, `ci`, `build`) can be run on its own from a workflow dispatch, and
`needs:` orders the run rather than gating it. Publishing is not a stage: it is the final
steps of `build`, gated by `success()` after that job's build and hardening steps (the
2026-12-15 gate, folded into one job so the release artifacts are built once). Pull
requests run `assets` and `ci` in parallel, both required; a relevant main-branch push
runs the debug build after assets.

`assets`, `ci` and `build` are checkboxes (defaults off, off, on) and each stage runs from its
own input only. `publish_release` is the one yes/no dropdown, default `yes`, and because a
`choice` value is the string "no"/"yes" every read of it is an explicit `== 'yes'` — a bare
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

STAGES = ("assets", "ci", "build")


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
        # `build` starts checked because publishing lives at its end: unticking it
        # skips the job and nothing publishes. The other two start unchecked.
        self.assertIn("default: true", input_block(text, "run_build"))

    def test_the_publish_dropdown_is_the_only_choice(self):
        text = workflow_text()
        self.assertEqual(text.count("type: choice"), 1, "only publish_release is a yes/no dropdown")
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
        # Publishing is not a job: its steps live at the end of `build`, gated step-wise by
        # the dropdown, and there is no separate `release` job for it to name.
        self.assertIn("inputs.publish_release == 'yes'", job_block("build"))
        self.assertNotIn("\n  release:\n", workflow_text())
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
                if stage == "ci":
                    # `ci` names no predecessor at all: it runs in parallel with `assets` on
                    # a pull request, and from its own checkbox on a dispatch, so it needs
                    # no `always()` guard against a skipped predecessor.
                    self.assertNotIn("needs.", job_if_text)
                    continue
                self.assertTrue(
                    job_if_text.startswith("always() &&"),
                    "always() is what lets a job run when its `needs` job was skipped or red",
                )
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
        # `ci` runs in parallel with `assets` on a pull request — no `needs:` between them;
        # both are required checks, so the merge gate is unchanged, only serialized less.
        ci_if = job_if("ci")
        self.assertIn("github.event_name == 'pull_request'", ci_if)
        self.assertNotIn("needs.", ci_if)
        build = job_if("build")
        self.assertNotIn("github.event_name == 'pull_request'", build)
        self.assertIn("github.event_name == 'push' && github.ref == 'refs/heads/main'", build)
        self.assertIn("needs.assets.result == 'success'", build)
        self.assertIn("needs.android_changes.result != 'success'", build)
        self.assertIn("needs.android_changes.outputs.changed != 'false'", build)
        self.assertIn("github.event.before", job_block("android_changes"))
        self.assertIn("fetch-depth: 0", job_block("android_changes"))

    def test_publishing_is_gated_inside_the_build_job(self):
        # Dispatch branches remain independent even though push/PR paths have gates.
        for stage in ("ci", "build"):
            with self.subTest(stage=stage):
                self.assertNotIn("needs.", job_if(stage).split("workflow_dispatch", 1)[1])
        # There is no separate release job for a predecessor gate to live on: the publish
        # steps sit at the end of `build`, behind `success()` and the dropdown together.
        self.assertNotIn("\n  release:\n", workflow_text())
        self.assertNotIn("needs.build.result", workflow_text())
        build = job_block("build")
        self.assertEqual(build.count("if: success() && inputs.publish_release == 'yes'"), 2)
        # That gate is a precondition for *trying*, never the evidence: the same job builds
        # the artifacts, runs the hardening gate on them, and only then uploads them.
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", build)
        self.assertNotIn("needs.build.outputs", build)

    def test_needs_still_names_the_predecessors(self):
        # `ci` deliberately names no predecessor (parallel with `assets` on a pull request);
        # `build` still waits for all three upstream jobs on the push path.
        self.assertNotRegex(job_block("ci"), r"\n    needs:")
        self.assertIn("needs: [assets, ci, android_changes]", job_block("build"))
        self.assertNotIn("\n  release:\n", workflow_text())


class PublishStageTests(unittest.TestCase):
    def test_the_build_job_proves_the_bytes_it_publishes(self):
        build = job_block("build")
        self.assertIn("Build the app", build)
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", build)
        self.assertIn("gh release create", build)
        self.assertLess(
            build.index("python3 -m support.scripts.security.hardening_lanes"),
            build.index("gh release create"),
        )
        # No output of another job is read: the version is computed in this same job.
        self.assertNotIn("needs.build.outputs", build)

    def test_one_version_formula_computed_once_in_the_build_job(self):
        text = workflow_text()
        self.assertEqual(
            text.count("uses: ./.github/actions/release-version"),
            1,
            "the build job computes the version once; its publish steps read that value",
        )
        self.assertTrue(VERSION_ACTION.is_file())
        action = VERSION_ACTION.read_text(encoding="utf-8")
        self.assertIn('version="v.$(date -u +%Y).$(date -u +%m%d)', action)
        self.assertIn("code=$(( 10#$(date -u +%y%m%d) * 1000 + run ))", action)
        self.assertIn("value: ${{ steps.compute.outputs.version }}", action)
        self.assertIn("value: ${{ steps.compute.outputs.code }}", action)
        # The formula lives in the action, not copied into the workflow.
        self.assertNotIn("date -u +%Y", text)
        # The build step and the release-page step read the one value this job computed.
        build = job_block("build")
        self.assertEqual(build.count("VERSION: ${{ steps.version.outputs.version }}"), 2)
        self.assertIn('gh release create "$VERSION"', build)


if __name__ == "__main__":
    unittest.main()
