#!/usr/bin/env python3
"""Offline tests for scripts/security/pin_signer.py.

The pin decides whether a re-signed copy of the app is stopped at launch, so these pin the
three things that can go wrong quietly: an invalid value being accepted, the wrong source
winning (the secret must beat the keystore, because Play App Signing's certificate is not the
upload key), and `keytool`'s output being read into something that is not a fingerprint.
"""
from __future__ import annotations

import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.security import pin_signer

FINGERPRINT_UPPER = ":".join(["AB"] * 32)
FINGERPRINT_FLAT = "AB" * 32
KEYTOOL_OUTPUT = f"""\
Keystore type: PKCS12
Keystore provider: SUN

Your keystore contains 1 entry

Alias name: upload
Creation date: 2026-12-15
Entry type: PrivateKeyEntry
Certificate chain length: 1
Certificate[1]:
Owner: CN=MLBB Plus
Issuer: CN=MLBB Plus
Serial number: 1
Valid from: Tue Dec 15 00:00:00 UTC 2026 until: Wed Dec 15 00:00:00 UTC 2027
Certificate fingerprints:
\t SHA1: 11:22:33
\t SHA256: {FINGERPRINT_UPPER}
Signature algorithm name: SHA256withRSA
"""


def completed(returncode: int = 0, stdout: str = "", stderr: str = "") -> subprocess.CompletedProcess:
    return subprocess.CompletedProcess(args=["keytool"], returncode=returncode, stdout=stdout, stderr=stderr)


def fake_keystore(directory: Path, name: str = "upload.jks") -> Path:
    path = directory / name
    path.write_bytes(b"not really a keystore; keytool is faked")
    return path


class NormaliseTests(unittest.TestCase):
    def test_colon_separated_and_flat_forms_are_the_same_pin(self):
        self.assertEqual(pin_signer.normalise(FINGERPRINT_UPPER), FINGERPRINT_FLAT)
        self.assertEqual(pin_signer.normalise(FINGERPRINT_FLAT.lower()), FINGERPRINT_FLAT)
        self.assertEqual(pin_signer.normalise(f"  {FINGERPRINT_UPPER}\n"), FINGERPRINT_FLAT)

    def test_short_or_non_hex_values_are_refused(self):
        for value in ("", "AB" * 31, "AB" * 33, "ZZ" * 32, "UNPINNED", "not-a-fingerprint"):
            with self.subTest(value=value):
                with self.assertRaises(pin_signer.SignerPinError):
                    pin_signer.normalise(value)


class ResolveTests(unittest.TestCase):
    def test_the_explicit_pin_wins_and_keytool_is_never_asked(self):
        def unreachable(*_args, **_kwargs):  # pragma: no cover - a call here is the failure
            raise AssertionError("the keystore must not be read when the secret is set")

        with tempfile.TemporaryDirectory() as directory:
            keystore = fake_keystore(Path(directory))
            pin, source = pin_signer.resolve(
                {"EXPECTED_CERT_SHA256": FINGERPRINT_UPPER, "KEYSTORE_PATH": str(keystore)},
                runner=unreachable,
            )
        self.assertEqual(pin, FINGERPRINT_FLAT)
        self.assertIn("explicit", source)

    def test_the_keystore_is_read_when_no_pin_is_supplied(self):
        calls: list[list[str]] = []

        def runner(command, **_kwargs):
            calls.append(command)
            return completed(stdout=KEYTOOL_OUTPUT)

        with tempfile.TemporaryDirectory() as directory:
            keystore = fake_keystore(Path(directory))
            pin, source = pin_signer.resolve(
                {"KEYSTORE_PATH": str(keystore), "STORE_PASSWORD": "secret", "KEY_ALIAS": "upload"},
                runner=runner,
            )
        self.assertEqual(pin, FINGERPRINT_FLAT)
        self.assertIn("upload keystore", source)
        self.assertIn("-storepass:env", calls[0], "the password must not reach argv first")

    def test_an_unpinned_build_is_reported_not_invented(self):
        pin, reason = pin_signer.resolve({}, runner=lambda *a, **k: completed())
        self.assertIsNone(pin)
        self.assertIn("UNPINNED", reason)

    def test_the_literal_unpinned_is_treated_as_absent(self):
        pin, reason = pin_signer.resolve({"EXPECTED_CERT_SHA256": "UNPINNED"}, runner=lambda *a, **k: completed())
        self.assertIsNone(pin)
        self.assertIn("UNPINNED", reason)


