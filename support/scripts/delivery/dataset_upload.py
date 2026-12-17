"""Upload-side helpers: the Result record, exact byte reads and origin lookup."""

from __future__ import annotations

import hashlib
import os
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import urlsplit

from .dataset_publish_core import ORIGIN_PATTERN, PublishError


@dataclass
class Result:
    generation: str
    epoch: int
    activated: bool
    dry_run: bool
    summary: dict
    quarantine: list[str] = field(default_factory=list)


def _read_exact(root: Path, entry: dict) -> bytes:
    path = root / entry["path"]
    if path.is_symlink() or not path.is_file():
        raise PublishError(f"{entry['path']} is no longer a regular file.")
    data = path.read_bytes()
    if len(data) != entry["size"] or hashlib.sha256(data).hexdigest() != entry["sha256"]:
        raise PublishError(f"{entry['path']} changed after the manifest was built.")
    return data


def origin_from_env(name: str = "SUPABASE_URL") -> str:
    origin = urlsplit(os.environ.get(name, ""))
    if origin.scheme != "https" or not ORIGIN_PATTERN.fullmatch(f"{origin.scheme}://{origin.netloc}"):
        raise PublishError(f"{name} must be an HTTPS project origin on supabase.co.")
    return f"{origin.scheme}://{origin.netloc}"

