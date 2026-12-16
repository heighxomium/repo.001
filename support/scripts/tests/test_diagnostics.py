#!/usr/bin/env python3
"""Shape guards for the crash record and the diagnostics blob (`CrashLog`, `Diagnostics`).

`CrashLogTest` and `DiagnosticsTest` drive the real code under Robolectric: the block's content and
bounds, the delegation, the header fields. What a test cannot see is the set of promises that live
in *where the code is called from* — that the handler is only armed on a build that ships, that
nothing uploads anything, and that the clipboard is the only exit. Those are checked here.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP = ROOT / "app/src/main"
JAVA = APP / "java/com/mlbb/plus"
CRASH = JAVA / "CrashLog.kt"
DIAGNOSTICS = JAVA / "Diagnostics.kt"
APPLICATION = JAVA / "MLBBPlusApplication.kt"
SETTINGS = JAVA / "ui/screens/SettingsSubScreens.kt"
MANIFEST = APP / "AndroidManifest.xml"


def code_only(source: str) -> str:
    """Drop comments and KDoc: the doc *talks about* what must not be there, the code must not."""
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return "\n".join(line for line in source.splitlines() if not line.lstrip().startswith("//"))


class CrashHandlerTests(unittest.TestCase):
    def test_the_handler_always_delegates_in_a_finally(self):
        source = CRASH.read_text(encoding="utf-8")
        body = source[source.index("fun handler("):]
        body = body[:body.index("\n    }")]
        self.assertIn("finally", body)
        self.assertIn("next(thread, throwable)", body)
        # `next` must be called from the finally block, not from the happy path only.
        finally_block = body[body.index("finally"):]
        self.assertIn("next(thread, throwable)", finally_block)

    def test_recording_a_crash_can_never_throw(self):
        source = CRASH.read_text(encoding="utf-8")
        body = source[source.index("fun handler("):]
        body = body[:body.index("\n    }")]
        self.assertIn("catch", body, "a handler that throws while recording kills the process twice")

    def test_only_the_newest_crash_is_kept(self):
        source = CRASH.read_text(encoding="utf-8")
        self.assertIn("writeText(", source)
        self.assertNotIn("appendText(", source, "a crash loop would grow the file without bound")
        self.assertIn("MAX_BYTES", source)

    def test_the_handler_is_armed_only_for_a_build_that_ships(self):
        source = APPLICATION.read_text(encoding="utf-8")
        self.assertIn("CrashLog.install(this)", source)
        line = next(row for row in source.splitlines() if "CrashLog.install" in row)
        self.assertIn("BuildConfig.DEBUG", line, "a debug crash is already on the developer's logcat")
        # And after the integrity gate: a refused build dies before it can record anything.
        self.assertLess(source.index("IntegrityGuard.assertUntampered"), source.index("CrashLog.install"))

    def test_the_stack_stays_in_its_own_file(self):
        """A forty-line trace in the 300-line download ring would evict the run that failed."""
        source = CRASH.read_text(encoding="utf-8")
        self.assertIn('FILE_NAME = "crash-log.txt"', source)
        append = source[source.index("DownloadLogStore.append("):]
        append = append[:append.index(")") + 1]
        self.assertIn("marker(", append)
        for forbidden in ("block(", "stackLines", "printStackTrace"):
            with self.subTest(leaked=forbidden):
                self.assertNotIn(forbidden, append)


class DiagnosticsTests(unittest.TestCase):
    def test_the_blob_is_bounded(self):
        source = DIAGNOSTICS.read_text(encoding="utf-8")
        self.assertIn("MAX_CHARS", source)
        self.assertIn(".take(MAX_CHARS)", source)
        self.assertIn("LOG_BUDGET", source)
        self.assertIn("CRASH_BUDGET", source)

    def test_the_blob_takes_no_account_object(self):
        """`text` is given a context and a verdict string. There is nothing else to leak."""
        source = DIAGNOSTICS.read_text(encoding="utf-8")
        signature = re.search(r"fun text\((.*?)\): String", source, re.S)
        self.assertIsNotNone(signature, "the diagnostics entry point is `text(context, verdict, atMillis)`")
        params = re.findall(r"(\w+)\s*:", signature.group(1))
        self.assertEqual(["context", "verdict", "atMillis"], params)
        for forbidden in ("SecureSessionStore", "accessToken", "Authorization", "email", "userId"):
            with self.subTest(field=forbidden):
                self.assertNotIn(forbidden, code_only(source))

    def test_the_clipboard_is_the_only_exit(self):
        source = SETTINGS.read_text(encoding="utf-8")
        body = source[source.index("fun copyDiagnostics("):]
        body = body[:body.index("\n}")]
        self.assertIn("ClipData.newPlainText", body)
        self.assertIn("Diagnostics.text(", body)
        for forbidden in ("startActivity", "Intent", "ACTION_SEND", "FileProvider", "Uri."):
            with self.subTest(exit=forbidden):
                self.assertNotIn(forbidden, body)

    def test_the_feature_adds_no_permission_and_no_network(self):
        manifest = MANIFEST.read_text(encoding="utf-8")
        self.assertNotIn("WRITE_EXTERNAL_STORAGE", manifest)
        self.assertNotIn("READ_EXTERNAL_STORAGE", manifest)
        for path in (CRASH, DIAGNOSTICS):
            source = path.read_text(encoding="utf-8")
            for forbidden in ("HttpURLConnection", "OkHttp", "URL(", "Socket"):
                with self.subTest(path=path.name, call=forbidden):
                    self.assertNotIn(forbidden, source)

    def test_the_settings_card_is_reachable_and_shows_what_it_did(self):
        source = SETTINGS.read_text(encoding="utf-8")
        self.assertIn('Modifier.testTag("settings_copy_diagnostics_button")', source)
        self.assertIn('Modifier.testTag("settings_diagnostics_card")', source)
        self.assertIn("R.string.settings_diagnostics_copied", source)


if __name__ == "__main__":
    unittest.main()
