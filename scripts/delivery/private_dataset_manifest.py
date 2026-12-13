"""Build bounded, deterministic manifests for private dataset generations.

This module does not publish, authenticate users, activate generations or validate
semantic dataset contents. Callers must first validate the complete expected file set.
"""
from __future__ import annotations

import hashlib
import os
import stat
from pathlib import Path

from scripts.delivery import private_dataset_contract as contract
from scripts.delivery.private_dataset_contract import (
    MAX_FILE_BYTES,
    MAX_FILES,
    MAX_MANIFEST_BYTES,
    MAX_TOTAL_BYTES,
    ContractError,
    encode_manifest,
)

__all__ = [
    "MAX_FILES",
    "MAX_FILE_BYTES",
    "MAX_MANIFEST_BYTES",
    "MAX_TOTAL_BYTES",
    "ManifestError",
    "build_manifest",
    "encode_manifest",
    "validate_path",
]


class ManifestError(ContractError):
    """A manifest input violates the private generation contract.

    Subclasses [ContractError] so a caller that catches either name keeps working.
    """


def _contract(operation):
    """Run ``operation`` and re-raise a contract violation as a [ManifestError]."""
    try:
        return operation()
    except ContractError:
        raise ManifestError("Invalid dataset path or generation.") from None


def validate_path(path: str) -> str:
    """Validate one dataset path; raises [ManifestError] (a [ContractError])."""
    return _contract(lambda: contract.validate_path(path))


def validate_generation(generation: str) -> str:
    """Validate a generation identifier; raises [ManifestError] (a [ContractError])."""
    return _contract(lambda: contract.validate_generation(generation))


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
    _contract(lambda: contract.validate_generation(generation))
    if not isinstance(expected_paths, (list, tuple)) or not expected_paths or len(expected_paths) > MAX_FILES:
        raise ManifestError("Invalid dataset count.")
    paths = [_contract(lambda path=path: contract.validate_path(path)) for path in expected_paths]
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
