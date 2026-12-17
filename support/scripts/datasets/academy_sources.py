"""Live and captured payload sources for the Academy stages."""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from .academy_config import TIMELINE_DAYS
from .rone_assets import load_json_document
from .rone_client import API_BASES, MIN_REQUEST_INTERVAL_SECONDS, RoneError, fetch_pages

# --------------------------------------------------------------------------- #
# Sources
# --------------------------------------------------------------------------- #

def merge_pages(pages: Sequence[Mapping[str, Any]], path: str) -> Mapping[str, Any]:
    """One payload carrying every page's records, for [LiveSource._get].

    ``fetch_pages`` has already validated the advertised total and each page's
    row count; this keeps the first page's envelope and concatenates the
    records in order. Taking only the first page silently truncated every
    paginated collection -- the equipment feed (184 rows) landed at 24 and the
    emblem feed (26 rows) at 20, which starved the app's name-based item
    resolution. A single-page response is returned untouched.
    """
    if len(pages) == 1:
        return pages[0]
    records: list[Any] = []
    for index, page in enumerate(pages, start=1):
        data = page.get("data")
        if not isinstance(data, dict) or not isinstance(data.get("records"), list):
            raise RoneError(f"{path}: page {index} has no data.records to merge")
        records.extend(data["records"])
    first = pages[0]
    merged_data = dict(first.get("data") or {})
    merged_data["records"] = records
    merged = dict(first)
    merged["data"] = merged_data
    return merged


class LiveSource:
    """Fetches from the documented Rone hosts, throttled inside the rate limit.

    ``clock``, ``sleeper`` and ``fetcher`` are injectable so the throttle can be
    unit-tested without a network or a real pause.
    """

    def __init__(
        self,
        base_url: str = API_BASES[0],
        *,
        clock: Any = None,
        sleeper: Any = None,
        fetcher: Any = None,
    ) -> None:
        import time

        self.base_url = base_url
        self._clock = clock if clock is not None else time.monotonic
        self._sleep = sleeper if sleeper is not None else time.sleep
        self._fetch = fetcher if fetcher is not None else fetch_pages
        self._last_request = 0.0

    def _get(self, path: str, params: Mapping[str, Any] | None = None) -> Mapping[str, Any]:
        now = self._clock()
        wait = self._last_request + MIN_REQUEST_INTERVAL_SECONDS - now
        if wait > 0:
            self._sleep(wait)
        self._last_request = self._clock()
        pages = self._fetch(path, dict(params or {}), base_url=self.base_url)
        return merge_pages(pages, path)

    def spells(self) -> Mapping[str, Any]:
        return self._get("/api/academy/spells")

    def emblems(self) -> Mapping[str, Any]:
        return self._get("/api/academy/emblems")

    def roles(self) -> Mapping[str, Any]:
        return self._get("/api/academy/roles")

    def meta_version(self) -> Mapping[str, Any]:
        return self._get("/api/academy/meta/version")

    def equipment(self) -> Mapping[str, Any]:
        return self._get("/api/academy/equipment")

    def equipment_expanded(self) -> Mapping[str, Any]:
        return self._get("/api/academy/equipment/expanded")

    def hero_catalog(self) -> Mapping[str, Any]:
        return self._get("/api/academy/heroes/catalog")

    def hero_lane(self, hero_id: int) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/lane")

    def hero_builds(self, hero_id: int, lane: str) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/builds", {"lane": lane})

    def hero_timeline(self, hero_id: int, lane: str) -> Mapping[str, Any]:
        return self._get(f"/api/academy/heroes/{hero_id}/win-rate/timeline", {"lane": lane, "days": TIMELINE_DAYS})


class CapturedSource:
    """Reads captured responses from a directory, for offline builds.

    Two layouts are accepted (S4 — `test/` as the fixture source): the flat
    capture layout (`<name>-<hero id>[-<lane>].json`), and the `test/` route
    layout where the path *is* the route (`meta/version.json`,
    `heroes/126/builds__lane_jungle.json`, …). A missing per-hero capture
    yields `None`, so a partial capture set still builds the heroes it covers;
    a missing collection capture is an error.
    """

    def __init__(self, directory: Path) -> None:
        self.directory = directory

    def _read(self, *names: str) -> Mapping[str, Any]:
        payload = self._read_optional(*names)
        if payload is None:
            raise RoneError(f"no captured response for {' or '.join(names)} in {self.directory}")
        return payload

    def _read_optional(self, *names: str) -> Mapping[str, Any] | None:
        for name in names:
            path = self.directory / name
            if path.is_file():
                return load_json_document(path, "captured response")
        return None

    def spells(self) -> Mapping[str, Any]:
        return self._read("spells.json", "academy/spells.json")

    def emblems(self) -> Mapping[str, Any]:
        return self._read("emblems.json", "academy/emblems.json")

    def roles(self) -> Mapping[str, Any]:
        return self._read("roles.json", "academy/roles.json")

    def meta_version(self) -> Mapping[str, Any]:
        return self._read("meta-version.json", "meta/version.json", "academy/meta/version.json")

    def equipment(self) -> Mapping[str, Any]:
        return self._read("equipment.json", "academy/equipment.json")

    def equipment_expanded(self) -> Mapping[str, Any]:
        return self._read("equipment-expanded.json", "equipment/expanded.json", "academy/equipment/expanded.json")

    def hero_catalog(self) -> Mapping[str, Any]:
        return self._read("hero-catalog.json", "heroes/catalog.json", "academy/heroes/catalog.json")

    def hero_lane(self, hero_id: int) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-lane-{hero_id}.json", f"heroes/{hero_id}/lane.json", f"academy/heroes/{hero_id}/lane.json"
        )

    def hero_builds(self, hero_id: int, lane: str) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-builds-{hero_id}-{lane}.json",
            f"heroes/{hero_id}/builds__lane_{lane}.json",
            f"academy/heroes/{hero_id}/builds__lane_{lane}.json",
        )

    def hero_timeline(self, hero_id: int, lane: str) -> Mapping[str, Any] | None:
        return self._read_optional(
            f"hero-timeline-{hero_id}-{lane}.json",
            f"heroes/{hero_id}/win-rate/timeline__days{TIMELINE_DAYS}_lane_{lane}.json",
            f"academy/heroes/{hero_id}/win-rate/timeline__days{TIMELINE_DAYS}_lane_{lane}.json",
        )

