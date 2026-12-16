"""Detect whether a pull request can affect the `ci` stage (Kotlin tests + lint).

The `assets` stage runs on every pull request regardless: its Python suite pins
the contents of the docs, the workflow and the Kotlin sources, so almost any
change can break it. The `ci` stage is different \u2014 its Gradle unit tests and
lint read app sources, resources, bundled assets and build tooling, but no
Markdown file \u2014 so a docs-only pull request skips it instead of spending
minutes proving that prose compiles.

Path selection reuses `android_build_changes.affects_android` (the push-path
debug-build detector) and widens it with the paths only this stage consumes:
the bundled assets the unit tests open, the shared toolchain action, and the
CI scripts this stage runs. Unknown or invalid history means "run the stage":
a detector that cannot compare must never skip, only ever fail to save time.
"""
from __future__ import annotations

import os
import re
import subprocess
from pathlib import Path

from support.scripts.ci.android_build_changes import affects_android

EXTRA_CI_PREFIXES = ('.github/actions/android-setup/', 'app/src/main/assets/')
EXTRA_CI_FILES = frozenset({
    'support/scripts/ci/ci_summary.py', 'support/scripts/ci/pr_changes.py',
})


def affects_ci(path: str) -> bool:
    """Paths the Kotlin unit tests, lint, or their toolchain and scripts read."""
    return (
        affects_android(path) or path in EXTRA_CI_FILES
        or path.startswith(EXTRA_CI_PREFIXES)
    )


def ci_required(root: Path, base: str, head: str) -> bool:
    """True for CI-relevant changes, or whenever the PR cannot be compared safely."""
    if not all(re.fullmatch(r'(?:[0-9a-f]{40}|[0-9a-f]{64})', sha) and set(sha) != {'0'}
               for sha in (base, head)):
        return True
    try:
        result = subprocess.run(
            ['git', 'diff', '--name-only', '--no-renames', '-z', base, head, '--'],
            cwd=root, capture_output=True, check=False, timeout=60,
        )
    except (OSError, subprocess.TimeoutExpired):
        return True
    if result.returncode:
        return True
    paths = result.stdout.split(b'\0')
    return any(affects_ci(os.fsdecode(path)) for path in paths if path)


def run() -> int:
    root = Path(os.environ.get('GITHUB_WORKSPACE', '.'))
    changed = ci_required(root, os.environ.get('PR_BASE_SHA', ''), os.environ.get('PR_HEAD_SHA', ''))
    value = 'true' if changed else 'false'
    output = os.environ.get('GITHUB_OUTPUT')
    if not output:
        raise RuntimeError('GITHUB_OUTPUT is required')
    with open(output, 'a', encoding='utf-8') as stream:
        stream.write(f'ci_changed={value}\n')
    print(f'CI stage required for this pull request: {value}')
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
