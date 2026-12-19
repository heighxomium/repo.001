"""Live and captured payload sources for the image producer."""

from __future__ import annotations

import time
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .build_academy_assets import merge_pages
from .build_hero_enrichment import project_roster
from .rone_assets import load_json_document
from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages

# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

class CapturedSource:
    """Replays captured API responses (`support/test/api` route layout) — no network."""

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    def _read(self, name: str) -> Mapping[str, Any]:
        path = self.directory / name
        if not path.is_file():
            raise RoneError(f"no captured response for {name} in {self.directory}")
        return load_json_document(path, name)

    def hero_ids(self) -> list[int]:
        ids = sorted(int(path.stem) for path in (self.directory / "heroes").glob("*.json") if path.stem.isdigit())
        if not ids:
            raise RoneError(f"no captured hero detail responses in {self.directory / 'heroes'}")
        return ids

    def hero_detail(self, hero_id: int) -> list[Mapping[str, Any]]:
        return [self._read(f"heroes/{hero_id}.json")]

    def hero_wallpapers(self, hero_id: int) -> list[Mapping[str, Any]]:
        path = self.directory / f"heroes/{hero_id}/wallpapers.json"
        if not path.is_file():
            return []
        return [load_json_document(path, f"heroes/{hero_id}/wallpapers.json")]

    def spells(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/spells.json")]

    def emblems(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/emblems.json")]

    def roles(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/roles.json")]

    def equipment(self) -> list[Mapping[str, Any]]:
        return [self._read("academy/equipment.json")]


class LiveSource:
    """Fetches the same routes the text producers use, throttled inside the rate limit.

    ``fetcher`` and ``sleeper`` are injectable so tests run without a network.
    """

    def __init__(self, base_url: str = API_BASES[0], *, fetcher: Any = None, sleeper: Any = None) -> None:
        self.base_url = base_url
        self._fetch = fetcher if fetcher is not None else fetch_pages
        self._sleep = sleeper if sleeper is not None else time.sleep
        self._last_request = 0.0

    def _pages(self, path: str, params: Mapping[str, Any] | None = None) -> list[Mapping[str, Any]]:
        now = time.monotonic()
        wait = self._last_request + MIN_REQUEST_INTERVAL_SECONDS - now
        if wait > 0:
            self._sleep(wait)
        self._last_request = time.monotonic()
        return list(self._fetch(path, dict(params or {}), base_url=self.base_url))

    def hero_ids(self) -> list[int]:
        # `/api/heroes` publishes `record.data.hero_id` (not `id`); share the text
        # producer's roster projection so the two cannot drift apart again.
        roster = project_roster(merge_pages(self._pages("/api/heroes", {"size": 1000}), "/api/heroes"))
        return sorted(roster)

    def hero_detail(self, hero_id: int) -> list[Mapping[str, Any]]:
        return self._pages(f"/api/heroes/{hero_id}")

    def hero_wallpapers(self, hero_id: int) -> list[Mapping[str, Any]]:
        return self._pages(f"/api/heroes/{hero_id}/wallpapers", {"device": "desktop", "size": 50})

    def spells(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/spells")

    def emblems(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/emblems")

    def roles(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/roles")

    def equipment(self) -> list[Mapping[str, Any]]:
        return self._pages("/api/academy/equipment")

