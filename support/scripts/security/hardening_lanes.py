#!/usr/bin/env python3
"""Release hardening lanes for MLBB Plus: registry and signed-APK verification.

The LANES registry is the machine-readable copy of the lane table in
support/docs/main/hardening.md. `test_hardening_lanes.py` fails when the documentation and
this file drift apart, so the table is the single place a release engineer checks.

`verify-apk` is the release gate used by .github/workflows/release.yml. It inspects
an APK produced by `:app:assembleRelease` and fails when R8 renaming evidence is
missing from the R8 mapping, when a required APK entry is absent, or when the app
advertises `android:debuggable="true"`. It never modifies the APK.

The debuggable flag lives in the binary AndroidManifest.xml, so the check is
delegated to `apkanalyzer` from the Android cmdline-tools. When apkanalyzer is not
installed (for example on a laptop without a full SDK install) the check is reported
as skipped with a warning instead of guessing; CI always has the SDK.

Usage:
  python3 -m support.scripts hardening-lanes list [--json]
  python3 -m support.scripts hardening-lanes verify-apk APK [--mapping PATH]
                                                 [--report PATH]
                                                 [--apkanalyzer PATH]

Exit codes: 0 = pass (warnings allowed), 1 = verification failed, 2 = usage error.
"""
from __future__ import annotations

import json
import os
import sys
import tempfile
from collections.abc import Sequence
from pathlib import Path
from typing import Any

from .hardening_apk import (
    APK_REQUIRED_ENTRIES,
    MAPPING_MIN_RENAMED_PLUS_CLASSES,
    UNPINNED,
    Check,
    _find_apkanalyzer,
    _renamed_app_classes,
    verify_aab_no_bundled_datasets,
    verify_apk,
)

ROOT = Path(__file__).resolve().parents[3]
DEFAULT_REPORT_DIR = ROOT / "build" / "hardening"

# Keep in sync with the table in support/docs/main/hardening.md (enforced by the tests).
LANES: tuple[dict[str, str], ...] = (
    {
        "id": "r8",
        "tool": "R8 / ProGuard",
        "stage": "build",
        "status": "applied",
        "where": "app/build.gradle.kts, app/proguard-rules.pro",
    },
    {
        "id": "andresguard",
        "tool": "AndResGuard",
        "stage": "build (opt-in)",
        "status": "optional",
        "where": "opt-in steps in support/docs/main/hardening.md (not declared in the build)",
    },
    {
        "id": "obfuscapk",
        "tool": "Obfuscapk",
        "stage": "post-build",
        "status": "optional",
        "where": "runbook in support/docs/main/hardening.md",
    },
    {
        "id": "rootbeer",
        "tool": "RootBeer",
        "stage": "runtime",
        "status": "applied",
        "where": "app/src/main/java/com/mlbb/plus/security/RootDetector.kt",
    },
    {
        "id": "rasp",
        "tool": "In-app RASP checks",
        "stage": "runtime",
        "status": "applied",
        "where": "app/src/main/java/com/mlbb/plus/security/IntegritySignals.kt, app/src/main/cpp/sentinel.cpp",
    },
    {
        "id": "play-integrity",
        "tool": "Play Integrity API",
        "stage": "server",
        "status": "deferred",
        "where": "app/src/main/java/com/mlbb/plus/security/PlayIntegrity.kt",
    },
    {
        "id": "native",
        "tool": "O-MVLL / dProtect",
        "stage": "native build",
        "status": "not-applicable",
        "where": "no C/C++ sources yet; guidance in support/docs/main/hardening.md",
    },
)

STATUS_LABELS = {
    "applied": "Applied",
    "optional": "Optional",
    "deferred": "Deferred",
    "not-applicable": "Not applicable",
}

# The native sentinel is part of the launch gate (support/docs/main/hardening.md §5): a release

# The script's public surface: everything tests import from here.
__all__ = [
    "APK_REQUIRED_ENTRIES",
    "MAPPING_MIN_RENAMED_PLUS_CLASSES",
    "STATUS_LABELS",
    "UNPINNED",
    "Check",
    "_renamed_app_classes",
    "build_report",
    "list_lanes",
    "run",
    "verify",
    "verify_apk",
    "write_report",
]

