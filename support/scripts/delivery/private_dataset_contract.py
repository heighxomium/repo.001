"""The single source of truth for the private dataset contract (schema 1), and its manifest builder.

Every constant here is mirrored by the TypeScript backend, the Edge Function tests and the
Kotlin client. ``support/scripts/testdata/private-dataset/contract.json`` is the cross-language test
vector file: Python, Node and the JVM suite all load it and assert they agree with it, so a
component that drifts from this module fails its own tests instead of silently disagreeing at
runtime. See ``support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract`` for the prose contract.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import stat
from pathlib import Path

SCHEMA_VERSION = 1

MAX_FILE_BYTES = 8 * 1024 * 1024
MAX_TOTAL_BYTES = 128 * 1024 * 1024
MAX_FILES = 512
MAX_MANIFEST_BYTES = 128 * 1024
MAX_PATH_CHARS = 512

GENERATION_PATTERN = re.compile(r"^g-[0-9a-f]{32}$")
# Fully anchored: Python's $ also matches before a trailing newline, so the match is not a
# full match unless `.fullmatch` is used. Callers use `GENERATION_PATTERN.fullmatch`, and
# `Pattern.fullmatch` is used below so "g-…\n" cannot slip through.
SEGMENT_PATTERN = re.compile(r"[A-Za-z0-9._-]{1,128}\Z")
SHA256_PATTERN = re.compile(r"[0-9a-f]{64}\Z")

# Characters that may never appear in a path, raw or decoded: percent (encoding), backslash
# (Windows separator), '?' and '#' (URL delimiters) and every C0/C1 control character.
FORBIDDEN_CHARACTERS = tuple("%\\?#") + tuple(chr(code) for code in range(0x20)) + ("\x7f",)

CONTRACT_PATH = Path(__file__).resolve().parents[1] / "testdata" / "private-dataset" / "contract.json"
FIXTURE_ROOT = Path(__file__).resolve().parents[1] / "testdata" / "private-dataset" / "fixtures"


class ContractError(ValueError):
    """A value violates the private dataset contract. Catching it is always safe."""


def validate_generation(generation: object) -> str:
    if not isinstance(generation, str) or not GENERATION_PATTERN.fullmatch(generation):
        raise ContractError("Invalid generation identifier.")
    return generation


def validate_path(path: object) -> str:
    """Validate a decoded, relative POSIX dataset path against contract §3."""
    if not isinstance(path, str) or not path:
        raise ContractError("Invalid dataset path.")
    if len(path) > MAX_PATH_CHARS or not path.isascii():
        raise ContractError("Invalid dataset path.")
    if any(character in path for character in FORBIDDEN_CHARACTERS):
        raise ContractError("Invalid dataset path.")
    if path.startswith("/"):
        raise ContractError("Invalid dataset path.")
    segments = path.split("/")
    for segment in segments:
        if not SEGMENT_PATTERN.fullmatch(segment) or segment in (".", ".."):
            raise ContractError("Invalid dataset path.")
    return path


def validate_sha256(digest: object) -> str:
    if not isinstance(digest, str) or not SHA256_PATTERN.fullmatch(digest):
        raise ContractError("Invalid SHA-256 digest.")
    return digest


def validate_size(size: object) -> int:
    if not isinstance(size, int) or isinstance(size, bool) or not 1 <= size <= MAX_FILE_BYTES:
        raise ContractError("Invalid dataset file size.")
    return size


def object_name_for_file(generation: str, path: str) -> str:
    """The only place a Storage object name for a dataset file is built."""
    return f"datasets/{validate_generation(generation)}/files/{validate_path(path)}"


def object_name_for_manifest(generation: str) -> str:
    return f"datasets/{validate_generation(generation)}/manifest.json"


def encode_manifest(document: object) -> bytes:
    """Canonical UTF-8 JSON: sorted keys, ``,``/``:`` separators, ASCII escapes."""
    return json.dumps(document, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode("utf-8")


def manifest_digest(document: object) -> str:
    return hashlib.sha256(encode_manifest(document)).hexdigest()


def validate_manifest(document: object, *, expected_generation: str | None = None) -> list[dict]:
    """Validate a decoded manifest and return its ordered ``files`` entries."""
    if not isinstance(document, dict):
        raise ContractError("Manifest is not an object.")
    if set(document) != {"schema_version", "generation", "files"}:
        raise ContractError("Manifest has unexpected fields.")
    if document["schema_version"] != SCHEMA_VERSION:
        raise ContractError("Unsupported manifest schema version.")
    generation = validate_generation(document["generation"])
    if expected_generation is not None and generation != expected_generation:
        raise ContractError("Manifest generation changed during the update.")
    # Reject a duplicate before the order check, or a sorted list with two equal paths would
    # first fail as "not a permutation of the distinct set" and hide the real reason.
    raw_paths = [entry.get("path") if isinstance(entry, dict) else None for entry in document["files"]]
    if len(raw_paths) != len({path for path in raw_paths if isinstance(path, str)}):
        raise ContractError("Manifest has a duplicate path.")
    files = document["files"]
    if not isinstance(files, list) or not 1 <= len(files) <= MAX_FILES:
        raise ContractError("Manifest file count is out of bounds.")
    ordered: list[dict] = []
    seen: set[str] = set()
    total = 0
    for entry in files:
        if not isinstance(entry, dict) or set(entry) != {"path", "size", "sha256"}:
            raise ContractError("Manifest entry has unexpected fields.")
        path = validate_path(entry["path"])
        if path in seen:
            raise ContractError("Manifest has a duplicate path.")
        seen.add(path)
        size = validate_size(entry["size"])
        total += size
        if total > MAX_TOTAL_BYTES:
            raise ContractError("Manifest exceeds the aggregate size limit.")
        ordered.append({"path": path, "size": size, "sha256": validate_sha256(entry["sha256"])})
    if [entry["path"] for entry in ordered] != sorted(seen):
        raise ContractError("Manifest entries are not ordered by path.")
    if len(encode_manifest(document)) > MAX_MANIFEST_BYTES:
        raise ContractError("Manifest exceeds the size limit.")
    return ordered


def load_contract_vectors() -> dict:
    """The shared cross-language test vectors (``contract.json``)."""
    return json.loads(CONTRACT_PATH.read_text(encoding="utf-8"))


def expected_bundled_paths() -> list[str]:
    """The app's expected dataset set, expanded from ``DatasetStore.kt``.

    A fresh copy of the set the client declares in ``DatasetStore.files`` (see
    ``support/scripts/validation/validate_assets.py``, which already pins that file against the assets on disk).
    """
    store = Path(__file__).resolve().parents[3] / (
        "app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt"
    )
    if not store.is_file():
        return []
    source = store.read_text(encoding="utf-8")
    paths: set[str] = set()
    for literal in re.findall(r'"([^"]+)"', source):
        if "$" in literal or "/" not in literal or not literal.endswith(".json"):
            continue
        if re.fullmatch(r"[A-Za-z0-9_./-]+", literal):
            paths.add(literal)
    for match in re.finditer(r'guidePaths\("(\w+)",\s*listOf\((.*?)\)\)', source, re.S):
        role, types = match.group(1), re.findall(r'"([^"]+)"', match.group(2))
        paths.add(f"guides/{role}/meta.json")
        for type_id in types:
            paths.add(f"guides/{role}/{type_id}/profile.json")
            paths.add(f"guides/{role}/{type_id}/steps.json")
    try:
        return sorted(validate_path(path) for path in paths)
    except ContractError:
        return []


# --- manifest building ----------------------------------------------------------------------
#
# Building a manifest (hashing a directory tree into contract §4's document) lives here because it
# is the same contract: the limits, the path grammar and the canonical encoding are shared, and a
# second module only meant the same helpers were re-declared and re-wrapped. This part writes
# nothing, publishes nothing, authenticates nobody and validates no dataset semantics; the caller
# must first validate the complete expected set.


class ManifestError(ContractError):
    """A manifest input violates the private generation contract.

    Subclasses [ContractError] so a caller that catches either name keeps working.
    """


def _manifest_error(operation):
    """Run ``operation`` and re-raise a contract violation as a [ManifestError]."""
    try:
        return operation()
    except ContractError:
        raise ManifestError("Invalid dataset path or generation.") from None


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
    _manifest_error(lambda: validate_generation(generation))
    if not isinstance(expected_paths, (list, tuple)) or not expected_paths or len(expected_paths) > MAX_FILES:
        raise ManifestError("Invalid dataset count.")
    paths = [_manifest_error(lambda path=path: validate_path(path)) for path in expected_paths]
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
    result = {"schema_version": SCHEMA_VERSION, "generation": generation, "files": entries}
    if len(encode_manifest(result)) > MAX_MANIFEST_BYTES:
        raise ManifestError("Manifest exceeds size limit.")
    return result
