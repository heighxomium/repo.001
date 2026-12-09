#!/usr/bin/env python3
"""Render the `ci` job's diagnostics as a GitHub Actions job summary.

Why this exists: the private repository's artifact storage quota is exhausted, so
`actions/upload-artifact` fails with `Failed to CreateArtifact` on every run and the
debug APK, lint report and test reports it names are not retrievable by anyone. The
job summary is the storage-free channel for exactly that information — it is written
into the run itself, costs no quota, and is readable on the check-run page without a
download. The upload step stays in the workflow behind a dispatch input for the day
the quota frees up; this script is what a green or red run reports either way.

Sources, all of which are optional (a job that failed before Gradle ran has none):
  - ``app/build/test-results/testDebugUnitTest/*.xml`` — JUnit XML per class
  - ``app/build/reports/lint-results-debug.xml``       — Android lint findings
  - ``app/build/outputs/apk/debug/*.apk``              — the debug build's size

Contract: stdout (or ``--output``) receives GitHub-flavoured markdown, and the exit
code is always 0. A diagnostics renderer must never turn a green build red, and it
must not hide a red one either — so missing inputs are reported as absent rather than
treated as an error.

Run: python3 scripts/ci_summary.py [--repo-root PATH] [--output PATH]
"""
from __future__ import annotations

import argparse
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path

# Paths are relative to the repository root so the script works from any cwd and can
# be pointed at a fixture tree by its tests.
TEST_RESULTS = Path("app/build/test-results/testDebugUnitTest")
LINT_REPORT = Path("app/build/reports/lint-results-debug.xml")
APK_DIR = Path("app/build/outputs/apk/debug")

# How many rows of each "slowest / most frequent" table to render. The summary is a
# triage aid, not the report itself; the full lists stay in the job log.
SLOWEST_CLASSES = 5
TOP_LINT_ISSUES = 8


@dataclass
class ClassResult:
    """One JUnit XML file: a test class and its outcome."""

    name: str
    tests: int = 0
    failures: int = 0
    errors: int = 0
    skipped: int = 0
    seconds: float = 0.0
    failed_names: list[str] = field(default_factory=list)


@dataclass
class TestTotals:
    """Every test class the run produced."""

    classes: list[ClassResult] = field(default_factory=list)

    @property
    def tests(self) -> int:
        return sum(c.tests for c in self.classes)

    @property
    def failures(self) -> int:
        return sum(c.failures for c in self.classes)

    @property
    def errors(self) -> int:
        return sum(c.errors for c in self.classes)

    @property
    def skipped(self) -> int:
        return sum(c.skipped for c in self.classes)

    @property
    def seconds(self) -> float:
        return sum(c.seconds for c in self.classes)

    @property
    def failed_names(self) -> list[str]:
        return [name for c in self.classes for name in c.failed_names]


@dataclass
class LintTotals:
    """Android lint findings grouped by severity and issue id."""

    by_severity: dict[str, int] = field(default_factory=dict)
    by_issue: dict[str, int] = field(default_factory=dict)

    @property
    def total(self) -> int:
        return sum(self.by_severity.values())


def _to_float(raw: str | None) -> float:
    """JUnit writes numbers as strings; a malformed one must not abort the summary."""
    try:
        return float(raw or 0.0)
    except ValueError:
        return 0.0


def _to_int(raw: str | None) -> int:
    try:
        return int(raw or 0)
    except ValueError:
        return 0


def collect_test_results(results_dir: Path) -> TestTotals | None:
    """Parse every JUnit XML in ``results_dir``; None when the directory is absent.

    Gradle writes one XML per test class. A file that does not parse is skipped rather
    than fatal: one truncated report should not cost the run its whole summary, and the
    Gradle log still carries the failure.
    """
    if not results_dir.is_dir():
        return None
    totals = TestTotals()
    for path in sorted(results_dir.glob("*.xml")):
        try:
            root = ET.parse(path).getroot()
        except (ET.ParseError, OSError):
            continue
        suites = [root] if root.tag == "testsuite" else list(root.iter("testsuite"))
        for suite in suites:
            result = ClassResult(
                name=suite.get("name") or path.stem,
                tests=_to_int(suite.get("tests")),
                failures=_to_int(suite.get("failures")),
                errors=_to_int(suite.get("errors")),
                skipped=_to_int(suite.get("skipped")),
                seconds=_to_float(suite.get("time")),
            )
            for case in suite.iter("testcase"):
                for tag in ("failure", "error"):
                    if case.find(tag) is not None:
                        result.failed_names.append(f"{case.get('classname', result.name)}.{case.get('name', '?')}")
                        break
            totals.classes.append(result)
    return totals


