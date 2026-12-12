#!/usr/bin/env python3
"""Historical public APK mirror utility; not used by active workflows.

WARNING: this publishes binaries publicly. Do not use it for private releases.
The retained implementation below documents the former mirror behavior.

Mirror the newest release APK (and its release notes) into the public CDN repo.

The private ``heighxomium/repo.001`` repository meters its Actions artifact storage
against the account quota, which eventually fails ``upload-artifact`` outright. The
public ``heighxomium/repo.cdn`` repository does not meter it. This script moves the
*downloadable* release there, under ``releases/latest/repo.001/``, so the newest APK
stays reachable without parking binaries in a quota-metered repository.

What belongs where is deliberately narrow:

* ``repo.cdn/releases/latest/repo.001/`` gets **only** the APK and ``release-notes.md``.
  The AAB is a store package, not a side-loadable build, so it lives solely on the
  ``repo.001`` release page.
* "latest" means exactly one version, so every run **empties** the target directory
  before copying. That is the only way a previous version's APK cannot sit beside the
  new one.

The deletion is confined to the target directory by resolving both paths and refusing
anything that escapes it, and it only happens once the source is known to hold an APK,
so a failed run cannot destroy the published set.
"""
from __future__ import annotations

import argparse
import hashlib
import logging
import os
import shutil
import sys
import tempfile
from collections.abc import Sequence
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_PREFIX = "releases/latest/repo.001"
DEFAULT_REPO_OWNER = "heighxomium"
DEFAULT_REPO_NAME = "repo.cdn"
DEFAULT_REPO_REF = "main"

# The APK is the only binary that belongs on the CDN. The AAB ships on the GitHub
# release page only, so it is excluded here on purpose rather than by omission.
RELEASE_SUFFIXES: tuple[str, ...] = (".apk",)
RELEASE_NOTES_NAME = "release-notes.md"

LOGGER = logging.getLogger(__name__)


class ReleaseMirrorError(RuntimeError):
    """Raised when mirror inputs, paths, or output payloads are invalid."""


@dataclass(frozen=True)
class MirrorReport:
    """Deterministic summary of one ``releases/latest/repo.001`` mirror operation."""

    prefix: str
    version: str
    files: tuple[str, ...]
    removed: tuple[str, ...]
    total_bytes: int
    dry_run: bool

    @property
    def has_changes(self) -> bool:
        return bool(self.files or self.removed)


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _atomic_write_text(path: Path, text: str) -> None:
    """Replace the target atomically so a reader never sees a half-written file."""
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="wb", dir=path.parent, prefix=f".{path.name}.", suffix=".tmp", delete=False
        ) as handle:
            temporary_path = Path(handle.name)
            handle.write(text.encode("utf-8"))
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary_path, path)
    except OSError as exc:
        raise ReleaseMirrorError(f"could not atomically write {path}: {exc}") from exc
    finally:
        if temporary_path is not None and temporary_path.exists():
            temporary_path.unlink()


def _release_assets(source: Path) -> dict[str, Path]:
    """Every shipped binary in [source], keyed by file name."""
    if not source.is_dir():
        raise ReleaseMirrorError(f"source directory does not exist: {source}")
    assets: dict[str, Path] = {}
    for path in sorted(source.rglob("*")):
        if not path.is_file() or path.suffix.lower() not in RELEASE_SUFFIXES:
            continue
        if path.name in assets:
            raise ReleaseMirrorError(
                f"two release assets share the file name {path.name!r}: {assets[path.name]} and {path}"
            )
        assets[path.name] = path
    return assets


def _resolve_within(target_repo: Path, prefix: str) -> Path:
    """Resolve [prefix] under [target_repo], refusing anything that escapes it.

    The wipe below is destructive, so the destination is validated before it is
    used rather than after: a `--prefix ../something` must never delete a sibling
    checkout's contents.
    """
    if not prefix.strip():
        raise ReleaseMirrorError("prefix must not be empty")
    root = target_repo.resolve()
    candidate = (root / prefix).resolve()
    if candidate == root or root not in candidate.parents:
        raise ReleaseMirrorError(
            f"prefix {prefix!r} resolves outside the target repository ({candidate})"
        )
    return candidate


def _clear(destination: Path) -> list[str]:
    """Delete every entry inside [destination], returning what was removed.

    Directories are removed recursively; files directly. Nothing outside
    [destination] is touched, and the directory itself is kept.
    """
    removed: list[str] = []
    if not destination.is_dir():
        return removed
    for entry in sorted(destination.iterdir()):
        removed.append(entry.name)
        if entry.is_dir() and not entry.is_symlink():
            shutil.rmtree(entry)
        else:
            entry.unlink()
    return removed


def build_release_notes(
    *,
    version: str,
    published_at: str,
    commit: str,
    assets: dict[str, Path],
) -> str:
    """The ``release-notes.md`` published beside the APK.

    A release record rather than a project history: the owner asked for one file that
    says what this build is. Deterministic for identical inputs so a re-run does not
    produce a spurious commit.
    """
    if not version.strip():
        raise ReleaseMirrorError("version must not be empty")
    lines = [
        f"# {version}",
        "",
        f"- Published: {published_at or 'unknown'}",
        f"- Commit: {commit or 'unknown'}",
        "",
        "## Download",
        "",
        f"- `{next(iter(sorted(assets)))}` — the Android package, ready to install.",
        "",
        "## Also on the release page",
        "",
        "The `.aab` bundle and the hardening report are attached to the GitHub release"
        " in `heighxomium/repo.001`; they are not mirrored here.",
        "",
        "## Files",
        "",
    ]
    for name, path in sorted(assets.items()):
        lines.append(f"- `{name}` — {path.stat().st_size} bytes, sha256 `{_sha256(path)}`")
    return "\n".join(lines) + "\n"


