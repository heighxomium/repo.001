#!/usr/bin/env python3
"""Offline tests for scripts/security/hardening_lanes.py and the hardening documentation."""

from __future__ import annotations

import json
import os
import sys
import tempfile
import unittest
import zipfile
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[3]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from support.scripts.security import hardening_lanes as hardening

DOC = ROOT / "support" / "docs" / "main" / "hardening.md"

MAPPING_FIXTURE = """\
com.mlbb.plus.ui.MainActivity -> com.mlbb.plus.ui.MainActivity:
    void onCreate(android.os.Bundle) -> onCreate
com.mlbb.plus.ui.HomeKt -> a.a.a:
    void HomeScreen() -> a
com.mlbb.plus.ui.model.GameData -> a.a.b:
com.mlbb.plus.ui.model.Hero -> a.a.c:
    int getId() -> a
com.mlbb.plus.ui.theme.AppTheme -> a.a.d:
com.mlbb.plus.ui.widgets.JetOverlay -> a.a.e:
com.mlbb.plus.security.RootDetector -> a.a.f:
androidx.compose.runtime.Composer -> androidx.compose.runtime.Composer:
"""

UNDEOBFUSCATED_MAPPING_FIXTURE = """\
com.mlbb.plus.ui.MainActivity -> com.mlbb.plus.ui.MainActivity:
com.mlbb.plus.ui.HomeKt -> com.mlbb.plus.ui.HomeKt:
com.mlbb.plus.ui.model.GameData -> com.mlbb.plus.ui.model.GameData:
com.mlbb.plus.ui.model.Hero -> com.mlbb.plus.ui.model.Hero:
com.mlbb.plus.ui.theme.AppTheme -> com.mlbb.plus.ui.theme.AppTheme:
com.mlbb.plus.ui.widgets.JetOverlay -> com.mlbb.plus.ui.widgets.JetOverlay:
com.mlbb.plus.security.RootDetector -> com.mlbb.plus.security.RootDetector:
"""


def make_apk(
    path: Path,
    entries=(
        "AndroidManifest.xml",
        "classes.dex",
        "resources.arsc",
        "lib/arm64-v8a/libsentinel.so",
        "lib/armeabi-v7a/libsentinel.so",
        "assets/integrity/bundled.sha256",
    ),
) -> Path:
    with zipfile.ZipFile(path, "w") as archive:
        for entry in entries:
            archive.writestr(entry, b"stub")
    return path


