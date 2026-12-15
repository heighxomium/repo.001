"""Guard release publishing against accidental test signing and private-key files.

`release.yml` owns one publishing entry point: the `release` stage uploads the built
APK/AAB to the release page and a dataset generation to the private data server. That
reverses the earlier rule that *no* source workflow may sign or publish an Android
release, so this module guards the replacement policy instead of the absence:

* publishing exists in exactly one job, and only in this workflow;
* that job refuses to run without the upload keystore — the committed keystore is the
  public test key, and a test-signed APK must never be published
  (`support/docs/main/hardening.md` §6);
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
    def test_only_the_release_job_publishes(self):
        for workflow in (ROOT / ".github/workflows").glob("*.yml"):
            text = workflow.read_text(encoding="utf-8")
            if workflow.name != WORKFLOW.name:
                with self.subTest(workflow=workflow.name):
                    self.assertNotIn("gh release create", text)
        self.assertEqual(WORKFLOW.read_text(encoding="utf-8").count("gh release create"), 1)
        self.assertIn("gh release create", job_text("release"))

    def test_the_release_job_refuses_a_test_signed_build(self):
        release = job_text("release")
        self.assertIn("Refuse to publish a test-signed build", release)
        self.assertIn("RELEASE_KEYSTORE_BASE64", release)
        self.assertIn("exit 1", release)
        # The refusal happens before the publication build, not after it.
        self.assertLess(release.index("Refuse to publish a test-signed build"),
                        release.index("Build the artifacts to publish"))

    def test_the_hardening_verifier_runs_on_the_published_bytes(self):
        release = job_text("release")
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
        for stage, build_step in (("build", "Build the app"),
                                  ("release", "Build the artifacts to publish")):
            with self.subTest(stage=stage):
                job = job_text(stage)
                self.assertIn("python3 -m support.scripts.security.pin_signer", job)
                pin = job.index("- name: Pin the installed signer")
                following = job.find("\n      - name: ", pin + 1)
                step = job[pin:following] if following != -1 else job[pin:]
                self.assertIn("if: inputs.publish_release == 'yes'", step)
                self.assertLess(pin, job.index(build_step))

    def test_the_derived_pin_reaches_every_later_step_unopposed(self):
        """Only the pin step may read the secret; anything else would restore UNPINNED.

        The value is carried forward through `$GITHUB_ENV`. A step-level
        `EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}` — the shape this
        workflow used to have — would overwrite the derived pin with an empty string on
        every run where the secret is unset, which is the default state now that the pin is
        a fallback rather than a prerequisite.
        """
        for stage in ("build", "release"):
            with self.subTest(stage=stage):
                job = job_text(stage)
                self.assertEqual(
                    job.count("EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}"), 1)
                pin = job.index("- name: Pin the installed signer")
                following = job.find("\n      - name: ", pin + 1)
                self.assertIn("EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}",
                              job[pin:following] if following != -1 else job[pin:])

    def test_the_build_job_verifies_hardening_only_when_it_builds_a_release(self):
        """A main-push build creates only a debug APK, so the release-APK gate must not run there.

        This guard was lost once, when the flagged CLI call became a plain script step: the
        verifier then looked for a release APK the debug-only build never produces and took the
        whole `build` job down (run 49218596374). `hardening_lanes` has no "nothing to check"
        mode on purpose -- the release job still fails hard when its APK is missing.
        """
        build = job_text("build")
        start = build.index("- name: Verify the hardening lanes on the release APK")
        rest = build[start:]
        following = rest.find("\n      - name: ", 1)
        step = rest if following == -1 else rest[:following]
        self.assertIn("if: inputs.publish_release == 'yes'", step)
        self.assertIn("python3 -m support.scripts.security.hardening_lanes", step)

    def test_release_assemblies_are_confined_to_the_app_stages(self):
        for task in (":assembleRelease", ":bundleRelease"):
            for stage in ("assets", "ci"):
                with self.subTest(task=task, stage=stage):
                    self.assertNotIn(task, job_text(stage))
            for stage in ("build", "release"):
                with self.subTest(task=task, stage=stage):
                    self.assertIn(task, job_text(stage))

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
