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

    def test_created_names_are_recorded_in_order(self):
        objects = {}
        created = []

        def request(method, name, secret, data=None):
            if method == "POST":
                objects[name] = data
                return 200, b""
            return 200, objects[name]

        with patch.object(staging, "storage_request", side_effect=request):
            generation, built = staging.stage(
                self.root, ["catalog/items.json", "catalog/heroes.json"], "sb_secret_test", created
            )
        self.assertEqual(
            created,
            [f"datasets/{generation}/files/{entry['path']}" for entry in built["files"]]
            + [f"datasets/{generation}/manifest.json"],
        )

    def test_a_failed_attempt_can_be_rolled_back_exactly(self):
        """discard() deletes only this attempt's objects and confirms each removal."""
        generation = "g-" + "a" * 32
        names = [
            f"datasets/{generation}/files/catalog/heroes.json",
            f"datasets/{generation}/manifest.json",
        ]
        live = {names[0]: b"{}"}  # the first upload landed, the second never did
        calls = []

        def request(method, name, secret, data=None):
            calls.append((method, name))
            if method == "DELETE":
                live.pop(name, None)
                return 200, b""
            return (200, live[name]) if name in live else (404, b"")

        with patch.object(staging, "storage_request", side_effect=request):
            leftovers = staging.discard(generation, names, "sb_secret_test")
        self.assertEqual(leftovers, [])
        # Both the recorded object and the manifest are removed, and nothing else.
        self.assertEqual(
            [name for method, name in calls if method == "DELETE"], names
        )
        # Each delete is followed by a read-back that must find nothing.
        self.assertEqual([method for method, _ in calls], ["DELETE", "GET", "DELETE", "GET"])

    def test_rollback_refuses_an_object_outside_the_generation(self):
        with patch.object(staging, "storage_request") as send:
            with self.assertRaises(staging.StagingError):
                staging.discard(
                    "g-" + "a" * 32,
                    ["datasets/g-" + "b" * 32 + "/files/catalog/heroes.json"],
                    "sb_secret_test",
                )
            with self.assertRaises(staging.StagingError):
                staging.discard("g-" + "a" * 32, ["catalog/heroes.json"], "sb_secret_test")
            with self.assertRaises(staging.StagingError):
                staging.discard("../g-" + "a" * 32, [], "sb_secret_test")
            send.assert_not_called()

    def test_rollback_reports_objects_that_survive(self):
        generation = "g-" + "a" * 32
        name = f"datasets/{generation}/files/catalog/heroes.json"
        # The delete answers 200 but the read-back still finds the object: not confirmed gone.

        def request(method, object_name, secret, data=None):
            return (200, b"") if method == "DELETE" else (200, b"{}")

        with patch.object(staging, "storage_request", side_effect=request):
            leftovers = staging.discard(generation, [name], "sb_secret_test")
        # Both the recorded file and the manifest are attempted (a failure may have created
        # either), and both are reported because neither removal could be confirmed.
        self.assertEqual(
            leftovers,
            sorted([name, f"datasets/{generation}/manifest.json"]),
        )

    def test_manifest_upload_failure_is_reported(self):
        with patch.object(staging, "storage_request", side_effect=[(200, b""), (200, b'{"heroes":[]}'), (500, b"")]), \
                self.assertRaises(staging.StagingError):
            staging.stage(self.root, ["catalog/heroes.json"], "sb_secret_test")


if __name__ == "__main__":
    unittest.main()
