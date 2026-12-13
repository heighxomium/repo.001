"""Offline tests of local review orchestration; never run real scanners or fetch skills."""

from __future__ import annotations

import contextlib
import io
import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts.ci import review


class ReviewTests(unittest.TestCase):
    def test_exit_codes_do_not_hide_failures_or_missing_checks(self):
        for statuses, expected in (
            (["passed"], 0), (["passed", "unavailable"], 2),
            (["failed", "unavailable"], 1),
        ):
            with self.subTest(statuses=statuses):
                self.assertEqual(review.report_exit([{"status": s} for s in statuses]), expected)

    def test_tool_output_is_not_returned_by_default(self):
        code, output = review.invoke(
            [review.sys.executable, "-c", "print('SECRET_SENTINEL')"],
            timeout=10, env=dict(os.environ),
        )
        self.assertEqual((code, output), (0, ""))

    def test_timeout_is_a_failure(self):
        with patch.object(review.subprocess, "run", side_effect=subprocess.TimeoutExpired("scanner", 1)):
            self.assertEqual(review.invoke(["scanner"], timeout=1, env={}), (124, ""))

    def test_missing_executable_is_not_a_pass(self):
        with patch.object(review.subprocess, "run", side_effect=FileNotFoundError):
            self.assertEqual(review.invoke(["scanner"], timeout=1, env={}), (126, ""))

    def test_missing_scanners_are_explicitly_unavailable(self):
        with patch.object(review.shutil, "which", return_value=None):
            checks = review.scanner_checks({}, 10)
        self.assertEqual(len(checks), 4)
        self.assertTrue(all(x["status"] == "unavailable" for x in checks))

    def test_mismatched_scanner_versions_are_not_run(self):
        with patch.object(review.shutil, "which", return_value="/scanner"), \
                patch.object(review, "invoke", return_value=(0, "999.0.0")) as invoke:
            checks = review.scanner_checks({}, 10)
        self.assertTrue(all(x["status"] == "unavailable" for x in checks))
        self.assertTrue(all(call.args[0][-1] == "--version" for call in invoke.call_args_list))

    def test_scanners_use_local_rules_and_redaction(self):
        pins = json.loads((review.CONFIG / "versions.json").read_text())
        with patch.object(review.shutil, "which", side_effect=lambda name: f"/{name}"), \
                patch.object(review, "invoke", side_effect=lambda cmd, **kw: (0, pins[cmd[0][1:]])), \
                patch.object(review, "check", return_value={"status": "passed"}) as check:
            review.scanner_checks({}, 10)
        commands = {call.args[0]: call.args[1] for call in check.call_args_list}
        self.assertIn("--redact=100", commands["gitleaks"])
        self.assertIn("--metrics=off", commands["semgrep"])
        self.assertIn(str(review.CONFIG / "semgrep.yml"), commands["semgrep"])
        self.assertNotIn("--config=auto", commands["semgrep"])

    def test_base_cannot_be_an_option(self):
        with self.assertRaises(ValueError):
            review.comparison("--help")

    def test_scope_counts_untracked_and_tracked_changes(self):
        with patch.object(review, "git_output", side_effect=["a" * 40, "b" * 40, "a.py\0b.py\0", "c.py\0",
                                                            "c" * 40]):
            scope = review.comparison("main")
        self.assertEqual(scope["changed_tracked_files"], 2)
        self.assertEqual(scope["untracked_files"], 1)

    def test_skill_fetch_requires_full_pin_and_safe_name(self):
        for source, ref, name in (
            ("https://example.com/o/r", "a" * 40, "skill"),
            ("https://github.com/o/r", "main", "skill"),
            ("https://github.com/o/r", "a" * 40, "../escape"),
        ):
            with self.subTest(source=source, ref=ref, name=name), self.assertRaises(ValueError):
                review.fetch_skill(source, ref, name, {}, 10)

    def test_fetch_never_invokes_a_skill_script_and_checks_provenance(self):
        response = {"ok": True, "provenance": {"commit_sha": "b" * 40}}
        with tempfile.TemporaryDirectory() as temp, \
                patch.object(review, "ROOT", Path(temp)), \
                patch.object(review.shutil, "which", return_value="/drafnir"), \
                patch.object(review, "invoke", return_value=(0, json.dumps(response))) as invoke:
            result = review.fetch_skill("https://github.com/o/r", "a" * 40, "skill", {}, 10)
        self.assertEqual(result["status"], "failed")
        self.assertEqual([x.args[0][2] for x in invoke.call_args_list], ["add-source", "get"])

    def test_reports_do_not_embed_raw_scanner_output(self):
        report = {
            "generated_at": "now", "comparison": {"head_sha": "a" * 40, "merge_base_sha": "b" * 40},
            "checks": [{"name": "gitleaks", "status": "failed", "detail": "Raw output withheld."}],
            "skill": {"path": "skills/pre-pr-review/SKILL.md", "sha256": "c" * 64},
        }
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            review.write_reports(report)
            md = Path(temp, "build/review/report.md").read_text()
            self.assertIn("PENDING", md)
            self.assertIn("NOT RUN", md)
            self.assertEqual(Path(temp, "build/review/report.json").stat().st_mode & 0o777, 0o600)

    def test_setup_error_does_not_run_scanners(self):
        with patch.object(review, "comparison", side_effect=ValueError), \
                patch.object(review, "scanner_checks") as scanners, contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(review.main(["--base", "missing"]), 2)
        scanners.assert_not_called()


if __name__ == "__main__":
    unittest.main()