class KeystoreTests(unittest.TestCase):
    def test_keytool_failing_on_storepass_env_falls_back_to_the_literal_flag(self):
        commands: list[list[str]] = []

        def runner(command, **_kwargs):
            commands.append(command)
            if "-storepass:env" in command:
                return completed(returncode=1, stderr="Illegal option: -storepass:env")
            return completed(stdout=KEYTOOL_OUTPUT)

        with tempfile.TemporaryDirectory() as directory:
            keystore = fake_keystore(Path(directory))
            pin = pin_signer.from_keystore(str(keystore), store_password="secret", runner=runner)
        self.assertEqual(pin, FINGERPRINT_FLAT)
        self.assertEqual(len(commands), 2)
        self.assertIn("-storepass", commands[1])
        self.assertIn("secret", commands[1])

    def test_an_unreadable_keystore_is_an_error(self):
        def runner(_command, **_kwargs):
            return completed(returncode=1, stderr="keytool error: java.io.IOException: keystore password was incorrect")

        with tempfile.TemporaryDirectory() as directory:
            keystore = fake_keystore(Path(directory))
            with self.assertRaises(pin_signer.SignerPinError) as raised:
                pin_signer.from_keystore(str(keystore), store_password="wrong", runner=runner)
        self.assertIn("password", str(raised.exception))

    def test_output_without_a_sha256_line_is_an_error(self):
        def runner(_command, **_kwargs):
            return completed(stdout="Your keystore contains 1 entry\n")

        with tempfile.TemporaryDirectory() as directory:
            keystore = fake_keystore(Path(directory))
            with self.assertRaises(pin_signer.SignerPinError):
                pin_signer.from_keystore(str(keystore), runner=runner)

    def test_a_missing_keystore_file_is_an_error(self):
        with self.assertRaises(pin_signer.SignerPinError):
            pin_signer.from_keystore("/nonexistent/upload.jks", runner=lambda *a, **k: completed())


class RunTests(unittest.TestCase):
    def test_a_resolved_pin_is_exported_for_the_next_steps(self):
        with tempfile.TemporaryDirectory() as directory:
            github_env = Path(directory) / "github_env"
            github_env.write_text("", encoding="utf-8")
            output = StringIO()
            with redirect_stdout(output):
                code = pin_signer.run(
                    {"EXPECTED_CERT_SHA256": FINGERPRINT_UPPER, "GITHUB_ENV": str(github_env)}
                )
            exported = github_env.read_text(encoding="utf-8")
        self.assertEqual(code, 0)
        self.assertEqual(exported.strip(), f"EXPECTED_CERT_SHA256={FINGERPRINT_FLAT}")
        self.assertIn(FINGERPRINT_FLAT[:16], output.getvalue())

    def test_without_github_env_the_pin_is_printed(self):
        output = StringIO()
        with redirect_stdout(output):
            code = pin_signer.run({"EXPECTED_CERT_SHA256": FINGERPRINT_UPPER})
        self.assertEqual(code, 0)
        self.assertIn(f"EXPECTED_CERT_SHA256={FINGERPRINT_FLAT}", output.getvalue())

    def test_an_invalid_pin_fails_the_step_and_exports_nothing(self):
        with tempfile.TemporaryDirectory() as directory:
            github_env = Path(directory) / "github_env"
            github_env.write_text("", encoding="utf-8")
            stdout, stderr = StringIO(), StringIO()
            with redirect_stdout(stdout), redirect_stderr(stderr):
                code = pin_signer.run({"EXPECTED_CERT_SHA256": "nope", "GITHUB_ENV": str(github_env)})
            exported = github_env.read_text(encoding="utf-8")
        self.assertEqual(code, 1)
        self.assertEqual(exported, "")
        self.assertIn("::error::", stderr.getvalue())

    def test_no_pin_available_warns_and_still_succeeds(self):
        stdout = StringIO()
        with redirect_stdout(stdout):
            code = pin_signer.run({})
        self.assertEqual(code, 0)
        self.assertIn("::warning::", stdout.getvalue())


if __name__ == "__main__":
    unittest.main()
