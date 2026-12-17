"""Guard user-visible Compose copy: it belongs in `strings.xml`, not in a Kotlin literal.

Finding P3.06 in the 2026-12-12 review found two copy systems: 166 `R.string.` call sites next to
hardcoded labels, so any future locale would silently miss whole screens. The migration moved the
structural surfaces first — auth failures, the integrity verdicts, the sort/layout/tab enums, every
`contentDescription`, and the chrome that carries an interpolated value. The section headings that
remain are tracked by the baseline below: the count may fall, never rise.

Two rules, both cheap to satisfy and impossible to satisfy accidentally:

1. `HARDCODED_BASELINE` is a ceiling. Adding a `Text("…")` / `title = "…"` literal fails this test;
   adding a resource entry and a `stringResource(...)` call does not. Lowering the baseline when copy
   moves out is welcome and needs no other change.
2. Every `R.string.*` and `R.plurals.*` a Kotlin file names must exist in `strings.xml`. Hand-written
   resource edits are exactly where a typo hides until a device renders a blank label.

Literals that are not copy are skipped: empty strings (decorative, `contentDescription = ""`) and
pure separator/punctuation text (`"•"`, `"!"`). Animation `label = "…"` arguments are graph node
names, not user-facing, and are not scanned.
"""

from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP_SOURCES = ROOT / "app/src/main/java"
STRINGS_XML = ROOT / "app/src/main/res/values/strings.xml"

#: Compose call sites whose string argument reaches the user as text.
COPY_PATTERNS = (
    re.compile(r'\bText\(\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\btext\s*=\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\bcontentDescription\s*=\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\btitle\s*=\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\bsubtitle\s*=\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\bAppStatusBadge\(\s*"((?:[^"\\]|\\.)*)"'),
    re.compile(r'\bSectionLabel\(\s*"((?:[^"\\]|\\.)*)"'),
)

#: Not copy: decorative descriptions and separator-only text (bullets, arrows, dashes).
_SEPARATORS = "\u2022\u00b7\u00d7\u2192\u2014\u2013"
NON_COPY = re.compile(f"^[\\s!{_SEPARATORS}-]*$")

#: Hardcoded literals still in the tree after the P3.06 migration. Lower it when copy moves out.
#:
#: What is left, by file, in the order it is worth doing next:
#:   - `ui/model/KnowledgeBase.kt` — the knowledge-base articles are content, not chrome: they are
#:     data seeded in Kotlin, so they need resources (or a data file) before any locale can cover
#:     them.
#:   - `ui/screens/ItemDetailScreen.kt`, `HeroDetailScreen.kt`, `PatchNotesScreen.kt`,
#:     `SettingsScreen.kt` — `SectionHeader(title = "STATS")`-style headings.
#:   - `ui/screens/AcademyComponents.kt`, `ItemsScreen.kt` and friends — rank, delta and separator
#:     strings ("#$rank • $lane", "+1.2 pp"). Home's copy moved to `strings.xml` in the 2026-12-16
#:     Home overhaul, so `HomeScreen.kt`/`HomeSections.kt` no longer appear in the report.
HARDCODED_BASELINE = 32


def _iter_copy_hits():
    """Yield (path, line number, literal) for every hardcoded user-visible literal."""
    for path in sorted(APP_SOURCES.rglob("*.kt")):
        lines = path.read_text(encoding="utf-8").splitlines()
        for number, line in enumerate(lines, 1):
            for pattern in COPY_PATTERNS:
                for match in pattern.finditer(line):
                    literal = match.group(1)
                    if NON_COPY.match(literal):
                        continue
                    yield path, number, literal


def _declared_resource_names() -> set[str]:
    text = STRINGS_XML.read_text(encoding="utf-8")
    return set(re.findall(r'<(?:string|plurals)\s+name="([^"]+)"', text))


def _referenced_resource_names() -> dict[str, list[tuple[str, int]]]:
    references: dict[str, list[tuple[str, int]]] = {}
    pattern = re.compile(r"R\.(?:string|plurals)\.([A-Za-z0-9_]+)")
    for path in sorted(APP_SOURCES.rglob("*.kt")):
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            for name in pattern.findall(line):
                references.setdefault(name, []).append((str(path.relative_to(ROOT)), number))
    return references


class HardcodedCopyTest(unittest.TestCase):
    def test_no_new_hardcoded_user_visible_copy(self):
        hits = list(_iter_copy_hits())
        by_file: dict[str, int] = {}
        for path, _, _ in hits:
            key = str(path.relative_to(ROOT))
            by_file[key] = by_file.get(key, 0) + 1
        report = "\n".join(f"  {count:3d} {name}" for name, count in sorted(by_file.items()))
        self.assertLessEqual(
            len(hits),
            HARDCODED_BASELINE,
            "a user-visible literal was added instead of a resource entry "
            "(move it to strings.xml and call stringResource), or the copy moved out and the "
            f"baseline can be lowered:\n{report}",
        )

    def test_every_referenced_resource_exists(self):
        declared = _declared_resource_names()
        missing = {
            name: places
            for name, places in _referenced_resource_names().items()
            if name not in declared
        }
        detail = "\n".join(
            f"  R.string/{name}: " + ", ".join(f"{path}:{line}" for path, line in places[:3])
            for name, places in sorted(missing.items())
        )
        self.assertFalse(missing, f"Kotlin names a resource strings.xml does not declare:\n{detail}")

    def test_strings_xml_has_no_duplicate_names(self):
        text = STRINGS_XML.read_text(encoding="utf-8")
        names = re.findall(r'<(?:string|plurals)\s+name="([^"]+)"', text)
        duplicates = sorted({name for name in names if names.count(name) > 1})
        self.assertEqual([], duplicates, "strings.xml declares the same resource twice")


if __name__ == "__main__":
    unittest.main()
