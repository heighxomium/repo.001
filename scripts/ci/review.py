"""Local scanner + Drafnir review workflow; never executes fetched skill scripts."""

from __future__ import annotations

import hashlib
import json
import os
import platform
import re
import shutil
import signal
import stat
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import uuid
import zipfile
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONFIG = ROOT / "tooling/review"
VERSION = "0.4.0"
DRAFNIR_COMMIT = "0658003636ea72a5a08a7f2ec0625b7dba703a77"
DRAFNIR_URL = "https://github.com/heighxomium/drafnir.git"
SKILL = ROOT / "skills/pre-pr-review/SKILL.md"
CHECKS = {
    "diff": "diff whitespace",
    "ruff": "ruff",
    "gitleaks": "gitleaks",
    "actionlint": "actionlint",
    "semgrep": "semgrep",
    "python-tests": "offline Python tests",
    "assets": "asset validator",
    "node-tests": "Edge Function tests",
}
SCANNERS = ("ruff", "gitleaks", "actionlint", "semgrep")
# Scanners that must run from the repository's own reviewed rules, keyed by the file (under CONFIG)
# they need. Resolved at use time so the config directory stays patchable in tests and checkouts.
RULE_FILES = {"gitleaks": "gitleaks.toml", "semgrep": "semgrep.yml"}


def invoke(command: list[str], *, timeout: int, env: dict[str, str], capture: bool = False) -> tuple[int, str]:
    """Discard raw scanner output, which may contain source or secrets, including on errors."""
    with tempfile.TemporaryFile(mode="w+b") as output:
        try:
            process = subprocess.Popen(
                command, cwd=ROOT, env=env, stdin=subprocess.DEVNULL,
                stdout=output, stderr=subprocess.DEVNULL, start_new_session=os.name == "posix",
            )
        except OSError:
            return 126, ""
        try:
            process.wait(timeout=timeout)
        except (subprocess.TimeoutExpired, KeyboardInterrupt) as error:
            # Kill descendants too on POSIX; a timed-out test must not leave a publisher alive.
            try:
                if os.name == "posix":
                    os.killpg(process.pid, signal.SIGKILL)
                else:
                    process.kill()
            except ProcessLookupError:
                pass
            process.wait()
            if isinstance(error, KeyboardInterrupt):
                raise
            return 124, ""
        if capture:
            output.seek(0)
            return process.returncode, output.read(1_000_000).decode("utf-8", errors="replace")
        return process.returncode, ""


def git_output(*args: str) -> str:
    result = subprocess.run(
        ["git", *args], cwd=ROOT, stdin=subprocess.DEVNULL, capture_output=True,
        text=True, errors="surrogateescape", timeout=30, check=False,
    )
    if result.returncode:
        raise ValueError("Cannot resolve the local comparison base; fetch it explicitly before review.")
    return result.stdout.rstrip("\n") if "-z" not in args else result.stdout


def comparison(base: str) -> dict:
    """Anchor to a local merge base and include committed, staged and unstaged changes."""
    if base.startswith("-"):
        raise ValueError("The base must be a Git revision, not an option.")
    resolved = git_output("rev-parse", "--verify", f"{base}^{{commit}}")
    merge_base = git_output("merge-base", resolved, "HEAD")
    # File names are deliberately not included in console/Markdown reports: they are untrusted.
    tracked = git_output("diff", "--name-only", "-z", merge_base, "--")
    untracked = git_output("ls-files", "--others", "--exclude-standard", "-z")
    return {
        "base_sha": resolved, "merge_base_sha": merge_base,
        "head_sha": git_output("rev-parse", "HEAD"),
        "changed_tracked_files": len([x for x in tracked.split("\0") if x]),
        "untracked_files": len([x for x in untracked.split("\0") if x]),
        "scope": "Full working-tree scans; diff checks use merge base to working tree; history not scanned.",
    }


def check(name: str, command: list[str], env: dict[str, str], timeout: int) -> dict:
    started = time.monotonic()
    code, _ = invoke(command, timeout=timeout, env=env)
    return {
        "name": name, "status": "passed" if code == 0 else "failed", "exit_code": code,
        "duration_seconds": round(time.monotonic() - started, 3), "timeout_seconds": timeout,
        "detail": "Completed; raw output withheld." if code == 0 else
                  "Check failed or could not complete; rerun privately to investigate (raw output withheld).",
    }


