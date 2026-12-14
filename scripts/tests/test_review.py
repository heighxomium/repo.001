"""Offline tests of local review orchestration; never run real scanners or fetch skills."""

from __future__ import annotations

import contextlib
import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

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

    def test_timeout_is_a_failure_and_stops_process_group(self):
        process = Mock(pid=12345)
        process.wait.side_effect = [subprocess.TimeoutExpired("scanner", 1), None]
        with patch.object(review.subprocess, "Popen", return_value=process), \
                patch.object(review.os, "killpg") as kill:
            self.assertEqual(review.invoke(["scanner"], timeout=1, env={}), (124, ""))
        if os.name == "posix":
            kill.assert_called_once_with(12345, review.signal.SIGKILL)

    def test_missing_executable_is_not_a_pass(self):
        with patch.object(review.subprocess, "Popen", side_effect=FileNotFoundError):
            self.assertEqual(review.invoke(["scanner"], timeout=1, env={}), (126, ""))

    def test_missing_scanners_are_explicitly_unavailable(self):
        with patch.object(review.shutil, "which", return_value=None), \
                patch.object(review.native_tools, "install", side_effect=review.native_tools.InstallError("blocked")):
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
        # tooling/review is local configuration and is not committed, so the pinned config this
        # assertion needs is built here instead of being assumed to exist in the checkout.
        pins = {name: "1.2.3" for name in review.SCANNERS}
        with tempfile.TemporaryDirectory() as temp:
            config = Path(temp)
            (config / "versions.json").write_text(json.dumps(pins), encoding="utf-8")
            (config / "gitleaks.toml").write_text("[extend]\nuseDefault = true\n", encoding="utf-8")
            (config / "semgrep.yml").write_text("rules: []\n", encoding="utf-8")
            with patch.object(review, "CONFIG", config), \
                    patch.object(review.shutil, "which", side_effect=lambda name: f"/{name}"), \
                    patch.object(review, "invoke", side_effect=lambda cmd, **kw: (0, pins[cmd[0][1:]])), \
                    patch.object(review, "check", return_value={"status": "passed"}) as check:
                review.scanner_checks({}, 10)
            semgrep_rules = str(config / "semgrep.yml")
        commands = {call.args[0]: call.args[1] for call in check.call_args_list}
        self.assertIn("--redact=100", commands["gitleaks"])
        self.assertIn("--metrics=off", commands["semgrep"])
        self.assertIn(semgrep_rules, commands["semgrep"])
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
                patch.object(review, "managed_drafnir", return_value="/drafnir"), \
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


