#!/usr/bin/env python3
"""Mirror validated MLBB Plus JSON datasets into a checkout of the public CDN repo.

Only ``*.json`` files under the source assets directory are copied; binary
assets such as WebP portraits and lane emblems are intentionally left out.
Deletions and empty-directory pruning are strictly contained inside the
configured prefix directory so root files and sibling project folders inside
``heighxomium/repo.cdn`` are never touched.
"""
from __future__ import annotations

import argparse
import json
import logging
import os
import re
import sys
import tempfile
from collections.abc import Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_SOURCE = ROOT / "app" / "src" / "main" / "assets"
DEFAULT_REPO_OWNER = "heighxomium"
DEFAULT_REPO_NAME = "repo.cdn"
DEFAULT_REPO_REF = "main"
DEFAULT_PREFIX = "repo.001/datasets"

_SEGMENT_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]*$")
_PATCH_VERSION_RE = re.compile(r"^[0-9]+(?:\.[0-9]+)*[A-Za-z0-9]*$")
_BASE_COMMIT_MESSAGE = "Sync MLBB Plus JSON datasets"

LOGGER = logging.getLogger(__name__)


class CdnSyncError(RuntimeError):
    """Raised when dataset mirror inputs, paths, or JSON payloads are invalid."""


@dataclass(frozen=True)
class SyncReport:
    """Deterministic summary of a JSON dataset mirror operation."""

    prefix: str
    total_source: int
    added: tuple[str, ...]
    updated: tuple[str, ...]
    unchanged: tuple[str, ...]
    removed: tuple[str, ...]
    dry_run: bool

    @property
    def has_changes(self) -> bool:
        return bool(self.added or self.updated or self.removed)


def _reject_non_finite(token: str) -> Any:
    raise ValueError(f"non-finite JSON constant '{token}' is not allowed")


def _reject_duplicate_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    result: dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate JSON key '{key}'")
        result[key] = value
    return result


def validate_prefix(prefix: str) -> Path:
    """Validate and return a safe relative path prefix for the CDN mirror.

    Rejects empty paths, leading/trailing slashes, backslashes, ``.`` / ``..``
    segments, hidden segments (such as ``.git``), and absolute paths.
    """
    if not prefix:
        raise CdnSyncError("CDN prefix must not be empty.")
    if "\\" in prefix or prefix.startswith("/") or prefix.endswith("/") or ":" in prefix:
        raise CdnSyncError(f"CDN prefix must be a clean relative POSIX path: {prefix!r}")
    segments = prefix.split("/")
    for segment in segments:
        if not segment or segment in {".", ".."} or not _SEGMENT_RE.fullmatch(segment):
            raise CdnSyncError(f"CDN prefix contains an invalid path segment {segment!r}: {prefix!r}")
    return Path(*segments)


def resolve_target_dir(target_repo: Path, prefix: str) -> Path:
    """Resolve ``target_repo / prefix`` and verify strict containment without symlinks."""
    rel_prefix = validate_prefix(prefix)
    if not target_repo.exists() or not target_repo.is_dir():
        raise CdnSyncError(f"Target CDN repository directory does not exist: {target_repo}")
    repo_root = target_repo.resolve()

    cursor = repo_root
    for segment in rel_prefix.parts:
        cursor = cursor / segment
        if cursor.is_symlink():
            raise CdnSyncError(f"Refusing to traverse symlink inside target repo: {cursor}")
        if cursor.exists() and not cursor.is_dir():
            raise CdnSyncError(f"Target prefix path component is not a directory: {cursor}")

    resolved = cursor.resolve()
    if resolved == repo_root or not resolved.is_relative_to(repo_root):
        raise CdnSyncError(f"Resolved target directory escapes repository root: {resolved}")
    return resolved


