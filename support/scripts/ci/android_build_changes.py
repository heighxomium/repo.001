"""Detect which stages a main-branch push range requires.

Two outputs over the same push-range diff:

* ``changed`` — any Android-build-relevant file (the historical debug-build trigger);
* ``kotlin_changed`` — Kotlin sources or Kotlin build scripts only, the narrower
  trigger for building *and publishing a release* from a main push.

Compare the entire push range, not just HEAD's last commit. Renames are treated as a
removal and addition so moving an app file out of the filtered paths cannot be missed.
Unknown or invalid history means build, never silently skip. Datasets under app assets
are intentionally excluded from both; the separate asset validation still runs on
every push.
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
KOTLIN_PREFIXES = ('app/src/main/java/', 'app/src/test/', 'app/src/androidTest/')
DATASET_PREFIX = 'app/src/main/assets/'


def affects_kotlin(path: str) -> bool:
    """Kotlin sources (main, unit tests, instrumented tests) and Kotlin build scripts."""
    return path.startswith(KOTLIN_PREFIXES) or path.endswith(('.kt', '.kts'))


def affects_android(path: str) -> bool:
    """App sources, manifest, resources, native files and build tooling, but not datasets."""
    if path.startswith(DATASET_PREFIX):
        return False
    return (
        path in ROOT_FILES or path.startswith(BUILD_PREFIXES)
        or path.startswith('app/') or path.endswith(('.kt', '.kts'))
    )


def changed_paths(root: Path, before: str, after: str) -> list[str] | None:
    """The push range's paths, or None when it cannot be compared safely."""
    if not all(re.fullmatch(r'(?:[0-9a-f]{40}|[0-9a-f]{64})', sha) and set(sha) != {'0'}
               for sha in (before, after)):
        return None
    try:
        result = subprocess.run(
            ['git', 'diff', '--name-only', '--no-renames', '-z', before, after, '--'],
            cwd=root, capture_output=True, check=False, timeout=60,
        )
    except (OSError, subprocess.TimeoutExpired):
        return None
    if result.returncode:
        return None
    return [os.fsdecode(path) for path in result.stdout.split(b'\0') if path]


def build_required(root: Path, before: str, after: str) -> bool:
    """True for relevant changes, or whenever the push cannot be compared safely."""
    paths = changed_paths(root, before, after)
    return paths is None or any(affects_android(path) for path in paths)


def kotlin_required(root: Path, before: str, after: str) -> bool:
    """True for Kotlin changes, or whenever the push cannot be compared safely."""
    paths = changed_paths(root, before, after)
    return paths is None or any(affects_kotlin(path) for path in paths)


def run() -> int:
    root = Path(os.environ.get('GITHUB_WORKSPACE', '.'))
    before = os.environ.get('PUSH_BEFORE', '')
    after = os.environ.get('GITHUB_SHA', '')
    paths = changed_paths(root, before, after)
    changed = paths is None or any(affects_android(path) for path in paths)
    kotlin = paths is None or any(affects_kotlin(path) for path in paths)
    output = os.environ.get('GITHUB_OUTPUT')
    if not output:
        raise RuntimeError('GITHUB_OUTPUT is required')
    with open(output, 'a', encoding='utf-8') as stream:
        stream.write(f"changed={'true' if changed else 'false'}\n")
        stream.write(f"kotlin_changed={'true' if kotlin else 'false'}\n")
    print(f'Android build required: {str(changed).lower()}; Kotlin publish trigger: {str(kotlin).lower()}')
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
