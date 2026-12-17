"""Expansion and verification of the expected file set: plan() walks the source
tree, builds the manifest and proves it round-trips. The command-line helpers
that assemble the expected set and run the semantic validator live here too."""

from __future__ import annotations

import hashlib
from dataclasses import dataclass
from pathlib import Path

from support.scripts.delivery import private_dataset_contract as contract
from support.scripts.validation import validate_assets
from support.scripts.validation.validate_assets import BUILD_ONLY_ASSET_JSON_PATHS as BUILD_ONLY_ASSET_JSON

from .dataset_publish_core import PublishError, new_generation


@dataclass
class Plan:
    generation: str
    entries: list[dict]
    manifest: dict
    manifest_bytes: bytes
    manifest_sha256: str

    @property
    def file_count(self) -> int:
        return len(self.entries)

    @property
    def total_bytes(self) -> int:
        return sum(entry["size"] for entry in self.entries)

    def summary(self) -> dict:
        return {
            "generation": self.generation,
            "schema_version": contract.SCHEMA_VERSION,
            "file_count": self.file_count,
            "total_bytes": self.total_bytes,
            "manifest_sha256": self.manifest_sha256,
        }


def _is_regular_without_symlinks(root: Path, path: str) -> bool:
    """True when every component is a real directory/file, not a symlink."""
    current = root
    for segment in path.split("/"):
        current = current / segment
        try:
            if current.is_symlink():
                return False
        except OSError:
            return False
    return current.is_file()


def expand_expected(root: Path, expected_paths: list[str] | None) -> list[str]:
    """The exact expected set: an explicit list, or every .json under ``root``."""
    if expected_paths is None:
        found = sorted(
            candidate.relative_to(root).as_posix()
            for candidate in root.rglob("*.json")
            if candidate.is_file() and not candidate.is_symlink()
        )
        if not found:
            raise PublishError("No dataset files found under the source directory.")
        return found
    return sorted(expected_paths)


def plan(source: Path, expected: list[str] | None, generation: str | None = None) -> Plan:
    """Validate the exact set and build the manifest. No network access."""
    root = source.expanduser().resolve()
    if not root.is_dir() or root.is_symlink():
        raise PublishError("Source must be a real directory.")
    paths = expand_expected(root, expected)
    if len(paths) > contract.MAX_FILES:
        raise PublishError(f"Too many files ({len(paths)} > {contract.MAX_FILES}).")
    if len(paths) != len(set(paths)):
        raise PublishError("Duplicate path in the expected set.")
    for path in paths:
        try:
            contract.validate_path(path)
        except contract.ContractError:
            raise PublishError(f"Unsafe dataset path in the expected set: {path!r}") from None
        if not _is_regular_without_symlinks(root, path):
            raise PublishError(f"Expected file is missing, a symlink or not a regular file: {path}")
    # Refuse unexpected files: a generation is exactly the expected set, never a superset.
    # Build-time provenance is exempt for the same reason validate_assets.py exempts it: the app
    # never reads it, so uploading it would put a file in the generation that no client expects.
    if expected is not None:
        on_disk = {
            candidate.relative_to(root).as_posix()
            for candidate in root.rglob("*.json")
            if candidate.is_file() and not candidate.is_symlink()
            and candidate.relative_to(root).as_posix() not in BUILD_ONLY_ASSET_JSON
        }
        unexpected = sorted(on_disk - set(paths))
        if unexpected:
            raise PublishError(f"Unexpected files are not part of the expected set: {unexpected[:5]}")
    generation = generation or new_generation()
    try:
        contract.validate_generation(generation)
        built = contract.build_manifest(root, generation, paths)
    except contract.ContractError:
        raise PublishError("The manifest could not be built from the expected set.") from None
    if built["generation"] != generation:
        raise PublishError("Manifest generation does not match the planned generation.")
    entries = built["files"]
    if len(entries) != len(paths):
        raise PublishError("Manifest does not list the expected set.")
    if [entry["path"] for entry in entries] != sorted(paths):
        raise PublishError("Manifest is not the sorted expected set.")
    encoded = contract.encode_manifest(built)
    return Plan(
        generation=generation,
        entries=entries,
        manifest=built,
        manifest_bytes=encoded,
        manifest_sha256=hashlib.sha256(encoded).hexdigest(),
    )


def verify_expected_set(plan: Plan, expected: list[str]) -> None:
    """A generation is only valid for the exact client set (contract §8.1)."""
    if [entry["path"] for entry in plan.entries] != sorted(expected):
        missing = sorted(set(expected) - {entry["path"] for entry in plan.entries})
        extra = sorted({entry["path"] for entry in plan.entries} - set(expected))
        raise PublishError(f"Generation does not match the expected set (missing {missing[:3]}, extra {extra[:3]}).")


# --- command line ---------------------------------------------------------------------------


def default_expected() -> list[str]:
    return contract.expected_bundled_paths()


def semantic_validator(assets: Path):
    """Reuse the repository's asset validator over the same tree the publisher uploads."""

    def validate(root: Path) -> None:
        if root.resolve() != assets.resolve():
            # Only the bundled tree has the validator's cross-reference knowledge.
            return
        code = validate_assets.validate(root)
        if code:
            raise PublishError("Semantic validation failed; refusing to publish.")

    return validate

