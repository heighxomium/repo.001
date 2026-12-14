#!/usr/bin/env python3
"""Offline tests for the API study crawler (scripts/datasets/fetch_api_testdata.py).

No test touches the network: the fetcher and the writer are injected, so the
mirrored file layout, the lane-driven Academy files, the best-effort
timeline and the fail-closed required endpoints are asserted directly.
"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path
from unittest import mock

if str(Path(__file__).resolve().parents[2]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from scripts.__main__ import main as cli
from scripts.datasets import fetch_api_testdata as crawler
from scripts.datasets.rone_client import RoneError


def envelope(records: list[dict[str, object]]) -> dict[str, object]:
    return {"code": 0, "message": "OK", "data": {"records": records, "total": len(records)}}


def lane_payload(*road_ids: int) -> dict[str, object]:
    """A /academy/heroes/<id>/lane envelope carrying the given road ids."""
    return envelope(
        [
            {
                "data": {
                    "hero": {
                        "data": {
                            "roadsort": [
                                {"data": {"road_sort_id": str(road_id)}} for road_id in road_ids
                            ]
                        }
                    }
                }
            }
        ]
    )


class RecordingFetch:
    """Fetch stand-in: records calls, serves canned envelopes, can fail per path."""

    def __init__(self, lane_road_ids: tuple[int, ...] = (4,), fail_paths: tuple[str, ...] = ()):
        self.calls: list[tuple[str, dict[str, object]]] = []
        self.lane_road_ids = lane_road_ids
        self.fail_paths = set(fail_paths)

    def __call__(self, path: str, params: object) -> dict[str, object]:
        self.calls.append((path, dict(params)))  # type: ignore[arg-type]
        if path in self.fail_paths:
            raise RoneError(f"{path}: simulated failure")
        if path.endswith("/lane"):
            return lane_payload(*self.lane_road_ids)
        return envelope([{"data": {"endpoint": path}}])


class RecordingWriter:
    def __init__(self) -> None:
        self.files: dict[str, dict[str, object]] = {}

    def __call__(self, path: Path, payload: dict[str, object]) -> None:
        self.files[str(path)] = payload


class ParseTests(unittest.TestCase):
    def test_default_hero_ids_are_the_study_set(self) -> None:
        # Suyou, Yu Zhong, Julian, Lukas, Hirara
        self.assertEqual(crawler.DEFAULT_HERO_IDS, (126, 95, 116, 127, 133))

    def test_hero_ids_are_parsed_and_validated_once(self) -> None:
        """The ids are the dispatcher's business now: one parser, one set of rules."""
        from scripts import __main__ as entry

        self.assertEqual(entry._hero_ids("126, 95,116"), (126, 95, 116))
        for bad in ("126,126", "abc", " , ", "0"):
            with self.subTest(value=bad), self.assertRaises(Exception):
                entry._hero_ids(bad)


class EndpointPathTests(unittest.TestCase):
    """Guards the routing mistake that failed the first crawl (HTTP 404)."""

    def test_teammates_is_an_academy_route_not_a_heroes_route(self) -> None:
        # GET /api/heroes/<id>/teammates is 404; the route is
        # GET /api/academy/heroes/<id>/teammates.
        self.assertNotIn("teammates", crawler.HERO_ENDPOINTS)
        self.assertIn("teammates", crawler.ACADEMY_HERO_ENDPOINTS)

    def test_hero_endpoints_are_the_core_heroes_routes(self) -> None:
        self.assertEqual(
            crawler.HERO_ENDPOINTS, ("skill-combos", "stats", "counters", "relations", "trends")
        )


