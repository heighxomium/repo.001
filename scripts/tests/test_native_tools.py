"""Native scanner bootstrap tests use synthetic archives, never network or real binaries."""

from __future__ import annotations

import hashlib
import io
import json
import os
import shutil
import tarfile
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

from scripts.ci import native_tools as native

PLATFORM_KEY = native.platform_key


class NativeToolsTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.archive = self.root / "fixture.tar.gz"
        self.payload = b"synthetic scanner; must never execute"
        self.make_tar([("gitleaks", self.payload, False)])
        self.manifest = self.root / "manifest.json"
        self.set_manifest()
        for target, value in (("ROOT", self.root), ("MANIFEST", self.manifest)):
            patcher = patch.object(native, target, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        patcher = patch.object(native, "platform_key", return_value="linux-amd64")
        patcher.start()
        self.addCleanup(patcher.stop)

    def make_tar(self, entries):
        with tarfile.open(self.archive, "w:gz") as package:
            for name, data, symlink in entries:
                member = tarfile.TarInfo(name)
                if symlink:
                    member.type = tarfile.SYMTYPE
                    member.linkname = "/tmp/untrusted"
                    package.addfile(member)
                else:
                    member.size = len(data)
                    package.addfile(member, io.BytesIO(data))

    def set_manifest(self, digest=None):
        self.manifest.write_text(json.dumps({"gitleaks": {"version": "8.30.1", "platforms": {
            "linux-amd64": {"url": "https://github.com/gitleaks/gitleaks/releases/download/"
                                    "v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz",
                            "sha256": digest or hashlib.sha256(self.archive.read_bytes()).hexdigest()},
        }}}), encoding="utf-8")

    def install(self, **kwargs):
        return native.install("gitleaks", "8.30.1", timeout=10, **kwargs)

    def fake_download(self, _url, destination, _timeout):
        shutil.copyfile(self.archive, destination)

    def test_download_verify_install_and_offline_reuse(self):
        with patch.object(native, "download", side_effect=self.fake_download) as download:
            binary = self.install()
        self.assertEqual(binary.read_bytes(), self.payload)
        download.assert_called_once()
        with patch.object(native, "download") as download:
            self.assertEqual(self.install(offline=True), binary)
        download.assert_not_called()
        if os.name == "posix":
            self.assertEqual(binary.stat().st_mode & 0o777, 0o700)

    def test_offline_missing_cache_never_downloads(self):
        with patch.object(native, "download") as download, self.assertRaises(native.InstallError):
            self.install(offline=True)
        download.assert_not_called()

    def test_checksum_mismatch_never_installs_binary(self):
        self.set_manifest("0" * 64)
        with patch.object(native, "download", side_effect=self.fake_download), self.assertRaises(native.InstallError):
            self.install()
        self.assertFalse(list((self.root / ".tooling").rglob("gitleaks")))
        self.assertFalse(list((self.root / ".tooling").rglob("install.lock")))

    def test_tampered_cached_binary_is_repaired_from_verified_archive(self):
        with patch.object(native, "download", side_effect=self.fake_download):
            binary = self.install()
        binary.write_bytes(b"tampered")
        with patch.object(native, "download") as download:
            self.install(offline=True)
        download.assert_not_called()
        self.assertEqual(binary.read_bytes(), self.payload)

    def test_tampered_cached_archive_is_rejected_offline(self):
        with patch.object(native, "download", side_effect=self.fake_download):
            binary = self.install()
        (binary.parent / "archive").write_bytes(b"corrupt")
        with self.assertRaises(native.InstallError):
            self.install(offline=True)

    def test_archive_does_not_extract_traversal_paths(self):
        self.make_tar([("../../escaped", b"bad", False), ("gitleaks", self.payload, False)])
        self.set_manifest()
        with patch.object(native, "download", side_effect=self.fake_download):
            binary = self.install()
        self.assertEqual(binary.read_bytes(), self.payload)
        self.assertFalse(list(self.root.rglob("escaped")))

    def test_symlink_or_duplicate_binary_entries_are_rejected(self):
        for entries in (
            [("gitleaks", b"", True)],
            [("gitleaks", self.payload, False), ("gitleaks", self.payload, False)],
        ):
            with self.subTest(entries=entries):
                self.make_tar(entries)
                with self.assertRaises(native.InstallError):
                    native.binary_bytes(self.archive, "gitleaks", False)

    def test_missing_binary_is_rejected(self):
        self.make_tar([("README", b"not a scanner", False)])
        with self.assertRaises(native.InstallError):
            native.binary_bytes(self.archive, "gitleaks", False)

    def test_zip_reads_only_executable(self):
        archive = self.root / "fixture.zip"
        with zipfile.ZipFile(archive, "w") as package:
            package.writestr("../../escaped", "bad")
            package.writestr("gitleaks.exe", self.payload)
        self.assertEqual(native.binary_bytes(archive, "gitleaks", True), self.payload)
        self.assertFalse(list(self.root.rglob("escaped")))

    def test_tooling_symlink_is_rejected(self):
        (self.root / ".tooling").symlink_to(self.root, target_is_directory=True)
        with self.assertRaises(native.InstallError):
            self.install()

    def test_unapproved_url_is_rejected(self):
        data = json.loads(self.manifest.read_text(encoding="utf-8"))
        data["gitleaks"]["platforms"]["linux-amd64"]["url"] = "https://example.com/tool"
        self.manifest.write_text(json.dumps(data), encoding="utf-8")
        with patch.object(native, "download") as download, self.assertRaises(native.InstallError):
            self.install()
        download.assert_not_called()

    def test_platform_normalization_and_unsupported_architecture(self):
        with patch.object(native.platform, "system", return_value="Linux"), \
                patch.object(native.platform, "machine", return_value="x86_64"):
            self.assertEqual(PLATFORM_KEY(), "linux-amd64")
        with (
            patch.object(native.platform, "system", return_value="Linux"),
            patch.object(native.platform, "machine", return_value="riscv64"),
            self.assertRaises(native.InstallError),
        ):
            PLATFORM_KEY()


if __name__ == "__main__":
    unittest.main()
