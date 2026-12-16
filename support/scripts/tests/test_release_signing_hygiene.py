"""Guard release publishing against accidental test signing and private-key files.

`release.yml` owns one publishing entry point: the final steps of the `build` job upload
the built APK/AAB to the release page and a dataset generation to the private data server. That
reverses the earlier rule that *no* source workflow may sign or publish an Android
release, so this module guards the replacement policy instead of the absence:

* publishing exists in exactly one job (the build job's last steps), and only here;
* that job publishes only with the upload keystore — the committed keystore is the
  public test key, and a test-signed APK must never be published
  (`support/docs/main/hardening.md` §6): without the keystore secret the publish mode
  downgrades to a debug build with a warning, and each upload step is
  `continue-on-error`, so a failed publish never fails the run;
* the hardening verifier runs on the exact bytes that ship, before `gh release create`;
* the removed legacy allocator and the third-party release actions stay removed.
"""

from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
WORKFLOW = ROOT / ".github/workflows/release.yml"

# Everything the legacy release path did, and the actions that did it. None of these may
# come back: they either allocate versions this repository cannot verify or publish an
# artifact nothing checked.
LEGACY = (
    "build-release:",
    "build_release:",
    "APP_VERSION_CODE=",
    "softprops/action-gh-release",
    "actions/create-release",
    "actions/upload-release-asset",
)


def job_text(name: str, text: str | None = None) -> str:
    """One job's slice of release.yml, from its key to the next job key."""
    text = WORKFLOW.read_text(encoding="utf-8") if text is None else text
    start = text.index(f"\n  {name}:\n")
    following = re.search(r"\n  [a-z0-9_-]+:\n", text[start + len(name) + 5:])
    end = start + len(name) + 5 + following.start() + 1 if following else len(text)
    return text[start:end]


