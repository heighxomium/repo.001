"""Offline staging tests; no credentials or network required."""
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import private_dataset_staging as staging


class StagingTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "catalog" / "items.json").write_bytes(b'{"items":[]}')

    def test_stages_files_then_manifest_and_never_activates(self):
        objects = {}
        calls = []

        def request(method, name, secret, data=None):
            calls.append((method, name))
            if method == "POST":
                self.assertNotIn(name, objects)
                objects[name] = data
                return 200, b""
            return 200, objects[name]

        with patch.object(staging, "storage_request", side_effect=request):
            generation, built = staging.stage(
                self.root, ["catalog/items.json", "catalog/heroes.json"], "sb_secret_test"
            )
        self.assertEqual(built["generation"], generation)
        self.assertEqual(len(calls), 6)
        self.assertTrue(calls[-1][1].endswith("/manifest.json"))
        self.assertEqual(calls[-2][0], "POST")
        self.assertTrue(all(name.startswith("datasets/g-") for _, name in calls))

    def test_failed_readback_never_uploads_manifest(self):
        with patch.object(staging, "storage_request", side_effect=[(200, b""), (200, b"wrong")]) as send, \
                self.assertRaises(staging.StagingError):
            staging.stage(self.root, ["catalog/heroes.json"], "sb_secret_test")
        self.assertEqual(send.call_count, 2)
        self.assertFalse(any("manifest.json" in call.args[1] for call in send.call_args_list))

    def test_rejects_invalid_secret_and_paths_before_network(self):
        with patch.object(staging, "storage_request") as send:
            with self.assertRaises(staging.StagingError):
                staging.stage(self.root, ["catalog/heroes.json"], "wrong")
            with self.assertRaises(staging.StagingError):
                staging.stage(self.root, ["../bad.json"], "sb_secret_test")
            send.assert_not_called()

    def test_changed_file_is_rejected_before_upload(self):
        original = staging.manifest.build_manifest

        def build(*args):
            result = original(*args)
            (self.root / "catalog" / "heroes.json").write_bytes(b"bad")
            return result

        with patch.object(staging.manifest, "build_manifest", side_effect=build), \
                patch.object(staging, "storage_request") as send, self.assertRaises(staging.StagingError):
            staging.stage(self.root, ["catalog/heroes.json"], "sb_secret_test")
        send.assert_not_called()

    def test_manifest_upload_failure_is_reported(self):
        with patch.object(staging, "storage_request", side_effect=[(200, b""), (200, b'{"heroes":[]}'), (500, b"")]), \
                self.assertRaises(staging.StagingError):
            staging.stage(self.root, ["catalog/heroes.json"], "sb_secret_test")


if __name__ == "__main__":
    unittest.main()
