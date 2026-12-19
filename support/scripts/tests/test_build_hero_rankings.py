#!/usr/bin/env python3
"""Offline tests for Rone normalization and the reference ranking method."""
from __future__ import annotations

import io
import json
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import parse_qs, urlparse
from urllib.request import Request

from support.scripts.datasets.build_hero_rankings import (
    AllowlistedRedirectHandler,
    HeroRates,
    RankingBuildError,
    _validated_base,
    calculate_rankings,
    fetch_rone_pages,
    make_asset,
    merge_ranking_document,
    parse_rone_pages,
    validate_asset,
    write_asset_atomic,
)


def response(rows: list[dict[str, object]], total: int | None = None) -> dict[str, object]:
    return {
        "code": 0,
        "message": "OK",
        "data": {
            "records": [{"data": row} for row in rows],
            "total": len(rows) if total is None else total,
        },
    }


def rate_row(hero_id: int, win: float, pick: float, ban: float) -> dict[str, object]:
    return {
        "main_heroid": hero_id,
        "main_hero_win_rate": win,
        "main_hero_appearance_rate": pick,
        "main_hero_ban_rate": ban,
    }


class RonePageParsingTests(unittest.TestCase):
    def test_parses_rates_as_fractions_and_pages(self) -> None:
        pages = (
            response([rate_row(10, 0.51, 0.02, 0.10)], total=2),
            response([rate_row(11, 0.49, 0.03, 0.04)], total=2),
        )
        parsed = parse_rone_pages(pages)
        self.assertEqual([row.hero_id for row in parsed], [10, 11])
        self.assertEqual(parsed[0].win_rate, 0.51)
        self.assertEqual(parsed[1].pick_rate, 0.03)

    def test_parses_compact_termux_projection(self) -> None:
        compact = {
            "code": 0,
            "message": "OK",
            "total": 1,
            "records": [{
                "heroId": 81,
                "name": "Esmeralda",
                "winRate": 0.473365,
                "pickRate": 0.008171,
                "banRate": 0.021823,
            }],
        }
        rates = parse_rone_pages((compact,))
        self.assertEqual(rates, (HeroRates(81, 0.473365, 0.008171, 0.021823),))

    def test_rejects_unexpected_units_instead_of_guessing(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "between 0 and 1"):
            parse_rone_pages((response([rate_row(1, 50.6, 1.2, 20.0)]),))

    def test_rejects_bool_hero_id_and_non_finite_rates(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "positive integer"):
            parse_rone_pages((response([rate_row(True, 0.5, 0.2, 0.1)]),))
        with self.assertRaisesRegex(RankingBuildError, "finite"):
            parse_rone_pages((response([rate_row(1, float("nan"), 0.2, 0.1)]),))

    def test_rejects_incomplete_pages_and_duplicate_hero_ids(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "pagination incomplete"):
            parse_rone_pages((response([rate_row(1, 0.5, 0.2, 0.1)], total=2),))
        with self.assertRaisesRegex(RankingBuildError, "duplicate"):
            parse_rone_pages((response([rate_row(1, 0.5, 0.2, 0.1), rate_row(1, 0.5, 0.2, 0.1)]),))

    def test_rejects_api_error_envelope(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "code is not integer zero"):
            parse_rone_pages(({"code": 1, "data": {}},))

    def test_fetch_paginates_sequentially_and_uses_required_scope(self) -> None:
        first_rows = [rate_row(hero_id, 0.5, 0.2, 0.1) for hero_id in range(1, 1001)]
        second_rows = [rate_row(1001, 0.5, 0.2, 0.1)]
        bodies = [
            response(first_rows, total=1001),
            response(second_rows, total=1001),
        ]
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            self.assertEqual(timeout, 15)
            return json.dumps(bodies[len(requested) - 1]).encode("utf-8")

        pages = fetch_rone_pages(transport=transport, sleeper=lambda _: None)
        self.assertEqual(len(pages), 2)
        self.assertEqual([parse_qs(urlparse(url).query)["index"][0] for url in requested], ["1", "2"])
        params = parse_qs(urlparse(requested[0]).query)
        self.assertEqual(params["rank"], ["all"])
        self.assertEqual(params["days"], ["7"])
        self.assertEqual(params["size"], ["1000"])

    def test_retries_503_using_only_a_documented_alternative_host(self) -> None:
        from support.scripts.datasets.rone_client import PRIMARY_FAILURE_THRESHOLD

        error_payload = json.dumps({"alternative_endpoint": "https://arena.rone.dev/api"}).encode()
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            if len(requested) <= PRIMARY_FAILURE_THRESHOLD:
                raise HTTPError(
                    url,
                    503,
                    "busy",
                    {"Retry-After": "0"},
                    io.BytesIO(error_payload),
                )
            return json.dumps(response([], total=0)).encode()

        pages = fetch_rone_pages(transport=transport, sleeper=lambda _: None)
        self.assertEqual(len(pages), 1)
        self.assertEqual(len(requested), PRIMARY_FAILURE_THRESHOLD + 1)
        self.assertTrue(
            all(url.startswith("https://arena.fastapicloud.dev/") for url in requested[:PRIMARY_FAILURE_THRESHOLD])
        )
        self.assertTrue(requested[PRIMARY_FAILURE_THRESHOLD].startswith("https://arena.rone.dev/"))

    def test_redirect_handler_rejects_unapproved_hosts(self) -> None:
        handler = AllowlistedRedirectHandler()
        request = Request("https://arena.fastapicloud.dev/api")
        with self.assertRaisesRegex(RankingBuildError, "documented HTTPS Rone hosts"):
            handler.redirect_request(request, None, 302, "Found", {}, "https://attacker.invalid/steal")

    def test_rejects_non_allowlisted_host(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "documented HTTPS Rone hosts"):
            _validated_base("https://attacker.invalid/api")


