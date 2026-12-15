#!/usr/bin/env python3
"""Offline unit and cross-layer contract tests for scripts/delivery/sync_cdn_assets.py."""
from __future__ import annotations

import contextlib
import io
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP_SOURCES = ROOT / "app/src/main"
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from support.scripts.delivery.sync_cdn_assets import (
    DEFAULT_PREFIX,
    DEFAULT_REPO_NAME,
    DEFAULT_REPO_OWNER,
    DEFAULT_REPO_REF,
    DEFAULT_SOURCE,
    DEFAULT_TARGET,
    CdnSyncError,
    build_commit_message,
    sync_json_assets,
    validate_prefix,
)
from support.scripts.delivery.sync_cdn_assets import run as cdn_run

DATASET_STORE_KT = ROOT / "app" / "src" / "main" / "java" / "com" / "mlbb" / "plus" / "ui" / "model" / "DatasetStore.kt"
RELEASE_WORKFLOW = ROOT / ".github" / "workflows" / "release.yml"


def _write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


class SyncCdnAssetsTests(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory(prefix="sync-cdn-")
        self.addCleanup(self._tmp.cleanup)
        base = Path(self._tmp.name)
        self.source = base / "assets"
        self.cdn = base / "repo.cdn"
        self.source.mkdir()
        self.cdn.mkdir()
        _write_text(self.cdn / "readme.md", "# cdn\n")
        _write_text(self.cdn / "repo.001" / ".gitkeep", "\n")
        _write_text(self.cdn / "other.repo" / "datasets" / "keep.json", '{"keep": true}\n')

    def _seed_sample_source(self) -> None:
        _write_text(self.source / "catalog" / "heroes.json", '{"version": "2.2.23", "heroes": []}\n')
        _write_text(self.source / "patches" / "latest.json", '{"version": "2.2.23"}\n')
        _write_text(self.source / "guides" / "roam" / "meta.json", '{"meta": {"patch": "2.2.23"}}\n')
        (self.source / "heroes" / "portraits").mkdir(parents=True, exist_ok=True)
        (self.source / "heroes" / "portraits" / "1.webp").write_bytes(b"RIFF\x00\x00\x00\x00WEBP")
        _write_text(self.source / ".hidden.json", '{"skip": true}\n')
        _write_text(self.source / ".secret" / "data.json", '{"skip": true}\n')

    def test_copies_only_non_hidden_json_and_preserves_outside_files(self) -> None:
        self._seed_sample_source()

        report = sync_json_assets(self.source, self.cdn)

        self.assertTrue(report.has_changes)
        self.assertEqual(report.prefix, "repo.001/datasets")
        self.assertEqual(report.total_source, 3)
        self.assertEqual(
            report.added,
            ("catalog/heroes.json", "guides/roam/meta.json", "patches/latest.json"),
        )
        self.assertEqual(report.updated, ())
        self.assertEqual(report.unchanged, ())
        self.assertEqual(report.removed, ())

        target = self.cdn / "repo.001" / "datasets"
        self.assertEqual(
            (target / "catalog" / "heroes.json").read_bytes(),
            (self.source / "catalog" / "heroes.json").read_bytes(),
        )
        self.assertFalse((target / "heroes" / "portraits" / "1.webp").exists())
        self.assertFalse((target / ".hidden.json").exists())
        self.assertFalse((target / ".secret" / "data.json").exists())

        # Untouched files outside repo.001/datasets
        self.assertEqual((self.cdn / "readme.md").read_text(encoding="utf-8"), "# cdn\n")
        self.assertTrue((self.cdn / "repo.001" / ".gitkeep").is_file())
        self.assertEqual(
            (self.cdn / "other.repo" / "datasets" / "keep.json").read_text(encoding="utf-8"),
            '{"keep": true}\n',
        )

    def test_rerun_is_idempotent_and_updates_and_prunes_stale_files(self) -> None:
        self._seed_sample_source()
        sync_json_assets(self.source, self.cdn)

        second = sync_json_assets(self.source, self.cdn)
        self.assertFalse(second.has_changes)
        self.assertEqual(len(second.unchanged), 3)

        # Modify one source JSON, inject a stale JSON and non-JSON in nested dirs.
        _write_text(self.source / "patches" / "latest.json", '{"version": "2.2.24"}\n')
        stale_json = self.cdn / "repo.001" / "datasets" / "guides" / "old" / "profile.json"
        stale_webp = self.cdn / "repo.001" / "datasets" / "heroes" / "portraits" / "old.webp"
        _write_text(stale_json, '{"stale": true}\n')
        stale_webp.parent.mkdir(parents=True, exist_ok=True)
        stale_webp.write_bytes(b"stale")

        third = sync_json_assets(self.source, self.cdn)
        self.assertTrue(third.has_changes)
        self.assertEqual(third.added, ())
        self.assertEqual(third.updated, ("patches/latest.json",))
        self.assertEqual(
            third.removed,
            ("guides/old/profile.json", "heroes/portraits/old.webp"),
        )
        self.assertFalse(stale_json.exists())
        self.assertFalse(stale_json.parent.exists())
        self.assertFalse((self.cdn / "repo.001" / "datasets" / "heroes").exists())
        self.assertEqual(
            json.loads((self.cdn / "repo.001" / "datasets" / "patches" / "latest.json").read_text(encoding="utf-8")),
            {"version": "2.2.24"},
        )
        # Ensure atomic writes leave no temporary files behind.
        leftover_temps = list((self.cdn / "repo.001" / "datasets").rglob("*.tmp"))
        self.assertEqual(leftover_temps, [])

    def test_dry_run_makes_no_filesystem_changes(self) -> None:
        self._seed_sample_source()
        report = sync_json_assets(self.source, self.cdn, dry_run=True)

        self.assertTrue(report.dry_run)
        self.assertTrue(report.has_changes)
        self.assertEqual(len(report.added), 3)
        self.assertFalse((self.cdn / "repo.001" / "datasets").exists())

    def test_rejects_unsafe_prefixes(self) -> None:
        bad_prefixes = [
            "",
            ".",
            "..",
            "/",
            "/repo.001/datasets",
            "repo.001/datasets/",
            "repo.001/../other",
            "repo.001//datasets",
            "repo.001\\datasets",
            ".git/hooks",
            "repo.001/.hidden",
            "C:repo.001/datasets",
        ]
        for candidate in bad_prefixes:
            with self.subTest(prefix=candidate), self.assertRaises(CdnSyncError):
                validate_prefix(candidate)

    def test_rejects_symlink_in_source_and_target(self) -> None:
        self._seed_sample_source()
        outside = Path(self._tmp.name) / "outside.json"
        _write_text(outside, '{"secret": true}\n')
        os.symlink(outside, self.source / "leak.json")

        with self.assertRaises(CdnSyncError):
            sync_json_assets(self.source, self.cdn)
        self.assertFalse((self.cdn / "repo.001" / "datasets").exists())

        (self.source / "leak.json").unlink()
        outside_dir = Path(self._tmp.name) / "outside_dir"
        outside_dir.mkdir()
        os.symlink(outside_dir, self.cdn / "repo.001" / "datasets")
        with self.assertRaises(CdnSyncError):
            sync_json_assets(self.source, self.cdn)

    def test_fails_closed_without_writing_on_invalid_json(self) -> None:
        self._seed_sample_source()
        sync_json_assets(self.source, self.cdn)
        original = (self.cdn / "repo.001" / "datasets" / "patches" / "latest.json").read_bytes()

        cases = {
            "malformed": "{not json",
            "non_finite": '{"rate": NaN}',
            "duplicate_key": '{"a": 1, "a": 2}',
            "non_object": '[{"id": 1}]',
        }
        for name, payload in cases.items():
            with self.subTest(case=name):
                _write_text(self.source / "patches" / "latest.json", '{"version": "9.9.9"}\n')
                _write_text(self.source / "catalog" / "broken.json", payload)
                with self.assertRaises(CdnSyncError):
                    sync_json_assets(self.source, self.cdn)
                self.assertEqual(
                    (self.cdn / "repo.001" / "datasets" / "patches" / "latest.json").read_bytes(),
                    original,
                )
                self.assertFalse((self.cdn / "repo.001" / "datasets" / "catalog" / "broken.json").exists())

    def test_rejects_empty_source_and_overlapping_dirs(self) -> None:
        with self.assertRaises(CdnSyncError):
            sync_json_assets(self.source, self.cdn)

        self._seed_sample_source()
        with self.assertRaises(CdnSyncError):
            sync_json_assets(self.cdn, self.cdn, prefix="repo.001/datasets")

    def test_commit_message_formats_bare_patch_and_falls_back(self) -> None:
        self.assertEqual(build_commit_message(self.source), "Sync MLBB Plus JSON datasets")

        _write_text(self.source / "patches" / "latest.json", '{"version": "2.2.23-hotfix-2026-12-05"}\n')
        self.assertEqual(build_commit_message(self.source), "Sync MLBB Plus JSON datasets (patch 2.2.23)")

        _write_text(self.source / "patches" / "latest.json", '{"version": "2.2.23\\nInjected: header"}\n')
        self.assertEqual(build_commit_message(self.source), "Sync MLBB Plus JSON datasets")

    def test_run_syncs_and_prints_the_commit_message(self) -> None:
        self._seed_sample_source()
        stdout = io.StringIO()
        with (
            self.assertLogs("support.scripts.delivery.sync_cdn_assets", level="INFO") as logs,
            contextlib.redirect_stdout(stdout),
        ):
            code = cdn_run(source=self.source, target_repo=self.cdn, print_commit_message=True)
        self.assertEqual(code, 0)
        self.assertEqual(stdout.getvalue(), "Sync MLBB Plus JSON datasets (patch 2.2.23)\n")
        self.assertTrue(any("Synced 3 JSON files" in line for line in logs.output))

        with self.assertLogs("support.scripts.delivery.sync_cdn_assets", level="ERROR") as err_logs:
            bad_code = cdn_run(source=self.source, target_repo=self.cdn, prefix="../escape")
        self.assertEqual(bad_code, 1)
        self.assertTrue(any("invalid path segment" in line for line in err_logs.output))


class CrossLayerContractTests(unittest.TestCase):
    """The Kotlin client must not contain a public dataset path any more.

    The private dataset refactor
    (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract §8.4) removed every
    unauthenticated download route from the app: no jsDelivr CDN URL, no GitHub raw URL, no
    commit-ref lookup.

    The public mirror itself was then retired (owner's decision, 2026-12-14): no workflow checks the
    CDN repository out, holds `CDN_SYNC_TOKEN`, or invokes `sync_cdn_assets.py`. The script stays as
    a library — its unit tests above still pin the copy/prune rules — but the workflow half of the
    contract is now an absence, asserted below, so the mirror cannot come back by a quiet edit to a
    workflow file.

    This test used to assert the opposite (that DatasetStore.kt contained OWNER/REPOSITORY/REF/
    ASSET_PREFIX and the jsDelivr prefix template) because the client fetched from the CDN. That
    assertion is now inverted rather than deleted: it is the guard that stops a future change from
    quietly reintroducing a public path to protected data.
    """

    #: Strings that would mean the client can fetch dataset bytes without authentication.
    FORBIDDEN_IN_CLIENT = (
        "cdn.jsdelivr.net",
        "raw.githubusercontent.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "supabase.co/storage/v1",
        "/storage/v1/object/sign",
    )

    def test_the_client_has_no_public_dataset_download_route(self) -> None:
        kt_source = DATASET_STORE_KT.read_text(encoding="utf-8")
        for forbidden in self.FORBIDDEN_IN_CLIENT:
            self.assertNotIn(
                forbidden,
                kt_source,
                f"DatasetStore.kt must not contain a public download route ({forbidden})",
            )

    def test_no_client_source_contains_a_public_dataset_route(self) -> None:
        offenders: list[str] = []
        for source in sorted(APP_SOURCES.rglob("*.kt")):
            text = source.read_text(encoding="utf-8")
            for forbidden in self.FORBIDDEN_IN_CLIENT:
                if forbidden in text:
                    offenders.append(f"{source.relative_to(ROOT)}: {forbidden}")
        self.assertEqual(
            offenders,
            [],
            "the shipping client must not reach dataset bytes without authentication: "
            + ", ".join(offenders),
        )

    def test_no_workflow_publishes_the_public_mirror_any_more(self) -> None:
        # Retired on 2026-12-14 by the owner: the app never read the mirror, and the only dataset
        # publication path is the authenticated private server. Inverted from the old assertion
        # that release.yml owned the mirror coordinates, so a future change that starts mirroring
        # again fails here instead of shipping quietly.
        for workflow in sorted(RELEASE_WORKFLOW.parent.glob("*.yml")):
            text = workflow.read_text(encoding="utf-8")
            with self.subTest(workflow=workflow.name):
                self.assertNotIn("support.scripts.delivery.sync_cdn_assets", text)
                self.assertNotIn(f"repository: {DEFAULT_REPO_OWNER}/{DEFAULT_REPO_NAME}", text)
                self.assertNotIn("CDN_SYNC_TOKEN", text)

        # The script keeps its own defaults — they describe where the historical mirror published,
        # and its unit tests above use them — but nothing invokes it from CI.
        self.assertEqual(DEFAULT_TARGET.name, "cdn")
        self.assertEqual(DEFAULT_TARGET.parent.name, "repo.001")
        self.assertEqual(DEFAULT_PREFIX, "repo.001/datasets")
        self.assertEqual(DEFAULT_REPO_NAME, "repo.cdn")
        self.assertEqual(DEFAULT_REPO_REF, "main")
        self.assertTrue(build_commit_message(DEFAULT_SOURCE).startswith("Sync MLBB Plus JSON datasets (patch "))

    def test_the_private_delivery_function_is_the_only_dataset_endpoint(self) -> None:
        # One endpoint, one contract: every dataset request goes through the authenticated
        # function, so a second client-side URL would be a second authorization story.
        kt_source = DATASET_STORE_KT.read_text(encoding="utf-8")
        self.assertNotIn("fun rawUrl", kt_source)
        self.assertNotIn("fun commitRefUrl", kt_source)
        self.assertNotIn("fun githubRawUrl", kt_source)

    def test_real_bundled_assets_mirror_only_json_files(self) -> None:
        with tempfile.TemporaryDirectory(prefix="sync-cdn-real-") as tmp:
            cdn_root = Path(tmp) / "repo.cdn"
            cdn_root.mkdir()
            _write_text(cdn_root / "readme.md", "\n")
            _write_text(cdn_root / "repo.001" / ".gitkeep", "\n")

            # Snapshot of every bundled *.json. 71 -> 74 when the Academy datasets
            # (academy/reference.json, academy/equipment.json, heroes/academy.json)
            # were added; 74 -> 75 when the image stage first succeeded and shipped
            # icons/manifest.json. Bump deliberately when a dataset is added; a
            # *removal* also needs the DatasetStore.kt manifest and validate_assets.py
            # updated in the same change.
            bundled_json = len(list(DEFAULT_SOURCE.rglob("*.json")))
            self.assertEqual(bundled_json, 75)
            report = sync_json_assets(DEFAULT_SOURCE, cdn_root)
            self.assertEqual(report.total_source, bundled_json)
            self.assertEqual(len(report.added), bundled_json)
            self.assertEqual(list((cdn_root / DEFAULT_PREFIX).rglob("*.webp")), [])
            self.assertEqual(len(list((cdn_root / DEFAULT_PREFIX).rglob("*.json"))), bundled_json)
            self.assertTrue((cdn_root / "repo.001" / ".gitkeep").is_file())
            self.assertRegex(
                build_commit_message(DEFAULT_SOURCE),
                r"^Sync MLBB Plus JSON datasets \(patch [0-9]+(?:\.[0-9]+)*[A-Za-z0-9]*\)$",
            )


if __name__ == "__main__":
    unittest.main()
