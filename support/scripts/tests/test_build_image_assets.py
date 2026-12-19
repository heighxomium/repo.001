#!/usr/bin/env python3
"""Tests for scripts/datasets/build_image_assets.py (image datasets — canvas §6).

Run: python3 -m unittest scripts.test_build_image_assets
"""
from __future__ import annotations

import base64
import json
import struct
import tempfile
import unittest
from pathlib import Path

from support.scripts.datasets import build_image_assets as images
from support.scripts.datasets.rone_client import RoneError

REPO = Path(__file__).resolve().parents[3]
TEST_API = REPO / "support" / "test" / "api"

# Real 1x1 PNG (RGBA) and a hand-rolled 1x1 VP8L webp header; SVG is the shape
# upstream's icon CDN serves for missing art, which must never enter the bundle.
PNG_1PX = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
)
WEBP_1PX = b"RIFF" + struct.pack("<I", 17) + b"WEBP" + b"VP8L" + struct.pack("<I", 5) + b"\x2f" + struct.pack("<I", 0)
SVG = b'<svg xmlns="http://www.w3.org/2000/svg"/>'
PNG_URL = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Ficon.png"
WEBP_URL = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Ficon2.webp"
SVG_URL = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fmissing.svg"


def transport_serving(mapping):
    def transport(url, timeout):
        if url not in mapping:
            raise RoneError(f"{url}: no fixture")
        return mapping[url]

    return transport


def no_sleep(_seconds):
    return None


class ExtractionFromCapturesTests(unittest.TestCase):
    """The real support/test/api capture set pins the extraction navigation."""

    def test_families_extract_with_stable_identity_keys(self) -> None:
        source = images.CapturedSource(TEST_API)
        targets = images.collect_targets(source, tuple(images.FAMILY_DIRS))
        by_family: dict[str, dict[int, str]] = {}
        for target in targets:
            by_family.setdefault(target.family, {})[target.key] = target.path

        self.assertEqual(by_family["skills"][12670], "icons/skills/12670.webp")
        self.assertEqual(by_family["spells"][20160], "icons/spells/20160.webp")
        self.assertEqual(
            set(by_family["emblems"]),
            {20001, 20003, 20005, 20006, 20007, 20008, 20012},
        )
        self.assertEqual(by_family["emblems"][20005], "icons/emblems/20005.webp")
        self.assertGreater(len(by_family["equipment"]), 170)
        self.assertEqual(len(by_family["items"]), 94)  # every active shop item joins via catalogId
        self.assertGreater(len(by_family["talents"]), 10)
        for family, rows in by_family.items():
            directory = images.FAMILY_DIRS[family]
            for key, path in rows.items():
                self.assertEqual(path, f"{directory}/{key}.webp")

    def test_item_portraits_never_collide_across_academy_and_catalogue_ids(self) -> None:
        # Academy 2008 is Corrosion Scythe (catalogue 1011); catalogue 2008 is Ice Queen Wand
        # (Academy 3104). Keying items/portraits by raw equipid overwrote Ice Queen Wand's art.
        source = images.CapturedSource(TEST_API)
        by_key = {t.key: t.path for t in images.collect_targets(source, ("items",))}
        self.assertEqual(by_key[1011], "items/portraits/1011.webp")
        self.assertEqual(by_key[2008], "items/portraits/2008.webp")  # from Academy 3104 Ice Queen Wand
        equipment_targets = {t.key: t for t in images.collect_targets(source, ("equipment",))}
        item_targets = {t.key: t for t in images.collect_targets(source, ("items",))}
        self.assertEqual(item_targets[1011].source_url, equipment_targets[2008].source_url)
        self.assertEqual(item_targets[2008].source_url, equipment_targets[3104].source_url)
        self.assertNotEqual(item_targets[2008].source_url, equipment_targets[2008].source_url)
        # Floryn's plain-feed-only Lantern of Hope (Academy 10001 -> catalogue 5201) resolves too.
        self.assertEqual(item_targets[5201].source_url, equipment_targets[10001].source_url)
        self.assertEqual(equipment_targets[10001].path, "icons/equipment/10001.webp")

    def test_captured_targets_build_a_verifiable_manifest_offline(self) -> None:
        source = images.CapturedSource(TEST_API)
        targets = images.collect_targets(source, tuple(images.FAMILY_DIRS))
        mapping = {target.source_url: WEBP_1PX for target in targets}
        with tempfile.TemporaryDirectory() as tmp:
            assets = Path(tmp)
            manifest = images.build(
                targets, assets, transport=transport_serving(mapping), sleeper=no_sleep, today="2026-12-06",
            )
            self.assertEqual(images.verify_manifest(assets, manifest), [])
            self.assertEqual(images.manifest_orphans(assets, manifest), [])

    def test_source_urls_are_proxied_http(self) -> None:
        source = images.CapturedSource(TEST_API)
        for target in images.collect_targets(source, ("spells",)):
            self.assertTrue(target.source_url.startswith("https://"))

    def test_stage_selection_extracts_only_that_family(self) -> None:
        source = images.CapturedSource(TEST_API)
        targets = images.collect_targets(source, ("emblems",))
        self.assertTrue(targets)
        self.assertEqual({target.family for target in targets}, {"emblems"})


