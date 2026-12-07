#!/usr/bin/env python3
"""Offline tests for the public ``releases/latest/repo.001`` mirror.

The mirror is destructive by design (it empties the directory before copying), so
these tests care most about the two ways that can go wrong: deleting a set that a
failed run then fails to replace, and leaving a previous version's APK behind.

They also pin the *scope* of what is published: only the APK and ``release-notes.md``.
The AAB is a store package and belongs on the ``repo.001`` release page alone, so a
regression that starts copying it here must fail a test rather than ship quietly.
"""
from __future__ import annotations

import hashlib
import sys
import tempfile
import unittest
from pathlib import Path

if str(Path(__file__).resolve().parents[2]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from scripts.mirror_release_assets import (
    RELEASE_NOTES_NAME,
    ReleaseMirrorError,
    build_release_notes,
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
        self.project = self.latest / "repo.001"
        self.source.mkdir(parents=True)
        self.repo.mkdir(parents=True)

    def write_asset(self, name: str, payload: bytes = b"binary") -> Path:
        path = self.source / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(payload)
        return path

    def mirror(self, version: str = "v.2026.1207.42.1", **kwargs) -> object:
        return mirror_release(self.source, self.repo, version=version, **kwargs)

    def names(self, directory: Path | None = None) -> list[str]:
        directory = directory or self.project
        return sorted(p.name for p in directory.iterdir())


class FirstMirrorTests(MirrorHarness):
    def test_publishes_only_the_apk_and_release_notes(self) -> None:
        self.write_asset("app-release.apk", b"apk")
        self.write_asset("app-release.aab", b"aab")

        report = self.mirror(commit="deadbeef")

        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])
        self.assertEqual(report.files, ("app-release.apk", RELEASE_NOTES_NAME))

    def test_the_aab_is_never_mirrored(self) -> None:
        self.write_asset("app-release.apk")
        self.write_asset("app-release.aab")

        self.mirror()

        everything = sorted(p.name for p in (self.repo).rglob("*") if p.is_file())
        self.assertNotIn("app-release.aab", everything)

    def test_lands_in_releases_latest_repo_001(self) -> None:
        self.write_asset("app-release.apk")

        self.mirror()

        self.assertTrue(self.project.is_dir())
        self.assertEqual(self.project.parent.name, "latest")
        self.assertEqual(self.project.parent.parent.name, "releases")

    def test_ignores_non_release_files_in_the_source(self) -> None:
        self.write_asset("app-release.apk")
        self.write_asset("notes.txt", b"ignore me")
        self.write_asset("report.json", b"{}")

        self.mirror()

        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])


class ReMirrorTests(MirrorHarness):
    """The core requirement: re-mirroring must not accumulate old packages."""

    def test_second_run_removes_the_previous_version(self) -> None:
        self.write_asset("app-release.apk", b"v1-apk")
        self.mirror("v.1")
        self.source.joinpath("app-release.apk").write_bytes(b"v2-apk")

        report = self.mirror("v.2")

        self.assertIn("app-release.apk", report.removed)
        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])
        self.assertEqual(self.project.joinpath("app-release.apk").read_bytes(), b"v2-apk")
        self.assertIn("# v.2", self.project.joinpath(RELEASE_NOTES_NAME).read_text())

    def test_nothing_else_in_the_repo_is_touched(self) -> None:
        datasets = self.repo / "repo.001" / "datasets" / "heroes"
        datasets.mkdir(parents=True)
        datasets.joinpath("ranking.json").write_text('{"a":1}', encoding="utf-8")
        readme = self.repo / "readme.md"
        readme.write_text("# cdn", encoding="utf-8")
        self.write_asset("app-release.apk")

        self.mirror()

        self.assertEqual(datasets.joinpath("ranking.json").read_text(), '{"a":1}')
        self.assertEqual(readme.read_text(), "# cdn")


