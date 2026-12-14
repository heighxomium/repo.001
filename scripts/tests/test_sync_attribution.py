"""Offline tests for the provider-credit sync (scripts/datasets/sync_attribution.py).

The credit Rone's terms require is stamped into generated data, so a wording change
leaves every earlier generation carrying the superseded sentence — in the bundled assets
and in whatever the CDN mirror republishes. These tests pin the two properties that make
the rewrite safe to run against real datasets:

* it touches nothing but an exact match for a known superseded sentence, at any depth,
  under any key, and never a near-miss or another provider's credit;
* it re-serialises through the producers' own writer, so a rewritten file differs from
  its previous bytes on the credit line alone.

The contract around it is pinned too: the producers must take the sentence from
``rone_assets`` rather than restate it, the client's User-Agent must carry a contact
address, and the assets that ship today must already be clean.
"""
from __future__ import annotations

import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.__main__ import main as cli
from scripts.datasets.rone_assets import LEGACY_RONE_ATTRIBUTIONS, RONE_ATTRIBUTION, atomic_write_json
from scripts.datasets.sync_attribution import (
    is_credit_key,
    mentions_provider,
    sync_assets,
    sync_document,
    walk_strings,
)

ASSET_SOURCE = ROOT / "app" / "src" / "main" / "assets"
LEGACY = LEGACY_RONE_ATTRIBUTIONS[0]


class SyncHarness(unittest.TestCase):
    def setUp(self) -> None:
        self.temp_dir = tempfile.TemporaryDirectory(prefix="sync-attribution-")
        self.addCleanup(self.temp_dir.cleanup)
        self.assets = Path(self.temp_dir.name) / "assets"
        self.assets.mkdir(parents=True)

    def write(self, relative: str, document: object) -> Path:
        path = self.assets / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        atomic_write_json(path, document)
        return path


class CreditShapeTests(unittest.TestCase):
    def test_the_required_sentence_keeps_its_three_elements(self):
        """Provider, domain and Moonton's copyright: dropping one breaks compliance
        while every other check stays green."""
        for element in ("Rone Arena API", "arena.rone.dev", "Game data \u00a9 Moonton."):
            self.assertIn(element, RONE_ATTRIBUTION)

    def test_the_superseded_sentence_is_not_the_current_one(self):
        self.assertNotIn(RONE_ATTRIBUTION, LEGACY_RONE_ATTRIBUTIONS)

    def test_credit_keys_are_recognised_by_suffix_and_case(self):
        for key in ("attribution", "matchupAttribution", "trendAttribution", "ATTRIBUTION"):
            self.assertTrue(is_credit_key(key), key)
        for key in ("source", "provider", 3):
            self.assertFalse(is_credit_key(key), str(key))

    def test_provider_markers_do_not_match_other_sources(self):
        self.assertTrue(mentions_provider("Data from Rone Arena API (arena.rone.dev)."))
        self.assertFalse(mentions_provider("Source: Mobile Legends Wiki (Fandom)"))


class WalkTests(unittest.TestCase):
    def test_every_string_is_yielded_with_its_container_and_key(self):
        document = {"a": "x", "b": [{"c": "y"}], "d": {"e": "z"}}
        found = {(path, value) for path, _container, _key, value in walk_strings(document)}
        self.assertEqual(found, {("a", "x"), ("b[0].c", "y"), ("d.e", "z")})

    def test_non_string_leaves_are_not_yielded(self):
        document = {"n": 1, "b": True, "nil": None, "list": [1, 2]}
        self.assertEqual(list(walk_strings(document)), [])