def collect_lint(report: Path) -> LintTotals | None:
    """Parse ``lint-results-debug.xml``; None when the report was never written.

    Lint runs with ``abortOnError = false`` (app/build.gradle.kts), so its findings are
    the only record of the baseline being burned down — worth summarising every run.
    """
    if not report.is_file():
        return None
    try:
        root = ET.parse(report).getroot()
    except (ET.ParseError, OSError):
        return None
    totals = LintTotals()
    for issue in root.iter("issue"):
        severity = (issue.get("severity") or "Unknown").strip()
        issue_id = (issue.get("id") or "Unknown").strip()
        totals.by_severity[severity] = totals.by_severity.get(severity, 0) + 1
        totals.by_issue[issue_id] = totals.by_issue.get(issue_id, 0) + 1
    return totals


def collect_apks(apk_dir: Path) -> list[tuple[str, int]]:
    """``(name, size_bytes)`` for every APK in ``apk_dir`` (empty when absent)."""
    if not apk_dir.is_dir():
        return []
    return sorted((p.name, p.stat().st_size) for p in apk_dir.glob("*.apk") if p.is_file())


def human_size(size_bytes: int) -> str:
    """Bytes as a short human-readable size (``18.4 MB``)."""
    value = float(size_bytes)
    for unit in ("B", "KB", "MB", "GB"):
        if value < 1024 or unit == "GB":
            return f"{value:.1f} {unit}" if unit != "B" else f"{int(value)} B"
        value /= 1024
    return f"{value:.1f} GB"  # pragma: no cover - the loop always returns


def _escape_cell(text: str) -> str:
    """Keep a class or issue name from breaking the markdown table."""
    return text.replace("|", r"\|").replace("\n", " ")


def render_markdown(
    tests: TestTotals | None,
    lint: LintTotals | None,
    apks: list[tuple[str, int]],
) -> str:
    """Build the job-summary markdown from whatever the run left behind."""
    lines: list[str] = ["## CI diagnostics", ""]

    if tests is None:
        lines += ["**Unit tests** — no `testDebugUnitTest` results (the build failed before tests ran).", ""]
    else:
        lines += [
            f"**Unit tests** — {tests.tests} tests, {tests.failures} failed, {tests.errors} errored, "
            f"{tests.skipped} skipped in {tests.seconds:.1f}s across {len(tests.classes)} classes",
            "",
        ]
        if tests.failed_names:
            lines += ["Failed tests:", ""]
            lines += [f"- `{_escape_cell(name)}`" for name in tests.failed_names[:20]]
            lines.append("")
        slowest = sorted(tests.classes, key=lambda c: c.seconds, reverse=True)[:SLOWEST_CLASSES]
        if slowest:
            lines += ["Slowest classes:", "", "| Class | Tests | Seconds |", "| --- | --- | --- |"]
            lines += [f"| `{_escape_cell(c.name)}` | {c.tests} | {c.seconds:.2f} |" for c in slowest]
            lines.append("")

    if lint is None:
        lines += ["**Lint** — no `lint-results-debug.xml` (lint did not run or did not finish).", ""]
    elif lint.total == 0:
        lines += ["**Lint** — 0 findings.", ""]
    else:
        severity = ", ".join(f"{lint.by_severity[k]} {k.lower()}" for k in sorted(lint.by_severity))
        lines += [
            f"**Lint** — {lint.total} findings ({severity}); `abortOnError = false`, so none block the build.",
            "",
        ]
        top = sorted(lint.by_issue.items(), key=lambda kv: (-kv[1], kv[0]))[:TOP_LINT_ISSUES]
        lines += ["| Issue | Count |", "| --- | --- |"]
        lines += [f"| `{_escape_cell(issue_id)}` | {count} |" for issue_id, count in top]
        lines.append("")

    if apks:
        lines += ["**Debug APK**", ""]
        lines += [f"- `{name}` — {human_size(size)}" for name, size in apks]
    else:
        lines += ["**Debug APK** — not built (or `assembleDebug` did not finish)."]
    lines.append("")

    lines += [
        "_No artifact is uploaded by default: this repository's artifact storage quota is "
        "exhausted, so `upload-artifact` fails without changing the job's outcome. Dispatch "
        "the workflow with `upload_ci_artifacts` to attempt one anyway; the full Gradle log "
        "stays on the job page._",
        "",
    ]
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--repo-root", type=Path, default=Path(__file__).resolve().parent.parent,
                        help="repository root the build directories are relative to")
    parser.add_argument("--output", type=Path, default=None,
                        help="write the markdown here instead of stdout (CI appends to $GITHUB_STEP_SUMMARY)")
    args = parser.parse_args(argv)

    root: Path = args.repo_root.expanduser().resolve()
    markdown = render_markdown(
        collect_test_results(root / TEST_RESULTS),
        collect_lint(root / LINT_REPORT),
        collect_apks(root / APK_DIR),
    )
    if args.output is None:
        sys.stdout.write(markdown)
    else:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(markdown, encoding="utf-8")
    # Always 0: diagnostics must not decide the job's conclusion.
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