class LegacyLayoutTests(MirrorHarness):
    """Before this change the CDN held a flat releases/latest/ with an .aab inside."""

    def setUp(self) -> None:
        super().setUp()
        self.latest.mkdir(parents=True)
        for name, payload in (
            ("app-release.apk", b"legacy-apk"),
            ("app-release.aab", b"legacy-aab"),
            ("manifest.json", b"{}"),
        ):
            self.latest.joinpath(name).write_bytes(payload)

    def test_migrates_flat_layout_and_drops_the_stale_aab(self) -> None:
        self.write_asset("app-release.apk", b"fresh-apk")

        self.mirror("v.9")

        self.assertEqual(self.names(self.latest), ["repo.001"])
        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])
        self.assertEqual(self.project.joinpath("app-release.apk").read_bytes(), b"fresh-apk")


class RenamedFileMigrationTests(MirrorHarness):
    """``changelog.md`` was renamed to ``release-notes.md`` after the first live release.

    Both would otherwise sit in the published directory, leaving two files that claim to
    describe the same build. The retire list must remove the old name on every run.
    """

    def test_the_old_changelog_name_is_removed(self) -> None:
        self.project.mkdir(parents=True)
        self.project.joinpath("changelog.md").write_text("# old", encoding="utf-8")
        self.project.joinpath("app-release.apk").write_bytes(b"old-apk")
        self.write_asset("app-release.apk", b"new-apk")

        self.mirror("v.2")

        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])

    def test_the_retire_list_is_what_removes_it_not_the_wipe(self) -> None:
        # Call the retire step directly: the wipe below it would hide a missing entry in
        # RETIRED_NAMES, which is exactly the regression that must not slip through.
        from scripts.mirror_release_assets import _drop_retired_files

        self.project.mkdir(parents=True)
        self.project.joinpath("changelog.md").write_text("# old", encoding="utf-8")

        dropped = _drop_retired_files(self.project)

        self.assertEqual(dropped, ["changelog.md"])
        self.assertFalse(self.project.joinpath("changelog.md").exists())

    def test_a_stale_changelog_is_removed_even_when_nothing_else_changes(self) -> None:
        # Publish, then re-add the retired name: the next run must still clear it.
        self.write_asset("app-release.apk", b"apk")
        self.mirror("v.3")
        self.project.joinpath("changelog.md").write_text("# old", encoding="utf-8")

        self.mirror("v.3")

        self.assertFalse(self.project.joinpath("changelog.md").exists())
        self.assertEqual(self.names(), ["app-release.apk", RELEASE_NOTES_NAME])

    def test_dry_run_leaves_the_retired_name_alone(self) -> None:
        self.project.mkdir(parents=True)
        retired = self.project / "changelog.md"
        retired.write_text("# old", encoding="utf-8")
        self.write_asset("app-release.apk")

        self.mirror(dry_run=True)

        self.assertTrue(retired.exists(), "a dry run must not delete anything")


class RefusalTests(MirrorHarness):
    def test_empty_source_errors_and_leaves_the_published_set_untouched(self) -> None:
        self.project.mkdir(parents=True)
        published = self.project / "app-release.apk"
        published.write_bytes(b"still-good")
        # An AAB alone is not a publishable source any more.
        self.write_asset("app-release.aab", b"aab-only")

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
        self.project.mkdir(parents=True)
        published = self.project / "old.apk"
        published.write_bytes(b"old")
        self.write_asset("app-release.apk")

        report = self.mirror(dry_run=True)

        self.assertEqual(published.read_bytes(), b"old")
        self.assertNotIn(RELEASE_NOTES_NAME, [p.name for p in self.project.iterdir()])
        self.assertTrue(report.dry_run)
        self.assertEqual(report.removed, ("old.apk",))


