"""Exercise path selection and full-push comparisons in a real temporary Git repository."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from support.scripts.ci.android_build_changes import (
    affects_android,
    affects_kotlin,
    build_required,
    kotlin_required,
    run,
)


class AndroidBuildPathTests(unittest.TestCase):
    def test_android_related_paths_trigger_builds(self):
        for path in (
            'app/src/main/java/com/example/Widget.kt', 'app/src/main/res/layout/main.xml',
            'app/src/main/AndroidManifest.xml', 'app/src/main/cpp/native.cpp',
            'app/src/test/java/WidgetTest.kt', 'app/build.gradle.kts', 'app/proguard-rules.pro',
            'gradle/libs.versions.toml', 'gradle/wrapper/gradle-wrapper.properties',
            'build.gradle.kts', 'settings.gradle.kts', 'gradlew', 'gradlew.bat', 'gradle.properties',
            'buildSrc/src/main/kotlin/config.kt', '.github/workflows/release.yml',
            'support/scripts/security/asset_digests.py', 'other/path/file.kt',
        ):
            with self.subTest(path=path):
                self.assertTrue(affects_android(path))

    def test_kotlin_paths_trigger_the_publish_build(self):
        for path in (
            'app/src/main/java/com/example/Widget.kt', 'app/src/test/java/WidgetTest.kt',
            'app/src/androidTest/java/WidgetInstrumentedTest.kt', 'app/build.gradle.kts',
            'settings.gradle.kts', 'buildSrc/src/main/kotlin/config.kt', 'other/path/file.kt',
        ):
            with self.subTest(path=path):
                self.assertTrue(affects_kotlin(path))

    def test_non_kotlin_paths_do_not_trigger_the_publish_build(self):
        for path in (
            'app/src/main/res/layout/main.xml', 'app/src/main/res/values/strings.xml',
            'app/src/main/AndroidManifest.xml', 'app/src/main/cpp/native.cpp',
            'app/src/main/assets/heroes/skills.json', 'gradle/libs.versions.toml',
            'gradle.properties', 'gradlew', 'support/docs/main/pipeline.md',
            '.github/workflows/release.yml', 'support/scripts/ci/android_build_changes.py',
        ):
            with self.subTest(path=path):
                self.assertFalse(affects_kotlin(path))

    def test_datasets_and_unrelated_files_do_not_trigger(self):
        for path in ('app/src/main/assets/heroes/skills.json', 'app/src/main/assets/integrity/bundled.sha256',
                     'app/src/main/assets/example.kt', 'support/docs/main/pipeline.md',
                     'support/supabase/functions/account/index.ts', '.github/workflows/readme.md'):
            with self.subTest(path=path):
                self.assertFalse(affects_android(path))


class GitPushRangeTests(unittest.TestCase):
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

    def test_multiple_commits_are_compared_not_just_last_one(self):
        self.write('app/src/main/java/Test.kt', 'class Test')
        self.commit()
        self.write('README.md', 'docs')
        after = self.commit()
        self.assertTrue(build_required(self.root, self.base, after))

    def test_dataset_only_push_does_not_build(self):
        self.write('app/src/main/assets/data.json', '{}')
        after = self.commit()
        self.assertFalse(build_required(self.root, self.base, after))

    def test_deletions_and_renames_out_of_app_are_seen(self):
        self.write('app/src/main/AndroidManifest.xml', '<manifest/>')
        before = self.commit()
        (self.root / 'docs').mkdir()
        self.git('mv', 'app/src/main/AndroidManifest.xml', 'docs/archived.txt')
        after = self.commit()
        self.assertTrue(build_required(self.root, before, after))

    def test_res_only_push_does_not_trigger_the_publish_build(self):
        self.write('app/src/main/res/values/strings.xml', '<resources/>')
        after = self.commit()
        self.assertFalse(kotlin_required(self.root, self.base, after))
        # ...even though it still triggers the plain Android build detector.
        self.assertTrue(build_required(self.root, self.base, after))

    def test_kotlin_push_triggers_the_publish_build(self):
        self.write('app/src/main/java/Test.kt', 'class Test')
        self.commit()
        self.write('README.md', 'docs')
        after = self.commit()
        self.assertTrue(kotlin_required(self.root, self.base, after))

    def test_unknown_or_invalid_history_defaults_to_build(self):
        for before, after in (('', self.base), ('0' * 40, self.base), ('1' * 40, self.base),
                              ('--help', self.base), (self.base, 'invalid')):
            with self.subTest(before=before, after=after):
                self.assertTrue(build_required(self.root, before, after))

    def test_github_output_is_written(self):
        output = self.root / 'output'
        with patch.dict(os.environ, {'GITHUB_WORKSPACE': str(self.root), 'GITHUB_OUTPUT': str(output),
                                     'PUSH_BEFORE': self.base, 'GITHUB_SHA': self.base}):
            self.assertEqual(run(), 0)
        self.assertEqual(output.read_text(), 'changed=false\nkotlin_changed=false\n')


if __name__ == '__main__':
    unittest.main()
