"""Guard the per-stage dispatch contract in `release.yml`.

Every stage (`assets`, `ci`, `build`) can be run on its own from a workflow dispatch, and
`needs:` orders the run rather than gating it. Publishing is not a stage: it is the final
steps of `build`, gated by `success()` after that job's build and hardening steps (the
2026-12-15 gate, folded into one job so the release artifacts are built once). Pull
requests always run `assets`; `ci` runs alongside it in parallel (its only predecessor is
the PR change detector) when the PR touches files the Kotlin stage can read, so a
docs-only PR skips the expensive stage; a relevant main-branch push runs the debug build
after assets.

`assets`, `ci` and `build` are checkboxes (defaults off, off, on) and each stage runs from its
own input only. `publish_release` is the one yes/no dropdown, default `yes`, and because a
`choice` value is the string "no"/"yes" every read of it is an explicit `== 'yes'` — a bare
`inputs.publish_release` would be truthy for "no".

The same file pins the remaining workflow-shape decisions: the shared Android toolchain
action (and `ci`'s non-native variant), the debug assembly a publish run skips, and the
pre-flight validator's changed-assets gate.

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
ANDROID_SETUP_ACTION = ROOT / ".github/actions/android-setup/action.yml"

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
                    # `ci` names only the PR change detector: it still runs in parallel with
                    # `assets` on a pull request, and on a dispatch the detector does not run
                    # at all, so the dispatch clause must not read any predecessor's result
                    # (and `always()` is what lets it evaluate past the skipped detector).
                    self.assertTrue(job_if_text.startswith("always() &&"))
                    self.assertIn("(github.event_name == 'workflow_dispatch' && inputs.run_ci)", job_if_text)
                    self.assertLess(
                        job_if_text.index("workflow_dispatch"), job_if_text.index("needs."),
                        "the dispatch clause precedes — and does not read — the detector result",
                    )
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
        # `ci` runs in parallel with `assets` on a pull request — the detector is its only
        # predecessor, never `assets` itself — and only when the PR touches files the
        # Kotlin stage can read, so a docs-only PR skips it while `assets` still validates
        # the docs its Python suite pins.
        ci_if = job_if("ci")
        self.assertIn("github.event_name == 'pull_request'", ci_if)
        self.assertIn("needs.changes.outputs.ci_changed == 'true'", ci_if)
        self.assertNotIn("needs.assets", ci_if)
        changes = job_block("changes")
        self.assertIn("support.scripts.ci.pr_changes", changes)
        self.assertIn("github.event.pull_request.base.sha", changes)
        self.assertIn("github.event.pull_request.head.sha", changes)
        self.assertIn("fetch-depth: 0", changes)
        build = job_if("build")
        self.assertNotIn("github.event_name == 'pull_request'", build)
        self.assertIn("github.event_name == 'push' && github.ref == 'refs/heads/main'", build)
        self.assertIn("needs.assets.result == 'success'", build)
        self.assertIn("needs.android_changes.result != 'success'", build)
        self.assertIn("needs.android_changes.outputs.kotlin_changed != 'false'", build)
        self.assertIn("steps.mode.outputs.publish == 'true'", job_block("build"))
        self.assertIn("github.event.before", job_block("android_changes"))
        self.assertIn("fetch-depth: 0", job_block("android_changes"))

    def test_publishing_is_gated_inside_the_build_job(self):
        # Dispatch branches remain independent even though push/PR paths have gates. For
        # `build` the dispatch clause is last, so nothing after it may read a predecessor;
        # for `ci` the dispatch clause is first and self-contained, ahead of the PR clause
        # that legitimately reads the change detector.
        self.assertNotIn("needs.", job_if("build").split("workflow_dispatch", 1)[1])
        ci_if = job_if("ci")
        self.assertNotIn("needs.", ci_if.split("||", 1)[0])
        # There is no separate release job for a predecessor gate to live on: the publish
        # steps sit at the end of `build`, behind `success()` and the dropdown together.
        self.assertNotIn("\n  release:\n", workflow_text())
        self.assertNotIn("needs.build.result", workflow_text())
        build = job_block("build")
        self.assertEqual(build.count("if: success() && steps.mode.outputs.publish == 'true'"), 2)
        # Both uploads degrade gracefully: a failed publish warns, never fails the run.
        self.assertEqual(build.count("continue-on-error: true"), 2)
        # That gate is a precondition for *trying*, never the evidence: the same job builds
        # the artifacts, runs the hardening gate on them, and only then uploads them.
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", build)
        self.assertNotIn("needs.build.outputs", build)

    def test_needs_still_names_the_predecessors(self):
        # `ci` names only the PR change detector (parallel with `assets` on a pull request,
        # gated on what the PR touches); `build` still waits for all three upstream jobs
        # on the push path.
        self.assertIn("\n    needs: [changes]", job_block("ci"))
        self.assertIn("needs: [assets, ci, android_changes]", job_block("build"))
        self.assertNotIn("\n  release:\n", workflow_text())


class ToolchainSetupTests(unittest.TestCase):
    def test_both_app_jobs_install_the_toolchain_from_the_shared_action(self):
        text = workflow_text()
        self.assertEqual(text.count("uses: ./.github/actions/android-setup"), 2)
        for stage in ("ci", "build"):
            with self.subTest(stage=stage):
                # Neither job pins the toolchain itself any more; the action does.
                block = job_block(stage)
                self.assertNotIn("setup-java@", block)
                self.assertNotIn("setup-android@", block)
                self.assertNotIn("setup-gradle@", block)

    def test_ci_installs_no_native_components(self):
        # Unit tests and lint never build the native sentinel, so `ci` takes the action's
        # non-native variant; `build` takes the default (native) one.
        self.assertIn('native_components: "false"', job_block("ci"))
        self.assertNotIn("native_components", job_block("build"))

    def test_the_shared_action_pins_the_sdk_and_caches_the_native_installs(self):
        self.assertTrue(ANDROID_SETUP_ACTION.is_file())
        action = ANDROID_SETUP_ACTION.read_text(encoding="utf-8")
        self.assertIn("actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6", action)
        self.assertIn("android-actions/setup-android@be39fa834029ff78f1a44aa3bb0819b8fc2bd8fd # v4", action)
        self.assertIn("gradle/actions/setup-gradle@0723195856401067f7a2779048b490ace7a47d7c # v5", action)
        self.assertIn("platforms;android-37.1 build-tools;37.0.0", action)
        self.assertIn("ndk;27.2.12479018 cmake;3.22.1", action)
        self.assertIn("inputs.native_components == 'true'", action)
        # Only the native installs are cached (measured: saving the whole SDK root cost
        # ~10 minutes), and only for the native variant.
        self.assertIn("actions/cache@55cc8345863c7cc4c66a329aec7e433d2d1c52a9 # v6", action)
        self.assertIn("if: inputs.native_components == 'true'", action)
        self.assertIn("/usr/local/lib/android/sdk/ndk/27.2.12479018", action)
        self.assertIn("/usr/local/lib/android/sdk/cmake/3.22.1", action)
        self.assertNotIn("path: /usr/local/lib/android/sdk\n", action)


class AssetValidationGateTests(unittest.TestCase):
    def test_preflight_validation_is_gated_on_the_validator_inputs_changing(self):
        assets = job_block("assets")
        self.assertIn("Decide whether the assets changed", assets)
        self.assertIn("if: steps.asset_changes.outputs.validate == 'yes'", assets)
        # The guard's path set is the validator's input set (validate_assets.py reads the
        # assets tree, strings.xml, DatasetStore.kt's manifest and support/); widening what
        # the validator reads means widening this list with it.
        for path in ("^app/src/main/assets/", r"strings\.xml$", r"DatasetStore\.kt$", "^support/"):
            with self.subTest(path=path):
                self.assertIn(path, assets)
        # Fail-safe: the default is to validate, and a missing diff basis (a dispatch, an
        # all-zero push `before`) also validates.
        self.assertIn("validate=yes", assets)
        self.assertIn("0000000000000000000000000000000000000000", assets)
        # The post-build validation after a dataset refresh is never gated.
        after = assets.index("Validate bundled assets (after build)")
        self.assertNotIn("steps.asset_changes", assets[after:after + 400])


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

    def test_a_publish_run_skips_the_debug_assembly(self):
        # The release variant compiles the same sources; assembling debug too only burned
        # minutes on a run whose shipped bytes are the release ones. A non-publish run
        # still builds the debug APK.
        build = job_block("build")
        self.assertIn("':app:assembleRelease :app:bundleRelease'", build)
        self.assertNotIn(":app:assembleDebug :app:assembleRelease", build)
        self.assertIn("|| ':app:assembleDebug'", build)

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
