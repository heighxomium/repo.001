"""Keep temporary documentation consolidated and its redirected references navigable."""

from __future__ import annotations

import re
import unittest
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[3]


class DocumentationLocationTests(unittest.TestCase):
    def test_the_documentation_lives_under_support(self):
        """The docs sit with the pipeline and the backend, not beside the app module.

        A docs page is a claim about this repository, and the repository's non-app half is
        `support/`. Pinned here so a future move has to argue with a test rather than leave
        eighty-four files' worth of references pointing at a directory that is gone.
        """
        self.assertFalse(
            (ROOT / "docs").exists(),
            "documentation belongs in support/docs/, not at the repository root",
        )
        self.assertTrue((ROOT / "support/docs/readme.md").is_file())
        for shelf in ("main", "temp"):
            self.assertTrue((ROOT / "support/docs" / shelf).is_dir())


class TemporaryDocsTests(unittest.TestCase):
    def test_only_the_four_retained_documents_exist(self):
        self.assertEqual(
            sorted(path.name for path in (ROOT / "support/docs/temp").iterdir()),
            ["history.md", "readme.md", "temp.rep.1212.md", "todo.md"],
        )

    def test_consolidation_links_target_existing_explicit_anchors(self):
        documents = [ROOT / "README.md", *(ROOT / "support/docs").rglob("*.md")]
        checked = 0
        for document in documents:
            for link in re.findall(r"\]\(([^)\s]+)\)", document.read_text(encoding="utf-8")):
                if re.match(r"^[a-zA-Z]+:", link):
                    continue
                target, _, anchor = link.partition("#")
                if not anchor.startswith("archive-"):
                    continue
                checked += 1
                destination = (document.parent / unquote(target)).resolve() if target else document
                with self.subTest(document=document.name, target=link):
                    self.assertTrue(destination.is_file())
                    self.assertIn(f'<a id="{anchor}"></a>', destination.read_text(encoding="utf-8"))
        self.assertGreater(checked, 0)

    def test_consolidated_records_do_not_duplicate_explicit_ids(self):
        for document in (ROOT / "support/docs/temp").glob("*.md"):
            anchors = re.findall(r'<a id="([^"]+)"></a>', document.read_text(encoding="utf-8"))
            with self.subTest(document=document.name):
                self.assertEqual(len(anchors), len(set(anchors)))


if __name__ == "__main__":
    unittest.main()