def collect_source_json(source_dir: Path) -> dict[str, bytes]:
    """Read and strictly validate every ``*.json`` asset under ``source_dir``.

    Returns a key-sorted mapping from POSIX relative path to exact source bytes
    so mirrored files stay byte-for-byte identical to the bundled assets.
    """
    if not source_dir.exists() or not source_dir.is_dir():
        raise CdnSyncError(f"Source assets directory does not exist: {source_dir}")
    if source_dir.is_symlink():
        raise CdnSyncError(f"Refusing to mirror from symlinked source directory: {source_dir}")

    source_root = source_dir.resolve()
    collected: dict[str, bytes] = {}

    for current_root, dirnames, filenames in os.walk(source_root, topdown=True, followlinks=False):
        root_path = Path(current_root)
        kept_dirs: list[str] = []
        for dirname in sorted(dirnames):
            if dirname.startswith("."):
                continue
            candidate_dir = root_path / dirname
            if candidate_dir.is_symlink():
                raise CdnSyncError(f"Refusing to mirror symlinked directory in source: {candidate_dir}")
            kept_dirs.append(dirname)
        dirnames[:] = kept_dirs

        for filename in sorted(filenames):
            if filename.startswith(".") or not filename.endswith(".json"):
                continue
            file_path = root_path / filename
            if file_path.is_symlink():
                raise CdnSyncError(f"Refusing to mirror symlinked JSON file in source: {file_path}")
            resolved_file = file_path.resolve()
            if not resolved_file.is_relative_to(source_root):
                raise CdnSyncError(f"Source JSON file escapes source root: {file_path}")

            rel_path = file_path.relative_to(source_root).as_posix()
            try:
                raw_bytes = file_path.read_bytes()
                text = raw_bytes.decode("utf-8")
                parsed = json.loads(
                    text,
                    parse_constant=_reject_non_finite,
                    object_pairs_hook=_reject_duplicate_keys,
                )
            except (OSError, UnicodeDecodeError, json.JSONDecodeError, ValueError) as exc:
                raise CdnSyncError(f"Invalid source JSON '{rel_path}': {exc}") from exc

            if not isinstance(parsed, dict):
                raise CdnSyncError(f"Source JSON '{rel_path}' must have a top-level object.")
            collected[rel_path] = raw_bytes

    if not collected:
        raise CdnSyncError(f"No JSON dataset files found under {source_dir}")

    return dict(sorted(collected.items()))


def build_commit_message(source_dir: Path) -> str:
    """Return a sanitized public commit message using the bare patch version."""
    patch_file = source_dir / "patches" / "latest.json"
    try:
        data = json.loads(patch_file.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, json.JSONDecodeError, ValueError):
        return _BASE_COMMIT_MESSAGE

    if not isinstance(data, dict):
        return _BASE_COMMIT_MESSAGE
    raw_version = data.get("version")
    if not isinstance(raw_version, str):
        return _BASE_COMMIT_MESSAGE

    bare = raw_version.split("-", 1)[0].strip()
    if _PATCH_VERSION_RE.fullmatch(bare):
        return f"{_BASE_COMMIT_MESSAGE} (patch {bare})"
    return _BASE_COMMIT_MESSAGE


def write_bytes_atomic(destination: Path, data: bytes) -> None:
    """Write ``data`` to ``destination`` via a same-directory temporary file."""
    destination.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(
        dir=destination.parent,
        prefix=f".{destination.name}.",
        suffix=".tmp",
    )
    tmp_path = Path(tmp_name)
    try:
        with os.fdopen(fd, "wb") as handle:
            handle.write(data)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(tmp_path, destination)
    except Exception:
        tmp_path.unlink(missing_ok=True)
        raise


def _scan_existing_target(target_dir: Path) -> set[str]:
    """Collect relative POSIX paths of all existing files inside ``target_dir``."""
    if not target_dir.exists():
        return set()
    existing: set[str] = set()
    for current_root, dirnames, filenames in os.walk(target_dir, topdown=True, followlinks=False):
        root_path = Path(current_root)
        dirnames.sort()
        for dirname in dirnames:
            candidate_dir = root_path / dirname
            if candidate_dir.is_symlink():
                raise CdnSyncError(f"Refusing to traverse symlinked directory in target: {candidate_dir}")
        for filename in sorted(filenames):
            rel = (root_path / filename).relative_to(target_dir).as_posix()
            existing.add(rel)
    return existing


