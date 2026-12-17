"""Allowlisted HTTP fetch, per-family target download and the manifest writer."""

from __future__ import annotations

import time
from collections.abc import Callable, Mapping, Sequence
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.request import HTTPRedirectHandler, Request, build_opener

from .image_bytes import image_size, sha256_hex, sniff_image
from .image_config import (
    IMAGE_FETCH_ATTEMPTS,
    IMAGE_FETCH_INTERVAL_SECONDS,
    IMAGE_FETCH_TIMEOUT_SECONDS,
    LOGGER,
    MANIFEST_SCHEMA_VERSION,
    MAX_IMAGE_BYTES,
    IconTarget,
)
from .image_targets import validated_image_url
from .rone_assets import atomic_write_json, load_json_document
from .rone_client import RoneError

# --------------------------------------------------------------------------- #
# Download + manifest
# --------------------------------------------------------------------------- #

class AllowlistedImageRedirectHandler(HTTPRedirectHandler):
    """Reject redirects to hosts outside the documented image proxy / CDN hosts."""

    def redirect_request(
        self, request: Request, file: Any, code: int, message: str, headers: Any, new_url: str,
    ) -> Request | None:
        validated_image_url(new_url)
        return super().redirect_request(request, file, code, message, headers, new_url)


def image_http_get(url: str, timeout: float = IMAGE_FETCH_TIMEOUT_SECONDS) -> bytes:
    """One GET for image bytes on allowlisted HTTPS hosts, with allowlisted redirects."""
    validated_image_url(url)
    request = Request(url, headers={"User-Agent": "mlbb-plus-image-build/1.0", "Accept": "image/*"})
    opener = build_opener(AllowlistedImageRedirectHandler())
    with opener.open(request, timeout=timeout) as response:
        body = response.read(MAX_IMAGE_BYTES + 1)
    if len(body) > MAX_IMAGE_BYTES:
        raise RoneError(f"{url}: image exceeds the {MAX_IMAGE_BYTES // (1024 * 1024)} MiB safety limit")
    return body


def fetch_image(url: str, transport: Callable[[str, float], bytes], sleeper: Callable[[float], Any]) -> bytes:
    """Download one icon with bounded retries; per-file failures surface as RoneError."""
    last_error: Exception | None = None
    for attempt in range(1, IMAGE_FETCH_ATTEMPTS + 1):
        try:
            return transport(url, IMAGE_FETCH_TIMEOUT_SECONDS)
        except Exception as exc:  # noqa: BLE001 - every transport raises its own type
            last_error = exc
            if attempt < IMAGE_FETCH_ATTEMPTS:
                sleeper(float(attempt))
    raise RoneError(f"{url}: image download failed after {IMAGE_FETCH_ATTEMPTS} attempts: {last_error}")


def manifest_path(assets_dir: Path) -> Path:
    return assets_dir / "icons" / "manifest.json"


def load_manifest(path: Path) -> dict[str, Any]:
    if not path.is_file():
        return {"schemaVersion": MANIFEST_SCHEMA_VERSION, "updated": "", "families": {}}
    document = load_json_document(path, "icons/manifest.json")
    schema = document.get("schemaVersion")
    if schema != MANIFEST_SCHEMA_VERSION:
        raise RoneError(f"icons/manifest.json: unsupported schemaVersion {schema!r}")
    if not isinstance(document.get("families"), dict):
        raise RoneError("icons/manifest.json: families must be an object")
    return dict(document)


def build(
    targets: Sequence[IconTarget],
    assets_dir: Path,
    *,
    transport: Callable[[str, float], bytes],
    sleeper: Callable[[float], Any] = time.sleep,
    dry_run: bool = False,
    manifest: Mapping[str, Any] | None = None,
    today: str | None = None,
) -> dict[str, Any]:
    """Fetch and stage every target; return the updated manifest document.

    Identical bytes keep their existing entry verbatim (content-hash skip), so an
    unchanged run rewrites neither files nor manifest. Per-file download/parse
    failures warn and leave the previous file untouched.
    """
    document = dict(manifest if manifest is not None else load_manifest(manifest_path(assets_dir)))
    families: dict[str, dict[str, Any]] = {name: dict(rows) for name, rows in document.get("families", {}).items()}
    stamp = today or datetime.now(timezone.utc).date().isoformat()
    written = skipped = failed = 0

    for target in sorted(targets, key=lambda t: (t.family, t.key)):
        try:
            data = fetch_image(target.source_url, transport, sleeper)
            sleeper(IMAGE_FETCH_INTERVAL_SECONDS)  # pace the icon CDN between files
            image_format = sniff_image(data)
            digest = sha256_hex(data)
            width, height = image_size(data, image_format)
        except RoneError as exc:
            LOGGER.warning("%s: left untouched (%s)", target.path, exc)
            failed += 1
            continue

        rows = families.setdefault(target.family, {})
        existing = rows.get(target.path)
        if isinstance(existing, dict) and existing.get("sha256") == digest:
            skipped += 1
            continue

        record: dict[str, Any] = {
            "sha256": digest,
            "bytes": len(data),
            "source": target.source_url,
            "fetchedAt": stamp,
        }
        if width is not None and height is not None:
            record["width"] = width
            record["height"] = height
        rows[target.path] = record
        if not dry_run:
            destination = assets_dir / target.path
            destination.parent.mkdir(parents=True, exist_ok=True)
            temporary = destination.with_name(destination.name + ".tmp")
            temporary.write_bytes(data)
            temporary.replace(destination)
        written += 1
        LOGGER.info("%s: %s (%d bytes)", target.path, "staged" if not dry_run else "would write", len(data))

    changed = written > 0
    document["families"] = families
    if changed or not document.get("updated"):
        document["updated"] = stamp
    document["schemaVersion"] = MANIFEST_SCHEMA_VERSION
    if changed and not dry_run:
        atomic_write_json(manifest_path(assets_dir), document)
    LOGGER.info(
        "images: %d written, %d unchanged, %d failed (left untouched)",
        written, skipped, failed,
    )
    return document

