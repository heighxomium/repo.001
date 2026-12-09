"""Guard release publishing against accidental test signing and private-key files."""

from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ReleaseSigningHygieneTests(unittest.TestCase):
    def test_release_workflow_requires_upload_key_secrets(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        start = workflow.index("      - name: Load release signing key from secrets")
        end = workflow.index("      - name: Build release APK & AAB", start)
        signing_step = workflow[start:end]

        self.assertIn("set -euo pipefail", signing_step)
        self.assertIn("umask 077", signing_step)
        self.assertIn('if [ -z "$RELEASE_KEYSTORE_BASE64" ]', signing_step)
        self.assertIn('|| [ -z "$SECRET_STORE_PASSWORD" ]', signing_step)
        self.assertIn('|| [ -z "$SECRET_KEY_PASSWORD" ]', signing_step)
        missing_secrets_error = (
            '::error::Missing signing secrets; refusing to publish a test-signed artifact."'
            "\n            exit 1"
        )
        self.assertIn(missing_secrets_error, signing_step)
        self.assertNotIn("exit 0", signing_step)
        self.assertIn(
            "RELEASE_EXPECTED_CERT_SHA256: ${{ secrets.EXPECTED_CERT_SHA256 }}",
            signing_step,
        )
        self.assertIn('EXPECTED_CERT_SHA256="${RELEASE_EXPECTED_CERT_SHA256:-}"', signing_step)
        self.assertIn("[0-9A-F]{64}", signing_step)
        cleanup_start = workflow.index("      - name: Remove upload key material")
        cleanup_end = workflow.index("      # Release hardening gate", cleanup_start)
        cleanup_step = workflow[cleanup_start:cleanup_end]
        self.assertIn("if: always()", cleanup_step)
        self.assertIn('rm -f "$RUNNER_TEMP/upload-key.jks"', cleanup_step)
        self.assertIn('echo "STORE_PASSWORD="', cleanup_step)

    def test_release_hardening_requires_signer_pin(self):
        workflow = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        self.assertIn('set -- "$@" --require-signer-pin', workflow)
        self.assertNotIn('if [ -n "${EXPECTED_CERT_SHA256:-}" ]', workflow)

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