class SharedFetchTests(unittest.TestCase):
    """`equipment` and `items` project the same `/academy/equipment` response.

    `--stage all` runs both families in one `collect_targets` call, so before the
    memo they asked the API for the same page twice.
    """

    def test_equipment_and_items_share_one_upstream_fetch(self) -> None:
        source = images.CapturedSource(TEST_API)
        calls: list[str] = []
        original = source.equipment

        def counting_equipment():
            calls.append("equipment")
            return original()

        source.equipment = counting_equipment  # type: ignore[method-assign]

        targets = images.collect_targets(source, ("equipment", "items"))

        self.assertEqual(["equipment"], calls)
        self.assertTrue(targets)

    def test_a_single_family_still_fetches_once(self) -> None:
        source = images.CapturedSource(TEST_API)
        calls: list[str] = []
        original = source.equipment

        def counting_equipment():
            calls.append("equipment")
            return original()

        source.equipment = counting_equipment  # type: ignore[method-assign]

        images.collect_targets(source, ("equipment",))

        self.assertEqual(["equipment"], calls)

    def test_unrelated_families_do_not_trigger_equipment(self) -> None:
        source = images.CapturedSource(TEST_API)
        calls: list[str] = []
        original = source.equipment

        def counting_equipment():
            calls.append("equipment")
            return original()

        source.equipment = counting_equipment  # type: ignore[method-assign]

        images.collect_targets(source, ("emblems",))

        self.assertEqual([], calls)


class BuildTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.assets = Path(self._tmp.name)
        self.target = images.IconTarget("skills", 12670, "icons/skills/12670.webp", PNG_URL)

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def test_build_writes_file_and_manifest_entry(self) -> None:
        manifest = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep, today="2026-12-06",
        )
        icon = self.assets / "icons/skills/12670.webp"
        self.assertEqual(icon.read_bytes(), PNG_1PX)
        entry = manifest["families"]["skills"]["icons/skills/12670.webp"]
        self.assertEqual(entry["sha256"], images.sha256_hex(PNG_1PX))
        self.assertEqual(entry["bytes"], len(PNG_1PX))
        self.assertEqual(entry["width"], 1)
        self.assertEqual(entry["height"], 1)
        self.assertEqual(entry["source"], PNG_URL)
        self.assertEqual(entry["fetchedAt"], "2026-12-06")
        self.assertEqual(manifest["updated"], "2026-12-06")
        on_disk = json.loads((self.assets / "icons/manifest.json").read_text())
        self.assertEqual(on_disk["families"]["skills"]["icons/skills/12670.webp"], entry)

    def test_identical_bytes_are_skipped_and_manifest_stays_frozen(self) -> None:
        first = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep, today="2026-12-06",
        )
        second = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep, today="2027-01-01",
        )
        self.assertEqual(first, second)  # content-hash skip: nothing rewritten, no churn
        entry = second["families"]["skills"]["icons/skills/12670.webp"]
        self.assertEqual(entry["fetchedAt"], "2026-12-06")

    def test_bad_magic_is_rejected_and_previous_file_is_untouched(self) -> None:
        icon = self.assets / "icons/skills/12670.webp"
        icon.parent.mkdir(parents=True)
        icon.write_bytes(PNG_1PX)
        manifest = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: SVG}), sleeper=no_sleep, today="2026-12-06",
        )
        self.assertEqual(icon.read_bytes(), PNG_1PX)  # left untouched
        self.assertNotIn("icons/skills/12670.webp", manifest["families"].get("skills", {}))

    def test_failed_download_leaves_previous_generation_intact(self) -> None:
        first = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep, today="2026-12-06",
        )

        def broken(url, timeout):
            raise RoneError(f"{url}: connection reset")

        second = images.build(
            [self.target], self.assets,
            transport=broken, sleeper=no_sleep, today="2026-12-07",
        )
        self.assertEqual(first["families"], second["families"])
        self.assertEqual((self.assets / "icons/skills/12670.webp").read_bytes(), PNG_1PX)

    def test_dry_run_writes_nothing(self) -> None:
        manifest = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep,
            dry_run=True, today="2026-12-06",
        )
        self.assertIn("icons/skills/12670.webp", manifest["families"]["skills"])
        self.assertFalse((self.assets / "icons/skills/12670.webp").exists())
        self.assertFalse(images.manifest_path(self.assets).exists())


class VerifyTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.assets = Path(self._tmp.name)
        self.target = images.IconTarget("skills", 12670, "icons/skills/12670.webp", PNG_URL)
        self.manifest = images.build(
            [self.target], self.assets,
            transport=transport_serving({PNG_URL: PNG_1PX}), sleeper=no_sleep, today="2026-12-06",
        )

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def test_clean_manifest_verifies(self) -> None:
        self.assertEqual(images.verify_manifest(self.assets, self.manifest), [])

    def test_hash_drift_and_missing_files_are_reported(self) -> None:
        icon = self.assets / "icons/skills/12670.webp"
        icon.write_bytes(WEBP_1PX)  # same-length-free tamper
        problems = images.verify_manifest(self.assets, self.manifest)
        self.assertTrue(any("drifted" in problem for problem in problems))
        icon.unlink()
        problems = images.verify_manifest(self.assets, self.manifest)
        self.assertTrue(any("missing on disk" in problem for problem in problems))

    def test_orphan_files_are_reported_per_family(self) -> None:
        stray = self.assets / "icons/skills/9999.webp"
        stray.parent.mkdir(parents=True, exist_ok=True)
        stray.write_bytes(PNG_1PX)
        self.assertEqual(
            images.manifest_orphans(self.assets, self.manifest),
            ["icons/skills/9999.webp"],
        )
        curated = self.assets / "items/portraits/1001.webp"
        curated.parent.mkdir(parents=True, exist_ok=True)
        curated.write_bytes(PNG_1PX)
        self.assertIn("items/portraits/1001.webp", images.manifest_orphans(self.assets, self.manifest))


class ImageFormatTests(unittest.TestCase):
    def test_sniff_accepts_webp_png_jpeg_only(self) -> None:
        self.assertEqual(images.sniff_image(PNG_1PX), "png")
        self.assertEqual(images.sniff_image(WEBP_1PX), "webp")
        self.assertEqual(images.sniff_image(b"\xff\xd8\xff\xe0rest"), "jpeg")
        with self.assertRaises(RoneError):
            images.sniff_image(SVG)
        with self.assertRaises(RoneError):
            images.sniff_image(b"<!DOCTYPE html><html>")

    def test_image_size_reads_png_and_vp8l_headers(self) -> None:
        self.assertEqual(images.image_size(PNG_1PX, "png"), (1, 1))
        self.assertEqual(images.image_size(WEBP_1PX, "webp"), (1, 1))
        self.assertIsNone(images.image_size(b"\xff\xd8\xff\xe0", "jpeg"))


