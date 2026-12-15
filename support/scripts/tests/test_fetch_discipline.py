#!/usr/bin/env python3
"""Fetch-discipline rules (support/docs/main/pipeline.md §6).

The producers must fetch neither `/relations` (the roster's `relation` block is
byte-identical — verified in the `test/` study) nor `/compatibility` (an alias
of `/stats`). This pins both the exact fetch surface and the forbidden
fragments so a future endpoint list cannot regress silently. The study crawl
(`fetch_api_testdata.py`) keeps `relations` deliberately — it is what proved the
duplication — so it is not covered here.

Run: python3 -m unittest scripts.test_fetch_discipline
"""
from __future__ import annotations

import unittest

from support.scripts.datasets import build_academy_assets, build_hero_enrichment, build_hero_rankings

FORBIDDEN = ("relations", "compatibility")

EMPTY_PAGE = ({"code": 0, "data": {"records": [], "total": 0}},)


class EnrichmentFetchDisciplineTests(unittest.TestCase):
    def test_source_methods_are_the_documented_five_plus_collections(self) -> None:
        seen: list[str] = []

        def fake_fetch(path, params=None, **kwargs):
            seen.append(path)
            return EMPTY_PAGE

        source = build_hero_enrichment.LiveSource(sleeper=lambda _seconds: None)
        original = build_hero_enrichment.fetch_pages
        build_hero_enrichment.fetch_pages = fake_fetch
        try:
            source.hero_detail(126)
            source.hero_skill_combos(126)
            source.hero_stats(126)
            source.hero_counters(126)
            source.hero_trends(126)
            source.positions()
            source.heroes()
        finally:
            build_hero_enrichment.fetch_pages = original
        self.assertEqual(seen, [
            "/api/heroes/126",
            "/api/heroes/126/skill-combos",
            "/api/heroes/126/stats",
            "/api/heroes/126/counters",
            "/api/heroes/126/trends",
            "/api/heroes/positions",
            "/api/heroes",
        ])

    def test_no_enrichment_path_contains_a_forbidden_endpoint(self) -> None:
        seen: list[str] = []

        def fake_fetch(path, params=None, **kwargs):
            seen.append(path)
            return EMPTY_PAGE

        source = build_hero_enrichment.LiveSource(sleeper=lambda _seconds: None)
        original = build_hero_enrichment.fetch_pages
        build_hero_enrichment.fetch_pages = fake_fetch
        try:
            source.hero_detail(126)
            source.hero_skill_combos(126)
            source.hero_stats(126)
            source.hero_counters(126)
            source.hero_trends(126)
            source.positions()
            source.heroes()
        finally:
            build_hero_enrichment.fetch_pages = original
        for path in seen:
            for fragment in FORBIDDEN:
                self.assertNotIn(fragment, path, path)


class AcademyFetchDisciplineTests(unittest.TestCase):
    def test_source_methods_are_the_documented_collections_plus_hero_group(self) -> None:
        seen: list[str] = []

        def fake_fetcher(path, params=None, **kwargs):
            seen.append(path)
            return EMPTY_PAGE

        source = build_academy_assets.LiveSource(fetcher=fake_fetcher, sleeper=lambda _seconds: None)
        source.spells()
        source.emblems()
        source.roles()
        source.meta_version()
        source.equipment()
        source.equipment_expanded()
        source.hero_catalog()
        source.hero_lane(126)
        source.hero_builds(126, "jungle")
        source.hero_timeline(126, "jungle")
        self.assertEqual(seen, [
            "/api/academy/spells",
            "/api/academy/emblems",
            "/api/academy/roles",
            "/api/academy/meta/version",
            "/api/academy/equipment",
            "/api/academy/equipment/expanded",
            "/api/academy/heroes/catalog",
            "/api/academy/heroes/126/lane",
            "/api/academy/heroes/126/builds",
            "/api/academy/heroes/126/win-rate/timeline",
        ])

    def test_no_academy_path_contains_a_forbidden_endpoint(self) -> None:
        seen: list[str] = []

        def fake_fetcher(path, params=None, **kwargs):
            seen.append(path)
            return EMPTY_PAGE

        source = build_academy_assets.LiveSource(fetcher=fake_fetcher, sleeper=lambda _seconds: None)
        source.spells()
        source.emblems()
        source.roles()
        source.meta_version()
        source.equipment()
        source.equipment_expanded()
        source.hero_catalog()
        source.hero_lane(126)
        source.hero_builds(126, "jungle")
        source.hero_timeline(126, "jungle")
        for path in seen:
            for fragment in FORBIDDEN:
                self.assertNotIn(fragment, path, path)


class RankingsFetchDisciplineTests(unittest.TestCase):
    def test_rank_slice_hits_only_the_rank_endpoint(self) -> None:
        seen: list[str] = []

        def boom(url, *args, **kwargs):
            seen.append(url)
            raise RuntimeError("stop after recording")

        with self.assertRaisesRegex(RuntimeError, "stop after recording"):
            build_hero_rankings.fetch_rone_pages(transport=boom, sleeper=lambda _seconds: None)
        self.assertTrue(seen)
        self.assertIn("/api/heroes/rank", seen[0])
        for url in seen:
            for fragment in FORBIDDEN:
                self.assertNotIn(fragment, url, url)


if __name__ == "__main__":
    unittest.main()
