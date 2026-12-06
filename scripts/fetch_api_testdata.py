#!/usr/bin/env python3
"""Fetch the documented Rone Arena API surface into test/ for later study.

Purpose: a committed, human-readable copy of every endpoint the app's data
layer reads, for the heroes under study plus the roster and Academy
collections. The file layout mirrors the API path, so a file's URL is its
path under test/::

    GET /api/heroes                              -> test/api/heroes/roster.json
    GET /api/heroes/positions                    -> test/api/heroes/positions.json
    GET /api/heroes/rank?lang=en                 -> test/api/heroes/rank.json
    GET /api/heroes/<id>?lang=en                 -> test/api/heroes/<id>.json
    GET /api/heroes/<id>/stats                   -> test/api/heroes/<id>/stats.json
    ... skill-combos, counters, relations, trends (Heroes router)
    GET /api/academy/heroes/<id>/teammates       -> test/api/academy/heroes/<id>/teammates.json
    GET /api/academy/meta/version                -> test/api/academy/meta/version.json
    GET /api/academy/heroes/<id>/lane            -> test/api/academy/heroes/<id>/lane.json
    GET /api/academy/heroes/<id>/builds?lane=..  -> test/api/academy/heroes/<id>/builds__lane_<slug>.json
    GET /api/academy/heroes/<id>/win-rate/timeline?days=7&lane=..
        -> test/api/academy/heroes/<id>/win-rate/timeline__days7_lane_<slug>.json

The timeline endpoint requires the ``days`` and ``lane`` query parameters (it
errors without them), so both are recorded in the filename: the response is
scoped to exactly that window and lane. Per-hero ``builds`` is fetched for
every lane the ``lane`` endpoint publishes; the timeline is fetched for the
primary lane only (the first published lane), matching the producer in
build_academy_assets.py.

Transport: rone_client -- documented HTTPS hosts only, the 50 requests /
10 s throttle, bounded retries honouring Retry-After, 503 failover to the
alternative host, and ``code: 0`` envelope validation. Writes go through
rone_assets.atomic_write_json, so a failed run never leaves a half-written
file. Every required endpoint must succeed or the crawl exits non-zero;
timeline fetches are best-effort and are reported as warnings instead.

Study data is generated -- do not hand-edit files under test/; re-run the
crawl (or dispatch the "API study crawl" workflow) instead. See
test/README.md for provenance and provider terms.
"""
from __future__ import annotations

import argparse
import logging
import sys
from pathlib import Path
from typing import Any, Callable, Mapping, Sequence

try:  # package import (scripts.fetch_api_testdata) used by the unit tests
    from .build_academy_assets import TIMELINE_DAYS, merge_pages, project_hero_lanes
    from .rone_assets import atomic_write_json
    from .rone_client import API_BASES, RoneError, fetch_pages
except ImportError:  # direct script execution: python3 scripts/fetch_api_testdata.py
    from build_academy_assets import TIMELINE_DAYS, merge_pages, project_hero_lanes
    from rone_assets import atomic_write_json
    from rone_client import API_BASES, RoneError, fetch_pages

ROOT = Path(__file__).resolve().parent.parent

# Suyou, Yu Zhong, Julian, Lukas, Hirara -- the heroes under study.
DEFAULT_HERO_IDS = (126, 95, 116, 127, 133)

# Per-hero endpoints on the core /api/heroes side (each becomes
# test/api/heroes/<id>/<endpoint>.json). Only endpoints the Heroes router
# publishes belong here: ``teammates`` is an /api/academy route and returns
# HTTP 404 under /api/heroes (the reason the first crawl of this workflow
# failed), so it lives in ACADEMY_HERO_ENDPOINTS instead.
HERO_ENDPOINTS = ("skill-combos", "stats", "counters", "relations", "trends")

# Per-hero Academy endpoints that are not part of the lane/builds/timeline
# group (each becomes test/api/academy/heroes/<id>/<endpoint>.json).
ACADEMY_HERO_ENDPOINTS = ("teammates",)

# Documented Academy collection endpoints (each becomes
# test/api/academy/<collection>.json). /academy/ranks* is deliberately absent:
# it has no published definition.
ACADEMY_COLLECTIONS = (
    "meta/version",
    "roles",
    "spells",
    "emblems",
    "equipment",
    "equipment/expanded",
    "heroes/catalog",
)

SECTIONS = ("roster", "heroes", "academy")

Fetcher = Callable[[str, Mapping[str, Any]], Mapping[str, Any]]
Writer = Callable[[Path, Mapping[str, Any]], None]

LOGGER = logging.getLogger("fetch_api_testdata")


def parse_hero_ids(raw: str) -> tuple[int, ...]:
    """Parse a comma-separated id list, rejecting duplicates and non-ids."""
    ids: list[int] = []
    for chunk in raw.split(","):
        chunk = chunk.strip()
        if not chunk:
            continue
        if not chunk.isdigit():
            raise argparse.ArgumentTypeError(f"hero id must be a positive integer, got {chunk!r}")
        hero_id = int(chunk)
        if hero_id in ids:
            raise argparse.ArgumentTypeError(f"duplicate hero id {hero_id}")
        ids.append(hero_id)
    if not ids:
        raise argparse.ArgumentTypeError("at least one hero id is required")
    return tuple(ids)


