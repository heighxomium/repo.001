#!/usr/bin/env python3
"""Offline tests for the public ``releases/latest`` mirror.

The mirror is destructive by design (it empties the directory before copying), so
these tests care most about the two ways that can go wrong: deleting a set that a
failed run then fails to replace, and leaving a previous version's binaries behind.
"""
from __future__ import annotations

import json
import sys
import tempfile
import unittest
from pathlib import Path

if str(Path(__file__).resolve().parents[2]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from scripts.mirror_release_assets import (
    ReleaseMirrorError,
    build_manifest,
    mirror_release,
)


class MirrorHarness(unittest.TestCase):
    def setUp(self) -> None:
        self.temp_dir = tempfile.TemporaryDirectory(prefix="mirror-release-")
        self.addCleanup(self.temp_dir.cleanup)
        root = Path(self.temp_dir.name)
        self.source = root / "build" / "outputs"
        self.repo = root / "cdn"
        self.latest = self.repo / "releases" / "latest"
        self.source.mkdir(parents=True)
        self.repo.mkdir(parents=True)

    def write_asset(self, name: str, payload: bytes = b"binary") -> Path:
        path = self.source / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(payload)
        return path

    def mirror(self, version: str = "v.2026.1207.42.1", **kwargs) -> object:
        return mirror_release(self.source, self.repo, version=version, **kwargs)


class FirstMirrorTests(MirrorHarness):
    def test_copies_apk_and_aab_and_writes_a_manifest(self) -> None:
        self.write_asset("app-release.apk", b"apk")
        self.write_asset("app-release.aab", b"aab")

        report = self.mirror(commit="deadbeef")

        names = sorted(p.name for p in self.latest.iterdir())
        self.assertEqual(names, ["app-release.aab", "app-release.apk", "manifest.json"])
        self.assertEqual(report.files, ("app-release.aab", "app-release.apk"))
        manifest = json.loads((self.latest / "manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["version"], "v.2026.1207.42.1")
        self.assertEqual(manifest["commit"], "deadbeef")
        self.assertEqual(sorted(f["name"] for f in manifest["files"]),
                         ["app-release.aab", "app-release.apk"])

    def test_ignores_non_release_files_in_the_source(self) -> None:
        self.write_asset("app-release.apk")
        self.write_asset("notes.txt", b"ignore me")
        self.write_asset("report.json", b"{}")

        report = self.mirror()

        self.assertEqual(report.files, ("app-release.apk",))
        self.assertNotIn("notes.txt", sorted(p.name for p in self.latest.iterdir()))


class ReMirrorTests(MirrorHarness):
    """The user's core requirement: re-mirroring must not accumulate old packages."""

    def test_second_run_removes_the_previous_version(self) -> None:
        self.write_asset("app-release.apk", b"v1-apk")
        self.write_asset("app-release.aab", b"v1-aab")
        self.mirror("v.1")

        self.source.joinpath("app-release.apk").write_bytes(b"v2-apk")
        self.source.joinpath("app-release.aab").unlink()  # this release ships no AAB
        report = self.mirror("v.2")

        self.assertIn("app-release.aab", report.removed)
        names = sorted(p.name for p in self.latest.iterdir())
        self.assertEqual(names, ["app-release.apk", "manifest.json"])
        manifest = json.loads((self.latest / "manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["version"], "v.2")
        self.assertEqual([f["name"] for f in manifest["files"]], ["app-release.apk"])

    def test_stale_manifest_is_replaced_not_merged(self) -> None:
        self.write_asset("app-release.apk", b"apk")
        self.latest.mkdir(parents=True)
        (self.latest / "manifest.json").write_text(
            json.dumps({"version": "ancient", "files": []}), encoding="utf-8"
        )

        self.mirror("v.3")

        manifest = json.loads((self.latest / "manifest.json").read_text(encoding="utf-8"))
        self.assertEqual(manifest["version"], "v.3")


class RefusalTests(MirrorHarness):
    def test_empty_source_errors_and_leaves_the_published_set_untouched(self) -> None:
        self.latest.mkdir(parents=True)
        published = self.latest / "app-release.apk"
        published.write_bytes(b"still-good")
        self.source.joinpath("notes.txt").write_bytes(b"not an apk")

        with self.assertRaises(ReleaseMirrorError):
            self.mirror()

        self.assertTrue(published.is_file(), "a failed mirror must not wipe the live release")
        self.assertEqual(published.read_bytes(), b"still-good")

    def test_prefix_escaping_the_repo_is_refused(self) -> None:
        self.write_asset("app-release.apk")

        for prefix in ("../elsewhere", "releases/../../outside", ""):
            with self.assertRaises(ReleaseMirrorError):
                self.mirror(prefix=prefix)

    def test_missing_source_directory_is_refused(self) -> None:
        self.source.rmdir()

        with self.assertRaises(ReleaseMirrorError):
            self.mirror()

    def test_duplicate_file_names_are_refused(self) -> None:
        self.write_asset("a/app-release.apk", b"one")
        self.write_asset("b/app-release.apk", b"two")

        with self.assertRaises(ReleaseMirrorError):
            self.mirror()


class DryRunTests(MirrorHarness):
    def test_dry_run_reports_but_writes_nothing(self) -> None:
        self.latest.mkdir(parents=True)
        published = self.latest / "old.apk"
        published.write_bytes(b"old")
        self.write_asset("app-release.apk")

        report = self.mirror(dry_run=True)

        self.assertEqual(published.read_bytes(), b"old")
        self.assertNotIn("manifest.json", [p.name for p in self.latest.iterdir()])
        self.assertTrue(report.dry_run)
        self.assertEqual(report.removed, ("old.apk",))


class ManifestTests(MirrorHarness):
    def test_manifest_is_deterministic_for_identical_inputs(self) -> None:
        self.write_asset("app-release.apk", b"apk")

        first = self.mirror("v.9")
        one = (self.latest / "manifest.json").read_bytes()
        second = self.mirror("v.9")
        two = (self.latest / "manifest.json").read_bytes()

        self.assertEqual(one, two)
        self.assertEqual(first.total_bytes, second.total_bytes)

    def test_manifest_hashes_match_the_copied_bytes(self) -> None:
        self.write_asset("app-release.apk", b"apk-bytes")

        self.mirror()

        manifest = json.loads((self.latest / "manifest.json").read_text(encoding="utf-8"))
        entry = next(f for f in manifest["files"] if f["name"] == "app-release.apk")
        import hashlib
        self.assertEqual(entry["sha256"], hashlib.sha256(b"apk-bytes").hexdigest())
        self.assertEqual(entry["bytes"], len(b"apk-bytes"))

    def test_build_manifest_rejects_an_empty_version(self) -> None:
        with self.assertRaises(ReleaseMirrorError):
            build_manifest("", {"a.apk": self.write_asset("a.apk")},
                           published_at="", commit="")


class ReleaseWorkflowContractTests(unittest.TestCase):
    """Keep release.yml honest about where publishing and mirroring happen.

    These are string assertions on purpose: the failure this guards against (a release
    path quietly re-growing an artifact dependency that a full private-repo quota can
    break) produces a workflow that still parses, so only the shape can be asserted.
    """

    WORKFLOW = Path(__file__).resolve().parents[2] / ".github" / "workflows" / "release.yml"

    def setUp(self) -> None:
        self.text = self.WORKFLOW.read_text(encoding="utf-8")

    def test_publishing_needs_no_artifact_hop(self) -> None:
        self.assertNotIn("download-artifact", self.text)
        self.assertNotIn("publish-release:", self.text)
        self.assertIn("gh release create", self.text)

    def test_release_binaries_are_not_required_from_artifact_storage(self) -> None:
        # The release step must gather its files from the build outputs of this same job.
        start = self.text.index("- name: Create the GitHub release")
        step = self.text[start : self.text.index("gh release create", start) + 400]
        self.assertIn("app/build/outputs/apk/release", step)
        self.assertIn("app/build/outputs/bundle/release", step)
        self.assertNotIn("release-assets", step)

    def test_build_release_may_write_contents(self) -> None:
        job = self.text[self.text.index("\n  build-release:\n") :]
        head = job[: job.index("\n    steps:\n")]
        self.assertIn("contents: write", head)

    def test_artifact_upload_is_gated_to_artifact_mode(self) -> None:
        # release_mode replaced the upload_release boolean: the two destinations are
        # mutually exclusive, so the artifact step must not run when publishing.
        marker = "- name: Upload release APK & AAB artifacts"
        start = self.text.index(marker)
        step = self.text[start : self.text.index("uses: actions/upload-artifact", start)]
        self.assertIn("inputs.release_mode == 'artifact'", step)
        self.assertNotIn("continue-on-error: true", step)
        # Measure to the next step, not a guessed offset: the comment block grows.
        end = self.text.index("\n      - name:", start)
        self.assertIn("retention-days: 7", self.text[start:end])

    def test_publish_and_mirror_steps_are_gated_to_publish_mode(self) -> None:
        # Scope to build-release: sync_cdn has steps with identical names.
        job = self.text[self.text.index("\n  build-release:\n") :]
        for name in (
            "Create the GitHub release",
            "Require CDN_SYNC_TOKEN secret",
            "Check out public CDN repository",
            "Mirror release binaries into releases/latest",
            "Commit and push releases/latest",
        ):
            start = job.index(f"- name: {name}")
            step = job[start : start + 1200]
            self.assertIn(
                "inputs.release_mode == 'publish release'",
                step,
                f"{name} must only run in publish mode",
            )

    def test_release_mode_input_contract(self) -> None:
        start = self.text.index("      release_mode:")
        block = self.text[start : self.text.index("\npermissions:", start)]
        self.assertIn("type: choice", block)
        self.assertIn("default: artifact", block)
        self.assertIn("description: 'Release as'", block)
        # Order matters: the choice sits directly after build_release.
        self.assertIn("build_release:", self.text)
        self.assertLess(
            self.text.index("      build_release:"), start
        )
        # Options exactly, in order.
        options = [line.strip("- ") for line in block.splitlines() if line.strip().startswith("- ")]
        self.assertEqual(options, ["artifact", "publish release"])

    def test_upload_release_input_is_gone_everywhere(self) -> None:
        # Task contract: no upload_release input and no reference to one.
        self.assertNotIn("upload_release", self.text)
        self.assertNotIn("github.event.inputs", self.text)

    def test_mirror_targets_public_cdn_releases_latest(self) -> None:
        self.assertIn("releases/latest", self.text)
        self.assertIn("mirror_release_assets.py", self.text)
        self.assertIn("repository: heighxomium/repo.cdn", self.text)
        self.assertIn("CDN_SYNC_TOKEN: ${{ secrets.CDN_SYNC_TOKEN }}", self.text)


if __name__ == "__main__":
    unittest.main()