class ReleaseSigningHygieneTests(unittest.TestCase):
    def test_only_the_build_job_publishes(self):
        for workflow in (ROOT / ".github/workflows").glob("*.yml"):
            text = workflow.read_text(encoding="utf-8")
            if workflow.name != WORKFLOW.name:
                with self.subTest(workflow=workflow.name):
                    self.assertNotIn("gh release create", text)
        self.assertEqual(WORKFLOW.read_text(encoding="utf-8").count("gh release create"), 1)
        self.assertIn("gh release create", job_text("build"))

    def test_publishing_is_skipped_without_the_upload_keystore(self):
        # The safety rule is unchanged — a test-signed build is never published — but
        # the enforcement is a downgrade, not a refusal: the mode decision runs before
        # the build, requires the keystore secret for publish=true, and otherwise warns
        # and builds debug. Nothing in the job may hard-fail over publishing config.
        build = job_text("build")
        self.assertIn("Decide whether this build publishes", build)
        self.assertIn("RELEASE_KEYSTORE_BASE64", build)
        self.assertIn("::warning::Publishing was intended but RELEASE_KEYSTORE_BASE64 is not configured", build)
        self.assertIn('echo "publish=false" >> "$GITHUB_OUTPUT"', build)
        self.assertLess(build.index("Decide whether this build publishes"),
                        build.index("Build the app"))
        self.assertNotIn("Refuse to publish a test-signed build", build)
        self.assertNotIn("exit 1", build)

    def test_failed_uploads_warn_instead_of_failing_the_run(self):
        # Both uploads are continue-on-error, and the dataset step's missing-secret
        # guard warns and skips rather than erroring: an unset repo secret (or a
        # server hiccup) must never turn a green build red.
        build = job_text("build")
        self.assertEqual(build.count("continue-on-error: true"), 2)
        self.assertIn('echo "::warning::SUPABASE_URL and/or SUPABASE_SECRET_KEY are not configured; '
                      'skipping the dataset publish', build)
        self.assertNotIn("::error::publish_release is yes but SUPABASE", build)

    def test_the_hardening_verifier_runs_on_the_published_bytes(self):
        release = job_text("build")
        # The step, not a flagged command: the pin arrives as EXPECTED_CERT_SHA256, and the
        # script requires it whenever it is set.
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", release)
        self.assertIn("EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}", release)
        self.assertLess(release.index("python3 -m support.scripts.security.hardening_lanes"),
                        release.index("gh release create"))

    def test_the_signer_pin_is_resolved_before_the_release_build(self):
        """The keystore signs; only the pin arms the check.

        With the keystore secrets alone a release builds `UNPINNED`: `SENTINEL_HAS_PIN=0`
        compiles the signer comparison out and the gate's pin check never runs. `pin_signer`
        derives the certificate fingerprint from the materialised upload keystore when the
        explicit secret is absent, so the pin reaches Gradle before the build reads it.
        """
        for stage, build_step in (("build", "Build the app"),):
            with self.subTest(stage=stage):
                job = job_text(stage)
                self.assertIn("python3 -m support.scripts.security.pin_signer", job)
                pin = job.index("- name: Pin the installed signer")
                following = job.find("\n      - name: ", pin + 1)
                step = job[pin:following] if following != -1 else job[pin:]
                self.assertIn("if: steps.mode.outputs.publish == 'true'", step)
                self.assertLess(pin, job.index(build_step))

    def test_the_derived_pin_reaches_every_later_step_unopposed(self):
        """Only the pin step may read the secret; anything else would restore UNPINNED.

        The value is carried forward through `$GITHUB_ENV`. A step-level
        `EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}` — the shape this
        workflow used to have — would overwrite the derived pin with an empty string on
        every run where the secret is unset, which is the default state now that the pin is
        a fallback rather than a prerequisite.
        """
        for stage in ("build",):
            with self.subTest(stage=stage):
                job = job_text(stage)
                self.assertEqual(
                    job.count("EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}"), 1)
                pin = job.index("- name: Pin the installed signer")
                following = job.find("\n      - name: ", pin + 1)
                self.assertIn("EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}",
                              job[pin:following] if following != -1 else job[pin:])

    def test_the_build_job_verifies_hardening_only_when_it_builds_a_release(self):
        """A debug or downgraded build creates no release APK, so the gate must not run there.

        This guard was lost once, when the flagged CLI call became a plain script step: the
        verifier then looked for a release APK the debug-only build never produces and took the
        whole `build` job down (run 49218596374). `hardening_lanes` has no "nothing to check"
        mode on purpose -- in publish mode (a publish dispatch, or a Kotlin-change push with
        the keystore configured) a missing APK still fails the step before any upload.
        """
        build = job_text("build")
        start = build.index("- name: Verify the hardening lanes on the release APK")
        rest = build[start:]
        following = rest.find("\n      - name: ", 1)
        step = rest if following == -1 else rest[:following]
        self.assertIn("if: steps.mode.outputs.publish == 'true'", step)
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", step)

    def test_release_assemblies_are_confined_to_the_app_stages(self):
        for task in (":assembleRelease", ":bundleRelease"):
            for stage in ("assets", "ci"):
                with self.subTest(task=task, stage=stage):
                    self.assertNotIn(task, job_text(stage))
            with self.subTest(task=task, stage="build"):
                self.assertIn(task, job_text("build"))

    def test_no_legacy_allocator_or_release_action_survives(self):
        for workflow in (ROOT / ".github/workflows").glob("*.yml"):
            text = workflow.read_text(encoding="utf-8")
            for forbidden in LEGACY:
                with self.subTest(workflow=workflow.name, forbidden=forbidden):
                    self.assertNotIn(forbidden, text)

    def test_only_the_documented_public_test_keystore_is_present_in_keystore_directory(self):
        keystore_dir = ROOT / "app/keystore"
        files = sorted(path.name for path in keystore_dir.iterdir() if path.is_file())
        self.assertEqual(files, ["mlbb-test-release.jks"])

    def test_unused_private_key_formats_remain_ignored(self):
        ignore = (ROOT / ".gitignore").read_text(encoding="utf-8")
        for pattern in ("*.p12", "*.pfx", "secrets.txt"):
            with self.subTest(pattern=pattern):
                self.assertIn(pattern, ignore)


if __name__ == "__main__":
    unittest.main()
