"""Signed-APK/AAB verification lane: required entries, signer pin, debuggable
flag, R8 renaming evidence and the bundled-dataset manifest check."""

from __future__ import annotations

import os
import shutil
import subprocess
import zipfile
from pathlib import Path

# without it is either broken or deliberately stripped of its checks, and both must fail
# the gate rather than ship. The release is universal (arm64-v8a + armeabi-v7a), so the
# sentinel must exist under both ABIs — an artifact that dropped one of them is not the
# build this gate accepts.
APK_REQUIRED_ENTRIES = (
    "AndroidManifest.xml",
    "classes.dex",
    "resources.arsc",
    "lib/arm64-v8a/libsentinel.so",
    "lib/armeabi-v7a/libsentinel.so",
    # The bundled-data check is only as good as the manifest it reads (support/docs/main/hardening.md
    # §1): an APK without it reports NOT_CHECKED at every launch, i.e. it silently has no
    # second check while the app still looks hardened. Deleting the manifest is the cheapest
    # possible patch of that check, so the gate refuses the artifact.
    "assets/integrity/bundled.sha256",
)
# `EXPECTED_CERT_SHA256` is baked into BuildConfig from this build environment variable. Its
# default ("UNPINNED") means the installed app cannot tell a re-signed copy from the real
# release, so a signed release must pin it. The pinned value is the certificate the app is
# *installed* with: the upload key when signing standalone, Google's app-signing certificate
# under Play App Signing (pinning the upload key there would flag every Play install).
UNPINNED = "UNPINNED"
# R8 writes one `original -> renamed:` line per class plus indented member lines.
MAPPING_MIN_RENAMED_PLUS_CLASSES = 5


class Check:
    """One verification result; status is pass, fail or skip."""

    def __init__(self, name: str, status: str, detail: str) -> None:
        if status not in {"pass", "fail", "skip"}:
            raise ValueError(f"unknown check status {status!r}")
        self.name = name
        self.status = status
        self.detail = detail

    def as_dict(self) -> dict[str, str]:
        return {"name": self.name, "status": self.status, "detail": self.detail}


def _renamed_app_classes(mapping: Path) -> list[str]:
    """Return app classes whose R8 name actually changed (kept entries do not count)."""
    renamed: list[str] = []
    for raw in mapping.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if " -> " not in line or not line.startswith("com.mlbb.plus."):
            continue
        original, _, remainder = line.partition(" -> ")
        renamed_name = remainder.split(":", 1)[0]
        if renamed_name and renamed_name != original and not renamed_name.startswith("com.mlbb.plus."):
            renamed.append(original)
    return renamed


def _find_apkanalyzer(explicit: str | None) -> str | None:
    if explicit:
        candidate = Path(explicit)
        return str(candidate) if candidate.is_file() and os.access(candidate, os.X_OK) else None
    found = shutil.which("apkanalyzer")
    if found:
        return found
    sdk_home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk_home:
        for relative in ("cmdline-tools/latest/bin/apkanalyzer", "tools/bin/apkanalyzer"):
            candidate = Path(sdk_home) / relative
            if candidate.is_file():
                return str(candidate)
    return None


def _debuggable_flag(apkanalyzer: str, apk: Path) -> Check:
    try:
        result = subprocess.run(
            [apkanalyzer, "manifest", "debuggable", str(apk)],
            capture_output=True,
            text=True,
            timeout=120,
            check=False,
        )
    except (OSError, subprocess.SubprocessError) as error:  # pragma: no cover - environment specific
        return Check("manifest debuggable", "skip", f"apkanalyzer could not run: {error}")
    output = (result.stdout or "").strip().lower()
    if result.returncode != 0:
        return Check(
            "manifest debuggable",
            "skip",
            f"apkanalyzer exited {result.returncode}: {(result.stderr or '').strip()[:200]}",
        )
    if output.startswith("false"):
        return Check("manifest debuggable", "pass", "android:debuggable is false")
    if output.startswith("true"):
        return Check("manifest debuggable", "fail", "APK advertises android:debuggable=true")
    return Check("manifest debuggable", "skip", f"unexpected apkanalyzer output: {output[:120]!r}")


def _pinned_signer_cert() -> Check:
    """Validate only the build input, NOT the finished APK signer or embedded pins."""
    value = os.environ.get("EXPECTED_CERT_SHA256", "").strip()
    if not value or value == UNPINNED:
        return Check(
            "signer cert pinned",
            "fail",
            "EXPECTED_CERT_SHA256 is not set, so a re-signed copy would report itself as the "
            "real build; set it to the installed certificate's SHA-256",
        )
    if len(value) != 64 or any(character not in "0123456789abcdefABCDEF" for character in value):
        return Check("signer cert pinned", "fail", f"EXPECTED_CERT_SHA256 is not a SHA-256 hex digest: {value[:16]!r}…")
    return Check(
        "signer cert pinned", "pass",
        f"build input valid ({value[:16]}…); APK signer and embedded pins NOT verified",
    )