class FetchDisciplineTests(unittest.TestCase):
    """The image task fetches exactly the documented routes — nothing else."""

    def test_live_source_surface_is_the_six_documented_routes(self) -> None:
        seen: list[str] = []
        empty = {
            "code": 0,
            "data": {"records": [{"data": {"hero_id": 7, "hero": {"data": {"name": "Stub"}}}}], "total": 1},
        }

        def fake_fetch(path, params=None, **kwargs):
            seen.append(path)
            return [empty]

        source = images.LiveSource(fetcher=fake_fetch, sleeper=no_sleep)
        self.assertEqual(source.hero_ids(), [7])
        source.hero_detail(7)
        source.spells()
        source.emblems()
        source.roles()
        source.equipment()
        self.assertEqual(
            sorted(set(seen)),
            [
                "/api/academy/emblems",
                "/api/academy/equipment",
                "/api/academy/roles",
                "/api/academy/spells",
                "/api/heroes",
                "/api/heroes/7",
            ],
        )
        self.assertFalse(any("relations" in path or "compatibility" in path for path in seen))

    def test_live_equipment_uses_the_plain_feed_that_publishes_equipicon(self) -> None:
        # `extract_equipment` reads `equipid` + `equipicon`, which only the plain
        # /api/academy/equipment feed publishes (the expanded feed keys stats by
        # equipid and carries no icon). Pointing the source at /expanded made the
        # equipment family silently empty, so pin the route itself.
        seen: list[str] = []
        empty = {
            "code": 0,
            "data": {"records": [{"data": {"hero_id": 7, "hero": {"data": {"name": "Stub"}}}}], "total": 1},
        }

        def fake_fetch(path, params=None, **kwargs):
            seen.append(path)
            return [empty]

        source = images.LiveSource(fetcher=fake_fetch, sleeper=no_sleep)
        source.equipment()
        self.assertEqual(seen, ["/api/academy/equipment"])

    def test_live_equipment_extracts_icons_once_the_plain_feed_is_captured(self) -> None:
        # Offline proof against the committed capture: pointing the equipment family at the
        # plain feed yields real equipicon targets instead of an empty set (per-file download
        # failures still leave files untouched by design — this is the extraction contract).
        source = images.CapturedSource(TEST_API)
        targets = images.collect_targets(source, ("equipment",))
        self.assertGreater(len(targets), 170)
        self.assertTrue(all(t.path.startswith("icons/equipment/") for t in targets))
        self.assertTrue(all(t.source_url.startswith("https://wsrv.nl/") for t in targets))

    def test_live_hero_ids_parse_real_captured_roster(self) -> None:
        # Run #391 regression: /api/heroes publishes `record.data.hero_id`, not `record.data.id`.
        roster = json.loads((TEST_API / "heroes" / "roster.json").read_text(encoding="utf-8"))
        source = images.LiveSource(fetcher=lambda *a, **k: [roster], sleeper=no_sleep)
        self.assertEqual(source.hero_ids(), list(range(1, 134)))


class UrlPolicyTests(unittest.TestCase):
    def test_proxy_urls_request_bounded_square_webp_and_preserve_target(self) -> None:
        normalized = images.normalize_icon_url(PNG_URL, 96)
        self.assertIn("url=https%3A%2F%2Fakmweb.youngjoygame.com%2Ficon.png", normalized)
        self.assertIn("w=96", normalized)
        self.assertIn("h=96", normalized)
        self.assertIn("output=webp", normalized)
        self.assertIn("fit=cover", normalized)
        # Idempotent: re-normalizing an already pinned URL changes nothing.
        self.assertEqual(images.normalize_icon_url(normalized, 96), normalized)

    def test_off_allowlist_http_credential_and_nonstandard_port_urls_are_rejected(self) -> None:
        for bad in (
            "https://evil.example.com/icon.png",
            "http://wsrv.nl/?url=x",
            "https://user:pass@wsrv.nl/?url=x",
            "https://wsrv.nl:8443/?url=x",
        ):
            with self.assertRaises(RoneError, msg=bad):
                images.validated_image_url(bad)
        with self.assertRaises(RoneError):
            images.image_http_get("https://evil.example.com/icon.png")

    def test_redirect_handler_rejects_off_allowlist_targets(self) -> None:
        from urllib.request import Request

        handler = images.AllowlistedImageRedirectHandler()
        request = Request(PNG_URL)
        with self.assertRaises(RoneError):
            handler.redirect_request(request, None, 302, "Found", {}, "https://evil.example.com/x.png")
        redirected = handler.redirect_request(
            request, None, 302, "Found", {}, "https://akmweb.youngjoygame.com/icon.png"
        )
        self.assertIsNotNone(redirected)


if __name__ == "__main__":
    unittest.main()


