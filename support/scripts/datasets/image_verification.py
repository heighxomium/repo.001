"""Manifest verification shared with scripts/validation/validate_assets.py and the tests."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from .image_bytes import sha256_hex
from .image_config import FAMILY_DIRS

# --------------------------------------------------------------------------- #
# Verification (shared with scripts/validation/validate_assets.py and the tests)
# --------------------------------------------------------------------------- #

def verify_manifest(assets_dir: Path, manifest: Mapping[str, Any]) -> list[str]:
    """Manifest integrity problems: missing files, hash/size drift, malformed entries."""
    problems: list[str] = []
    for family, rows in manifest.get("families", {}).items():
        if family not in FAMILY_DIRS:
            problems.append(f"manifest: unknown family {family!r}")
            continue
        if not isinstance(rows, dict):
            problems.append(f"manifest: family {family!r} must map paths to entries")
            continue
        for path, entry in rows.items():
            file_path = assets_dir / path
            if not isinstance(entry, dict):
                problems.append(f"manifest: {path} entry must be an object")
                continue
            if not file_path.is_file():
                problems.append(f"manifest: {path} is listed but missing on disk")
                continue
            data = file_path.read_bytes()
            digest = sha256_hex(data)
            if entry.get("sha256") != digest:
                problems.append(
                    f"manifest: {path} sha256 drifted "
                    f"(manifest {str(entry.get('sha256'))[:12]}…, disk {digest[:12]}…)"
                )
            if entry.get("bytes") != len(data):
                problems.append(f"manifest: {path} byte count drifted ({entry.get('bytes')} vs {len(data)})")
    return problems


def manifest_orphans(assets_dir: Path, manifest: Mapping[str, Any], families: Sequence[str] | None = None) -> list[str]:
    """Files on disk under the family dirs that the manifest does not claim."""
    claimed = {
        path
        for rows in manifest.get("families", {}).values()
        if isinstance(rows, dict)
        for path in rows
    }
    orphans: list[str] = []
    for family in tuple(families) if families is not None else tuple(FAMILY_DIRS):
        directory = assets_dir / FAMILY_DIRS[family]
        if not directory.is_dir():
            continue
        for file_path in sorted(directory.iterdir()):
            if file_path.name == "manifest.json" or not file_path.is_file():
                continue
            relative = f"{FAMILY_DIRS[family]}/{file_path.name}"
            if relative not in claimed:
                orphans.append(relative)
    return orphans