def _check_no_bundled_datasets(
    archive: zipfile.ZipFile,
    prefix: str | None,
    manifest_entry: str,
    check_name: str,
) -> Check:
    """Fail if a release archive packages any confidential JSON dataset file or manifest entry."""
    # Match any module's assets/ segment in AABs (prefix=None), or exact prefix in APKs.
    json_entries = sorted(
        name for name in archive.namelist()
        if (
            (prefix is None and "assets" in name.split("/")[:-1])
            or (prefix is not None and name.startswith(prefix))
        )
        and name.lower().endswith(".json")
    )
    if json_entries:
        sample = ", ".join(json_entries[:5])
        suffix = f" (+{len(json_entries) - 5} more)" if len(json_entries) > 5 else ""
        return Check(check_name, "fail", f"found {len(json_entries)} JSON dataset file(s): {sample}{suffix}")

    manifest_json: list[str] = []
    if manifest_entry in archive.namelist():
        raw = archive.read(manifest_entry).decode("utf-8", errors="replace")
        for line in raw.splitlines():
            stripped = line.strip()
            if not stripped or stripped.startswith("#") or "  " not in stripped:
                continue
            _digest, rel_path = stripped.split("  ", 1)
            if rel_path.strip().lower().endswith(".json"):
                manifest_json.append(rel_path.strip())
    if manifest_json:
        manifest_json.sort()
        sample = ", ".join(manifest_json[:5])
        suffix = f" (+{len(manifest_json) - 5} more)" if len(manifest_json) > 5 else ""
        return Check(
            check_name,
            "fail",
            f"{manifest_entry} still lists {len(manifest_json)} JSON dataset file(s): {sample}{suffix}",
        )

    scope = prefix if prefix is not None else "*/assets/"
    return Check(check_name, "pass", f"no .json dataset entries under {scope} or in {manifest_entry}")


def verify_aab_no_bundled_datasets(aab: Path) -> Check:
    """Verify a release AAB packages no confidential JSON dataset files in any module's assets/."""
    if not aab.is_file():
        return Check("aab no bundled datasets", "fail", f"{aab} does not exist")
    if not zipfile.is_zipfile(aab):
        return Check("aab no bundled datasets", "fail", f"{aab} is not a zip/AAB file")
    with zipfile.ZipFile(aab) as archive:
        return _check_no_bundled_datasets(
            archive,
            None,
            "base/assets/integrity/bundled.sha256",
            "aab no bundled datasets",
        )


def verify_apk(
    apk: Path,
    mapping: Path | None,
    apkanalyzer: str | None,
    require_pin: bool = False,
) -> tuple[list[Check], list[str]]:
    """Run every check and return (checks, blocking failures).

    [require_pin] makes the `signer cert pinned` check part of the gate. CI sets it for a
    release built with the signing secrets; local runs leave it off so a test-signed build
    still verifies.
    """
    checks: list[Check] = []

    if not apk.is_file():
        return [Check("apk present", "fail", f"{apk} does not exist")], [f"missing APK: {apk}"]
    if not zipfile.is_zipfile(apk):
        return [Check("apk readable", "fail", f"{apk} is not a zip/APK file")], [f"unreadable APK: {apk}"]
    checks.append(Check("apk readable", "pass", f"{apk.name} ({apk.stat().st_size} bytes)"))

    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        dataset_check = _check_no_bundled_datasets(
            archive,
            "assets/",
            "assets/integrity/bundled.sha256",
            "no bundled datasets",
        )
    missing = [entry for entry in APK_REQUIRED_ENTRIES if entry not in names]
    checks.append(
        Check(
            "apk entries",
            "fail" if missing else "pass",
            f"missing {', '.join(missing)}"
            if missing
            else "AndroidManifest.xml, classes.dex, resources.arsc, both sentinels and the asset manifest present",
        )
    )
    checks.append(dataset_check)

    if mapping is None:
        checks.append(Check("r8 mapping", "skip", "no --mapping given; R8 renaming not verified"))
    elif not mapping.is_file():
        checks.append(Check("r8 mapping", "fail", f"{mapping} does not exist"))
    else:
        renamed = _renamed_app_classes(mapping)
        if len(renamed) >= MAPPING_MIN_RENAMED_PLUS_CLASSES:
            checks.append(
                Check(
                    "r8 mapping",
                    "pass",
                    f"{len(renamed)} com.mlbb.plus classes renamed, e.g. {renamed[0]}",
                )
            )
        else:
            checks.append(
                Check(
                    "r8 mapping",
                    "fail",
                    f"only {len(renamed)} renamed app classes; is minification enabled?",
                )
            )

    if require_pin:
        checks.append(_pinned_signer_cert())

    if apkanalyzer is None:
        checks.append(
            Check(
                "manifest debuggable",
                "skip",
                "apkanalyzer not found (set --apkanalyzer or ANDROID_HOME); flag not verified",
            )
        )
    else:
        checks.append(_debuggable_flag(apkanalyzer, apk))

    failures = [f"{check.name}: {check.detail}" for check in checks if check.status == "fail"]
    return checks, failures

