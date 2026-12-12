"""Offline structural guards for Gradle version wiring (not an Android build)."""

from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ReleaseVersioningContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        cls.workflow = (ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")

    def test_both_property_and_environment_inputs_are_read(self):
        for name in ("releaseVersionName", "releaseVersionCode"):
            self.assertIn(f'providers.gradleProperty("{name}").orNull', self.gradle)
        for name in ("APP_VERSION", "APP_VERSION_CODE"):
            self.assertIn(f'providers.environmentVariable("{name}").orNull', self.gradle)

    def test_properties_take_precedence_as_a_pair(self):
        self.assertIn(
            "releaseVersionNameProperty != null || releaseVersionCodeProperty != null", self.gradle,
        )
        for field in ("Name", "Code"):
            self.assertIn(
                f"if (hasReleaseVersionProperties) releaseVersion{field}Property", self.gradle,
            )
        self.assertIn(
            "require((releaseVersionNameValue == null) == (releaseVersionCodeValue == null))", self.gradle,
        )

    def test_defaults_and_android_fields_remain_wired(self):
        self.assertIn('val releaseVersionName = releaseVersionNameValue ?: "1.0.0"', self.gradle)
        self.assertIn("val releaseVersionCode = if (releaseVersionCodeValue == null) 1 else", self.gradle)
        self.assertIn("versionName = releaseVersionName", self.gradle)
        self.assertIn("versionCode = releaseVersionCode", self.gradle)
        self.assertIn('versionNameSuffix = "-debug"', self.gradle)
        self.assertIn('(defaultConfig.versionName ?: "0").hashCode()', self.gradle)
        self.assertIn("(defaultConfig.versionCode ?: 0).toUInt()", self.gradle)

    def test_input_validation_contract_is_present(self):
        self.assertIn('Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}").matches(releaseVersionName)', self.gradle)
        self.assertIn('Regex("[1-9][0-9]{0,9}").matches(releaseVersionCodeValue)', self.gradle)
        self.assertIn("releaseVersionCodeValue.toIntOrNull()?.takeIf { it in 1..2_100_000_000 }", self.gradle)
        self.assertNotIn("releaseVersionNameValue.trim()", self.gradle)
        self.assertNotIn("releaseVersionCodeValue.trim()", self.gradle)

    def test_legacy_build_passes_the_version_pair_explicitly(self):
        start = self.workflow.index("      - name: Build release APK & AAB")
        end = self.workflow.index("      - name:", start + 10)
        step = self.workflow[start:end]
        self.assertIn('-PreleaseVersionName="$APP_VERSION"', step)
        self.assertIn('-PreleaseVersionCode="$APP_VERSION_CODE"', step)
        self.assertIn('echo "APP_VERSION=$VERSION" >> "$GITHUB_ENV"', self.workflow)
        self.assertIn('echo "APP_VERSION_CODE=$VERSION_CODE" >> "$GITHUB_ENV"', self.workflow)

    def test_release_requires_explicit_selection(self):
        field = re.search(r"      build_release:\n(.*?)(?=      # Off by default:)", self.workflow, re.S)
        self.assertIsNotNone(field)
        self.assertIn("default: false", field.group(1))
        self.assertIn("inputs.build_release &&", self.workflow)


if __name__ == "__main__":
    unittest.main()