def scanner_pins() -> dict[str, str]:
    """The pinned scanner versions, or ``{}`` when the configuration is absent.

    ``tooling/review/versions.json`` is local configuration and is not committed, so a clean
    checkout has nothing to pin against. That is reported as every scanner being unavailable:
    never a crash, and never an unpinned tool run. A file that exists but is malformed is a
    different case and still raises, because it means someone edited a pin badly.
    """
    try:
        pins = json.loads((CONFIG / "versions.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}
    if not isinstance(pins, dict) or any(
        not isinstance(pins.get(name), str) or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", pins[name])
        for name in SCANNERS
    ):
        raise ValueError("Invalid scanner version configuration.")
    return pins


def scanner_checks(
    env: dict[str, str], timeout: int, *, selected: set[str] | None = None, tools_only: bool = False,
    offline: bool = False,
) -> list[dict]:
    specs = {
        "ruff": ["check", "scripts", "scripts/ci/review.py"],
        "gitleaks": ["dir", ".", "--redact=100", "--no-banner", "--config", str(CONFIG / "gitleaks.toml")],
        "actionlint": ["-color", "-shellcheck=", "-pyflakes="],
        "semgrep": [
            "scan", "--config", str(CONFIG / "semgrep.yml"), "--metrics=off",
            "--disable-version-check", "--error", "--strict", "--exclude", "build",
            "--exclude", ".venv", "--exclude", ".tooling", ".",
        ],
    }
    pins = scanner_pins()
    if not pins:
        return [
            {"name": name, "status": "unavailable",
             "detail": "Scanner version pin configuration is missing; nothing was run."}
            for name in specs
            if selected is None or name in selected
        ]
    results = []
    for name, args in specs.items():
        if selected is not None and name not in selected:
            continue
        executable = shutil.which(name)
        if not executable and name in REPOSITORIES:
            try:
                executable = str(install(name, pins[name], timeout=timeout, offline=offline or tools_only))
            except InstallError as error:
                results.append({"name": name, "status": "unavailable", "detail": str(error)})
                continue
            except OSError:
                results.append({"name": name, "status": "unavailable", "detail": "Native tool cache filesystem error."})
                continue
        if not executable:
            results.append({"name": name, "status": "unavailable", "detail": "Not installed; no download attempted."})
            continue
        code, text = invoke([executable, "--version"], timeout=min(timeout, 30), env=env, capture=True)
        if code or not re.search(r"(?<![\d.])" + re.escape(pins[name]) + r"(?![\d.])", text):
            results.append({"name": name, "status": "unavailable", "detail": "Installed version does not match pin."})
            continue
        if tools_only:
            results.append({"name": name, "status": "passed", "version": pins[name],
                            "detail": "Installed version matches pin; scan NOT run."})
        elif name in RULE_FILES and not (CONFIG / RULE_FILES[name]).is_file():
            # gitleaks/semgrep scan with the repository's own rule file. Without it the tool would
            # either fail confusingly or, worse, run with defaults nobody reviewed.
            results.append({"name": name, "status": "unavailable",
                            "detail": "Local scanner rule file is missing; scan NOT run."})
        else:
            results.append({**check(name, [executable, *args], env, timeout), "version": pins[name]})
    return results


def managed_drafnir(env: dict[str, str], timeout: int, *, offline: bool = False) -> str:
    """Bootstrap a pinned Drafnir in an isolated ignored environment, not system Python."""
    tooling = ROOT / ".tooling"
    if tooling.is_symlink():
        raise ValueError("Managed tooling must not be a symlink.")
    base = tooling / "review"
    directory = base / f"drafnir-{DRAFNIR_COMMIT}"
    if not directory.resolve().is_relative_to(tooling.resolve()) or directory.is_symlink():
        raise ValueError("Unsafe managed Drafnir directory.")
    python = directory / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
    executable = directory / ("Scripts/drafnir.exe" if os.name == "nt" else "bin/drafnir")
    verification = (
        "import importlib.metadata as m,json,sys; "
        "d=json.loads(m.distribution('drafnir').read_text('direct_url.json') or '{}'); "
        f"sys.exit(0 if d.get('url') == {DRAFNIR_URL!r} "
        f"and d.get('vcs_info',{{}}).get('commit_id') == {DRAFNIR_COMMIT!r} else 1)"
    )

    def verified() -> bool:
        return python.is_file() and executable.is_file() and invoke(
            [str(python), "-c", verification], timeout=min(timeout, 30), env=env,
        )[0] == 0

    if verified():
        return str(executable)
    if offline:
        raise ValueError("Pinned managed Drafnir is not installed; offline mode forbids installation.")
    base.mkdir(parents=True, exist_ok=True)
    lock = base / "drafnir-install.lock"
    # Fail rather than racing two installers or silently breaking another process's lock.
    descriptor = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    os.close(descriptor)
    try:
        steps = [
            [sys.executable, "-m", "venv", str(directory)],
            [str(python), "-m", "pip", "install", "--disable-pip-version-check", "--no-input",
             "setuptools==80.9.0", "wheel==0.45.1"],
            [str(python), "-m", "pip", "install", "--disable-pip-version-check", "--no-input",
             "--no-deps", "--no-build-isolation", f"git+{DRAFNIR_URL}@{DRAFNIR_COMMIT}"],
        ]
        for command in steps:
            if invoke(command, timeout=timeout, env=env)[0]:
                raise ValueError("Managed Drafnir installation failed; installation output withheld.")
        if not verified():
            raise ValueError("Installed Drafnir provenance does not match the approved pin.")
    finally:
        lock.unlink(missing_ok=True)
    return str(executable)


def drafnir_response(command: list[str], env: dict[str, str], timeout: int) -> dict:
    code, raw = invoke(command, timeout=timeout, env=env, capture=True)
    try:
        response = json.loads(raw)
    except (ValueError, TypeError) as error:
        raise ValueError("Invalid Drafnir response; output withheld.") from error
    if code or not isinstance(response, dict) or response.get("ok") is not True:
        raise ValueError("Drafnir operation failed; output withheld.")
    return response


def source_operation(args: Options, env: dict[str, str]) -> dict:
    """Use Drafnir itself for persistent source registration and cached discovery."""
    timeout = args.timeouts.get("drafnir", args.timeout)
    executable = managed_drafnir(env, timeout, offline=args.offline)
    home = output_directory(None) / "drafnir-sources"
    home.mkdir(parents=True, exist_ok=True, mode=0o700)
    if home.is_symlink():
        raise ValueError("Drafnir source state must not be a symlink.")
    source_env = {**env, "DRAFNIR_HOME": str(home)}
    if args.add_source:
        response = drafnir_response(
            [executable, "--ai", "add-source", args.add_source, "--ref", args.skill_ref], source_env, timeout,
        )
        provenance = response.get("provenance")
        if (
            not isinstance(provenance, dict) or not isinstance(provenance.get("commit_sha"), str)
            or provenance["commit_sha"].lower() != args.skill_ref.lower()
            or provenance.get("source_repo") != args.add_source.removeprefix("https://github.com/")
        ):
            raise ValueError("Registered source does not match requested commit.")
    elif args.get_skill:
        return fetch_skill(args.skill_source, args.skill_ref, args.get_skill, env, timeout)
    else:
        response = drafnir_response([executable, "--ai", "list"], source_env, timeout)
    data = response.get("data")
    if not isinstance(data, dict):
        raise ValueError("Malformed Drafnir data.")
    # Discovery is untrusted descriptive data, not an instruction to execute a skill.
    return {"mode": "skills", "status": "passed", "drafnir_commit": DRAFNIR_COMMIT,
            "data": data, "agent_review": "pending"}


def fetch_skill(source: str, ref: str, name: str, env: dict[str, str], timeout: int) -> dict:
    """Fetch only via explicit pinned source; never execute downloaded companion scripts."""
    validate_skill(source, ref, name)
    executable = managed_drafnir(env, timeout)
    # A fresh private directory avoids sharing mutable source state between reviews.
    storage = output_directory(None) / "skills"
    storage.mkdir(parents=True, exist_ok=True)
    home = Path(tempfile.mkdtemp(prefix="fetch-", dir=storage))
    home.chmod(0o700)
    fetch_env = {**env, "DRAFNIR_HOME": str(home)}
    for command in (
        [executable, "--ai", "add-source", source, "--ref", ref],
        [executable, "--ai", "get", name, "--source", source],
    ):
        code, raw = invoke(command, timeout=timeout, env=fetch_env, capture=True)
        try:
            response = json.loads(raw)
        except (ValueError, TypeError):
            response = {}
        if code or not isinstance(response, dict) or response.get("ok") is not True:
            return {"name": "drafnir", "status": "failed", "detail": "Skill fetch failed; output withheld."}
    provenance = response.get("provenance", {})
    if (
        not isinstance(provenance, dict) or not isinstance(provenance.get("commit_sha"), str)
        or provenance["commit_sha"].lower() != ref.lower()
        or provenance.get("source_repo") != source.removeprefix("https://github.com/")
    ):
        return {"name": "drafnir", "status": "failed", "detail": "Returned commit does not match requested pin."}
    data = response.get("data")
    if not isinstance(data, dict) or not isinstance(data.get("read_this_file"), str):
        return {"name": "drafnir", "status": "failed", "detail": "Returned skill metadata is malformed."}
    skill = Path(data["read_this_file"]).resolve()
    if not skill.is_relative_to(home.resolve()) or skill.name != "SKILL.md" or not skill.is_file():
        return {"name": "drafnir", "status": "failed", "detail": "Returned skill path is invalid."}
    return {
        "name": "drafnir", "status": "passed", "detail": "Fetched only; requires agent inspection before use.",
        "skill_path": str(skill.relative_to(ROOT)), "commit_sha": ref.lower(),
        "sha256": hashlib.sha256(skill.read_bytes()).hexdigest(),
    }


def validate_skill(source: str, ref: str, name: str) -> None:
    if not re.fullmatch(r"https://github\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", source):
        raise ValueError("Skill source must be an HTTPS GitHub owner/repository URL.")
    if any(part in {".", ".."} for part in source.removeprefix("https://github.com/").split("/")):
        raise ValueError("Invalid skill repository name.")
    if not re.fullmatch(r"[0-9a-fA-F]{40}", ref):
        raise ValueError("Skill ref must be a full 40-character commit SHA.")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]*", name):
        raise ValueError("Skill name must be a simple name, not a path.")


def output_directory(value: str | None) -> Path:
    # Keep artifacts in the existing ignored build tree, including custom output directories.
    build = ROOT / "build"
    if build.is_symlink() or (build.exists() and not build.is_dir()):
        raise ValueError("Build directory must be a real local directory.")
    path = Path(value) if value else Path("build/review")
    path = (ROOT / path).resolve()
    if not path.is_relative_to(build.resolve()) or path == build.resolve():
        raise ValueError("Output directory must be below the repository build/ directory.")
    return path


def report_exit(checks: list[dict]) -> int:
    if any(x["status"] == "failed" for x in checks):
        return 1
    if not checks or any(x["status"] != "passed" for x in checks):
        return 2
    return 0


def write_reports(report: dict, directory: Path | None = None) -> None:
    # Atomic private files; replacing a symlink must never write through it.
    directory = output_directory(str(directory)) if directory else output_directory(None)
    directory.mkdir(parents=True, exist_ok=True)
    lines = [
        "# Local pre-PR review", "", f"Generated: {report['generated_at']}",
        f"Mode: {report.get('mode', 'review')}; complete automated review: {report.get('review_complete', False)}",
        f"Run ID: {report.get('run_id', 'not recorded')}",
        f"HEAD: `{report['comparison']['head_sha']}`", f"Merge base: `{report['comparison']['merge_base_sha']}`",
        "", "| Check | Status | Detail |", "|---|---|---|",
    ]
    for item in report["checks"]:
        lines.append(f"| {item['name']} | {item['status']} | {item['detail']} |")
    lines.extend([
        "", (f"Selected agent skill: `{report['skill']['path']}` (SHA-256 `{report['skill']['sha256']}`)."
               if report.get("skill") else "Requested external agent skill unavailable; no fallback selected."),
        "", "Agent semantic review: PENDING. Read the skill and inspect the diff; this script does not run an LLM.",
        "Android compilation/tests/lint: NOT RUN. Independently verify on the external runner at the exact source SHA.",
        "Scanner findings/output are intentionally withheld. Rerun a failing command privately for investigation.",
        "Executed scanners target the working tree; history and ignored files are not fully covered.",
        "These tools/rules are limited checks, not proof of security or an authorization to publish.",
    ])
    for filename, content in (
        ("report.json", json.dumps(report, indent=2) + "\n"),
        ("report.md", "\n".join(lines) + "\n"),
    ):
        descriptor, temporary = tempfile.mkstemp(prefix=".report-", dir=directory)
        try:
            with os.fdopen(descriptor, "w", encoding="utf-8") as stream:
                stream.write(content)
                stream.flush()
                os.fsync(stream.fileno())
            os.replace(temporary, directory / filename)
        finally:
            Path(temporary).unlink(missing_ok=True)


def positive_seconds(value: str) -> float:
    """Parse a bounded timeout; a bad value is a usage error."""
    try:
        seconds = int(value)
    except (TypeError, ValueError) as error:
        raise ValueError("Expected positive whole seconds.") from error
    if isinstance(value, float) and not value.is_integer():
        # `int(1.5)` is 1; a truncating timeout is a typo, not an instruction.
        raise ValueError("Expected positive whole seconds.")
    if not 1 <= seconds <= 86_400:
        raise ValueError("Timeout must be between 1 and 86400 seconds.")
    return seconds


def select_checks(values: list[str] | None) -> set[str]:
    """Resolve repeated comma-separated check IDs; unknown or empty names are a usage error."""
    names = [name.strip() for value in (values or []) for name in value.split(",")]
    if any(not name or name not in CHECKS for name in names):
        raise ValueError("Unknown or empty check name; use --list-checks for valid IDs.")
    return set(names)


@dataclass(frozen=True)
class Options:
    """One review run's inputs. A record, not a parser: the dispatcher owns the flags."""

    base: str | None
    selected: frozenset[str]
    timeouts: dict[str, float]
    timeout: float
    fail_fast: bool
    offline: bool
    format: str
    output_dir: str | None
    list_checks: bool
    check_tools: bool
    add_source: str | None
    list_skills: bool
    get_skill: str | None
    dry_run: bool
    fetch_skill: bool
    skill_source: str | None
    skill_ref: str | None
    skill_name: str | None


def _options(
    *,
    base: str | None = None,
    list_checks: bool = False,
    check_tools: bool = False,
    add_source: str | None = None,
    list_skills: bool = False,
    get_skill: str | None = None,
    dry_run: bool = False,
    only: list[str] | None = None,
    skip: list[str] | None = None,
    timeout: float = 300,
    check_timeout: list[str] | tuple[str, ...] = (),
    fail_fast: bool = False,
    offline: bool = False,
    format: str = "text",
    output_dir: str | None = None,
    fetch_skill: bool = False,
    skill_source: str | None = None,
    skill_ref: str | None = None,
    skill_name: str | None = None,
) -> Options:
    """Validate one run's inputs. Every message here is a usage error the caller reports as exit 2."""
    selected = select_checks(only) if only else set(CHECKS)
    selected -= select_checks(skip)
    # The whole-run timeout arrives as a keyword argument now, so a value that used to be
    # rejected by argparse (`--timeout 0`, `1.5`) must still be rejected here.
    timeout = positive_seconds(timeout)
    timeouts: dict[str, float] = {}
    for entry in check_timeout:
        name, separator, value = entry.partition("=")
        if not separator or name not in {*CHECKS, "drafnir"} or name in timeouts:
            raise ValueError("--check-timeout requires a unique valid ID=SECONDS entry.")
        try:
            timeouts[name] = positive_seconds(value)
        except ValueError as error:
            raise ValueError(str(error)) from None
    if add_source:
        if offline or fetch_skill or skill_source or skill_name or not skill_ref:
            raise ValueError("--add-source requires --skill-ref and conflicts with offline/other skill flags.")
        validate_skill(add_source, skill_ref, "source")
    elif get_skill:
        if offline or fetch_skill or skill_name or not skill_source or not skill_ref:
            raise ValueError("--get-skill requires --skill-source/--skill-ref and conflicts with offline/fetch-skill.")
        validate_skill(skill_source, skill_ref, get_skill)
    else:
        skill_args = [skill_source, skill_ref, skill_name]
        if (fetch_skill and not all(skill_args)) or (not fetch_skill and any(skill_args)):
            raise ValueError("--fetch-skill requires --skill-source, --skill-ref and --skill-name together")
        if fetch_skill and (offline or list_checks or check_tools or list_skills):
            raise ValueError("Skill fetching conflicts with offline/list/tools mode.")
        if fetch_skill:
            validate_skill(*skill_args)
    source_mode = add_source or list_skills or get_skill
    # The base is what the diff checks compare against. Bare `python3 -m scripts.ci.review`
    # reviews the working tree against the merge base with main, which is the question a
    # pre-PR review asks; REVIEW_BASE overrides it for a different baseline.
    if not (list_checks or check_tools or source_mode) and not base:
        base = os.environ.get("REVIEW_BASE", "").strip() or "origin/main"
    return Options(
        base=base, selected=frozenset(selected), timeouts=timeouts, timeout=timeout,
        fail_fast=fail_fast, offline=offline, format=format, output_dir=output_dir,
        list_checks=list_checks, check_tools=check_tools, add_source=add_source,
        list_skills=list_skills, get_skill=get_skill, dry_run=dry_run,
        fetch_skill=fetch_skill, skill_source=skill_source, skill_ref=skill_ref, skill_name=skill_name,
    )


def execute_checks(args: Options, scope: dict, env: dict[str, str]) -> list[dict]:
    results = []
    halted = False
    if args.fetch_skill:
        results.append(fetch_skill(args.skill_source, args.skill_ref, args.skill_name, env,
                                   args.timeouts.get("drafnir", args.timeout)) if not args.dry_run else
                       {"name": "drafnir", "status": "planned", "detail": "Fetch planned; no network request made."})
        halted = args.fail_fast and results[-1]["status"] in {"failed", "unavailable"}
    for identifier, name in CHECKS.items():
        if identifier not in args.selected or halted:
            result = {"name": name, "status": "skipped", "detail": "Not selected or stopped by fail-fast."}
        elif args.dry_run:
            result = {"name": name, "status": "planned", "detail": "Not executed (dry run)."}
        else:
            timeout = args.timeouts.get(identifier, args.timeout)
            if identifier in SCANNERS:
                result = scanner_checks(env, timeout, selected={identifier}, tools_only=args.check_tools,
                                        offline=args.offline)[0]
            elif args.check_tools:
                tool = "node" if identifier == "node-tests" else "git" if identifier == "diff" else None
                available = shutil.which(tool) if tool else sys.executable
                result = {"name": name, "status": "passed" if available else "unavailable",
                          "detail": "Runtime located; check NOT run." if available else "Runtime not installed."}
            else:
                node_files = sorted((ROOT / "supabase/functions/tests").glob("*.test.mjs"))
                commands = {
                    "diff": ["git", "diff", "--check", scope["merge_base_sha"], "--"],
                    "python-tests": [sys.executable, "-m", "unittest", "discover", "-s", "scripts/tests",
                                     "-p", "test_*.py"],
                    "assets": [sys.executable, "-m", "scripts", "validate-assets"],
                    "node-tests": [shutil.which("node") or "node", "--test", *map(str, node_files)],
                }
                if identifier == "node-tests" and (not shutil.which("node") or not node_files):
                    result = {"name": name, "status": "unavailable", "detail": "Node runtime or test files missing."}
                else:
                    result = check(name, commands[identifier], env, timeout)
            halted = args.fail_fast and result["status"] in {"failed", "unavailable"}
        results.append({**result, "id": identifier})
    return results


def run(**kwargs) -> int:
    """Run one review; 0 every selected check passed, 1 a check failed, 2 it could not run."""
    args = _options(**kwargs)
    if args.list_checks:
        if args.format == "json":
            print(json.dumps({"checks": [{"id": key, "name": value} for key, value in CHECKS.items()]}))
        else:
            for key, value in CHECKS.items():
                print(f"{key}: {value}")
        return 0
    env = {
        **os.environ, "SEMGREP_SEND_METRICS": "off", "SEMGREP_ENABLE_VERSION_CHECK": "0",
        "PYTHONDONTWRITEBYTECODE": "1",
    }
    # Do not let a pre-existing Semgrep cloud token change a local-only scan's behavior.
    env.pop("SEMGREP_APP_TOKEN", None)
    mode = "tools" if args.check_tools else "dry-run" if args.dry_run else "review"
    run_id = uuid.uuid4().hex
    try:
        if args.add_source or args.list_skills or args.get_skill:
            response = source_operation(args, env)
            # JSON preserves boundaries around descriptions originating in external repositories.
            print(json.dumps(response, sort_keys=True))
            return 0 if response.get("status") == "passed" else 2
        directory = output_directory(args.output_dir)
        scope = ({"head_sha": "not inspected", "merge_base_sha": "not inspected"}
                 if args.check_tools else comparison(args.base))
        checks = execute_checks(args, scope, env)
        code = report_exit(checks)
        # The project skill is agent documentation, not a scanner. A checkout without it must still
        # report what it could not do instead of failing the whole run as a setup error.
        skill_bytes = SKILL.read_bytes() if SKILL.is_file() else None
        project_skill = {
            "path": str(SKILL.relative_to(ROOT)),
            "sha256": hashlib.sha256(skill_bytes).hexdigest() if skill_bytes is not None else None,
            "available": skill_bytes is not None,
        }
        selected_skill = dict(project_skill)
        fetched = next((item for item in checks if item["name"] == "drafnir" and item["status"] == "passed"), None)
        if fetched:
            selected_skill = {"path": fetched["skill_path"], "sha256": fetched["sha256"],
                              "source": args.skill_source, "commit_sha": fetched["commit_sha"]}
        report = {
            "schema_version": 3, "run_id": run_id, "mode": mode,
            "generated_at": datetime.now(timezone.utc).isoformat(),
            "comparison": scope, "checks": checks, "exit_code": code,
            "review_complete": mode == "review" and code == 0,
            "offline_requested": args.offline,
            "skill": selected_skill if not args.fetch_skill or fetched else None,
            "project_skill": project_skill,
            "agent_review": "pending", "android_validation": "not run",
        }
        write_reports(report, directory)
    except KeyboardInterrupt:
        print(json.dumps({"run_id": run_id, "error": "Interrupted; no successful review.", "exit_code": 130})
              if args.format == "json" else "Review interrupted; no successful review.")
        return 130
    except (OSError, ValueError, subprocess.TimeoutExpired):
        message = "Review setup failed; check local base, skill inputs, output directory and configuration."
        print(json.dumps({"run_id": run_id, "error": message, "exit_code": 2}) if args.format == "json" else message)
        return 2
    if args.format == "json":
        print(json.dumps(report, sort_keys=True))
    else:
        print(f"Mode: {mode}; complete automated review: {report['review_complete']}; run: {run_id}")
        for item in checks:
            print(f"{item.get('id', item['name'])}: {item['status']}")
        print(f"Reports: {directory.relative_to(ROOT)}/report.md and report.json.")
        if report["skill"]:
            print(f"Read {report['skill']['path']}; agent review pending; Android checks NOT run.")
        else:
            print("Requested external skill unavailable; no fallback selected. Android checks NOT run.")
    return code


# --- pinned native tools --------------------------------------------------------------------
#
# The scanners this harness installs are the harness's business: nothing else in the repository
# downloads a binary, and splitting the installer out meant two modules to read for one rule
# ("a tool is used only if its pinned checksum matches"). It never runs a shell installer and
# never writes outside the review tool directory.

MANIFEST = ROOT / "tooling/review/native-tools.json"
REPOSITORIES = {"gitleaks": "gitleaks/gitleaks", "actionlint": "rhysd/actionlint"}
MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
MAX_BINARY_BYTES = 64 * 1024 * 1024


class InstallError(ValueError):
    """A sanitized error safe to include in review reports."""


def platform_key() -> str:
    system = platform.system().lower()
    machine = platform.machine().lower()
    arch = {"x86_64": "amd64", "amd64": "amd64", "aarch64": "arm64", "arm64": "arm64"}.get(machine)
    if system not in {"linux", "darwin", "windows"} or arch is None:
        raise InstallError("Native scanner auto-install does not support this OS/architecture.")
    return f"{system}-{arch}"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def download(url: str, destination: Path, timeout: int) -> None:
    """Anonymous HTTPS download, bounded by bytes and wall time; no GitHub credentials."""
    deadline = time.monotonic() + timeout
    request = urllib.request.Request(url, headers={"User-Agent": "repo001-local-review"})
    try:
        with urllib.request.urlopen(request, timeout=min(timeout, 30)) as response, destination.open("wb") as stream:
            total = 0
            while True:
                if time.monotonic() >= deadline:
                    raise InstallError("Native scanner download timed out.")
                block = response.read(128 * 1024)
                if not block:
                    break
                total += len(block)
                if total > MAX_ARCHIVE_BYTES:
                    raise InstallError("Native scanner archive exceeds the download limit.")
                stream.write(block)
    except (OSError, urllib.error.URLError, TimeoutError) as error:
        raise InstallError("Native scanner download failed; network policy may block release assets.") from error


def binary_bytes(archive: Path, tool: str, windows: bool) -> bytes:
    """Read only one bounded regular executable; never extract archive paths or links."""
    wanted = tool + (".exe" if windows else "")
    found = []
    try:
        if windows:
            with zipfile.ZipFile(archive) as package:
                members = package.infolist()
                if len(members) > 256:
                    raise InstallError("Native scanner archive has too many entries.")
                for member in members:
                    if member.filename != wanted:
                        continue
                    mode = member.external_attr >> 16
                    if (stat.S_IFMT(mode) not in (0, stat.S_IFREG) or member.is_dir()
                            or member.file_size > MAX_BINARY_BYTES):
                        raise InstallError("Native scanner executable is not a bounded regular file.")
                    with package.open(member) as stream:
                        found.append(stream.read(MAX_BINARY_BYTES + 1))
        else:
            with tarfile.open(archive, mode="r|gz") as package:
                total = 0
                for index, member in enumerate(package):
                    total += member.size
                    if index >= 256 or total > 2 * MAX_ARCHIVE_BYTES:
                        raise InstallError("Native scanner archive exceeds extraction limits.")
                    if member.name != wanted:
                        continue
                    if not member.isfile() or member.size > MAX_BINARY_BYTES:
                        raise InstallError("Native scanner executable is not a bounded regular file.")
                    stream = package.extractfile(member)
                    if stream is None:
                        raise InstallError("Native scanner executable could not be read.")
                    with stream:
                        found.append(stream.read(MAX_BINARY_BYTES + 1))
    except (tarfile.TarError, zipfile.BadZipFile, EOFError) as error:
        raise InstallError("Native scanner archive is malformed.") from error
    if len(found) != 1 or not found[0] or len(found[0]) > MAX_BINARY_BYTES:
        raise InstallError("Native scanner archive must contain exactly one bounded executable.")
    return found[0]


def install(tool: str, version: str, *, timeout: int, offline: bool = False) -> Path:
    if tool not in REPOSITORIES or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        raise InstallError("Unknown native scanner or invalid version.")
    key = platform_key()
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if not isinstance(manifest, dict):
        raise InstallError("Invalid native scanner manifest.")
    spec = manifest.get(tool)
    if not isinstance(spec, dict) or spec.get("version") != version:
        raise InstallError("Native scanner manifest does not match version pin.")
    platforms = spec.get("platforms")
    if not isinstance(platforms, dict):
        raise InstallError("Invalid native scanner platform map.")
    entry = platforms.get(key)
    if not isinstance(entry, dict):
        raise InstallError("No pinned native scanner release for this platform.")
    digest, url = entry.get("sha256"), entry.get("url")
    system, arch = key.split("-")
    vendor_arch = "x64" if tool == "gitleaks" and arch == "amd64" else arch
    suffix = "zip" if system == "windows" else "tar.gz"
    expected_url = (f"https://github.com/{REPOSITORIES[tool]}/releases/download/v{version}/"
                    f"{tool}_{version}_{system}_{vendor_arch}.{suffix}")
    if not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest) or url != expected_url:
        raise InstallError("Native scanner archive URL or checksum pin is invalid.")
    tooling = ROOT / ".tooling"
    directory = tooling / "review/native" / f"{tool}-{version}-{key}"
    if tooling.is_symlink() or not directory.resolve().is_relative_to(tooling.resolve()):
        raise InstallError("Unsafe native scanner cache directory.")
    directory.mkdir(parents=True, exist_ok=True, mode=0o700)
    lock = directory / "install.lock"
    try:
        descriptor = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    except FileExistsError as error:
        raise InstallError("Native scanner cache is locked; inspect before removing stale locks.") from error
    os.close(descriptor)
    temporary = None
    try:
        archive = directory / "archive"
        if archive.is_symlink():
            raise InstallError("Native scanner archive must not be a symlink.")
        if not archive.is_file() or archive.stat().st_size > MAX_ARCHIVE_BYTES or sha256(archive) != digest:
            if offline:
                raise InstallError("No verified native scanner archive cached; offline mode forbids downloads.")
            descriptor, path = tempfile.mkstemp(prefix=".download-", dir=directory)
            os.close(descriptor)
            temporary = Path(path)
            download(url, temporary, timeout)
            if temporary.stat().st_size > MAX_ARCHIVE_BYTES or sha256(temporary) != digest:
                raise InstallError("Native scanner archive checksum mismatch; nothing executed.")
            os.replace(temporary, archive)
        contents = binary_bytes(archive, tool, system == "windows")
        executable = directory / (tool + (".exe" if system == "windows" else ""))
        # Recheck executable against the independently pinned archive on every reuse.
        if (executable.is_symlink() or not executable.is_file()
                or sha256(executable) != hashlib.sha256(contents).hexdigest()):
            descriptor, path = tempfile.mkstemp(prefix=".binary-", dir=directory)
            try:
                with os.fdopen(descriptor, "wb") as stream:
                    stream.write(contents)
                os.chmod(path, 0o700)
                os.replace(path, executable)
            finally:
                Path(path).unlink(missing_ok=True)
        executable.chmod(0o700)
        return executable
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)
        lock.unlink(missing_ok=True)

if __name__ == "__main__":
    raise SystemExit(run())
