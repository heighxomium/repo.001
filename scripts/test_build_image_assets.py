"""Tests for scripts/build_image_assets.py (image datasets — canvas §6).

Run: python3 -m unittest scripts.test_build_image_assets
"""
from __future__ import annotations

import base64
import json
import struct
import tempfile
import unittest
from pathlib import Path

from scripts import build_image_assets as images
from scripts.rone_client import RoneError

REPO = Path(__file__).resolve().parents[1]
TEST_API = REPO / "test" / "api"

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
    """The real test/api capture set pins the extraction navigation."""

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
        self.assertGreater(len(by_family["items"]), 100)
        self.assertGreater(len(by_family["talents"]), 10)
        for family, rows in by_family.items():
            directory = images.FAMILY_DIRS[family]
            for key, path in rows.items():
                self.assertEqual(path, f"{directory}/{key}.webp")

    def test_source_urls_are_proxied_http(self) -> None:
        source = images.CapturedSource(TEST_API)
        for target in images.collect_targets(source, ("spells",)):
            self.assertTrue(target.source_url.startswith("https://"))

    def test_stage_selection_extracts_only_that_family(self) -> None:
        source = images.CapturedSource(TEST_API)
        targets = images.collect_targets(source, ("emblems",))
        self.assertTrue(targets)
        self.assertEqual({target.family for target in targets}, {"emblems"})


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
        empty = {"code": 0, "data": {"records": [{"data": {"id": 7}}], "total": 1}}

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
                "/api/academy/equipment/expanded",
                "/api/academy/roles",
                "/api/academy/spells",
                "/api/heroes",
                "/api/heroes/7",
            ],
        )
        self.assertFalse(any("relations" in path or "compatibility" in path for path in seen))


if __name__ == "__main__":
    unittest.main()