class CrawlLayoutTests(unittest.TestCase):
    OUT = Path("out")

    def crawl(self, fetch: RecordingFetch, sections: tuple[str, ...] = crawler.SECTIONS):
        writer = RecordingWriter()
        warnings, _written = crawler.crawl(self.OUT, (126,), sections, fetch, write=writer)
        rels = {str(Path(key).relative_to(self.OUT)) for key in writer.files}
        return rels, warnings, fetch, writer

    def test_layout_mirrors_the_api_path(self) -> None:
        rels, warnings, fetch, _writer = self.crawl(RecordingFetch())
        self.assertEqual(warnings, [])
        expected = {
            # roster section
            "api/heroes/roster.json",
            "api/heroes/positions.json",
            "api/heroes/rank.json",
            # core hero files
            "api/heroes/126.json",
            "api/heroes/126/skill-combos.json",
            "api/heroes/126/stats.json",
            "api/heroes/126/counters.json",
            "api/heroes/126/relations.json",
            "api/heroes/126/trends.json",
            # academy collections
            "api/academy/meta/version.json",
            "api/academy/roles.json",
            "api/academy/spells.json",
            "api/academy/emblems.json",
            "api/academy/equipment.json",
            "api/academy/equipment/expanded.json",
            "api/academy/heroes/catalog.json",
            # academy per hero (lane 4 = jungle in the default fake). teammates
            # is an Academy route; /api/heroes/<id>/teammates is HTTP 404.
            "api/academy/heroes/126/teammates.json",
            "api/academy/heroes/126/lane.json",
            "api/academy/heroes/126/builds__lane_jungle.json",
            "api/academy/heroes/126/win-rate/timeline__days7_lane_jungle.json",
        }
        self.assertEqual(rels, expected)
        calls = dict(fetch.calls)
        # The studied detail and rank calls are English, as in the reference curl.
        self.assertEqual(calls["/api/heroes/126"], {"lang": "en"})
        self.assertEqual(calls["/api/heroes/rank"], {"lang": "en"})
        self.assertEqual(calls["/api/academy/heroes/126/builds"], {"lane": "jungle"})
        self.assertNotIn("/api/heroes/126/teammates", calls)
        self.assertEqual(calls["/api/academy/heroes/126/teammates"], {})
        self.assertEqual(
            calls["/api/academy/heroes/126/win-rate/timeline"],
            {"lane": "jungle", "days": crawler.TIMELINE_DAYS},
        )

    def test_roster_section_fetches_only_the_three_roster_files(self) -> None:
        rels, warnings, _fetch, _writer = self.crawl(RecordingFetch(), sections=("roster",))
        self.assertEqual(warnings, [])
        self.assertEqual(
            rels,
            {"api/heroes/roster.json", "api/heroes/positions.json", "api/heroes/rank.json"},
        )

    def test_timeline_is_fetched_for_the_primary_lane_builds_for_every_lane(self) -> None:
        rels, warnings, _fetch, _writer = self.crawl(RecordingFetch(lane_road_ids=(5, 4)))
        self.assertEqual(warnings, [])
        self.assertIn("api/academy/heroes/126/builds__lane_gold.json", rels)
        self.assertIn("api/academy/heroes/126/builds__lane_jungle.json", rels)
        timelines = {path for path in rels if "timeline" in path}
        # Primary lane first (5 = gold); the jungle timeline is not fetched.
        self.assertEqual(
            timelines,
            {"api/academy/heroes/126/win-rate/timeline__days7_lane_gold.json"},
        )

    def test_timeline_failure_is_best_effort_and_reported(self) -> None:
        timeline_path = "/api/academy/heroes/126/win-rate/timeline"
        rels, warnings, _fetch, _writer = self.crawl(
            RecordingFetch(fail_paths=(timeline_path,))
        )
        self.assertEqual(len(warnings), 1)
        self.assertIn("timeline", warnings[0])
        # Everything else still landed, including the lane-scoped builds file.
        self.assertIn("api/academy/heroes/126/builds__lane_jungle.json", rels)
        self.assertNotIn("api/academy/heroes/126/win-rate/timeline__days7_lane_jungle.json", rels)

    def test_required_endpoint_failure_aborts_the_crawl(self) -> None:
        with self.assertRaises(RoneError):
            self.crawl(RecordingFetch(fail_paths=("/api/heroes/126/stats",)))

    def test_hero_with_no_published_lanes_is_a_warning_not_a_failure(self) -> None:
        rels, warnings, _fetch, _writer = self.crawl(RecordingFetch(lane_road_ids=(99,)))
        self.assertEqual(len(warnings), 1)
        self.assertIn("no published lanes", warnings[0])
        self.assertIn("api/academy/heroes/126/lane.json", rels)
        self.assertFalse(any("builds" in path for path in rels))