def build_report(apk: Path, checks: Sequence[Check], failures: Sequence[str]) -> dict[str, Any]:
    return {
        "generated_by": "support/scripts/security/hardening_lanes.py",
        "apk": str(apk),
        "apk_bytes": apk.stat().st_size if apk.is_file() else None,
        "lanes": [dict(lane) for lane in LANES],
        "checks": [check.as_dict() for check in checks],
        "failures": list(failures),
        "ok": not failures,
    }


def write_report(path: Path, report: dict[str, Any]) -> None:
    """Write the report atomically so a failed run cannot leave a half file behind."""
    path.parent.mkdir(parents=True, exist_ok=True)
    file_descriptor, temp_name = tempfile.mkstemp(dir=path.parent, prefix=".report-", suffix=".tmp")
    try:
        with os.fdopen(file_descriptor, "w", encoding="utf-8") as handle:
            json.dump(report, handle, indent=2, sort_keys=True)
            handle.write("\n")
        os.replace(temp_name, path)
    except BaseException:
        Path(temp_name).unlink(missing_ok=True)
        raise


def print_lanes(as_json: bool) -> None:
    if as_json:
        print(json.dumps([dict(lane, status_label=STATUS_LABELS[lane["status"]]) for lane in LANES], indent=2))
        return
    print(f"{'LANE':<16}{'TOOL':<22}{'STAGE':<18}{'STATUS':<15}WHERE")
    for lane in LANES:
        print(
            f"{lane['id']:<16}{lane['tool']:<22}{lane['stage']:<18}"
            f"{STATUS_LABELS[lane['status']]:<15}{lane['where']}"
        )


def list_lanes(as_json: bool = False) -> int:
    """Print the lane registry; always 0, it reports rather than judges."""
    print_lanes(as_json)
    return 0


# The release build the pipeline produces, and the artifacts that describe it. The script's
# job is to verify what was just built, so these are the paths a bare run uses.
DEFAULT_APK_GLOB = "app/build/outputs/apk/release/*.apk"
DEFAULT_AAB_GLOB = "app/build/outputs/bundle/release/*.aab"
DEFAULT_MAPPING = "app/build/outputs/mapping/release/mapping.txt"
DEFAULT_REPORT = "build/hardening/report.json"


def run() -> int:
    """Verify the release APK (and AAB, when present) the build produced; 0 all passed, 1 any failed.

    The signer pin joins the gate when ``EXPECTED_CERT_SHA256`` is in the build environment,
    which is exactly when the app was pinned and the check can mean something.
    """
    apks = sorted(ROOT.glob(DEFAULT_APK_GLOB))
    if not apks:
        print(f"FAIL: no release APK at {DEFAULT_APK_GLOB}; build one first.", file=sys.stderr)
        return 1
    aabs = sorted(ROOT.glob(DEFAULT_AAB_GLOB))
    mapping = ROOT / DEFAULT_MAPPING
    return verify(
        apks[-1],
        aab=aabs[-1] if aabs else None,
        mapping=mapping if mapping.is_file() else None,
        report=ROOT / DEFAULT_REPORT,
        require_signer_pin=bool(os.environ.get("EXPECTED_CERT_SHA256", "").strip()),
    )


def verify(
    apk: Path,
    *,
    aab: Path | None = None,
    mapping: Path | None = None,
    report: Path | None = None,
    require_signer_pin: bool = False,
    apkanalyzer: str | None = None,
) -> int:
    """Inspect a built APK (and optional AAB); 0 all checks passed, 1 any check failed."""
    tool = _find_apkanalyzer(apkanalyzer)
    checks, failures = verify_apk(apk, mapping, tool, require_pin=require_signer_pin)
    if aab is not None:
        aab_check = verify_aab_no_bundled_datasets(aab)
        checks.append(aab_check)
        if aab_check.status == "fail":
            failures.append(f"{aab_check.name}: {aab_check.detail}")
    document = build_report(apk, checks, failures)
    if report is not None:
        write_report(report, document)
        print(f"report: {report}")
    for item in checks:
        print(f"[{item.status.upper():<4}] {item.name}: {item.detail}")
    if failures:
        print(f"\n{len(failures)} hardening check(s) failed.", file=sys.stderr)
        return 1
    print("\nAll hardening checks passed.")
    return 0

if __name__ == "__main__":
    raise SystemExit(run())