class ProducerSelfCheckTests(unittest.TestCase):
    """main() must verify its own output instead of leaving it to the post-build gate.

    Regression for Worker (Main) #47693006311: every stage finished, then the
    validator rejected the tree. Failing inside the producer names the bad file and
    the run that caused it.
    """

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="image-selfcheck-")
        self.addCleanup(self.temp.cleanup)
        self.assets = Path(self.temp.name)

    def _manifest(self, families):
        (self.assets / "icons").mkdir(parents=True, exist_ok=True)
        (self.assets / "icons" / "manifest.json").write_text(
            json.dumps({"schemaVersion": 1, "updated": "2026-12-07", "families": families}),
            encoding="utf-8",
        )

    def _stale_skill(self):
        path = self.assets / "icons" / "skills" / "777.webp"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(WEBP_1PX)
        return path

    def test_unclaimed_file_in_a_producer_owned_family_is_hard(self):
        self._manifest({})
        self._stale_skill()
        document = images.load_manifest(images.manifest_path(self.assets))
        orphans = images.manifest_orphans(self.assets, document, families=("skills",))
        hard = [o for o in orphans if not o.startswith("items/")]
        self.assertEqual(hard, ["icons/skills/777.webp"])

    def test_unclaimed_legacy_item_portrait_only_warns(self):
        # items/portraits/ predates the manifest, so the producer must not abort on it.
        self._manifest({})
        portrait = self.assets / "items" / "portraits" / "6001.webp"
        portrait.parent.mkdir(parents=True, exist_ok=True)
        portrait.write_bytes(WEBP_1PX)
        document = images.load_manifest(images.manifest_path(self.assets))
        orphans = images.manifest_orphans(self.assets, document, families=("items",))
        self.assertEqual(orphans, ["items/portraits/6001.webp"])
        self.assertEqual([o for o in orphans if not o.startswith("items/")], [])

    def test_manifest_drift_is_reported_before_validation(self):
        self._manifest({"skills": {"icons/skills/901.webp": {
            "sha256": "0" * 64, "bytes": 1, "source": "https://example.invalid/a.webp",
            "fetchedAt": "2026-12-07",
        }}})
        icon = self.assets / "icons" / "skills" / "901.webp"
        icon.parent.mkdir(parents=True, exist_ok=True)
        icon.write_bytes(WEBP_1PX)
        document = images.load_manifest(images.manifest_path(self.assets))
        problems = images.verify_manifest(self.assets, document)
        self.assertTrue(problems, "a drifted sha256/byte count must be reported")
        self.assertTrue(any("drifted" in p for p in problems))