def _prune_empty_dirs(target_dir: Path) -> None:
    """Remove empty subdirectories strictly inside ``target_dir``."""
    if not target_dir.exists():
        return
    for current_root, _, _ in os.walk(target_dir, topdown=False, followlinks=False):
        dir_path = Path(current_root)
        if dir_path == target_dir:
            continue
        try:
            next(dir_path.iterdir())
        except StopIteration:
            dir_path.rmdir()


def sync_json_assets(
    source_dir: Path,
    target_repo: Path,
    prefix: str = DEFAULT_PREFIX,
    *,
    dry_run: bool = False,
) -> SyncReport:
    """Mirror all validated JSON files from ``source_dir`` to ``target_repo / prefix``.

    All source JSON files are validated before any file in ``target_repo`` is
    created, modified, or deleted.
    """
    target_dir = resolve_target_dir(target_repo, prefix)
    source_root = source_dir.resolve()
    if source_root == target_dir or target_dir.is_relative_to(source_root) or source_root.is_relative_to(target_dir):
        raise CdnSyncError("Source directory and target prefix directory must not overlap.")

    source_files = collect_source_json(source_dir)
    existing_paths = _scan_existing_target(target_dir)

    added: list[str] = []
    updated: list[str] = []
    unchanged: list[str] = []
    removed = sorted(existing_paths - source_files.keys())

    for rel_path, raw_bytes in source_files.items():
        destination = target_dir / rel_path
        if rel_path not in existing_paths:
            added.append(rel_path)
        elif destination.is_symlink() or destination.read_bytes() != raw_bytes:
            updated.append(rel_path)
        else:
            unchanged.append(rel_path)

    if not dry_run:
        target_dir.mkdir(parents=True, exist_ok=True)
        for rel_path in added + updated:
            write_bytes_atomic(target_dir / rel_path, source_files[rel_path])
        for rel_path in removed:
            (target_dir / rel_path).unlink()
        _prune_empty_dirs(target_dir)

    return SyncReport(
        prefix=validate_prefix(prefix).as_posix(),
        total_source=len(source_files),
        added=tuple(added),
        updated=tuple(updated),
        unchanged=tuple(unchanged),
        removed=tuple(removed),
        dry_run=dry_run,
    )


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Mirror validated MLBB Plus JSON datasets into the public CDN repo checkout."
    )
    parser.add_argument(
        "--source",
        type=Path,
        default=DEFAULT_SOURCE,
        help=f"Source Android assets directory (default: {DEFAULT_SOURCE})",
    )
    parser.add_argument(
        "--target-repo",
        type=Path,
        help="Path to the checked-out public CDN repository (e.g. heighxomium/repo.cdn).",
    )
    parser.add_argument(
        "--prefix",
        default=DEFAULT_PREFIX,
        help=f"Relative target directory inside --target-repo (default: {DEFAULT_PREFIX}).",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Compute and log planned changes without writing to --target-repo.",
    )
    parser.add_argument(
        "--print-commit-message",
        action="store_true",
        help="Write the sanitized public commit message to stdout.",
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
        format="%(levelname)s: %(message)s",
        stream=sys.stderr,
    )

    if args.target_repo is None and not args.print_commit_message:
        parser.error("Provide --target-repo to mirror datasets, or --print-commit-message.")

    try:
        if args.target_repo is not None:
            report = sync_json_assets(
                source_dir=args.source,
                target_repo=args.target_repo,
                prefix=args.prefix,
                dry_run=args.dry_run,
            )
            mode = "Dry run" if report.dry_run else "Synced"
            LOGGER.info(
                "%s %d JSON files into %s (added=%d, updated=%d, unchanged=%d, removed=%d)",
                mode,
                report.total_source,
                report.prefix,
                len(report.added),
                len(report.updated),
                len(report.unchanged),
                len(report.removed),
            )
            for label, items in (
                ("add", report.added),
                ("update", report.updated),
                ("remove", report.removed),
            ):
                for item in items:
                    LOGGER.debug("%s %s", label, item)

        if args.print_commit_message:
            sys.stdout.write(f"{build_commit_message(args.source)}\n")
    except CdnSyncError as exc:
        LOGGER.error("%s", exc)
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
