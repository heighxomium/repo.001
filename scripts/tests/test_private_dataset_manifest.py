"""Offline security and determinism checks for private generation manifests."""
import hashlib
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts.delivery import private_dataset_manifest as manifest

GENERATION = "g-" + "a" * 32


class PrivateDatasetManifestTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "catalog" / "items.json").write_bytes(b'{"items":[]}')

    def test_canonical_order_and_hash(self):
        paths = ["catalog/items.json", "catalog/heroes.json"]
        built = manifest.build_manifest(self.root, GENERATION, paths)
        self.assertEqual([row["path"] for row in built["files"]], sorted(paths))
        self.assertEqual(built["files"][0]["sha256"], hashlib.sha256(b'{"heroes":[]}').hexdigest())
        self.assertEqual(manifest.encode_manifest(built), manifest.encode_manifest(
            manifest.build_manifest(self.root, GENERATION, list(reversed(paths)))
        ))

    def test_rejects_unsafe_paths_and_identifiers(self):
        for bad in ("../x.json", "/tmp/x.json", "a//b.json", "a/%2e%2e.json", "a\\b.json", "https://a/x.json"):
            with self.subTest(path=bad), self.assertRaises(manifest.ManifestError):
                manifest.validate_path(bad)
        for bad in ("g-", "../x", "g-" + "A" * 32):
            with self.subTest(generation=bad), self.assertRaises(manifest.ManifestError):
                manifest.build_manifest(self.root, bad, ["catalog/heroes.json"])

    def test_rejects_empty_duplicate_missing_and_oversize(self):
        with self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, [])
        with self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, ["catalog/heroes.json"] * 2)
        with self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, ["catalog/missing.json"])
        with patch.object(manifest, "MAX_FILE_BYTES", 2), self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, ["catalog/heroes.json"])
        (self.root / "empty.json").touch()
        with self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, ["empty.json"])

    def test_rejects_symlinks_in_file_or_directory(self):
        os.symlink(self.root / "catalog" / "heroes.json", self.root / "linked.json")
        os.symlink(self.root / "catalog", self.root / "linked")
        for path in ("linked.json", "linked/heroes.json"):
            with self.subTest(path=path), self.assertRaises(manifest.ManifestError):
                manifest.build_manifest(self.root, GENERATION, [path])

    def test_current_bundled_json_can_be_measured(self):
        root = Path(__file__).resolve().parents[2] / "app/src/main/assets"
        paths = [path.relative_to(root).as_posix() for path in root.rglob("*.json")
                 if path.relative_to(root).as_posix() != "icons/manifest.json"]
        built = manifest.build_manifest(root, GENERATION, paths)
        self.assertEqual(len(built["files"]), len(paths))
        self.assertLess(len(manifest.encode_manifest(built)), manifest.MAX_MANIFEST_BYTES)

    def test_rejects_aggregate_limit(self):
        with patch.object(manifest, "MAX_TOTAL_BYTES", 4), self.assertRaises(manifest.ManifestError):
            manifest.build_manifest(self.root, GENERATION, ["catalog/heroes.json"])


if __name__ == "__main__":
    unittest.main()