def default_fetch(path: str, params: Mapping[str, Any]) -> Mapping[str, Any]:
    """Fetch every page of an endpoint and return one merged envelope."""
    pages = fetch_pages(path, dict(params), base_url=API_BASES[0])
    return merge_pages(pages, path)


def crawl(
    out_root: Path,
    hero_ids: Sequence[int],
    sections: Sequence[str],
    fetch: Fetcher,
    write: Writer = atomic_write_json,
) -> list[str]:
    """Fetch the selected sections into ``out_root``; return warning lines.

    Raises RoneError when a required endpoint fails. The Academy win-rate
    timeline is the only best-effort fetch: a failure is returned as a warning
    so one broken optional endpoint can never fail the whole crawl.
    """
    warnings: list[str] = []
    selected = set(sections)

    def required(rel: str, api_path: str, params: Mapping[str, Any]) -> Mapping[str, Any]:
        payload = fetch(api_path, params)
        write(out_root / rel, payload)
        return payload

    if "roster" in selected:
        required("api/heroes/roster.json", "/api/heroes", {})
        required("api/heroes/positions.json", "/api/heroes/positions", {})
        required("api/heroes/rank.json", "/api/heroes/rank", {"lang": "en"})

    if "heroes" in selected:
        for hero_id in hero_ids:
            required(f"api/heroes/{hero_id}.json", f"/api/heroes/{hero_id}", {"lang": "en"})
            for endpoint in HERO_ENDPOINTS:
                required(
                    f"api/heroes/{hero_id}/{endpoint}.json",
                    f"/api/heroes/{hero_id}/{endpoint}",
                    {},
                )

    if "academy" in selected:
        for collection in ACADEMY_COLLECTIONS:
            required(f"api/academy/{collection}.json", f"/api/academy/{collection}", {})
        for hero_id in hero_ids:
            for endpoint in ACADEMY_HERO_ENDPOINTS:
                required(
                    f"api/academy/heroes/{hero_id}/{endpoint}.json",
                    f"/api/academy/heroes/{hero_id}/{endpoint}",
                    {},
                )
            lane_payload = required(
                f"api/academy/heroes/{hero_id}/lane.json",
                f"/api/academy/heroes/{hero_id}/lane",
                {},
            )
            lanes = project_hero_lanes(lane_payload)
            if not lanes:
                warnings.append(
                    f"academy/heroes/{hero_id}/lane: no published lanes; "
                    "builds and timeline skipped for this hero"
                )
                continue
            for lane_slug, _lane_label in lanes:
                required(
                    f"api/academy/heroes/{hero_id}/builds__lane_{lane_slug}.json",
                    f"/api/academy/heroes/{hero_id}/builds",
                    {"lane": lane_slug},
                )
            primary_slug = lanes[0][0]
            timeline_rel = (
                f"api/academy/heroes/{hero_id}/win-rate/"
                f"timeline__days{TIMELINE_DAYS}_lane_{primary_slug}.json"
            )
            try:
                required(
                    timeline_rel,
                    f"/api/academy/heroes/{hero_id}/win-rate/timeline",
                    {"lane": primary_slug, "days": TIMELINE_DAYS},
                )
            except RoneError as exc:
                # Best-effort by design: the window/lane-scoped timeline must
                # never fail the crawl that documents every other endpoint.
                warnings.append(f"{timeline_rel}: {exc}")
                LOGGER.warning("timeline fetch failed (best-effort): %s", exc)

    return warnings


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Fetch the documented Rone Arena API surface into test/ for study."
    )
    parser.add_argument(
        "--out",
        default="test",
        help="output root (relative paths resolve against the repository root; default: test)",
    )
    parser.add_argument(
        "--heroes",
        type=parse_hero_ids,
        default=DEFAULT_HERO_IDS,
        help="comma-separated hero ids (default: 126,95,116,127,133)",
    )
    parser.add_argument(
        "--only",
        choices=SECTIONS,
        default=None,
        help="fetch a single section (roster, heroes or academy); default: all",
    )
    args = parser.parse_args(argv)

    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    out_root = Path(args.out)
    if not out_root.is_absolute():
        out_root = ROOT / out_root
    sections = (args.only,) if args.only else SECTIONS

    try:
        warnings = crawl(out_root, args.heroes, sections, default_fetch)
    except RoneError as exc:
        LOGGER.error("crawl failed: %s", exc)
        return 1

    section_label = args.only or "roster+heroes+academy"
    LOGGER.info(
        "crawl complete: section=%s heroes=%s out=%s warnings=%d",
        section_label,
        ",".join(str(hero_id) for hero_id in args.heroes),
        out_root,
        len(warnings),
    )
    for warning in warnings:
        LOGGER.warning("%s", warning)
    return 0


if __name__ == "__main__":
    sys.exit(main())