class WallpaperExtractionTests(unittest.TestCase):
    """Default-skin landscape wallpapers from /api/heroes/{id}/wallpapers."""

    @staticmethod
    def _record(record_id, hero_ids, skin_id, pictures):
        return {
            "id": record_id,
            "data": {
                "channel": [{"key": "wallpapers", "title": "Wallpaper"}],
                "heroid": hero_ids,
                "skinid": skin_id,
                "pictures": pictures,
            },
        }

    def test_normalize_wallpaper_url_preserves_landscape_aspect(self) -> None:
        raw = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fhero.jpg&h=500&fit=cover"
        normalized = images.normalize_wallpaper_url(raw, width_px=960, quality=78)
        self.assertIn("w=960", normalized)
        self.assertIn("output=webp", normalized)
        self.assertIn("q=78", normalized)
        self.assertNotIn("h=", normalized)
        self.assertNotIn("fit=", normalized)

    def test_selects_only_skin00_and_prefers_1920x1080_regardless_of_order(self) -> None:
        url_1080 = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fyss-1080.jpg"
        url_1440 = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fyss-1440.jpg"
        url_skin01 = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fyss-skin01.jpg"
        url_global = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fglobal.jpg"
        page = {
            "data": {
                "records": [
                    self._record(3500261, [1, 2, 30], "/", [{"resolution": "1920x1080", "url": url_global}]),
                    self._record(3305058, [30], "skin01", [{"resolution": "1920x1080", "url": url_skin01}]),
                    # 2560x1440 intentionally placed before 1920x1080 to mimic inconsistent ordering
                    self._record(
                        3305057,
                        [30],
                        "skin00",
                        [
                            {"resolution": "2560x1440", "url": url_1440},
                            {"resolution": "1920x1080", "url": url_1080},
                        ],
                    ),
                ]
            }
        }
        targets = images.extract_wallpapers([page], hero_id=30)
        self.assertEqual(len(targets), 1)
        target = targets[0]
        self.assertEqual(target.family, "wallpapers")
        self.assertEqual(target.key, 30)
        self.assertEqual(target.path, "heroes/wallpapers/30.webp")
        self.assertIn("yss-1080.jpg", target.source_url)
        self.assertIn("w=960", target.source_url)
        self.assertIn("output=webp", target.source_url)

    def test_falls_back_to_2560x1440_and_skips_heroes_without_skin00(self) -> None:
        url_1440 = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fhero-1440.jpg"
        with_1440 = {"data": {"records": [
            self._record(1, [42], "skin00", [{"resolution": "2560x1440", "url": url_1440}]),
        ]}}
        only_skin02 = {"data": {"records": [
            self._record(2, [43], "skin02", [{"resolution": "1920x1080", "url": url_1440}]),
        ]}}
        self.assertEqual(len(images.extract_wallpapers([with_1440], hero_id=42)), 1)
        self.assertIn("hero-1440.jpg", images.extract_wallpapers([with_1440], hero_id=42)[0].source_url)
        self.assertEqual(images.extract_wallpapers([only_skin02], hero_id=43), [])

    def test_collect_targets_skips_failing_hero_wallpaper_without_aborting(self) -> None:
        url_ok = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fok.jpg"

        class StubSource:
            def hero_ids(self):
                return [1, 2]

            def hero_wallpapers(self, hero_id):
                if hero_id == 1:
                    raise RoneError("404 not found")
                return [{"data": {"records": [
                    WallpaperExtractionTests._record(10, [2], "skin00", [{"resolution": "1920x1080", "url": url_ok}]),
                ]}}]

        targets = images.collect_targets(StubSource(), ("wallpapers",))  # type: ignore[arg-type]
        self.assertEqual([t.path for t in targets], ["heroes/wallpapers/2.webp"])

    def test_collect_targets_skips_malformed_or_disallowed_wallpaper_payload(self) -> None:
        url_ok = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fok.jpg"
        url_bad_host = "https://untrusted.example/hero.jpg"

        class StubSource:
            def hero_ids(self):
                return [1, 2, 3]

            def hero_wallpapers(self, hero_id):
                if hero_id == 1:
                    return [{"data": {"records": None}}]
                if hero_id == 2:
                    return [{"data": {"records": [
                        WallpaperExtractionTests._record(
                            20, [2], "skin00", [{"resolution": "1920x1080", "url": url_bad_host}],
                        ),
                    ]}}]
                return [{"data": {"records": [
                    WallpaperExtractionTests._record(30, [3], "skin00", [{"resolution": "1920x1080", "url": url_ok}]),
                ]}}]

        targets = images.collect_targets(StubSource(), ("wallpapers",))  # type: ignore[arg-type]
        self.assertEqual([t.path for t in targets], ["heroes/wallpapers/3.webp"])

    def test_accepts_chinese_default_skin_label_and_zero_padded_single_hero(self) -> None:
        url_133 = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fhirara-default.jpg"
        url_duo = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fduo.jpg"
        page = {
            "data": {
                "records": [
                    self._record(
                        1, [133, 112, 0, 0, 0, 0], "彼良良默认", [{"resolution": "1920x1080", "url": url_duo}],
                    ),
                    self._record(2, [133, 0, 0, 0, 0, 0], "彼良良默认", [{"resolution": "1920x1080", "url": url_133}]),
                    self._record(3, [133], "壁纸1", [{"resolution": "1920x1080", "url": url_duo}]),
                ]
            }
        }
        targets = images.extract_wallpapers([page], hero_id=133)
        self.assertEqual([t.path for t in targets], ["heroes/wallpapers/133.webp"])
        self.assertIn("hirara-default.jpg", targets[0].source_url)

    def test_skips_record_missing_data_wrapper_without_dropping_siblings(self) -> None:
        url_ok = "https://wsrv.nl/?url=https%3A%2F%2Fakmweb.youngjoygame.com%2Fok.jpg"
        page = {
            "data": {
                "records": [
                    {"id": 1, "heroid": [5], "skinid": "skin00", "pictures": []},
                    self._record(2, [5], "skin00", [{"resolution": "1920x1080", "url": url_ok}]),
                ]
            }
        }
        targets = images.extract_wallpapers([page], hero_id=5)
        self.assertEqual([t.path for t in targets], ["heroes/wallpapers/5.webp"])

    def test_live_source_requests_desktop_wallpapers_with_page_size_50(self) -> None:
        calls: list[tuple[str, dict]] = []

        def fake_fetch(path: str, params: dict, *, base_url: str):
            calls.append((path, params))
            return []

        source = images.LiveSource(fetcher=fake_fetch, sleeper=lambda _: None)
        source.hero_wallpapers(133)
        self.assertEqual(calls, [("/api/heroes/133/wallpapers", {"device": "desktop", "size": 50})])

