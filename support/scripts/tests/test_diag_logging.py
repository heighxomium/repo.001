#!/usr/bin/env python3
"""Shape guards for the app's logging facade (`Diag`).

`DiagTest` runs the real facade under Robolectric: tags, levels, throwables, lazy messages. What
this suite adds is the part a single test cannot see — that the facade stays the *only* way the app
talks to logcat, and that the release build really deletes the debug levels.

Those two are the whole value of the change. A facade with two direct `android.util.Log` calls left
in a UI file is a facade that will be routed around; a proguard rule that names `Log.v` but not
`Log.d` leaves half the noise in the APK, and nothing about a release build tells you it happened.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP = ROOT / "app/src/main"
DIAG = APP / "java/com/mlbb/plus/Diag.kt"
PROGUARD = ROOT / "app/proguard-rules.pro"
TRACE = APP / "java/com/mlbb/plus/ui/model/DownloadTrace.kt"


def kotlin_sources() -> list[Path]:
    return sorted(path for path in APP.rglob("*.kt") if path != DIAG)


class SingleDoorTests(unittest.TestCase):
    def test_nothing_outside_the_facade_touches_android_util_log(self):
        offenders = []
        for path in kotlin_sources():
            text = path.read_text(encoding="utf-8")
            if "android.util.Log" in text:
                offenders.append(str(path.relative_to(ROOT)))
        self.assertEqual([], offenders, "route logcat through Diag instead")

    def test_no_call_site_passes_a_tag_string(self):
        """A tag typed at a call site is a second vocabulary, which is how this started."""
        for path in kotlin_sources():
            text = path.read_text(encoding="utf-8")
            with self.subTest(path=str(path.relative_to(ROOT))):
                self.assertNotRegex(text, r"\bLog\.[vedwi]\(\s*\"")

    def test_every_area_tag_is_declared_in_one_place(self):
        source = DIAG.read_text(encoding="utf-8")
        tags = re.findall(r'val \w+ = Area\("([^"]+)"\)', source)
        self.assertEqual(["GameData", "Overlay", "Dataset"], tags)
        # No file may declare an Area of its own: that is how a third tag vocabulary starts.
        for path in kotlin_sources():
            with self.subTest(path=str(path.relative_to(ROOT))):
                self.assertNotIn("Area(", path.read_text(encoding="utf-8"))


class LazyMessageTests(unittest.TestCase):
    def test_messages_are_lambdas_not_eager_strings(self):
        offenders = []
        for path in kotlin_sources():
            text = path.read_text(encoding="utf-8")
            if re.search(r"Diag\.\w+\.\w+\(\s*\"", text):
                offenders.append(str(path.relative_to(ROOT)))
        self.assertEqual([], offenders, "a Diag message must be a lambda, so it can be skipped")

    def test_the_debug_levels_are_guarded_and_the_important_ones_are_not(self):
        source = DIAG.read_text(encoding="utf-8")
        for level in ("v", "d"):
            body = _method(source, level)
            with self.subTest(level=level):
                self.assertIn("BuildConfig.DEBUG", body)
        for level in ("i", "w", "e"):
            body = _method(source, level)
            with self.subTest(level=level):
                self.assertNotIn("BuildConfig.DEBUG", body, f"Log.{level} must survive in release")


def _method(source: str, level: str) -> str:
    start = source.index(f"fun {level}(")
    end = source.index("\n    }", start)
    return source[start:end]


class ReleaseBuildTests(unittest.TestCase):
    def test_r8_deletes_verbose_and_debug_calls(self):
        rules = PROGUARD.read_text(encoding="utf-8")
        self.assertIn("-assumenosideeffects class android.util.Log", rules)
        block = rules[rules.index("-assumenosideeffects class android.util.Log"):]
        block = block[:block.index("}")]
        for level in ("v", "d"):
            with self.subTest(level=level):
                self.assertIn(f"public static *** {level}(...);", block)
        # The levels a bug report is built from must not be deleted.
        for level in ("i", "w", "e", "wtf"):
            with self.subTest(level=level):
                self.assertNotIn(f"public static *** {level}(...);", block)

    def test_the_rule_explains_why_the_important_levels_are_kept(self):
        rules = PROGUARD.read_text(encoding="utf-8")
        start = rules.index("# Logging")
        block = rules[start:start + 1200]
        self.assertIn("bug report", block)
        self.assertIn("hardening.md", block)


class TwoLogsTests(unittest.TestCase):
    def test_the_player_facing_log_does_not_go_through_logcat(self):
        """A download log that only exists in logcat is invisible on a player's phone."""
        source = TRACE.read_text(encoding="utf-8")
        self.assertNotIn("Log.", source)
        self.assertNotIn("Diag", source)

    def test_the_facade_documents_the_two_audiences(self):
        source = DIAG.read_text(encoding="utf-8")
        self.assertIn("DownloadTrace", source)
        self.assertIn("logcat", source)


if __name__ == "__main__":
    unittest.main()