class LoggingTests(unittest.TestCase):
    """The run log is the only diagnosis a failed CI job gives us."""

    OUT = Path("out")

    def test_every_request_is_logged_with_path_parameters_and_target(self) -> None:
        with self.assertLogs("fetch_api_testdata", level="INFO") as captured:
            crawler.crawl(self.OUT, (126,), ("academy",), RecordingFetch(), write=RecordingWriter())
        output = "\n".join(captured.output)
        self.assertIn("section academy: start", output)
        self.assertIn(
            "OK /api/academy/heroes/126/builds?lane=jungle "
            "-> api/academy/heroes/126/builds__lane_jungle.json",
            output,
        )
        self.assertIn("OK /api/academy/heroes/126/lane -> api/academy/heroes/126/lane.json", output)
        self.assertIn("crawl done:", output)

    def test_a_failed_request_is_logged_with_its_path_before_raising(self) -> None:
        with self.assertLogs("fetch_api_testdata", level="ERROR") as captured, self.assertRaises(RoneError):
            crawler.crawl(
                self.OUT,
                (126,),
                ("heroes",),
                RecordingFetch(fail_paths=("/api/heroes/126/stats",)),
                write=RecordingWriter(),
            )
        self.assertIn("FAILED /api/heroes/126/stats", "\n".join(captured.output))

    def test_paginated_endpoints_log_their_page_count(self) -> None:
        first = envelope([{"data": {"id": 1}}, {"data": {"id": 2}}])
        second = envelope([{"data": {"id": 3}}])
        with (
            mock.patch.object(crawler, "fetch_pages", return_value=(first, second)),
            self.assertLogs("fetch_api_testdata", level="INFO") as captured,
        ):
            merged = crawler.default_fetch("/api/academy/equipment", {})
        self.assertEqual(len(merged["data"]["records"]), 3)
        self.assertIn("2 pages fetched, records merged", "\n".join(captured.output))

    def test_crawl_reports_the_number_of_files_it_wrote(self) -> None:
        writer = RecordingWriter()
        warnings, written = crawler.crawl(
            self.OUT, (126,), ("roster",), RecordingFetch(), write=writer
        )
        self.assertEqual(warnings, [])
        self.assertEqual(written, 3)
        self.assertEqual(len(writer.files), 3)


class MainTests(unittest.TestCase):
    def test_logging_is_verbose_by_default(self) -> None:
        with (
            mock.patch.object(crawler.logging, "basicConfig") as basic,
            mock.patch.object(crawler, "crawl", return_value=([], 0)),
        ):
            cli(["fetch-api-testdata"])
        self.assertEqual(basic.call_args.kwargs["level"], crawler.logging.INFO)

    def test_quiet_flag_reduces_logging_to_warnings_and_errors(self) -> None:
        with (
            mock.patch.object(crawler.logging, "basicConfig") as basic,
            mock.patch.object(crawler, "crawl", return_value=([], 0)),
        ):
            cli(["fetch-api-testdata", "-q"])
        self.assertEqual(basic.call_args.kwargs["level"], crawler.logging.WARNING)

    def test_verbose_flag_asks_for_debug_detail(self) -> None:
        with (
            mock.patch.object(crawler.logging, "basicConfig") as basic,
            mock.patch.object(crawler, "crawl", return_value=([], 0)),
        ):
            cli(["fetch-api-testdata", "-v"])
        self.assertEqual(basic.call_args.kwargs["level"], crawler.logging.DEBUG)

    def test_main_returns_zero_after_a_successful_crawl(self) -> None:
        with mock.patch.object(crawler, "crawl", return_value=([], 3)) as crawl:
            code = cli(["fetch-api-testdata", "--out", "test", "--heroes", "126", "--only", "roster"])
        self.assertEqual(code, 0)
        _out_root, hero_ids, sections, _fetch = crawl.call_args.args
        self.assertEqual(hero_ids, (126,))
        self.assertEqual(sections, ("roster",))

    def test_main_returns_one_when_a_required_endpoint_fails(self) -> None:
        with mock.patch.object(crawler, "crawl", side_effect=RoneError("boom")):
            code = cli(["fetch-api-testdata"])
        self.assertEqual(code, 1)

    def test_main_rejects_a_malformed_hero_list(self) -> None:
        with self.assertRaises(SystemExit):
            cli(["fetch-api-testdata", "--heroes", "126,abc"])


if __name__ == "__main__":
    unittest.main()
