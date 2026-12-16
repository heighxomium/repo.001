#!/usr/bin/env python3
"""Shape guards for the download log: what it says, and what it must never learn.

The behaviour lives in Kotlin tests: `DownloadTraceTest` pins the numbers, `DownloadLogStoreTest`
pins survival, and `PrivateDatasetInstallerTest` pins that every file is reported against the file
it happened to. None of those can run in this Python suite, so the properties that are *structural*
— the ones a careless edit would quietly break — are pinned here as source shape.

Two of them matter more than the rest:

* **The log cannot leak what it never receives.** `InstallProgress` is the only channel a download
  has to the log, so the guard asserts it has no field a token, an authorization header or a URL
  could travel in. Redaction that has to run is redaction that can be forgotten.
* **Reporting cannot change the install.** A log line is emitted from the caller's coroutine, after
  a window completes — never from the worker that fetched the file. A log that could reorder or
  interrupt the transfer would be a logging bug with a data-loss shape.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
TRACE = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/DownloadTrace.kt"
STORE = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/DownloadLogStore.kt"
UPDATER = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/DatasetUpdater.kt"
CARD = ROOT / "app/src/main/java/com/mlbb/plus/ui/screens/DatasetUpdateCard.kt"
INSTALLER = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/access/PrivateDatasetInstaller.kt"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"


def slice_function(source: str, name: str) -> str:
    """One Kotlin function, from its signature to the closing brace of its body.

    A default `= {}` in the parameter list looks like the start of a body, so an empty block is
    skipped rather than miscounted.
    """
    start = source.index(name)
    depth = 0
    started = False
    for index in range(start, len(source)):
        character = source[index]
        if character == "{" and not _is_empty_block(source, index):
            depth += 1
            started = True
        elif character == "}" and started:
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError(f"unbalanced braces after {name}")


def _is_empty_block(source: str, index: int) -> bool:
    cursor = index + 1
    while cursor < len(source) and source[cursor] in " \t":
        cursor += 1
    return cursor < len(source) and source[cursor] == "}"


class TraceFormatTests(unittest.TestCase):
    def setUp(self):
        self.source = TRACE.read_text(encoding="utf-8")

    def test_the_four_kinds_are_constants(self):
        for kind in ("start", "file", "done", "stop"):
            with self.subTest(kind=kind):
                self.assertIn(f'"{kind}"', self.source)
        self.assertEqual(4, len(re.findall(r'const val [A-Z]+ = "', self.source)))

    def test_the_kind_column_is_padded_not_tabbed(self):
        """Tabs do not survive a paste into most chat apps; a fixed width always does."""
        self.assertIn("padEnd(KIND_WIDTH)", self.source)
        self.assertNotIn("\\t", self.source)

    def test_the_format_is_decided_in_one_place(self):
        """`DatasetUpdater` may compose text; it may not decide the line shape."""
        updater = UPDATER.read_text(encoding="utf-8")
        self.assertIn("DownloadTrace.stamp(", updater)
        self.assertNotIn("padEnd(", updater)
        self.assertNotIn('"%02d:%02d', updater)


class NoSecretsTests(unittest.TestCase):
    def test_progress_events_have_no_field_a_secret_could_travel_in(self):
        installer = INSTALLER.read_text(encoding="utf-8")
        block = installer[installer.index("internal sealed interface InstallProgress"):]
        block = block[:block.index("\n}\n")]
        fields = re.findall(r"val (\w+):", block)
        self.assertEqual(
            {"generation", "files", "bytes", "done", "total", "path", "millis", "reason"},
            set(fields)
        )
        for forbidden in ("token", "url", "header", "authorization", "session"):
            with self.subTest(forbidden=forbidden):
                self.assertNotIn(forbidden, fields)

    def test_the_log_paths_never_see_the_session_token(self):
        """The updater formats what it is given; it has no token to format."""
        updater = UPDATER.read_text(encoding="utf-8")
        for forbidden in ("Bearer", "Authorization", "accessToken", "SUPABASE_ANON_KEY"):
            with self.subTest(forbidden=forbidden):
                self.assertNotIn(forbidden, updater)

    def test_copying_is_plain_text_and_needs_no_permission(self):
        card = CARD.read_text(encoding="utf-8")
        self.assertIn("ClipData.newPlainText", card)
        self.assertNotIn("ClipData.newUri", card)
        manifest = MANIFEST.read_text(encoding="utf-8")
        for forbidden in ("READ_CLIPBOARD", "WRITE_CLIPBOARD", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"):
            with self.subTest(forbidden=forbidden):
                self.assertNotIn(forbidden, manifest)


class SurvivalTests(unittest.TestCase):
    def test_the_log_is_bounded_in_lines_and_bytes(self):
        store = STORE.read_text(encoding="utf-8")
        lines = int(re.search(r"const val MAX_LINES = (\d+)", store).group(1))
        self.assertGreaterEqual(lines, 100)
        self.assertLessEqual(lines, 500)
        self.assertIn("MAX_BYTES", store)
        # Trim happens after the append, so the newest line is never the one dropped.
        append = slice_function(store, "fun append(")
        self.assertLess(append.index("appendText"), append.index("trim(file)"))

    def test_a_broken_log_file_cannot_fail_a_download(self):
        store = STORE.read_text(encoding="utf-8")
        for function in ("fun append(", "fun read(", "fun clear("):
            with self.subTest(function=function):
                self.assertIn("catch (_: Exception)", slice_function(store, function))

    def test_every_line_is_kept_on_disk_and_not_only_on_the_screen(self):
        updater = UPDATER.read_text(encoding="utf-8")
        emit = slice_function(updater, "suspend fun emit(")
        self.assertLess(emit.index("DownloadLogStore.append"), emit.index("onLog(line)"),
                        "the durable copy is written before the volatile one")

    def test_the_log_section_shows_the_stored_log_when_nothing_is_live(self):
        # The log lives in DatasetDownloadLogSection under Settings -> Advanced now; it reads
        # the stored log when first composed (the Advanced card composes it only while expanded).
        section = slice_function(CARD.read_text(encoding="utf-8"), "fun DatasetDownloadLogSection(")
        self.assertIn("DownloadLogStore.read(context)", section)
        self.assertIn("LaunchedEffect(Unit)", section)
        self.assertIn("if (storedLines.isEmpty())", section)
        # The run in flight wins over the file: the stored lines are the fallback for "nothing is
        # live", not a second list the section has to keep in step with the runner's.
        self.assertIn("updateState.lines.ifEmpty { storedLines }", section)


class OrderingTests(unittest.TestCase):
    def test_reporting_happens_on_the_callers_coroutine(self):
        """`fetchOne` runs on a worker; a log line emitted there would be a race."""
        installer = INSTALLER.read_text(encoding="utf-8")
        self.assertNotIn("progress(", slice_function(installer, "private fun fetchOne("))
        self.assertIn("progress(", slice_function(installer, "private suspend fun fetchWindow("))

    def test_nothing_is_reported_before_the_manifest_contract_holds(self):
        installer = INSTALLER.read_text(encoding="utf-8")
        update = slice_function(installer, "suspend fun update(")
        self.assertLess(update.index("requireExactSet"), update.index("InstallProgress.Started("))

    def test_one_started_event_and_one_line_per_file(self):
        installer = INSTALLER.read_text(encoding="utf-8")
        update = slice_function(installer, "suspend fun update(")
        self.assertEqual(1, update.count("InstallProgress.Started("))
        window = slice_function(installer, "private suspend fun fetchWindow(")
        self.assertIn("InstallProgress.FileDone(", window)
        self.assertIn("forEachIndexed", window, "one report per file, in manifest order")


if __name__ == "__main__":
    unittest.main()
