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

Diagnostics: the log is the only evidence a failed CI step leaves behind, so
it is verbose by default -- one numbered line per request with its path,
query parameters and target file, a line per section, a page count for
paginated endpoints, and totals at the end. A failing request is logged with
``FAILED`` where it happens, and ``crawl failed:`` repeats the reason as the
last line of the run. ``--verbose`` adds the absolute path of every write;
``--quiet`` keeps warnings and errors only.

Study data is generated -- do not hand-edit files under test/; re-run the
crawl (or dispatch the "API study crawl" workflow) instead. See
test/README.md for provenance and provider terms.
"""
from __future__ import annotations

import argparse
import logging
import sys
import time
from collections.abc import Callable, Mapping, Sequence
from pathlib import Path
from typing import Any

try:  # package import (scripts.datasets.fetch_api_testdata) used by the unit tests
    from .build_academy_assets import TIMELINE_DAYS, merge_pages, project_hero_lanes
    from .rone_assets import atomic_write_json
    from .rone_client import API_BASES, RoneError, fetch_pages
except ImportError:  # direct script execution: python3 -m scripts.datasets.fetch_api_testdata
    from build_academy_assets import TIMELINE_DAYS, merge_pages, project_hero_lanes
    from rone_client import API_BASES, RoneError, fetch_pages

    from rone_assets import atomic_write_json

ROOT = Path(__file__).resolve().parents[2]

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
    for raw_chunk in raw.split(","):
        chunk = raw_chunk.strip()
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


def _log_params(params: Mapping[str, Any]) -> str:
    """Render query parameters for a log line: ``?a=1&b=2`` or an empty string."""
    if not params:
        return ""
    return "?" + "&".join(f"{key}={params[key]}" for key in sorted(params))


def _describe(exc: BaseException) -> str:
    """One-line failure description for logs: the message, or the type if blank."""
    text = str(exc).strip()
    return text or type(exc).__name__


def default_fetch(path: str, params: Mapping[str, Any]) -> Mapping[str, Any]:
    """Fetch every page of an endpoint and return one merged envelope."""
    requested = dict(params)
    pages = fetch_pages(path, requested, base_url=API_BASES[0])
    if len(pages) > 1:
        # Only worth a line when the endpoint paginated; the per-page detail
        # would double the log for the 130-row feeds.
        LOGGER.info(
            "    %s%s: %d pages fetched, records merged", path, _log_params(requested), len(pages)
        )
    return merge_pages(pages, path)


def crawl(
    out_root: Path,
    hero_ids: Sequence[int],
    sections: Sequence[str],
    fetch: Fetcher,
    write: Writer = atomic_write_json,
) -> tuple[list[str], int]:
    """Fetch the selected sections into ``out_root``.

    Returns the warning lines and the number of files written. Every request
    is logged with its sequence number, path, parameters and target file, and a
    failure is logged where it happens, so a failed CI run names the request.

    Raises RoneError when a required endpoint fails. The Academy win-rate
    timeline is the only best-effort fetch: a failure is returned as a warning
    so one broken optional endpoint can never fail the whole crawl.
    """
    warnings: list[str] = []
    selected = set(sections)

    # Request counter for the one-line-per-request log and the run summary.
    # ``sequence`` is only for the log prefix, so it stays stable per run.
    stats = {"requests": 0, "written": 0}
    started = time.monotonic()

    def required(rel: str, api_path: str, params: Mapping[str, Any]) -> Mapping[str, Any]:
        stats["requests"] += 1
        sequence = stats["requests"]
        LOGGER.debug("[%d] GET %s%s", sequence, api_path, _log_params(params))
        try:
            payload = fetch(api_path, params)
        except RoneError as exc:
            # Logged here, at the moment it happens: the traceback that CI shows
            # for a failed step carries no request context of its own.
            LOGGER.error("[%d] FAILED %s%s: %s", sequence, api_path, _log_params(params), exc)
            raise
        target = out_root / rel
        write(target, payload)
        LOGGER.debug("[%d] wrote %s", sequence, target)
        stats["written"] += 1
        LOGGER.info("[%d] OK %s%s -> %s", sequence, api_path, _log_params(params), rel)
        return payload

    def section(name: str) -> None:
        LOGGER.info("section %s: start", name)

    if "roster" in selected:
        section("roster")
        required("api/heroes/roster.json", "/api/heroes", {})
        required("api/heroes/positions.json", "/api/heroes/positions", {})
        required("api/heroes/rank.json", "/api/heroes/rank", {"lang": "en"})

    if "heroes" in selected:
        section("heroes")
        for hero_id in hero_ids:
            required(f"api/heroes/{hero_id}.json", f"/api/heroes/{hero_id}", {"lang": "en"})
            for endpoint in HERO_ENDPOINTS:
                required(
                    f"api/heroes/{hero_id}/{endpoint}.json",
                    f"/api/heroes/{hero_id}/{endpoint}",
                    {},
                )

    if "academy" in selected:
        section("academy")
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

    LOGGER.info(
        "crawl done: %d requests, %d files written, %d warnings, %.1fs elapsed",
        stats["requests"],
        stats["written"],
        len(warnings),
        time.monotonic() - started,
    )
    return warnings, stats["written"]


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
    verbosity = parser.add_mutually_exclusive_group()
    verbosity.add_argument(
        "-v",
        "--verbose",
        action="store_true",
        help="debug logging: adds the absolute path of every file written",
    )
    verbosity.add_argument(
        "-q",
        "--quiet",
        action="store_true",
        help="warnings and errors only (no per-request lines)",
    )
    args = parser.parse_args(argv)

    # Per-request logging is the default: a failed CI run must say which request
    # failed, with which parameters, against which host. --quiet trims it back
    # to warnings and errors; --verbose adds the absolute target of each write.
    if args.verbose:
        level = logging.DEBUG
    elif args.quiet:
        level = logging.WARNING
    else:
        level = logging.INFO
    logging.basicConfig(level=level, format="%(levelname)s %(message)s", force=True)
    out_root = Path(args.out)
    if not out_root.is_absolute():
        out_root = ROOT / out_root
    sections = (args.only,) if args.only else SECTIONS

    LOGGER.info(
        "crawl start: sections=%s heroes=%s out=%s hosts=%s log_level=%s",
        ",".join(sections),
        ",".join(str(hero_id) for hero_id in args.heroes),
        out_root,
        ",".join(API_BASES),
        logging.getLevelName(level),
    )

    try:
        warnings, written_files = crawl(out_root, args.heroes, sections, default_fetch)
    except RoneError as exc:
        # The failing request was already logged with its path and parameters
        # by crawl(); repeat the reason here so the last line of the job log is
        # the cause, not just "Process completed with exit code 1".
        LOGGER.error("crawl failed: %s", _describe(exc))
        return 1
    except Exception as exc:
        # Unexpected failures (a bug, a disk error) deserve the same treatment:
        # log the type and message, then re-raise so the traceback survives.
        LOGGER.error("crawl aborted: %s: %s", type(exc).__name__, _describe(exc))
        raise

    section_label = args.only or "roster+heroes+academy"
    LOGGER.info(
        "crawl complete: section=%s heroes=%s out=%s warnings=%d files=%d",
        section_label,
        ",".join(str(hero_id) for hero_id in args.heroes),
        out_root,
        len(warnings),
        written_files,
    )
    for warning in warnings:
        LOGGER.warning("%s", warning)
    return 0


if __name__ == "__main__":
    sys.exit(main())
