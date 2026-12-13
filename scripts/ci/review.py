"""Local pre-PR scanner orchestration; never installs tools or executes fetched skills."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONFIG = ROOT / "tooling/review"
SKILL = ROOT / "skills/pre-pr-review/SKILL.md"


def invoke(command: list[str], *, timeout: int, env: dict[str, str], capture: bool = False) -> tuple[int, str]:
    """Discard raw scanner output, which may contain source or secrets, including on errors."""
    with tempfile.TemporaryFile(mode="w+b") as output:
        try:
            result = subprocess.run(
                command, cwd=ROOT, env=env, stdin=subprocess.DEVNULL,
                stdout=output, stderr=subprocess.DEVNULL, timeout=timeout, check=False,
            )
        except subprocess.TimeoutExpired:
            return 124, ""
        except OSError:
            return 126, ""
        if capture:
            output.seek(0)
            return result.returncode, output.read(1_000_000).decode("utf-8", errors="replace")
        return result.returncode, ""


def git_output(*args: str) -> str:
    result = subprocess.run(
        ["git", *args], cwd=ROOT, stdin=subprocess.DEVNULL, capture_output=True,
        text=True, timeout=30, check=False,
    )
    if result.returncode:
        raise ValueError("Cannot resolve the local comparison base; fetch it explicitly before review.")
    return result.stdout.strip()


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
    code, _ = invoke(command, timeout=timeout, env=env)
    return {
        "name": name, "status": "passed" if code == 0 else "failed", "exit_code": code,
        "detail": "Completed; raw output withheld." if code == 0 else
                  "Check failed or could not complete; rerun privately to investigate (raw output withheld).",
    }


def scanner_checks(env: dict[str, str], timeout: int) -> list[dict]:
    pins = json.loads((CONFIG / "versions.json").read_text(encoding="utf-8"))
    specs = {
        "ruff": ["check", "scripts", "review.py"],
        "gitleaks": ["dir", ".", "--redact=100", "--no-banner", "--config", str(CONFIG / "gitleaks.toml")],
        "actionlint": ["-color", "-shellcheck=", "-pyflakes="],
        "semgrep": [
            "scan", "--config", str(CONFIG / "semgrep.yml"), "--metrics=off",
            "--disable-version-check", "--error", "--strict", "--exclude", "build",
            "--exclude", ".venv", "--exclude", ".tooling", ".",
        ],
    }
    results = []
    for name, args in specs.items():
        executable = shutil.which(name)
        if not executable:
            results.append({"name": name, "status": "unavailable", "detail": "Not installed; no download attempted."})
            continue
        code, text = invoke([executable, "--version"], timeout=30, env=env, capture=True)
        if code or not re.search(r"(?<![\d.])" + re.escape(pins[name]) + r"(?![\d.])", text):
            results.append({"name": name, "status": "unavailable", "detail": "Installed version does not match pin."})
            continue
        results.append(check(name, [executable, *args], env, timeout))
    return results


def fetch_skill(source: str, ref: str, name: str, env: dict[str, str], timeout: int) -> dict:
    """Fetch only via explicit pinned source; never execute downloaded companion scripts."""
    if not re.fullmatch(r"https://github\.com/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", source):
        raise ValueError("Skill source must be an HTTPS GitHub owner/repository URL.")
    if not re.fullmatch(r"[0-9a-fA-F]{40}", ref):
        raise ValueError("Skill ref must be a full 40-character commit SHA.")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]*", name):
        raise ValueError("Skill name must be a simple name, not a path.")
    executable = shutil.which("drafnir")
    if not executable:
        return {"name": "drafnir", "status": "unavailable", "detail": "Drafnir not installed."}
    # A fresh private directory avoids sharing mutable source state between reviews.
    storage = ROOT / "build/review/skills"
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
        if code or not isinstance(response, dict) or not response.get("ok"):
            return {"name": "drafnir", "status": "failed", "detail": "Skill fetch failed; output withheld."}
    provenance = response.get("provenance", {})
    if not isinstance(provenance, dict) or provenance.get("commit_sha", "").lower() != ref.lower():
        return {"name": "drafnir", "status": "failed", "detail": "Returned commit does not match requested pin."}
    skill = Path(response.get("data", {}).get("read_this_file", "")).resolve()
    if not skill.is_relative_to(home.resolve()) or skill.name != "SKILL.md" or not skill.is_file():
        return {"name": "drafnir", "status": "failed", "detail": "Returned skill path is invalid."}
    return {
        "name": "drafnir", "status": "passed", "detail": "Fetched only; requires agent inspection before use.",
        "skill_path": str(skill.relative_to(ROOT)), "commit_sha": ref.lower(),
        "sha256": hashlib.sha256(skill.read_bytes()).hexdigest(),
    }


def report_exit(checks: list[dict]) -> int:
    if any(x["status"] == "failed" for x in checks):
        return 1
    if any(x["status"] == "unavailable" for x in checks):
        return 2
    return 0


def write_reports(report: dict) -> None:
    # Fixed ignored output location; never copy scanner findings/secrets into reports.
    directory = ROOT / "build/review"
    directory.mkdir(parents=True, exist_ok=True)
    lines = [
        "# Local pre-PR review", "", f"Generated: {report['generated_at']}",
        f"HEAD: `{report['comparison']['head_sha']}`", f"Merge base: `{report['comparison']['merge_base_sha']}`",
        "", "| Check | Status | Detail |", "|---|---|---|",
    ]
    for item in report["checks"]:
        lines.append(f"| {item['name']} | {item['status']} | {item['detail']} |")
    lines.extend([
        "", f"Agent skill: `{report['skill']['path']}` (SHA-256 `{report['skill']['sha256']}`).",
        "", "Agent semantic review: PENDING. Read the skill and inspect the diff; this script does not run an LLM.",
        "Android compilation/tests/lint: NOT RUN. Independently verify on the external runner at the exact source SHA.",
        "Scanner findings/output are intentionally withheld. Rerun a failing command privately for investigation.",
        "Working tree scanned, including eligible untracked files; history and ignored files are not fully covered.",
        "These tools/rules are limited checks, not proof of security or an authorization to publish.",
    ])
    for filename, content in (
        ("report.json", json.dumps(report, indent=2) + "\n"),
        ("report.md", "\n".join(lines) + "\n"),
    ):
        path = directory / filename
        path.write_text(content, encoding="utf-8")
        path.chmod(0o600)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, help="Explicit local base revision; never fetched automatically")
    parser.add_argument("--timeout", type=int, default=300, help="Seconds per check (default 300)")
    parser.add_argument("--fetch-skill", action="store_true", help="Opt in to GitHub access via installed Drafnir")
    parser.add_argument("--skill-source")
    parser.add_argument("--skill-ref")
    parser.add_argument("--skill-name")
    args = parser.parse_args(argv)
    if args.timeout < 1:
        parser.error("--timeout must be positive")
    skill_args = [args.skill_source, args.skill_ref, args.skill_name]
    if (args.fetch_skill and not all(skill_args)) or (not args.fetch_skill and any(skill_args)):
        parser.error("--fetch-skill requires --skill-source, --skill-ref and --skill-name together")
    env = {
        **os.environ, "SEMGREP_SEND_METRICS": "off", "SEMGREP_ENABLE_VERSION_CHECK": "0",
        "PYTHONDONTWRITEBYTECODE": "1",
    }
    try:
        scope = comparison(args.base)
        if not SKILL.is_file():
            raise ValueError("Local review skill is missing.")
        checks = []
        if args.fetch_skill:
            checks.append(fetch_skill(args.skill_source, args.skill_ref, args.skill_name, env, args.timeout))
        checks.append(check("diff whitespace", ["git", "diff", "--check", scope["merge_base_sha"], "--"], env,
                            args.timeout))
        checks.extend(scanner_checks(env, args.timeout))
        checks.append(check("offline Python tests", [sys.executable, "-m", "unittest", "discover", "-s",
                                                     "scripts/tests", "-p", "test_*.py"], env, args.timeout))
        checks.append(check("asset validator", [sys.executable, "-m", "scripts.validation.validate_assets"], env,
                            args.timeout))
        node = shutil.which("node")
        checks.append(check("Edge Function tests", [node, "--test", *map(str, sorted(
            (ROOT / "supabase/functions/tests").glob("*.test.mjs")))], env, args.timeout) if node else
            {"name": "Edge Function tests", "status": "unavailable", "detail": "Node not installed."})
        report = {
            "schema_version": 1, "generated_at": datetime.now(timezone.utc).isoformat(),
            "comparison": scope, "checks": checks, "exit_code": report_exit(checks),
            "skill": {"path": str(SKILL.relative_to(ROOT)), "sha256": hashlib.sha256(SKILL.read_bytes()).hexdigest()},
            "agent_review": "pending", "android_validation": "not run",
        }
        write_reports(report)
    except (OSError, ValueError, subprocess.TimeoutExpired):
        print("Review setup failed; check local base revision, skill inputs, and configuration. No success reported.")
        return 2
    for item in checks:
        print(f"{item['name']}: {item['status']}")
    print("Reports: build/review/report.md and report.json. Agent review pending; Android checks not run.")
    print("Read skills/pre-pr-review/SKILL.md, then review the diff and investigate findings privately.")
    return report["exit_code"]


if __name__ == "__main__":
    raise SystemExit(main())
