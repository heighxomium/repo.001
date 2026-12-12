"""Build bounded, deterministic manifests for private dataset generations.

This module does not publish, authenticate users, activate generations or validate
semantic dataset contents. Callers must first validate the complete expected file set.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import stat
from pathlib import Path

MAX_FILE_BYTES = 8 * 1024 * 1024
MAX_TOTAL_BYTES = 128 * 1024 * 1024
MAX_FILES = 512
MAX_MANIFEST_BYTES = 128 * 1024
GENERATION = re.compile(r"g-[0-9a-f]{32}\Z")
SEGMENT = re.compile(r"[A-Za-z0-9_-][A-Za-z0-9._-]{0,127}\Z")


class ManifestError(ValueError):
    """A manifest input violates the private generation contract."""


def validate_path(path: str) -> str:
    if not isinstance(path, str) or len(path) > 512 or not path.endswith(".json"):
        raise ManifestError("Invalid dataset path.")
    segments = path.split("/")
    if not segments or any(not SEGMENT.fullmatch(segment) or segment in (".", "..") for segment in segments):
        raise ManifestError("Invalid dataset path.")
    return path


def _measure(root_fd: int, path: str) -> tuple[int, str]:
    """Open each component without following symlinks; hash the bounded file."""
    parent_fd = os.dup(root_fd)
    try:
        segments = path.split("/")
        for segment in segments[:-1]:
            child = os.open(segment, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW, dir_fd=parent_fd)
            os.close(parent_fd)
            parent_fd = child
        file_fd = os.open(segments[-1], os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK, dir_fd=parent_fd)
        try:
            info = os.fstat(file_fd)
            if not stat.S_ISREG(info.st_mode) or info.st_size <= 0 or info.st_size > MAX_FILE_BYTES:
                raise ManifestError("Dataset is not a nonempty regular file within the size limit.")
            digest = hashlib.sha256()
            size = 0
            while True:
                chunk = os.read(file_fd, 64 * 1024)
                if not chunk:
                    break
                size += len(chunk)
                if size > MAX_FILE_BYTES:
                    raise ManifestError("Dataset exceeds the file size limit.")
                digest.update(chunk)
            if size != info.st_size or os.fstat(file_fd).st_mtime_ns != info.st_mtime_ns:
                raise ManifestError("Dataset changed while hashing.")
            return size, digest.hexdigest()
        finally:
            os.close(file_fd)
    except OSError:
        raise ManifestError("Dataset could not be safely opened.") from None
    finally:
        os.close(parent_fd)


def build_manifest(root: Path, generation: str, expected_paths: list[str]) -> dict:
    """Hash an explicit expected set; the caller owns semantic and set validation."""
    if not isinstance(generation, str) or not GENERATION.fullmatch(generation):
        raise ManifestError("Invalid generation identifier.")
    if not expected_paths or len(expected_paths) > MAX_FILES:
        raise ManifestError("Invalid dataset count.")
    paths = [validate_path(path) for path in expected_paths]
    if len(paths) != len(set(paths)):
        raise ManifestError("Duplicate dataset path.")
    try:
        root_fd = os.open(root, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    except OSError:
        raise ManifestError("Dataset root could not be safely opened.") from None
    entries = []
    total = 0
    try:
        for path in sorted(paths):
            size, digest = _measure(root_fd, path)
            total += size
            if total > MAX_TOTAL_BYTES:
                raise ManifestError("Dataset set exceeds aggregate size limit.")
            entries.append({"path": path, "size": size, "sha256": digest})
    finally:
        os.close(root_fd)
    result = {"schema_version": 1, "generation": generation, "files": entries}
    if len(encode_manifest(result)) > MAX_MANIFEST_BYTES:
        raise ManifestError("Manifest exceeds size limit.")
    return result


def encode_manifest(manifest: dict) -> bytes:
    """Canonical UTF-8 JSON bytes for hashing, storage and deterministic tests."""
    return json.dumps(manifest, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode("utf-8")