class ReviewCliTests(unittest.TestCase):
    def parse_error(self, arguments):
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit) as error:
            review.parse_args(arguments)
        self.assertEqual(error.exception.code, 2)

    def test_list_and_tool_modes_need_no_base(self):
        self.assertTrue(review.parse_args(["--list-checks"]).list_checks)
        self.assertTrue(review.parse_args(["--check-tools"]).check_tools)
        self.parse_error([])
        self.parse_error(["--dry-run"])

    def test_selection_is_explicit_repeatable_and_validated(self):
        args = review.parse_args(["--base", "HEAD", "--only", "ruff,assets", "--only", "node-tests"])
        self.assertEqual(args.selected, {"ruff", "assets", "node-tests"})
        self.assertNotIn("semgrep", review.parse_args(["--base", "HEAD", "--skip", "semgrep"]).selected)
        self.parse_error(["--base", "HEAD", "--only", "unknown"])
        self.parse_error(["--base", "HEAD", "--only", "ruff,"])
        self.parse_error(["--base", "HEAD", "--only", "ruff", "--skip", "assets"])
        self.parse_error(["--bas", "HEAD"])

    def test_timeout_overrides_are_bounded_and_unique(self):
        args = review.parse_args(["--base", "HEAD", "--timeout", "120", "--check-timeout", "assets=10"])
        self.assertEqual(args.timeouts, {"assets": 10})
        for extra in (
            ["--timeout", "0"], ["--timeout", "86401"], ["--timeout", "1.5"],
            ["--check-timeout", "other=2"], ["--check-timeout", "ruff=-1"],
            ["--check-timeout", "ruff=2", "--check-timeout", "ruff=3"],
        ):
            self.parse_error(["--base", "HEAD", *extra])

    def test_conflicting_fetch_modes_fail_before_any_execution(self):
        fetch = ["--fetch-skill", "--skill-source", "https://github.com/o/r",
                 "--skill-ref", "a" * 40, "--skill-name", "skill"]
        self.parse_error(["--base", "HEAD", "--offline", *fetch])
        self.parse_error(["--check-tools", *fetch])
        self.parse_error(["--base", "HEAD", "--fetch-skill"])
        self.parse_error(["--base", "HEAD", "--skill-name", "skill"])
        self.parse_error(["--base", "HEAD", *fetch[:-3], "main", "--skill-name", "skill"])

    def test_list_checks_never_launches_processes(self):
        with patch.object(review, "invoke") as invoke, patch.object(review, "comparison") as comparison, \
                contextlib.redirect_stdout(io.StringIO()) as stdout:
            self.assertEqual(review.main(["--list-checks", "--format", "json"]), 0)
        self.assertEqual(len(json.loads(stdout.getvalue())["checks"]), len(review.CHECKS))
        invoke.assert_not_called()
        comparison.assert_not_called()

    def test_partial_and_dry_runs_cannot_pass_as_complete(self):
        args = review.parse_args(["--base", "HEAD", "--dry-run", "--only", "ruff"])
        with patch.object(review, "invoke") as invoke:
            results = review.execute_checks(args, {}, {})
        invoke.assert_not_called()
        self.assertEqual(len(results), len(review.CHECKS))
        self.assertEqual(review.report_exit(results), 2)
        self.assertEqual(next(x for x in results if x["id"] == "ruff")["status"], "planned")
        self.assertEqual(next(x for x in results if x["id"] == "assets")["status"], "skipped")
        self.assertEqual(review.report_exit([]), 2)

    def test_fail_fast_records_remaining_checks_as_skipped(self):
        args = review.parse_args(["--base", "HEAD", "--fail-fast"])
        with patch.object(review, "check", return_value={"name": "diff", "status": "failed"}) as check, \
                patch.object(review, "scanner_checks") as scanners:
            results = review.execute_checks(args, {"merge_base_sha": "a" * 40}, {})
        check.assert_called_once()
        scanners.assert_not_called()
        self.assertEqual(review.report_exit(results), 1)
        self.assertTrue(all(x["status"] == "skipped" for x in results[1:]))

    def test_per_check_timeout_reaches_executor(self):
        args = review.parse_args(["--base", "HEAD", "--only", "assets", "--check-timeout", "assets=17"])
        with patch.object(review, "check", return_value={"name": "assets", "status": "passed"}) as check:
            review.execute_checks(args, {"merge_base_sha": "a" * 40}, {})
        self.assertEqual(check.call_args.args[-1], 17)

    def test_output_must_stay_inside_ignored_build_tree(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            self.assertEqual(review.output_directory("build/custom"), Path(temp, "build/custom"))
            for value in (".", "build", "build/../docs", "../outside", "/tmp"):
                with self.subTest(value=value), self.assertRaises(ValueError):
                    review.output_directory(value)
            Path(temp, "build").symlink_to(Path(temp).parent, target_is_directory=True)
            with self.assertRaises(ValueError):
                review.output_directory(None)

    def test_atomic_report_replace_does_not_follow_report_symlink(self):
        report = {
            "generated_at": "now", "comparison": {"head_sha": "a" * 40, "merge_base_sha": "b" * 40},
            "checks": [], "skill": {"path": "skill", "sha256": "c" * 64},
        }
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            directory = Path(temp, "build/review")
            directory.mkdir(parents=True)
            victim = Path(temp, "untouched")
            victim.write_text("original")
            (directory / "report.md").symlink_to(victim)
            review.write_reports(report)
            self.assertEqual(victim.read_text(), "original")
            self.assertFalse((directory / "report.md").is_symlink())
            self.assertEqual((directory / "report.md").stat().st_mode & 0o777, 0o600)

    def test_fetch_rejects_malformed_metadata_without_traceback(self):
        for data in ([], None, {"read_this_file": 123}):
            response = {"ok": True, "provenance": {"commit_sha": "a" * 40, "source_repo": "o/r"}, "data": data}
            with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)), \
                    patch.object(review, "managed_drafnir", return_value="/drafnir"), \
                    patch.object(review, "invoke", return_value=(0, json.dumps(response))):
                result = review.fetch_skill("https://github.com/o/r", "a" * 40, "skill", {}, 10)
            self.assertEqual(result["status"], "failed")

    def test_json_setup_error_is_machine_readable(self):
        with patch.object(review, "comparison", side_effect=ValueError("private output")), \
                contextlib.redirect_stdout(io.StringIO()) as stdout:
            self.assertEqual(review.main(["--base", "missing", "--format", "json"]), 2)
        response = json.loads(stdout.getvalue())
        self.assertEqual(response["exit_code"], 2)
        self.assertNotIn("private output", stdout.getvalue())


