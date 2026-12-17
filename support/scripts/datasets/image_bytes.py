"""Image byte helpers: magic sniffing, header dimensions and hashing."""

from __future__ import annotations

import hashlib
import struct

from .rone_client import RoneError

# --------------------------------------------------------------------------- #
# Image bytes: magic check, dimensions, hashing
# --------------------------------------------------------------------------- #

def sniff_image(data: bytes) -> str:
    """Return the image format, or raise RoneError for anything that is not one.

    Only webp/png/jpeg pass: the app decodes with the platform bitmap decoders,
    and upstream's SVG/HTML error pages would otherwise land in the bundle as
    fake icons.
    """
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "webp"
    if data[:8] == b"\x89PNG\r\n\x1a\n":
        return "png"
    if data[:3] == b"\xff\xd8\xff":
        return "jpeg"
    head = data[:16].decode("utf-8", "replace").strip().lower()
    raise RoneError(f"response is not a webp/png/jpeg image (looks like {head[:40]!r})")


def image_size(data: bytes, image_format: str) -> tuple[int, int] | None:
    """Best-effort (width, height) from the header; None when undecodable.

    Good enough for manifest auditing — the validator only needs to notice
    absurd dimensions, not re-render the file.
    """
    try:
        if image_format == "png" and len(data) >= 24 and data[12:16] == b"IHDR":
            width, height = struct.unpack(">II", data[16:24])
            return width, height
        if image_format == "webp" and len(data) >= 16:
            chunk = data[12:16]
            if chunk == b"VP8X" and len(data) >= 30:
                width = int.from_bytes(data[24:27], "little") + 1
                height = int.from_bytes(data[27:30], "little") + 1
                return width, height
            if chunk == b"VP8L" and len(data) >= 25:
                bits = int.from_bytes(data[21:25], "little")
                return (bits & 0x3FFF) + 1, ((bits >> 14) & 0x3FFF) + 1
            if chunk == b"VP8 " and len(data) >= 30:
                width, height = struct.unpack("<HH", data[26:30])
                return width & 0x3FFF, height & 0x3FFF
    except (struct.error, IndexError, ValueError):  # pragma: no cover - header paranoia
        return None
    return None


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()