class ReferenceCalculationTests(unittest.TestCase):
    def test_reference_fixture_conversion_score_tier_and_fragility(self) -> None:
        sora = HeroRates(131, 0.506002, 0.014228, 0.834702)
        ranked = calculate_rankings((sora,), (131,))[0]
        self.assertAlmostEqual(ranked.raw_score, 71.46775)
        self.assertEqual(ranked.score, 71.47)
        self.assertEqual(ranked.adjusted_score, 71.36)
        self.assertEqual(ranked.tier, "S+")
        self.assertFalse(ranked.low_sample)

    def test_each_fixed_tier_boundary(self) -> None:
        cases = (
            (50.0, 24.0, "S+"),
            (50.0, 12.0, "S"),
            (50.0, 2.0, "A"),
            (48.0, 0.0, "B"),
            (47.999, 0.0, "C"),
        )
        for index, (win, ban, expected_tier) in enumerate(cases, start=1):
            with self.subTest(expected_tier=expected_tier):
                rates = HeroRates(index, win / 100, 0.1, ban / 100)
                self.assertEqual(calculate_rankings((rates,), (index,))[0].tier, expected_tier)

    def test_reliability_threshold_and_zero_pick_adjustment(self) -> None:
        at_threshold = calculate_rankings((HeroRates(1, 0.56, 0.003, 0.0),), (1,))[0]
        self.assertAlmostEqual(at_threshold.adjusted_score, 53.0)
        self.assertTrue(at_threshold.low_sample)  # 3-point gap exceeds the fragile limit.
        zero_picks = calculate_rankings((HeroRates(2, 0.70, 0.0, 0.0),), (2,))[0]
        self.assertEqual(zero_picks.adjusted_score, 50.0)
        self.assertTrue(zero_picks.low_sample)

    def test_ordinary_win_rate_is_not_fragile_at_same_pick_rate(self) -> None:
        ordinary = calculate_rankings((HeroRates(1, 0.51, 0.0046, 0.0),), (1,))[0]
        self.assertFalse(ordinary.low_sample)

    def test_reliable_entry_leads_tier_then_adjusted_score_orders(self) -> None:
        fragile_but_higher_score = HeroRates(1, 0.60, 0.001, 0.20)
        reliable = HeroRates(2, 0.54, 0.02, 0.40)
        rows = calculate_rankings((fragile_but_higher_score, reliable), (1, 2))
        self.assertEqual([row.hero_id for row in rows], [2, 1])
        self.assertEqual([row.composite_rank for row in rows], [1, 2])
        self.assertEqual([row.win_rate_rank for row in rows], [2, 1])

    def test_roster_mismatch_fails_closed(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "roster mismatch"):
            calculate_rankings((HeroRates(2, 0.5, 0.1, 0.1),), (1,))

    def test_unknown_upstream_hero_is_ignored_when_roster_is_complete(self) -> None:
        rates = (HeroRates(1, 0.52, 0.1, 0.1), HeroRates(134, 0.60, 0.2, 0.3))
        ranked = calculate_rankings(rates, (1,))
        self.assertEqual([row.hero_id for row in ranked], [1])

    def test_calculator_rejects_invalid_direct_rate_records(self) -> None:
        with self.assertRaisesRegex(RankingBuildError, "finite"):
            calculate_rankings((HeroRates(1, float("nan"), 0.1, 0.1),), (1,))
        with self.assertRaisesRegex(RankingBuildError, "duplicate IDs"):
            calculate_rankings((HeroRates(1, 0.5, 0.1, 0.1),), (1, 1))

    def test_dataset_fingerprint_and_timestamp_are_stable_for_same_inputs(self) -> None:
        rates = (HeroRates(1, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (1,))
        timestamp = datetime(2026, 12, 4, tzinfo=timezone.utc)
        first = make_asset(ranked, rates, generated_at=timestamp, source_base="https://arena.fastapicloud.dev")
        second = make_asset(ranked, rates, generated_at=timestamp, source_base="https://arena.fastapicloud.dev")
        self.assertEqual(first, second)
        self.assertIn("version", first)
        self.assertEqual(first["scope"], {"rank": "all", "days": 7, "locale": "en"})
        validate_asset(first, (1,))
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "hero_rankings.json"
            write_asset_atomic(first, path, (1,))
            self.assertEqual(json.loads(path.read_text(encoding="utf-8")), first)

    def test_asset_validation_detects_calculation_tampering(self) -> None:
        rates = (HeroRates(1, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (1,))
        asset = make_asset(
            ranked,
            rates,
            generated_at=datetime(2026, 12, 4, tzinfo=timezone.utc),
            source_base="https://arena.fastapicloud.dev",
        )
        asset["heroes"][0]["score"] = 0
        with self.assertRaisesRegex(RankingBuildError, "calculated fields"):
            validate_asset(asset, (1,))

    def test_atomic_writer_validates_before_replacing_existing_data(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            destination = Path(directory) / "rankings.json"
            destination.write_text("last-good", encoding="utf-8")
            with self.assertRaises(RankingBuildError):
                write_asset_atomic({"heroes": []}, destination, (1,))
            self.assertEqual(destination.read_text(encoding="utf-8"), "last-good")

    def test_merge_folds_rank_rows_into_the_snapshot_and_drops_them_from_the_block(self) -> None:
        rates = (HeroRates(1, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (1,))
        fresh = make_asset(ranked, rates, generated_at=datetime(2026, 12, 5, tzinfo=timezone.utc), source_base="https://arena.fastapicloud.dev")
        existing = {
            "version": "2.2.23-tier-2026-11-23",
            "updated": "2026-11-23",
            "tierSnapshot": {"patch": "2.2.23"},
            "heroes": [{"id": 1, "tier": "T1", "winRate": 0.1}],
            "rankings": {"version": "rone-all-7d-stale"},
        }
        merged = merge_ranking_document(existing, fresh)
        self.assertEqual(merged["version"], "2.2.23-tier-2026-11-23")
        self.assertEqual(merged["tierSnapshot"], {"patch": "2.2.23"})
        # Schema v2: the block's row folds into the snapshot row (rates/tier
        # overwrite — the loader already displayed the block's values — and the
        # rank-only fields join), and the published block carries no rows.
        row = merged["heroes"][0]
        fresh_row = fresh["heroes"][0]
        self.assertEqual([r["id"] for r in merged["heroes"]], [1])
        for field in ("winRate", "pickRate", "banRate", "tier", "score", "adjustedScore",
                      "lowSample", "compositeRank", "winRateRank"):
            self.assertEqual(row[field], fresh_row[field], field)
        self.assertNotIn("heroes", merged["rankings"])
        self.assertEqual(merged["rankings"]["schemaVersion"], 2)
        self.assertEqual(merged["rankings"]["version"], fresh["version"])
        # Top-level updated follows the generation date so the app's staleness
        # check treats the regenerated snapshot as the newer source.
        self.assertEqual(merged["updated"], "2026-12-05")
        # The original mapping must not be mutated.
        self.assertEqual(existing["rankings"], {"version": "rone-all-7d-stale"})
        self.assertEqual(existing["heroes"], [{"id": 1, "tier": "T1", "winRate": 0.1}])

    def test_merge_never_moves_updated_backwards(self) -> None:
        rates = (HeroRates(1, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (1,))
        fresh = make_asset(ranked, rates, generated_at=datetime(2026, 12, 5, tzinfo=timezone.utc), source_base="https://arena.fastapicloud.dev")
        existing = {
            "version": "2.2.23-tier-2026-11-23",
            "updated": "2026-12-06",
            "tierSnapshot": {"patch": "2.2.23"},
            "heroes": [{"id": 1, "tier": "T1"}],
        }
        self.assertEqual(merge_ranking_document(existing, fresh)["updated"], "2026-12-06")

    def test_merge_refuses_rankings_for_a_hero_outside_the_snapshot(self) -> None:
        rates = (HeroRates(2, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (2,))
        fresh = make_asset(ranked, rates, generated_at=datetime(2026, 12, 5, tzinfo=timezone.utc), source_base="https://arena.fastapicloud.dev")
        existing = {
            "version": "x",
            "updated": "2026-11-23",
            "tierSnapshot": {},
            "heroes": [{"id": 1, "tier": "T1"}],
        }
        with self.assertRaisesRegex(RankingBuildError, "missing from the tier snapshot"):
            merge_ranking_document(existing, fresh)

    def test_merge_refuses_to_overwrite_a_broken_tier_snapshot(self) -> None:
        rates = (HeroRates(1, 0.5, 0.1, 0.1),)
        ranked = calculate_rankings(rates, (1,))
        fresh = make_asset(ranked, rates, generated_at=datetime(2026, 12, 5, tzinfo=timezone.utc), source_base="https://arena.fastapicloud.dev")
        with self.assertRaisesRegex(RankingBuildError, "missing"):
            merge_ranking_document({"version": "x"}, fresh)
        with self.assertRaisesRegex(RankingBuildError, "non-empty"):
            merge_ranking_document(
                {"version": "x", "updated": "2026-11-23", "tierSnapshot": {}, "heroes": []},
                fresh,
            )


if __name__ == "__main__":
    unittest.main()
