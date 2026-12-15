#!/usr/bin/env python3
"""Shape guards for the installer's bounded parallel file fetch.

The behaviour is tested where it lives: `PrivateDatasetInstallerTest` runs the real installer
under Robolectric with a fake transport, proves that requests overlap, that a window boundary
stops a lapsed approval, and that a refusal inside a window still ends the update as a
`Denied`. What cannot run here is Kotlin at all — this repository has no JVM in CI for the
app module beyond the Gradle build — so the invariants that keep the change honest are pinned
as source shape.

The change is deliberately narrow: an update used to fetch 75 files one after another. It now
fetches them in windows of five. What must not change is *what may be installed*: nothing is
promoted until every file has streamed, been hashed and matched its declared size, and a
failure anywhere still leaves the previous generation active.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
INSTALLER = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/access/PrivateDatasetInstaller.kt"
INSTALLER_TEST = ROOT / "app/src/test/java/com/mlbb/plus/ui/model/access/PrivateDatasetInstallerTest.kt"


class WindowTests(unittest.TestCase):
    def setUp(self):
        self.source = INSTALLER.read_text(encoding="utf-8")

    def test_files_are_fetched_in_bounded_windows(self):
        self.assertIn("manifest.entries.chunked(maxParallelFiles)", self.source)

    def test_the_window_is_a_small_constant(self):
        """A window large enough to swamp a phone's radio is not a window."""
        match = re.search(r"DEFAULT_PARALLEL_FILES = (\d+)", self.source)
        self.assertIsNotNone(match, "the default window size must be a named constant")
        window = int(match.group(1))
        self.assertGreaterEqual(window, 4)
        self.assertLessEqual(window, 6)
        # The default is what production uses; the constructor parameter exists for the test.
        self.assertIn("maxParallelFiles: Int = DEFAULT_PARALLEL_FILES", self.source)
        self.assertIn("require(maxParallelFiles >= 1)", self.source)

    def test_a_window_is_fetched_concurrently_on_the_io_dispatcher(self):
        self.assertIn("coroutineScope {", self.source)
        self.assertIn("async(Dispatchers.IO)", self.source)
        # Blocking reads belong on IO; Default would starve the CPU pool while sockets wait.
        self.assertNotIn("async(Dispatchers.Default)", self.source)
        # No fire-and-forget: a window is awaited before the next one starts.
        self.assertIn(".map { it.await() }", self.source)

    def test_the_outcome_does_not_depend_on_which_request_finished_first(self):
        """Six requests finish in any order; the same refusals must reach the same outcome."""
        self.assertIn("minByOrNull { it.rank }", self.source)
        for rank in ("RANK_DENIED", "RANK_UNAUTHORIZED", "RANK_MISSING", "RANK_TRANSFER"):
            with self.subTest(rank=rank):
                self.assertIn(rank, self.source)


class IntegrityTests(unittest.TestCase):
    """The guarantees that made the sequential loop safe must survive the window."""

    def setUp(self):
        self.source = INSTALLER.read_text(encoding="utf-8")

    def test_nothing_is_promoted_before_every_window_is_staged(self):
        window_loop = self.source.index("chunked(maxParallelFiles)")
        promote = self.source.index("store.installGeneration(context, generationDir)")
        self.assertLess(window_loop, promote, "promotion still happens once, after the windows")
        # And the approval is re-checked immediately before promotion, as it was before.
        between = self.source[window_loop:promote]
        self.assertIn('InstallOutcome.Failed("approval expired before install")', between)

    def test_an_approval_is_checked_before_each_window(self):
        window_loop = self.source.index("chunked(maxParallelFiles)")
        window_body = self.source[window_loop:window_loop + 900]
        self.assertIn("approvalIsCurrent()", window_body)
        self.assertIn('InstallOutcome.Failed("approval expired during the transfer")', window_body)

    def test_a_file_is_still_hashed_and_budgeted_while_it_streams(self):
        self.assertIn("MessageDigest.getInstance(\"SHA-256\")", self.source)
        self.assertIn("if (total > entry.size || total > PrivateDatasetContract.MAX_FILE_BYTES)", self.source)
        self.assertIn("if (hex != entry.sha256)", self.source)
        # A rejected transfer deletes its partial file; a window does not change that.
        self.assertEqual(2, self.source.count("target.delete()"))

    def test_cancellation_still_propagates(self):
        self.assertIn("catch (cancelled: CancellationException) {\n            throw cancelled", self.source)
        # Staging is removed whatever happens.
        self.assertIn("stagingRoot.deleteRecursively()", self.source)

    def test_the_generation_stays_pinned_across_the_window(self):
        """Every request in a window carries the manifest's one generation."""
        self.assertIn("transport.openFile(token, generation, entry.path, entry.size)", self.source)
        self.assertIn("fetchWindow(window, token, manifest.generation, generationDir)", self.source)


class TestSideTests(unittest.TestCase):
    def test_the_fake_transport_tolerates_concurrent_requests(self):
        """The installer's test fake is written concurrently; a plain MutableList would race."""
        source = INSTALLER_TEST.read_text(encoding="utf-8")
        self.assertIn("CopyOnWriteArrayList", source)
        self.assertNotIn("val requestedPaths = mutableListOf", source)

    def test_the_overlap_and_the_window_boundary_are_both_proved(self):
        source = INSTALLER_TEST.read_text(encoding="utf-8")
        self.assertIn("filesAreFetchedInWindowsInsteadOfOneAtATime", source)
        self.assertIn("peak.get() >= 2", source)
        # The boundary test pins the window small instead of depending on the real default.
        self.assertIn("maxParallelFiles = 2", source)

    def test_the_test_does_not_assert_request_order(self):
        """Overlapping requests have no order; an ordered assertion would be flaky."""
        source = INSTALLER_TEST.read_text(encoding="utf-8")
        self.assertNotIn("assertEquals(paths, transport.requestedPaths)", source)


if __name__ == "__main__":
    unittest.main()
