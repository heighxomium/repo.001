#!/usr/bin/env python3
"""Record the SHA-256 of every bundled asset, so a running copy can check its own files.

The app ships its game data — hero catalogues, guides, academy text, item stats, icons — as
plain files under ``app/src/main/assets``. Nothing stopped an edited copy of them: swap a
guide's prose, point a stat table at a different source, replace an icon, re-sign the APK,
and the app reads the modified files exactly as it reads the real ones. The signing pin
catches the re-signing (``support/scripts/security/pin_signer.py``); this manifest gives the app a
second, structurally different check that does not depend on the signer at all.

``integrity/bundled.sha256`` is that manifest: one sorted ``<sha256>  <path>`` line per
file, the same shape ``sha256sum`` prints. It is committed, because the app needs it at
build time and a diff of it is the review record of a data change. It covers every file
under the assets directory except itself.

**What this can and cannot catch.** The manifest travels inside the same APK it describes,
so anyone who rebuilds from modified source regenerates it and the check agrees. What it
catches is the *edit-after-build* family: files rewritten inside a signed APK and the copy
re-signed, an unpinned copy whose signer tells you nothing, a copy whose signer check was
patched out but whose digest check was not noticed, and a truncated or half-restored
install. That is worth a step and is not a substitute for the pin — ``support/docs/main/hardening.md``
§5 says so in the same words.

Run with no arguments to *verify* that the committed manifest still describes the tree, which
is what CI does before a build: a stale manifest would flag every honest install as modified,
so a stale one must fail the build rather than be silently rewritten. Run with
``ASSET_DIGESTS_WRITE=1`` to regenerate after changing an asset.

Exit codes: 0 = the manifest matches the tree (or was just written); 1 = it is stale, absent,
or unreadable.
"""
from __future__ import annotations

import hashlib
import os
import sys
from collections.abc import Mapping
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / "app/src/main/assets"
MANIFEST = ASSETS / "integrity/bundled.sha256"

# The path the app opens, relative to the assets root. Kept next to the writer so the two
# cannot drift; `BundledAssets.MANIFEST_PATH` is the Kotlin half of the same constant.
MANIFEST_ASSET_PATH = "integrity/bundled.sha256"

# Set to regenerate instead of verify. A flag would break the "a step takes no arguments"
# rule in scripts/__init__.py; an environment variable is how every other step is steered.
WRITE_ENV = "ASSET_DIGESTS_WRITE"

HEADER = "# sha256  path - every file under app/src/main/assets, except this manifest\n"

# How many differences to name before summarising. A stale manifest is usually one asset
# away; a wholesale move would print hundreds of lines nobody reads.
DIFF_LIMIT = 20


def label(path: Path) -> str:
    """Repo-relative when it is inside the checkout, absolute otherwise (tests use temp trees)."""
    try:
        return path.resolve().relative_to(ROOT).as_posix()
    except ValueError:
        return path.as_posix()


def sha256_of(path: Path) -> str:
    """Upper-case hex SHA-256 of one file. Matches what the app computes at runtime."""
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest().upper()


def asset_paths(assets: Path | None = None, manifest: Path | None = None) -> list[str]:
    """Every asset path, sorted, relative to the assets root, excluding the manifest.

    The defaults are resolved per call rather than at definition time, so the tests can point
    the step at a temporary tree by rebinding the module constants.
    """
    assets = ASSETS if assets is None else assets
    manifest = (MANIFEST if manifest is None else manifest).resolve()
    return sorted(
        path.relative_to(assets).as_posix()
        for path in assets.rglob("*")
        if path.is_file() and path.resolve() != manifest
    )


def render(assets: Path | None = None, manifest: Path | None = None) -> str:
    """The manifest this tree should have. Byte-identical to the committed file."""
    assets = ASSETS if assets is None else assets
    manifest = MANIFEST if manifest is None else manifest
    lines = [HEADER]
    for relative in asset_paths(assets, manifest):
        lines.append(f"{sha256_of(assets / relative)}  {relative}\n")
    return "".join(lines)


def parse(text: str) -> dict[str, str]:
    """Manifest text back to {path: digest}. Comment and blank lines are ignored."""
    entries: dict[str, str] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        digest, _, path = stripped.partition("  ")
        if digest and path:
            entries[path] = digest.upper()
    return entries


def differences(assets: Path | None = None, manifest: Path | None = None) -> list[str]:
    """One line per way the committed manifest disagrees with the tree; empty when fresh."""
    assets = ASSETS if assets is None else assets
    manifest = MANIFEST if manifest is None else manifest
    if not manifest.is_file():
        return [f"{label(manifest)} does not exist"]

    recorded = parse(manifest.read_text(encoding="utf-8"))
    present = set(asset_paths(assets, manifest))
    problems: list[str] = []

    for path in sorted(present - recorded.keys()):
        problems.append(f"not in the manifest: {path}")
    for path in sorted(recorded.keys() - present):
        problems.append(f"in the manifest but gone from the tree: {path}")
    for path in sorted(present & recorded.keys()):
        actual = sha256_of(assets / path)
        if actual != recorded[path]:
            problems.append(f"changed since the manifest: {path} ({recorded[path][:12]}… -> {actual[:12]}…)")
    return problems


def run(env: Mapping[str, str] | None = None) -> int:
    """Verify by default; regenerate when the write variable is set."""
    environment = dict(os.environ if env is None else env)
    write = (environment.get(WRITE_ENV) or "").strip().lower() in {"1", "true", "yes"}

    if write:
        try:
            MANIFEST.parent.mkdir(parents=True, exist_ok=True)
            MANIFEST.write_text(render(), encoding="utf-8", newline="\n")
        except OSError as error:
            print(f"::error::could not write {label(MANIFEST)}: {error}", file=sys.stderr)
            return 1
        count = len(parse(MANIFEST.read_text(encoding="utf-8")))
        print(f"wrote {count} asset digests to {label(MANIFEST)}")
        return 0

    try:
        problems = differences()
    except OSError as error:
        print(f"::error::could not read the assets or their manifest: {error}", file=sys.stderr)
        return 1

    if not problems:
        count = len(parse(MANIFEST.read_text(encoding="utf-8")))
        print(f"{count} bundled asset digests match {label(MANIFEST)}")
        return 0

    for problem in problems[:DIFF_LIMIT]:
        print(f"::error::{problem}", file=sys.stderr)
    if len(problems) > DIFF_LIMIT:
        print(f"::error::…and {len(problems) - DIFF_LIMIT} more", file=sys.stderr)
    print(
        f"::error::{label(MANIFEST)} does not describe "
        f"{label(ASSETS)}; a stale manifest makes every honest install "
        f"read as modified. Regenerate with {WRITE_ENV}=1 python3 -m support.scripts.security.asset_digests.",
        file=sys.stderr,
    )
    return 1


if __name__ == "__main__":
    raise SystemExit(run())