# Files this prefix used to publish and no longer does. The first live release wrote
# ``changelog.md``; it was renamed to ``release-notes.md``. The wipe below would remove
# either, but an early return (nothing to do) must not leave the retired name behind,
# and naming it here documents that the deletion is intentional rather than stray.
RETIRED_NAMES: tuple[str, ...] = ("changelog.md",)


def _drop_retired_files(destination: Path) -> list[str]:
    """Remove superseded file names from [destination], returning what was removed."""
    dropped: list[str] = []
    for name in RETIRED_NAMES:
        candidate = destination / name
        if candidate.is_file():
            candidate.unlink()
            dropped.append(name)
            LOGGER.info("removed retired file: %s", name)
    return dropped


def mirror_release(
    source: Path,
    target_repo: Path,
    *,
    version: str,
    prefix: str = DEFAULT_PREFIX,
    commit: str = "",
    published_at: str = "",
    dry_run: bool = False,
) -> MirrorReport:
    """Wipe [prefix] under [target_repo] and copy the APK plus release notes into it."""
    assets = _release_assets(source)
    if not assets:
        # Refuse before clearing: an empty source must not destroy the published set.
        suffixes = ", ".join(RELEASE_SUFFIXES)
        raise ReleaseMirrorError(f"source has no release assets ({suffixes}): {source}")
    destination = _resolve_within(target_repo, prefix)
    if not dry_run:
        _drop_retired_files(destination)

    removed: list[str] = [] if dry_run else _clear(destination)
    if dry_run and destination.is_dir():
        removed = sorted(entry.name for entry in destination.iterdir())

    if not dry_run:
        destination.mkdir(parents=True, exist_ok=True)
        for name, path in sorted(assets.items()):
            shutil.copy2(path, destination / name)
        _atomic_write_text(
            destination / RELEASE_NOTES_NAME,
            build_release_notes(
                version=version,
                published_at=published_at,
                commit=commit,
                assets=assets,
            ),
        )
        # The parent of the prefix is "latest": it must hold this project and nothing
        # else, so a flat layout left by an older release cannot survive the move to
        # releases/latest/<repo>/. Scoped to prefix.parent, never above it.
        _prune_latest_parent(destination.parent)
    total_bytes = sum(path.stat().st_size for path in assets.values())
    published = (*sorted(assets), RELEASE_NOTES_NAME)
    return MirrorReport(
        prefix=prefix,
        version=version,
        files=published,
        removed=tuple(removed),
        total_bytes=total_bytes,
        dry_run=dry_run,
    )


def _prune_latest_parent(latest: Path) -> None:
    """Drop stray files and non-project directories from ``latest/``.

    ``releases/latest/`` is expected to contain one directory per project. Loose files
    (an APK from the flat layout) and directories that are not a `<owner>/<name>`
    project entry are leftovers, and leaving them would make "latest" ambiguous.
    """
    if not latest.is_dir():
        return
    for entry in sorted(latest.iterdir()):
        if entry.is_dir() and not entry.is_symlink():
            # A project directory (repo.001) is content; anything else is a leftover
            # only when it is not one level of the expected nesting.
            continue
        LOGGER.info("pruning stray entry from %s: %s", latest.name, entry.name)
        entry.unlink()


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description=(
            "Mirror the newest release APK and its release notes into the public CDN "
            "repo's releases/latest/repo.001."
        )
    )
    parser.add_argument(
        "--source",
        type=Path,
        required=True,
        help="Directory holding the built .apk (searched recursively).",
    )
    parser.add_argument(
        "--target-repo",
        type=Path,
        required=True,
        help="Path to the checked-out public CDN repository (e.g. heighxomium/repo.cdn).",
    )
    parser.add_argument(
        "--version",
        required=True,
        help="Release version being published, e.g. v.2026.1207.42.1234567890.",
    )
    parser.add_argument(
        "--prefix",
        default=DEFAULT_PREFIX,
        help=f"Relative target directory inside --target-repo (default: {DEFAULT_PREFIX}).",
    )
    parser.add_argument(
        "--commit",
        default="",
        help="Commit the APK was built from (recorded in release-notes.md).",
    )
    parser.add_argument(
        "--published-at",
        default="",
        help="ISO-8601 UTC timestamp for release-notes.md (recorded verbatim).",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Report what would change without writing to --target-repo.",
    )
    parser.add_argument(
        "--verbose",
        action="store_true",
        help="Enable verbose per-file logging to stderr.",
    )
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    parser = _build_parser()
    args = parser.parse_args(argv)
    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.INFO,
        format="%(levelname)s %(message)s",
    )
    try:
        report = mirror_release(
            args.source,
            args.target_repo,
            version=args.version,
            prefix=args.prefix,
            commit=args.commit,
            published_at=args.published_at,
            dry_run=args.dry_run,
        )
    except ReleaseMirrorError as exc:
        LOGGER.error("%s", exc)
        return 1

    verb = "would mirror" if report.dry_run else "mirrored"
    LOGGER.info(
        "%s %d file(s) (%d bytes) for %s into %s",
        verb,
        len(report.files),
        report.total_bytes,
        report.version,
        report.prefix,
    )
    for name in report.files:
        LOGGER.info("  + %s", name)
    for name in report.removed:
        LOGGER.info("  - %s", name)
    if not report.has_changes:
        LOGGER.info("nothing to do: %s already held exactly this release", report.prefix)
    return 0


if __name__ == "__main__":
    sys.exit(main())