class RewriteTests(SyncHarness):
    def test_a_legacy_credit_is_rewritten_wherever_it_sits(self):
        self.write(
            "heroes/ranking.json",
            {
                "attribution": LEGACY,
                "trendMeta": {"trendAttribution": LEGACY},
                "rankings": [{"id": 1, "matchupAttribution": LEGACY}],
            },
        )
        report = sync_assets(self.assets)
        self.assertEqual(len(report.replacements), 3)
        self.assertEqual(
            sorted(item.path for item in report.replacements),
            ["attribution", "rankings[0].matchupAttribution", "trendMeta.trendAttribution"],
        )
        rewritten = json.loads((self.assets / "heroes/ranking.json").read_text(encoding="utf-8"))
        self.assertEqual(rewritten["attribution"], RONE_ATTRIBUTION)
        self.assertEqual(rewritten["trendMeta"]["trendAttribution"], RONE_ATTRIBUTION)
        self.assertEqual(rewritten["rankings"][0]["matchupAttribution"], RONE_ATTRIBUTION)

    def test_a_current_credit_is_left_alone_and_a_second_run_finds_nothing(self):
        path = self.write("academy/reference.json", {"attribution": RONE_ATTRIBUTION})
        before = path.read_bytes()
        self.assertEqual(sync_assets(self.assets).replacements, [])
        self.assertEqual(path.read_bytes(), before, "a clean file must not be rewritten at all")

    def test_other_providers_credits_are_never_touched(self):
        self.write(
            "catalog/items.json",
            {
                "source": "Source: Mobile Legends Wiki (Fandom)",
                "attribution": "Content audit against MLBBDex and Rone Arena Academy docs",
            },
        )
        report = sync_assets(self.assets)
        self.assertEqual(report.replacements, [])
        # The audit note names Rone but is neither the current credit nor a superseded
        # one, so it is reported for a human instead of being rewritten or ignored.
        self.assertEqual(len(report.unknown_credits), 1)
        self.assertFalse(report.clean)

    def test_a_near_miss_is_not_rewritten(self):
        self.write("heroes/academy.json", {"note": LEGACY.rstrip(".")})
        report = sync_assets(self.assets)
        self.assertEqual(report.replacements, [])
        self.assertEqual(report.unknown_credits, [], "a non-credit key is nobody's business")

    def test_a_legacy_credit_under_an_unrelated_key_is_still_rewritten(self):
        """The sentence is what identifies it, not the key it happens to sit under."""
        self.write("heroes/synergies.json", {"notes": [LEGACY, "unrelated"]})
        report = sync_assets(self.assets)
        self.assertEqual(len(report.replacements), 1)
        document = json.loads((self.assets / "heroes/synergies.json").read_text(encoding="utf-8"))
        self.assertEqual(document["notes"], [RONE_ATTRIBUTION, "unrelated"])


class SyncDocumentTests(unittest.TestCase):
    """The in-memory rewriter, apart from the filesystem around it."""

    def test_it_returns_every_replacement_with_its_json_path(self):
        document = {"a": LEGACY, "b": {"c": [LEGACY, "keep"]}, "d": RONE_ATTRIBUTION}
        replacements, unknown = sync_document(document, "heroes/ranking.json")
        self.assertEqual(sorted(r.path for r in replacements), ["a", "b.c[0]"])
        self.assertEqual(unknown, [])
        self.assertEqual(document["a"], RONE_ATTRIBUTION)
        self.assertEqual(document["b"]["c"], [RONE_ATTRIBUTION, "keep"])
        self.assertEqual(document["d"], RONE_ATTRIBUTION)

    def test_it_leaves_structure_and_other_providers_alone(self):
        document = {"rows": [{"id": 1, "source": "Mobile Legends Wiki (Fandom)"}], "version": "2.2.23"}
        replacements, unknown = sync_document(document, "catalog/heroes.json")
        self.assertEqual((replacements, unknown), ([], []))
        self.assertEqual(document["rows"][0]["source"], "Mobile Legends Wiki (Fandom)")


class FileFidelityTests(SyncHarness):
    def test_only_the_credit_line_changes(self):
        document = {
            "version": "2.2.23",
            "attribution": LEGACY,
            "rows": [{"id": i, "winRate": 0.5 + i / 100} for i in range(3)],
        }
        path = self.write("heroes/ranking.json", document)
        before = path.read_text(encoding="utf-8").splitlines()
        sync_assets(self.assets)
        after = path.read_text(encoding="utf-8").splitlines()
        self.assertEqual(len(before), len(after))
        changed = [(b, a) for b, a in zip(before, after, strict=True) if b != a]
        self.assertEqual(len(changed), 1)
        self.assertIn(LEGACY, changed[0][0])
        self.assertIn(RONE_ATTRIBUTION, changed[0][1])

    def test_everything_else_survives_the_round_trip(self):
        # The name carries a real RIGHT SINGLE QUOTATION MARK, the character hero names in the
        # bundled assets actually use; it is written as an escape so ruff's ambiguous-unicode
        # rule (RUF001) does not read the fixture as a typographic mistake.
        document = {"version": "2.2.23", "attribution": LEGACY, "rows": [{"id": 7, "name": "Angela\u2019s"}]}
        path = self.write("heroes/academy.json", document)
        sync_assets(self.assets)
        rewritten = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(rewritten["rows"], document["rows"])
        self.assertEqual(rewritten["version"], "2.2.23")


class DryRunTests(SyncHarness):
    def test_dry_run_reports_without_writing(self):
        path = self.write("academy/equipment.json", {"attribution": LEGACY})
        before = path.read_bytes()
        report = sync_assets(self.assets, dry_run=True)
        self.assertEqual(len(report.replacements), 1)
        self.assertEqual(report.rewritten_files, ["academy/equipment.json"])
        self.assertEqual(path.read_bytes(), before)


