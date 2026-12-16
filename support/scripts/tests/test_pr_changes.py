"""Exercise PR path selection and PR-range comparisons in a real temporary Git repository."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from support.scripts.ci.pr_changes import affects_ci, ci_required, run


class PrPathTests(unittest.TestCase):
    def test_paths_the_kotlin_stage_reads_trigger_it(self):
        for path in (
            'app/src/main/java/com/example/Widget.kt', 'app/src/main/res/layout/main.xml',
            'app/src/main/AndroidManifest.xml', 'app/src/test/java/WidgetTest.kt',
            'app/build.gradle.kts', 'gradle/libs.versions.toml', 'build.gradle.kts',
            'settings.gradle.kts', 'gradlew', '.github/workflows/release.yml',
            # The unit tests open bundled assets, and the stage runs these inputs:
            'app/src/main/assets/catalog/heroes.json',
            '.github/actions/android-setup/action.yml',
            'support/scripts/ci/ci_summary.py', 'support/scripts/ci/pr_changes.py',
        ):
            with self.subTest(path=path):
                self.assertTrue(affects_ci(path))

    def test_docs_and_tooling_paths_do_not_trigger_it(self):
        for path in (
            'support/docs/main/screens.md', 'support/docs/temp/todo.md', 'README.md',
            'support/scripts/tests/test_release_dispatch.py',
            'support/supabase/functions/account/index.ts', '.github/workflows/supabase.yml',
            '.github/workflows/readme.md',
        ):
            with self.subTest(path=path):
                self.assertFalse(affects_ci(path))


class GitPrRangeTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.git('init', '-q')
        self.git('config', 'user.name', 'Test')
        self.git('config', 'user.email', 'test@example.invalid')
        self.write('README.md', 'base')
        self.base = self.commit()

    def git(self, *args):
        return subprocess.run(['git', *args], cwd=self.root, check=True, capture_output=True, text=True).stdout.strip()

    def write(self, path, text):
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding='utf-8')

    def commit(self):
        self.git('add', '-A')
        self.git('commit', '-qm', 'test')
        return self.git('rev-parse', 'HEAD')

    def test_docs_only_pr_does_not_require_ci(self):
        self.write('support/docs/main/screens.md', 'docs')
        after = self.commit()
        self.assertFalse(ci_required(self.root, self.base, after))

    def test_app_change_requires_ci(self):
        self.write('app/src/main/java/Test.kt', 'class Test')
        self.commit()
        self.write('README.md', 'docs')
        after = self.commit()
        # The whole PR range is compared, not just the last commit.
        self.assertTrue(ci_required(self.root, self.base, after))

    def test_bundled_asset_change_requires_ci(self):
        # Unlike the debug-build detector, a dataset change matters here: the
        # unit tests open the bundled assets.
        self.write('app/src/main/assets/catalog/heroes.json', '{}')
        after = self.commit()
        self.assertTrue(ci_required(self.root, self.base, after))

    def test_rename_out_of_app_is_seen(self):
        self.write('app/src/main/AndroidManifest.xml', '<manifest/>')
        before = self.commit()
        self.git('mv', 'app/src/main/AndroidManifest.xml', 'runbook.txt')
        after = self.commit()
        self.assertTrue(ci_required(self.root, before, after))

    def test_unknown_or_invalid_history_defaults_to_ci(self):
        for base, head in (('', self.base), ('0' * 40, self.base), ('1' * 40, self.base),
                           ('--help', self.base), (self.base, 'invalid')):
            with self.subTest(base=base, head=head):
                self.assertTrue(ci_required(self.root, base, head))

    def test_github_output_is_written(self):
        output = self.root / 'output'
        with patch.dict(os.environ, {'GITHUB_WORKSPACE': str(self.root), 'GITHUB_OUTPUT': str(output),
                                     'PR_BASE_SHA': self.base, 'PR_HEAD_SHA': self.base}):
            self.assertEqual(run(), 0)
        self.assertEqual(output.read_text(), 'ci_changed=false\n')


if __name__ == '__main__':
    unittest.main()
