"""Keep the GitHub Actions secret inventory in sync with workflow references.

The inventory lives beside the workflows it describes, in
``.github/workflows/readme.md``.
"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]


class GitHubSecretsDocumentationTests(unittest.TestCase):
    def test_all_referenced_secrets_are_documented(self):
        workflows = ROOT / ".github" / "workflows"
        referenced = set()
        for path in workflows.glob("*.yml"):
            referenced.update(re.findall(r"\bsecrets\.([A-Za-z_][A-Za-z0-9_]*)", path.read_text(encoding="utf-8")))
        self.assertTrue(referenced, "No workflow secret references were found")
        documentation = (ROOT / ".github" / "workflows" / "readme.md").read_text(encoding="utf-8")
        missing = {name for name in referenced if f"`{name}`" not in documentation}
        self.assertFalse(missing, f"Missing secret descriptions: {sorted(missing)}")


if __name__ == "__main__":
    unittest.main()