class DrafnirBootstrapTests(unittest.TestCase):
    def test_offline_does_not_install_missing_drafnir(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)), \
                patch.object(review, "invoke") as invoke, self.assertRaises(ValueError):
            review.managed_drafnir({}, 30, offline=True)
        invoke.assert_not_called()

    def test_install_is_isolated_pinned_and_verified(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            def fake_invoke(command, **kwargs):
                if command[1:3] == ["-m", "venv"]:
                    directory = Path(command[3])
                    folder = directory / ("Scripts" if os.name == "nt" else "bin")
                    folder.mkdir(parents=True)
                    (folder / ("python.exe" if os.name == "nt" else "python")).touch()
                    (folder / ("drafnir.exe" if os.name == "nt" else "drafnir")).touch()
                return 0, ""
            with patch.object(review, "invoke", side_effect=fake_invoke) as invoke:
                executable = review.managed_drafnir({}, 30)
            commands = [call.args[0] for call in invoke.call_args_list]
            self.assertIn(str(Path(temp, ".tooling/review")), executable)
            self.assertTrue(any(f"git+{review.DRAFNIR_URL}@{review.DRAFNIR_COMMIT}" in cmd for cmd in commands))
            self.assertTrue(any("--no-deps" in cmd and "--no-build-isolation" in cmd for cmd in commands))
            self.assertTrue(any("-c" in cmd and "commit_id" in cmd[-1] for cmd in commands))
            self.assertFalse(Path(temp, ".tooling/review/drafnir-install.lock").exists())

    def test_verified_install_is_reused_without_pip(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            folder = Path(temp, f".tooling/review/drafnir-{review.DRAFNIR_COMMIT}")
            binary = folder / ("Scripts" if os.name == "nt" else "bin")
            binary.mkdir(parents=True)
            (binary / ("python.exe" if os.name == "nt" else "python")).touch()
            (binary / ("drafnir.exe" if os.name == "nt" else "drafnir")).touch()
            with patch.object(review, "invoke", return_value=(0, "")) as invoke:
                review.managed_drafnir({}, 30)
            invoke.assert_called_once()
            self.assertIn("-c", invoke.call_args.args[0])

    def test_install_failure_removes_lock(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)), \
                patch.object(review, "invoke", return_value=(1, "private error")):
            with self.assertRaises(ValueError):
                review.managed_drafnir({}, 30)
            self.assertFalse(Path(temp, ".tooling/review/drafnir-install.lock").exists())

    def test_install_race_is_not_silently_overwritten(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            lock = Path(temp, ".tooling/review/drafnir-install.lock")
            lock.parent.mkdir(parents=True)
            lock.write_text("in progress")
            with self.assertRaises(FileExistsError):
                review.managed_drafnir({}, 30)
            self.assertEqual(lock.read_text(), "in progress")

    def test_source_modes_need_no_base_and_require_pin(self):
        add = review.parse_args(["--add-source", "https://github.com/o/r", "--skill-ref", "a" * 40])
        self.assertEqual(add.add_source, "https://github.com/o/r")
        self.assertTrue(review.parse_args(["--list-skills", "--offline"]).list_skills)
        get = review.parse_args(["--get-skill", "skill", "--skill-source", "https://github.com/o/r",
                                 "--skill-ref", "a" * 40])
        self.assertEqual(get.get_skill, "skill")
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            review.parse_args(["--add-source", "https://github.com/o/r", "--offline"])

    def test_add_source_uses_persistent_drafnir_state(self):
        args = review.parse_args(["--add-source", "https://github.com/o/r", "--skill-ref", "a" * 40])
        response = {"ok": True, "provenance": {"commit_sha": "a" * 40, "source_repo": "o/r"},
                    "data": {"skills": [{"skill": "audit"}]}}
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)), \
                patch.object(review, "managed_drafnir", return_value="/managed/drafnir"), \
                patch.object(review, "drafnir_response", return_value=response) as invoke:
            result = review.source_operation(args, {})
            self.assertEqual(result["status"], "passed")
            self.assertEqual(invoke.call_args.args[0][2], "add-source")
            self.assertEqual(invoke.call_args.args[1]["DRAFNIR_HOME"], str(Path(temp, "build/review/drafnir-sources")))