class ReleaseNotesTests(MirrorHarness):
    def test_release_notes_are_deterministic_for_identical_inputs(self) -> None:
        self.write_asset("app-release.apk", b"apk")

        self.mirror("v.9")
        one = self.project.joinpath(RELEASE_NOTES_NAME).read_bytes()
        self.mirror("v.9")
        two = self.project.joinpath(RELEASE_NOTES_NAME).read_bytes()

        self.assertEqual(one, two)

    def test_release_notes_record_version_commit_and_the_apk_hash(self) -> None:
        self.write_asset("app-release.apk", b"apk-bytes")

        self.mirror("v.7", commit="cafebabe", published_at="2026-12-07T10:00:00Z")

        text = self.project.joinpath(RELEASE_NOTES_NAME).read_text(encoding="utf-8")
        self.assertIn("# v.7", text)
        self.assertIn("cafebabe", text)
        self.assertIn("2026-12-07T10:00:00Z", text)
        self.assertIn(hashlib.sha256(b"apk-bytes").hexdigest(), text)
        self.assertIn("app-release.apk", text)

    def test_release_notes_say_the_aab_lives_on_the_release_page(self) -> None:
        self.write_asset("app-release.apk")

        self.mirror()

        text = self.project.joinpath(RELEASE_NOTES_NAME).read_text(encoding="utf-8")
        self.assertIn(".aab", text)
        self.assertIn("release page", text)

    def test_build_release_notes_rejects_an_empty_version(self) -> None:
        with self.assertRaises(ReleaseMirrorError):
            build_release_notes(
                version="", published_at="", commit="",
                assets={"a.apk": self.write_asset("a.apk")},
            )


class ReleaseWorkflowContractTests(unittest.TestCase):
    """Keep release.yml honest about where publishing and mirroring happen.

    These are string assertions on purpose: the failures this guards against (a
    release path quietly re-growing an artifact dependency, or the CDN mirror
    creeping back to a flat layout) produce a workflow that still parses, so only the
    shape can be asserted.
    """

    WORKFLOW = Path(__file__).resolve().parents[2] / ".github" / "workflows" / "release.yml"

    def setUp(self) -> None:
        self.text = self.WORKFLOW.read_text(encoding="utf-8")
        self.job = self.text[self.text.index("\n  build-release:\n") :]

    def test_publishing_needs_no_artifact_hop(self) -> None:
        self.assertNotIn("download-artifact", self.text)
        self.assertNotIn("publish-release:", self.text)
        self.assertIn("gh release create", self.text)

    def test_release_binaries_are_not_required_from_artifact_storage(self) -> None:
        start = self.text.index("- name: Create the GitHub release")
        step = self.text[start : self.text.index("gh release create", start) + 400]
        self.assertIn("app/build/outputs/apk/release", step)
        self.assertIn("app/build/outputs/bundle/release", step)
        self.assertNotIn("release-assets", step)

    def test_the_release_build_uploads_no_artifact_at_all(self) -> None:
        # The owner removed the artifact destination: a release build always publishes.
        # Assert on the step, not the word — the comment above the release step still
        # explains the quota history.
        self.assertNotIn("uses: actions/upload-artifact", self.job)
        self.assertNotIn("retention-days", self.job)

    def test_build_release_may_write_contents(self) -> None:
        head = self.job[: self.job.index("\n    steps:\n")]
        self.assertIn("contents: write", head)

    def test_there_is_no_release_mode_or_upload_boolean(self) -> None:
        self.assertNotIn("release_mode", self.text)
        self.assertNotIn("upload_release", self.text)
        self.assertNotIn("github.event.inputs", self.text)

    def test_publish_and_mirror_steps_run_on_every_successful_build(self) -> None:
        for name in (
            "Create the GitHub release",
            "Require CDN_SYNC_TOKEN secret",
            "Check out public CDN repository",
            "Mirror release APK into releases/latest/repo.001",
            "Commit and push releases/latest/repo.001",
        ):
            start = self.job.index(f"- name: {name}")
            step = self.job[start : start + 1200]
            self.assertIn("if: github.event_name == 'workflow_dispatch'", step, name)
            self.assertNotIn("release_mode", step, name)

    def test_mirror_targets_the_nested_project_directory(self) -> None:
        self.assertIn("mirror_release_assets.py", self.text)
        self.assertIn("repository: heighxomium/repo.cdn", self.text)
        self.assertIn("CDN_SYNC_TOKEN: ${{ secrets.CDN_SYNC_TOKEN }}", self.text)
        self.assertIn("releases/latest/repo.001", self.text)


if __name__ == "__main__":
    unittest.main()
