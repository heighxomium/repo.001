#!/usr/bin/env python3
"""Mirror the newest release binaries into the public CDN repo's ``releases/latest``.

The private ``heighxomium/repo.001`` repository meters its Actions artifact storage
against the account quota, which eventually fails ``upload-artifact`` outright. The
public ``heighxomium/repo.cdn`` repository does not meter it. This script moves the
release *binaries* there, under ``releases/latest/``, so the newest APK and AAB stay
downloadable without parking them in a quota-metered repository.

"Latest" means exactly one version. Every run therefore **empties** the target
directory before copying, which is the only way a previous version's binaries can
never sit beside the new ones. The deletion is confined to the target directory by
resolving both paths and refusing anything that escapes it.

A ``manifest.json`` records what was published (version, commit, per-file sha256)
because the wipe is destructive: without it a failed run would leave an empty
directory and no record of which version it should have held.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import logging
import os
import shutil
import sys
import tempfile
from collections.abc import Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_PREFIX = "releases/latest"
DEFAULT_REPO_OWNER = "heighxomium"
DEFAULT_REPO_NAME = "repo.cdn"
DEFAULT_REPO_REF = "main"

# Only these carry a shipped binary. A leftover README or a stale JSON in the source
# directory is not a release asset and must not be copied as one.
RELEASE_SUFFIXES: tuple[str, ...] = (".apk", ".aab")
MANIFEST_NAME = "manifest.json"

LOGGER = logging.getLogger(__name__)


class ReleaseMirrorError(RuntimeError):
    """Raised when mirror inputs, paths, or output payloads are invalid."""


@dataclass(frozen=True)
class MirrorReport:
    """Deterministic summary of one ``releases/latest`` mirror operation."""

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


def _atomic_write_json(path: Path, payload: dict[str, Any]) -> None:
    """Serialize deterministically and replace the target atomically."""
    path.parent.mkdir(parents=True, exist_ok=True)
    encoded = (
        json.dumps(payload, ensure_ascii=False, sort_keys=True, indent=2, allow_nan=False) + "\n"
    ).encode("utf-8")
    temporary_path: Path | None = None
    try:
        with tempfile.NamedTemporaryFile(
            mode="wb", dir=path.parent, prefix=f".{path.name}.", suffix=".tmp", delete=False
        ) as handle:
            temporary_path = Path(handle.name)
            handle.write(encoded)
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


def build_manifest(
    version: str,
    assets: dict[str, Path],
    *,
    published_at: str,
    commit: str,
) -> dict[str, Any]:
    """The provenance record written beside the binaries."""
    if not version.strip():
        raise ReleaseMirrorError("version must not be empty")
    return {
        "version": version,
        "publishedAt": published_at,
        "commit": commit,
        "files": [
            {"name": name, "bytes": path.stat().st_size, "sha256": _sha256(path)}
            for name, path in sorted(assets.items())
        ],
    }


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
    """Wipe [prefix] under [target_repo] and copy the release binaries into it."""
    assets = _release_assets(source)
    if not assets:
        # Refuse before clearing: an empty source must not destroy the published set.
        suffixes = ", ".join(RELEASE_SUFFIXES)
        raise ReleaseMirrorError(f"source has no release assets ({suffixes}): {source}")
    destination = _resolve_within(target_repo, prefix)

    removed: list[str] = [] if dry_run else _clear(destination)
    if dry_run and destination.is_dir():
        removed = sorted(entry.name for entry in destination.iterdir())

    if not dry_run:
        destination.mkdir(parents=True, exist_ok=True)
        for name, path in sorted(assets.items()):
            shutil.copy2(path, destination / name)
        _atomic_write_json(
            destination / MANIFEST_NAME,
            build_manifest(version, assets, published_at=published_at, commit=commit),
        )

    total_bytes = sum(path.stat().st_size for path in assets.values())
    return MirrorReport(
        prefix=prefix,
        version=version,
        files=tuple(sorted(assets)),
        removed=tuple(removed),
        total_bytes=total_bytes,
        dry_run=dry_run,
    )


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Mirror the newest release APK/AAB into the public CDN repo's releases/latest."
    )
    parser.add_argument(
        "--source",
        type=Path,
        required=True,
        help="Directory holding the built .apk/.aab files (searched recursively).",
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
        help="Commit the binaries were built from (recorded in the manifest).",
    )
    parser.add_argument(
        "--published-at",
        default="",
        help="ISO-8601 UTC timestamp for the manifest (recorded verbatim).",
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