class LaneRegistryTests(unittest.TestCase):
    def test_every_requested_lane_is_registered_once(self):
        ids = [lane["id"] for lane in hardening.LANES]
        self.assertEqual(len(ids), len(set(ids)), "lane ids must be unique")
        self.assertEqual(
            ids, ["r8", "andresguard", "obfuscapk", "rootbeer", "rasp", "play-integrity", "native"]
        )

    def test_lane_fields_are_valid(self):
        for lane in hardening.LANES:
            with self.subTest(lane=lane["id"]):
                self.assertIn(lane["status"], hardening.STATUS_LABELS)
                for field in ("tool", "stage", "where"):
                    self.assertTrue(lane[field].strip(), f"{lane['id']} is missing {field}")

    def test_play_integrity_is_deferred(self):
        lane = next(lane for lane in hardening.LANES if lane["id"] == "play-integrity")
        self.assertEqual(lane["status"], "deferred")

    def test_play_integrity_kotlin_status_agrees_with_the_registry(self):
        lane = next(lane for lane in hardening.LANES if lane["id"] == "play-integrity")
        source = (ROOT / "app/src/main/java/com/mlbb/plus/security/PlayIntegrity.kt").read_text(encoding="utf-8")
        self.assertIn(f'STATUS: String = "{lane["status"]}"', source)
        if lane["status"] != "applied":
            self.assertIn("IS_AVAILABLE: Boolean = false", source)

    def test_documentation_table_matches_the_registry(self):
        self.assertTrue(DOC.is_file(), f"missing {DOC}")
        rows = [
            line
            for line in DOC.read_text(encoding="utf-8").splitlines()
            if line.startswith("| `") and line.count("|") >= 6
        ]
        documented = {}
        for line in rows:
            cells = [cell.strip().strip("`") for cell in line.strip("|").split("|")]
            if len(cells) < 5 or cells[0] not in {lane["id"] for lane in hardening.LANES}:
                continue
            documented[cells[0]] = cells
        self.assertEqual(
            sorted(documented),
            sorted(lane["id"] for lane in hardening.LANES),
            "support/docs/main/hardening.md must document every lane exactly once",
        )
        for lane in hardening.LANES:
            with self.subTest(lane=lane["id"]):
                cells = documented[lane["id"]]
                self.assertEqual(cells[1], lane["tool"], "tool name drift")
                self.assertEqual(cells[3], hardening.STATUS_LABELS[lane["status"]], "status drift")

    def test_documentation_where_column_points_at_real_files(self):
        # `where` lists backticked paths first, then free text; every path must exist so the
        # table cannot rot into references to removed files.
        rows = [
            line for line in DOC.read_text(encoding="utf-8").splitlines()
            if line.startswith("| `") and line.count("|") >= 6
        ]
        for line in rows:
            cells = [cell.strip() for cell in line.strip("|").split("|")]
            if len(cells) < 5 or cells[0].strip("`") not in {lane["id"] for lane in hardening.LANES}:
                continue
            for piece in cells[4].split(","):
                token = piece.strip().strip("`").strip()
                if not token or " " in token or "/" not in token:
                    continue
                self.assertTrue((ROOT / token).exists(), f"{cells[0]}: missing referenced path {token}")

    def test_documentation_stage_matches_the_registry(self):
        rows = [
            line for line in DOC.read_text(encoding="utf-8").splitlines()
            if line.startswith("| `") and line.count("|") >= 6
        ]
        documented = {}
        for line in rows:
            cells = [cell.strip().strip("`") for cell in line.strip("|").split("|")]
            if len(cells) >= 5 and cells[0] in {lane["id"] for lane in hardening.LANES}:
                documented[cells[0]] = cells
        for lane in hardening.LANES:
            with self.subTest(lane=lane["id"]):
                self.assertEqual(documented[lane["id"]][2], lane["stage"], "stage drift")

    def test_list_json_matches_registry(self):
        output = StringIO()
        with redirect_stdout(output):
            self.assertEqual(hardening.list_lanes(as_json=True), 0)
        listed = json.loads(output.getvalue())
        self.assertEqual([lane["id"] for lane in listed], [lane["id"] for lane in hardening.LANES])
        self.assertEqual(listed[0]["status_label"], "Applied")


class VerifyApkTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory(prefix="hardening-")
        self.addCleanup(self.temp_dir.cleanup)
        self.root = Path(self.temp_dir.name)

    def write_mapping(self, content: str) -> Path:
        path = self.root / "mapping.txt"
        path.write_text(content, encoding="utf-8")
        return path

    def fake_apkanalyzer(self, output: str, exit_code: int = 0) -> Path:
        script = self.root / "apkanalyzer"
        script.write_text(f"#!/bin/sh\necho '{output}'\nexit {exit_code}\n", encoding="utf-8")
        script.chmod(0o755)
        return script

    def test_missing_apk_fails_without_raising(self):
        checks, failures = hardening.verify_apk(self.root / "missing.apk", None, None)
        self.assertEqual([check.status for check in checks], ["fail"])
        self.assertTrue(failures)

    def test_not_a_zip_fails(self):
        apk = self.root / "broken.apk"
        apk.write_bytes(b"not a zip")
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertEqual(checks[0].status, "fail")
        self.assertIn("unreadable APK", failures[0])

    def test_complete_apk_passes_entries_and_skips_unavailable_checks(self):
        apk = make_apk(self.root / "app.apk")
        checks, failures = hardening.verify_apk(apk, None, None)
        statuses = {check.name: check.status for check in checks}
        self.assertEqual(statuses["apk entries"], "pass")
        self.assertEqual(statuses["r8 mapping"], "skip")
        self.assertEqual(statuses["manifest debuggable"], "skip")
        self.assertEqual(failures, [])

    def test_missing_entry_is_a_failure(self):
        apk = make_apk(self.root / "app.apk", entries=("AndroidManifest.xml",))
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertEqual(checks[1].status, "fail")
        self.assertIn("classes.dex", failures[0])

    def test_missing_native_sentinel_is_a_failure(self):
        # Deleting libsentinel.so is the cheapest possible patch of the launch gate,
        # so the shipped artifact must fail the gate without it.
        apk = make_apk(
            self.root / "app.apk",
            entries=("AndroidManifest.xml", "classes.dex", "resources.arsc"),
        )
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertEqual(checks[1].status, "fail")
        self.assertIn("libsentinel.so", failures[0])

    def test_missing_asset_manifest_is_a_failure(self):
        # Without `integrity/bundled.sha256` the app reports NOT_CHECKED at every launch, so a
        # copy with edited data would still look hardened. The gate refuses to ship that.
        apk = make_apk(
            self.root / "app.apk",
            entries=(
                "AndroidManifest.xml",
                "classes.dex",
                "resources.arsc",
                "lib/arm64-v8a/libsentinel.so",
                "lib/armeabi-v7a/libsentinel.so",
            ),
        )
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertEqual(checks[1].status, "fail")
        self.assertIn("assets/integrity/bundled.sha256", failures[0])

    def test_arm64_only_apk_fails_the_universal_gate(self):
        # The release output is universal (arm64-v8a + armeabi-v7a); an artifact that
        # carries the sentinel under one ABI only is not the build this gate accepts.
        apk = make_apk(
            self.root / "app.apk",
            entries=(
                "AndroidManifest.xml",
                "classes.dex",
                "resources.arsc",
                "lib/arm64-v8a/libsentinel.so",
            ),
        )
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertEqual(checks[1].status, "fail")
        self.assertIn("lib/armeabi-v7a/libsentinel.so", failures[0])

    def test_renamed_classes_pass_and_kept_classes_do_not_count(self):
        apk = make_apk(self.root / "app.apk")
        mapping = self.write_mapping(MAPPING_FIXTURE)
        checks, _failures = hardening.verify_apk(apk, mapping, None)
        r8 = next(check for check in checks if check.name == "r8 mapping")
        self.assertEqual(r8.status, "pass")
        renamed = hardening._renamed_app_classes(mapping)
        self.assertIn("com.mlbb.plus.ui.model.GameData", renamed)
        self.assertNotIn("com.mlbb.plus.ui.MainActivity", renamed)

    def test_unrenamed_mapping_fails(self):
        apk = make_apk(self.root / "app.apk")
        mapping = self.write_mapping(UNDEOBFUSCATED_MAPPING_FIXTURE)
        checks, failures = hardening.verify_apk(apk, mapping, None)
        r8 = next(check for check in checks if check.name == "r8 mapping")
        self.assertEqual(r8.status, "fail")
        self.assertTrue(any("renamed app classes" in failure for failure in failures))

    def test_missing_mapping_file_fails(self):
        apk = make_apk(self.root / "app.apk")
        checks, _failures = hardening.verify_apk(apk, self.root / "nope.txt", None)
        r8 = next(check for check in checks if check.name == "r8 mapping")
        self.assertEqual(r8.status, "fail")

    def test_debuggable_true_fails_and_false_passes(self):
        apk = make_apk(self.root / "app.apk")
        mapping = self.write_mapping(MAPPING_FIXTURE)
        checks, failures = hardening.verify_apk(apk, mapping, str(self.fake_apkanalyzer("true")))
        flag = next(check for check in checks if check.name == "manifest debuggable")
        self.assertEqual(flag.status, "fail")
        self.assertTrue(any("debuggable" in failure for failure in failures))

        checks, failures = hardening.verify_apk(apk, mapping, str(self.fake_apkanalyzer("false")))
        flag = next(check for check in checks if check.name == "manifest debuggable")
        self.assertEqual(flag.status, "pass")
        self.assertEqual(failures, [])

    def test_apkanalyzer_error_is_skipped_not_failed(self):
        apk = make_apk(self.root / "app.apk")
        mapping = self.write_mapping(MAPPING_FIXTURE)
        checks, failures = hardening.verify_apk(apk, mapping, str(self.fake_apkanalyzer("boom", exit_code=3)))
        flag = next(check for check in checks if check.name == "manifest debuggable")
        self.assertEqual(flag.status, "skip")
        self.assertEqual(failures, [])

    def test_report_is_written_atomically_and_reflects_failures(self):
        apk = make_apk(self.root / "app.apk", entries=("AndroidManifest.xml",))
        checks, failures = hardening.verify_apk(apk, None, None)
        report_path = self.root / "out" / "report.json"
        hardening.write_report(report_path, hardening.build_report(apk, checks, failures))
        report = json.loads(report_path.read_text(encoding="utf-8"))
        self.assertFalse(report["ok"])
        self.assertEqual(report["apk_bytes"], apk.stat().st_size)
        self.assertEqual(report["failures"], failures)
        self.assertEqual([lane["id"] for lane in report["lanes"]], [lane["id"] for lane in hardening.LANES])
        self.assertEqual(list(report_path.parent.glob(".report-*")), [], "temp file left behind")

    def test_signer_cert_pin_is_optional_by_default(self):
        apk = make_apk(self.root / "app.apk")
        checks, failures = hardening.verify_apk(apk, None, None)
        self.assertNotIn("signer cert pinned", {check.name for check in checks})
        self.assertEqual(failures, [])

    def test_required_signer_cert_pin_fails_when_unset(self):
        apk = make_apk(self.root / "app.apk")
        with mock.patch.dict(os.environ, {}, clear=True):
            checks, failures = hardening.verify_apk(apk, None, None, require_pin=True)
        pin = next(check for check in checks if check.name == "signer cert pinned")
        self.assertEqual(pin.status, "fail")
        self.assertTrue(any("signer cert pinned" in failure for failure in failures))

    def test_required_signer_cert_pin_rejects_the_default_and_bad_values(self):
        apk = make_apk(self.root / "app.apk")
        for value in ("", "UNPINNED", "not-a-digest", "AB" * 31):
            with self.subTest(value=value), mock.patch.dict(os.environ, {"EXPECTED_CERT_SHA256": value}):
                checks, _failures = hardening.verify_apk(apk, None, None, require_pin=True)
                pin = next(check for check in checks if check.name == "signer cert pinned")
                self.assertEqual(pin.status, "fail")

    def test_required_signer_cert_pin_accepts_a_sha256(self):
        apk = make_apk(self.root / "app.apk")
        digest = "ab" * 32
        with mock.patch.dict(os.environ, {"EXPECTED_CERT_SHA256": digest}):
            checks, failures = hardening.verify_apk(apk, None, None, require_pin=True)
        pin = next(check for check in checks if check.name == "signer cert pinned")
        self.assertEqual(pin.status, "pass")
        self.assertEqual(failures, [])

    @staticmethod
    def verify_quietly(apk, **kwargs) -> int:
        """Verify an APK with its human-facing output captured.

        The [PASS]/[FAIL] lines the verifier prints are its interface, but in a test run
        they land in CI logs where a deliberate [FAIL] fixture looks like a broken
        build — so the streams are swallowed here.
        """
        with redirect_stdout(StringIO()), redirect_stderr(StringIO()):
            return hardening.verify(apk, **kwargs)

    def test_require_signer_pin_exit_code(self):
        apk = make_apk(self.root / "app.apk")
        with mock.patch.dict(os.environ, {"EXPECTED_CERT_SHA256": "UNPINNED"}):
            self.assertEqual(self.verify_quietly(apk, require_signer_pin=True), 1)
        with mock.patch.dict(os.environ, {"EXPECTED_CERT_SHA256": "cd" * 32}):
            self.assertEqual(self.verify_quietly(apk, require_signer_pin=True), 0)

    def test_verify_apk_exit_codes(self):
        apk = make_apk(self.root / "app.apk")
        self.assertEqual(self.verify_quietly(apk), 0)
        broken = make_apk(self.root / "broken.apk", entries=("AndroidManifest.xml",))
        self.assertEqual(self.verify_quietly(broken), 1)

    def test_apk_with_json_dataset_fails(self):
        entries = (*hardening.APK_REQUIRED_ENTRIES, "assets/catalog/heroes.json", "assets/heroes/portraits/1.webp")
        apk = make_apk(self.root / "leak.apk", entries=entries)
        checks, failures = hardening.verify_apk(apk, None, None)
        check = next(item for item in checks if item.name == "no bundled datasets")
        self.assertEqual(check.status, "fail")
        self.assertIn("assets/catalog/heroes.json", check.detail)
        self.assertTrue(any("no bundled datasets" in failure for failure in failures))

    def test_apk_manifest_listing_json_dataset_fails(self):
        apk = self.root / "stale_manifest.apk"
        with zipfile.ZipFile(apk, "w") as archive:
            for entry in hardening.APK_REQUIRED_ENTRIES:
                if entry == "assets/integrity/bundled.sha256":
                    archive.writestr(entry, "00" * 32 + "  catalog/heroes.json\n")
                else:
                    archive.writestr(entry, b"stub")
        checks, failures = hardening.verify_apk(apk, None, None)
        check = next(item for item in checks if item.name == "no bundled datasets")
        self.assertEqual(check.status, "fail")
        self.assertIn("catalog/heroes.json", check.detail)
        self.assertTrue(any("no bundled datasets" in failure for failure in failures))

    def test_clean_apk_with_webp_and_filtered_manifest_passes(self):
        apk = self.root / "clean.apk"
        with zipfile.ZipFile(apk, "w") as archive:
            for entry in (*hardening.APK_REQUIRED_ENTRIES, "assets/heroes/portraits/1.webp"):
                if entry == "assets/integrity/bundled.sha256":
                    archive.writestr(
                        entry,
                        "# sha256  path - non-dataset packaged assets\n"
                        + ("11" * 32)
                        + "  heroes/portraits/1.webp\n",
                    )
                else:
                    archive.writestr(entry, b"stub")
        checks, failures = hardening.verify_apk(apk, None, None)
        check = next(item for item in checks if item.name == "no bundled datasets")
        self.assertEqual(check.status, "pass")
        self.assertEqual(failures, [])

    def test_aab_no_bundled_datasets(self):
        apk = make_apk(self.root / "app.apk")
        clean_aab = self.root / "clean.aab"
        with zipfile.ZipFile(clean_aab, "w") as archive:
            archive.writestr("base/assets/heroes/portraits/1.webp", b"webp")
            archive.writestr("base/assets/integrity/bundled.sha256", ("22" * 32) + "  heroes/portraits/1.webp\n")
        self.assertEqual(self.verify_quietly(apk, aab=clean_aab), 0)

        leaky_aab = self.root / "leak.aab"
        with zipfile.ZipFile(leaky_aab, "w") as archive:
            archive.writestr("base/assets/guides/roam/meta.json", b"{}")
        self.assertEqual(self.verify_quietly(apk, aab=leaky_aab), 1)

        feature_leaky_aab = self.root / "feature_leak.aab"
        with zipfile.ZipFile(feature_leaky_aab, "w") as archive:
            archive.writestr("feature_data/assets/catalog/heroes.json", b"{}")
        self.assertEqual(self.verify_quietly(apk, aab=feature_leaky_aab), 1)


if __name__ == "__main__":
    unittest.main()
