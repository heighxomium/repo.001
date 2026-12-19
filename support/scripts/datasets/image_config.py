"""Constants, family map and the IconTarget record shared by the image producer."""

from __future__ import annotations

import logging
from dataclasses import dataclass
from pathlib import Path

LOGGER = logging.getLogger("build_image_assets")

ASSETS = Path(__file__).resolve().parents[3] / "app" / "src" / "main" / "assets"
MANIFEST_SCHEMA_VERSION = 1
MAX_IMAGE_BYTES = 4 * 1024 * 1024
IMAGE_FETCH_TIMEOUT_SECONDS = 15
IMAGE_FETCH_ATTEMPTS = 3
IMAGE_FETCH_INTERVAL_SECONDS = 0.05

FAMILY_DIRS: dict[str, str] = {
    "skills": "icons/skills",
    "spells": "icons/spells",
    "talents": "icons/talents",
    "emblems": "icons/emblems",
    "equipment": "icons/equipment",
    "items": "items/portraits",
    "wallpapers": "heroes/wallpapers",
}
FAMILY_EDGE_PX: dict[str, int] = {
    "skills": 96,
    "spells": 96,
    "talents": 96,
    "emblems": 96,
    "equipment": 128,
    "items": 128,
}
WALLPAPER_WIDTH_PX = 960
WALLPAPER_QUALITY = 78
ALLOWED_IMAGE_HOSTS = frozenset({"wsrv.nl", "images.weserv.nl", "akmweb.youngjoygame.com"})
PROXY_HOSTS = frozenset({"wsrv.nl", "images.weserv.nl"})
STAGES: tuple[str, ...] = ("all", *FAMILY_DIRS)


@dataclass(frozen=True)
class IconTarget:
    """One icon the producer owns: its family, stable id, target path and source URL."""

    family: str
    key: int
    path: str
    source_url: str

