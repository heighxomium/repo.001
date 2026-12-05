"""Compile and behavior checks for the native integrity sentinel (sentinel.cpp).

The sentinel has two code paths: the Android path (JNI_OnLoad, /proc, the APK
signing-block parser) and a host test driver behind -DSENTINEL_HOST_TEST. The
first quality sweep of this file found a defect the host path could not see
(<cstdlib> only included on the host side, breaking the NDK build), so both
paths are now compile-checked here, and the parser's verdicts are pinned down
against synthetic APKs with a real APK Signing Block layout.

Runs in plain `python3 -m unittest discover -s scripts`; needs any C++17
compiler (g++/clang++) and skips cleanly when none is installed.
"""

from __future__ import annotations

import hashlib
import shutil
import struct
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SENTINEL = ROOT / "app" / "src" / "main" / "cpp" / "sentinel.cpp"
JNI_STUB = ROOT / "scripts" / "testdata" / "jni-stub"

CXX = shutil.which("g++") or shutil.which("clang++")

# A synthetic certificate; the parser must hash it to hashlib's independent value.
CERT = bytes(range(256)) * 2
CERT_SHA256 = hashlib.sha256(CERT).hexdigest()
# The committed test key's role in the policy: reported, never refused
# (SignerKind.resolve checks it before the pin; the sentinel mirrors that).
TEST_CERT = b"\x30\x82" * 32
TEST_CERT_SHA256 = hashlib.sha256(TEST_CERT).hexdigest()
PIN_DEFINES = [
    "-DSENTINEL_HAS_PIN=1",
    "-DSENTINEL_SALT=12345u",
    f'-DSENTINEL_PIN_HEX="{CERT_SHA256}"',
    f'-DSENTINEL_TEST_KEY_HEX="{TEST_CERT_SHA256}"',
    '-DSENTINEL_APP_PACKAGE="com.mlbb.plus"',
]


def _lp(payload: bytes) -> bytes:
    """u32-length-prefixed blob, the APK signing scheme's primitive."""
    return struct.pack("<I", len(payload)) + payload


def _signing_block(cert: bytes) -> bytes:
    signed_data = _lp(b"") + _lp(_lp(cert))  # digests=[], certificates=[cert]
    signer = _lp(signed_data) + _lp(b"") + _lp(b"")  # signedData, signatures, publicKey
    pair = struct.pack("<I", 0x7109871A) + _lp(_lp(signer))
    pairs = struct.pack("<Q", len(pair)) + pair
    block_size = len(pairs) + 8 + 16
    return (
        struct.pack("<Q", block_size)
        + pairs
        + struct.pack("<Q", block_size)
        + b"APK Sig Block 42"
    )


def make_apk(path: Path, cert: bytes, with_block: bool = True) -> None:
    content = b"CONTENT"
    cd = b"CENTRAL-DIRECTORY"
    block = _signing_block(cert) if with_block else b""
    cd_offset = len(content) + len(block)
    eocd = b"PK\x05\x06" + struct.pack("<HHHHIIH", 0, 0, 1, 1, len(cd), cd_offset, 0)
    path.write_bytes(content + block + cd + eocd)


@unittest.skipUnless(CXX, "no C++ compiler on PATH")
class SentinelCompileTest(unittest.TestCase):
    """Both code paths must compile with warnings enabled."""

    def compile(self, *defines: str, host: bool) -> None:
        with tempfile.TemporaryDirectory() as work:
            command = [CXX, "-std=c++17", "-Wall", "-Wextra", "-O2", "-fsyntax-only"]
            if host:
                command += ["-DSENTINEL_HOST_TEST"]
            else:
                command += ["-I", str(JNI_STUB)]
            command += list(defines) + [str(SENTINEL)]
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_android_path_compiles_pinned(self) -> None:
        self.compile(*PIN_DEFINES, host=False)

    def test_android_path_compiles_unpinned(self) -> None:
        self.compile("-DSENTINEL_HAS_PIN=0", "-DSENTINEL_SALT=1u",
                     '-DSENTINEL_PIN_HEX=""', '-DSENTINEL_APP_PACKAGE="com.mlbb.plus"',
                     host=False)

    def test_host_path_compiles(self) -> None:
        self.compile(*PIN_DEFINES, host=True)


@unittest.skipUnless(CXX, "no C++ compiler on PATH")
class SentinelBehaviorTest(unittest.TestCase):
    """The parser's verdicts against synthetic APKs (host driver)."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.work = Path(tempfile.mkdtemp(prefix="sentinel-test-"))
        cls.binary = cls.work / "sentinel_host"
        subprocess.run(
            [CXX, "-std=c++17", "-O2", "-DSENTINEL_HOST_TEST", *PIN_DEFINES,
             str(SENTINEL), "-o", str(cls.binary)],
            check=True, capture_output=True,
        )
        make_apk(cls.work / "good.apk", CERT)
        make_apk(cls.work / "tampered.apk", bytes(b ^ 0x5A for b in CERT))
        make_apk(cls.work / "testkey.apk", TEST_CERT)
        make_apk(cls.work / "nosig.apk", CERT, with_block=False)

    @classmethod
    def tearDownClass(cls) -> None:
        shutil.rmtree(cls.work, ignore_errors=True)

    def run_case(self, apk: str, package: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [str(self.binary), str(self.work / apk), package, "x"],
            capture_output=True, text=True,
        )

    def test_good_apk_with_official_package_runs(self) -> None:
        result = self.run_case("good.apk", "com.mlbb.plus")
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertIn(CERT_SHA256, result.stdout)

    def test_subprocess_package_runs(self) -> None:
        self.assertEqual(self.run_case("good.apk", "com.mlbb.plus:widget").returncode, 0)

    def test_tampered_certificate_is_refused(self) -> None:
        result = self.run_case("tampered.apk", "com.mlbb.plus")
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("PIN mismatch", result.stdout)

    def test_renamed_package_is_refused(self) -> None:
        result = self.run_case("good.apk", "com.evil.clone")
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("PKG mismatch", result.stdout)

    def test_test_key_signed_build_runs_as_report_only_tier(self) -> None:
        # Parity with SignerKind.resolve: a test-signed build of a pinned release is
        # informational ("Test-signed build"), never a refusal — the card and the gate
        # must not disagree, or a dev sideload would crash after pinning a real key.
        result = self.run_case("testkey.apk", "com.mlbb.plus")
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertIn("PIN test-key", result.stdout)

    def test_missing_signature_block_fails_open(self) -> None:
        result = self.run_case("nosig.apk", "com.mlbb.plus")
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertIn("CERT none", result.stdout)


if __name__ == "__main__":  # pragma: no cover
    unittest.main()