class ExitCodeTests(SyncHarness):
    def test_a_clean_tree_exits_zero(self):
        self.write("academy/reference.json", {"attribution": RONE_ATTRIBUTION})
        self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets)]), 0)

    def test_a_stale_credit_is_fixed_and_exits_zero(self):
        self.write("academy/reference.json", {"attribution": LEGACY})
        self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets)]), 0)
        document = json.loads((self.assets / "academy/reference.json").read_text(encoding="utf-8"))
        self.assertEqual(document["attribution"], RONE_ATTRIBUTION)

    def test_an_unparsable_file_exits_one(self):
        (self.assets / "broken.json").write_text("{\"attribution\": ", encoding="utf-8")
        self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets)]), 1)

    def test_an_unrecognised_provider_credit_exits_one(self):
        self.write("heroes/ranking.json", {"attribution": "Rone Arena API provided this"})
        self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets)]), 1)

    def test_a_missing_directory_exits_one(self):
        self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets / "nope")]), 1)

    def test_the_report_names_the_file_and_the_field(self):
        """stdout is the report contract, so it has to say what changed and where."""
        self.write("heroes/ranking.json", {"trendMeta": {"trendAttribution": LEGACY}})
        buffer = io.StringIO()
        with contextlib.redirect_stdout(buffer):
            self.assertEqual(cli(["sync-attribution", "--assets-dir", str(self.assets), "--dry-run"]), 0)
        report = buffer.getvalue()
        self.assertIn("heroes/ranking.json :: trendMeta.trendAttribution", report)
        self.assertIn("would rewrite", report)
        self.assertIn(f"current credit: {RONE_ATTRIBUTION}", report)


class ProducerContractTests(unittest.TestCase):
    """The sentence is single-source: producers import it, the client names a contact."""

    def test_every_producer_takes_the_credit_from_rone_assets(self):
        from scripts.datasets.build_academy_assets import ATTRIBUTION as ACADEMY
        from scripts.datasets.build_hero_enrichment import ATTRIBUTION as ENRICHMENT

        self.assertEqual(ACADEMY, RONE_ATTRIBUTION)
        self.assertEqual(ENRICHMENT, RONE_ATTRIBUTION)
        rankings = (ROOT / "scripts" / "datasets" / "build_hero_rankings.py").read_text(encoding="utf-8")
        self.assertIn('"attribution": RONE_ATTRIBUTION,', rankings)

    def test_no_producer_restates_the_sentence(self):
        for name in ("build_academy_assets.py", "build_hero_enrichment.py", "build_hero_rankings.py"):
            source = (ROOT / "scripts" / "datasets" / name).read_text(encoding="utf-8")
            with self.subTest(producer=name):
                self.assertNotIn(RONE_ATTRIBUTION, source)
                for legacy in LEGACY_RONE_ATTRIBUTIONS:
                    self.assertNotIn(legacy, source)

    def test_the_client_user_agent_names_the_app_and_a_contact_address(self):
        from scripts.datasets.rone_client import USER_AGENT

        self.assertIn("MLBBPlus-DataBuilder/", USER_AGENT)
        self.assertIn("contact:", USER_AGENT)
        contact = USER_AGENT.split("contact:", 1)[1].rstrip(")")
        self.assertIn("@", contact, "Rone asks for a reachable address, not a pointer at a private repo")
        for stale in ("contact via repository",):
            self.assertNotIn(stale, USER_AGENT)


class BundledAssetTests(unittest.TestCase):
    """Repo-state gate: what ships today must already carry the required credit."""

    def test_the_bundled_assets_are_clean(self):
        report = sync_assets(ASSET_SOURCE, dry_run=True)
        self.assertEqual([item.path for item in report.replacements], [])
        self.assertEqual([item.path for item in report.unknown_credits], [])
        self.assertTrue(report.clean, report.unparsable)

    def test_no_superseded_sentence_survives_in_any_asset(self):
        offenders = []
        for path in sorted(ASSET_SOURCE.rglob("*.json")):
            text = path.read_text(encoding="utf-8")
            offenders.extend(
                f"{path.relative_to(ASSET_SOURCE).as_posix()} :: {legacy[:40]}"
                for legacy in LEGACY_RONE_ATTRIBUTIONS
                if legacy in text
            )
        self.assertEqual(offenders, [])

    def test_every_bundled_credit_field_carries_the_required_sentence(self):
        found = []
        for path in sorted(ASSET_SOURCE.rglob("*.json")):
            document = json.loads(path.read_text(encoding="utf-8"))
            for json_path, _container, key, value in walk_strings(document):
                if is_credit_key(key) and mentions_provider(value):
                    found.append((path.relative_to(ASSET_SOURCE).as_posix(), json_path, value))
        self.assertTrue(found, "the bundled datasets are expected to carry provider credits")
        for relative, json_path, value in found:
            with self.subTest(field=f"{relative} :: {json_path}"):
                self.assertEqual(value, RONE_ATTRIBUTION)

    def test_the_app_prints_the_same_sentence(self):
        strings = (ROOT / "app" / "src" / "main" / "res" / "values" / "strings.xml").read_text(encoding="utf-8")
        self.assertIn(
            f'<string name="settings_data_sources_credit">{RONE_ATTRIBUTION}</string>', strings
        )


if __name__ == "__main__":
    unittest.main()
