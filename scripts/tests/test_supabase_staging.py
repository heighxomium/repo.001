"""Offline verification of synthetic staging cleanup behavior."""
import json
import unittest
from unittest.mock import patch

from scripts import test_supabase_staging as probe


class SyntheticStagingTests(unittest.TestCase):
    def test_cleanup_uses_only_expected_generated_objects(self):
        generation = "g-" + "a" * 32
        built = {"files": [{"path": "sample/one.json"}, {"path": "sample/two.json"}]}

        def send(method, path, secret, body):
            self.assertEqual((method, path), ("DELETE", "/storage/v1/object/default"))
            names = json.loads(body)["prefixes"]
            self.assertEqual(set(names), {
                f"dataset-staging/{generation}/files/sample/one.json",
                f"dataset-staging/{generation}/files/sample/two.json",
                f"dataset-staging/{generation}/manifest.json",
            })
            return 200, json.dumps([{"name": name} for name in names]).encode()

        with patch.object(probe.staging, "stage", return_value=(generation, built)), \
                patch.object(probe.probe, "send", side_effect=send):
            self.assertEqual(probe.main(), 0)

    def test_unconfirmed_cleanup_fails(self):
        with patch.object(probe.staging, "stage", return_value=("g-" + "a" * 32, {"files": []})), \
                patch.object(probe.probe, "send", return_value=(200, b"[]")):
            self.assertEqual(probe.main(), 1)


if __name__ == "__main__":
    unittest.main()
