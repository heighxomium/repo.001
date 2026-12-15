"""Detect whether a main-branch push should assemble the Android debug APK.

Compare the entire push range, not just HEAD's last commit. Renames are treated as a
removal and addition so moving an app file out of the filtered paths cannot be missed.
Unknown or invalid history means build, never silently skip. Datasets under app assets
are intentionally excluded; the separate asset validation still runs on every push.
"""
from __future__ import annotations

import os
import re
import subprocess
from pathlib import Path

ROOT_FILES = frozenset({
    'build.gradle', 'build.gradle.kts', 'settings.gradle', 'settings.gradle.kts',
    'gradle.properties', 'gradlew', 'gradlew.bat', '.github/workflows/release.yml',
    'support/scripts/ci/android_build_changes.py', 'support/scripts/security/asset_digests.py',
})
BUILD_PREFIXES = ('gradle/', 'buildSrc/', 'build-logic/')
DATASET_PREFIX = 'app/src/main/assets/'


def affects_android(path: str) -> bool:
    """App sources, manifest, resources, native files and build tooling, but not datasets."""
    if path.startswith(DATASET_PREFIX):
        return False
    return (
        path in ROOT_FILES or path.startswith(BUILD_PREFIXES)
        or path.startswith('app/') or path.endswith(('.kt', '.kts'))
    )


def build_required(root: Path, before: str, after: str) -> bool:
    """True for relevant changes, or whenever the push cannot be compared safely."""
    if not all(re.fullmatch(r'(?:[0-9a-f]{40}|[0-9a-f]{64})', sha) and set(sha) != {'0'}
               for sha in (before, after)):
        return True
    try:
        result = subprocess.run(
            ['git', 'diff', '--name-only', '--no-renames', '-z', before, after, '--'],
            cwd=root, capture_output=True, check=False, timeout=60,
        )
    except (OSError, subprocess.TimeoutExpired):
        return True
    if result.returncode:
        return True
    paths = result.stdout.split(b'\0')
    return any(affects_android(os.fsdecode(path)) for path in paths if path)


def run() -> int:
    root = Path(os.environ.get('GITHUB_WORKSPACE', '.'))
    changed = build_required(root, os.environ.get('PUSH_BEFORE', ''), os.environ.get('GITHUB_SHA', ''))
    value = 'true' if changed else 'false'
    output = os.environ.get('GITHUB_OUTPUT')
    if not output:
        raise RuntimeError('GITHUB_OUTPUT is required')
    with open(output, 'a', encoding='utf-8') as stream:
        stream.write(f'changed={value}\n')
    print(f'Android build required: {value}')
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
