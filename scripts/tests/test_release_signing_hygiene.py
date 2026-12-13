"""Guard release publishing against accidental test signing and private-key files."""

from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ReleaseSigningHygieneTests(unittest.TestCase):
    def test_no_source_workflow_allocates_signs_or_publishes_android_releases(self):
        for workflow in (ROOT / ".github/workflows").glob("*.yml"):
            text = workflow.read_text(encoding="utf-8")
            for forbidden in (
                "build-release:", "build_release:", "gh release create",
                ":assembleRelease", ":bundleRelease", "RELEASE_KEYSTORE_BASE64",
                "APP_VERSION_CODE=", "softprops/action-gh-release",
                "actions/create-release", "actions/upload-release-asset",
            ):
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