class ReviewFixRegressionTests(unittest.TestCase):
    def test_drafnir_verification_is_not_disabled_by_optimization(self):
        with tempfile.TemporaryDirectory() as temp, patch.object(review, "ROOT", Path(temp)):
            folder = Path(temp, f".tooling/review/drafnir-{review.DRAFNIR_COMMIT}")
            binary = folder / ("Scripts" if os.name == "nt" else "bin")
            binary.mkdir(parents=True)
            (binary / ("python.exe" if os.name == "nt" else "python")).touch()
            (binary / ("drafnir.exe" if os.name == "nt" else "drafnir")).touch()
            with patch.object(review, "invoke", return_value=(0, "")) as invoke:
                review.managed_drafnir({}, 30, offline=True)
            verification = invoke.call_args.args[0][-1]
        prefix = (
            "import importlib.metadata as m; "
            "m.distribution=lambda _: type('Fake',(),{'read_text':lambda self,key:'{}'})(); "
        )
        for optimize in ("0", "1", "2"):
            with self.subTest(optimize=optimize):
                process = subprocess.run([sys.executable, "-c", prefix + verification],
                                         env={**os.environ, "PYTHONOPTIMIZE": optimize}, capture_output=True)
                self.assertEqual(process.returncode, 1)

    def test_external_skill_is_selected_and_failure_does_not_fall_back(self):
        args = ["--base", "HEAD", "--format", "json", "--fetch-skill",
                "--skill-source", "https://github.com/o/r", "--skill-ref", "a" * 40, "--skill-name", "audit"]
        for passed in (True, False):
            result = {"name": "drafnir", "status": "passed" if passed else "failed",
                      "skill_path": "build/review/external/SKILL.md", "sha256": "b" * 64, "commit_sha": "a" * 40}
            with patch.object(review, "comparison", return_value={"head_sha": "c" * 40, "merge_base_sha": "d" * 40}), \
                    patch.object(review, "execute_checks", return_value=[result]), \
                    patch.object(review, "write_reports"), contextlib.redirect_stdout(io.StringIO()) as stdout:
                review.main(args)
            report = json.loads(stdout.getvalue())
            self.assertIn("project_skill", report)
            if passed:
                self.assertEqual(report["skill"]["path"], result["skill_path"])
                self.assertEqual(report["skill"]["source"], "https://github.com/o/r")
            else:
                self.assertIsNone(report["skill"])

    def test_offline_is_forwarded_to_native_installer(self):
        missing = review.native_tools.InstallError("missing")
        # The pin table is local configuration (never committed), so it is supplied here; the
        # assertion under test is that --offline reaches the installer, not that pins exist.
        with patch.object(review, "scanner_pins", return_value={"gitleaks": "8.30.1"}), \
                patch.object(review.shutil, "which", return_value=None), \
                patch.object(review.native_tools, "install", side_effect=missing) as install:
            review.scanner_checks({}, 10, selected={"gitleaks"}, offline=True)
        self.assertTrue(install.call_args.kwargs["offline"])


if __name__ == "__main__":
    unittest.main()
