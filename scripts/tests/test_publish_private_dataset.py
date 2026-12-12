"""Offline publisher tests: ordering, bounds, refusal and failure semantics (contract §7)."""
import hashlib
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts import private_dataset_contract as contract
from scripts import private_dataset_publish as publish

GENERATION = "g-" + "c" * 32


class FakePublisher:
    """Records the exact call sequence; no network."""

    def __init__(self, epoch=3, fail_on=None, corrupt=None, activate_epoch=None):
        self.secret = "sb_secret_test_value"
        self.epoch = epoch
        self.fail_on = fail_on
        self.corrupt = corrupt
        self.activate_epoch = activate_epoch
        self.objects = {}
        self.calls = []

    def _maybe_fail(self, name):
        if self.fail_on == name:
            raise publish.PublishError(f"injected failure at {name}")

    def current_epoch(self):
        self.calls.append("current_epoch")
        return self.epoch

    def upload(self, object_name, payload):
        self.calls.append(f"upload {object_name}")
        self._maybe_fail("upload")
        if object_name in self.objects:
            raise publish.PublishError("refusing to overwrite an immutable object")
        self.objects[object_name] = payload

    def read_back(self, object_name, limit):
        self.calls.append(f"read_back {object_name}")
        self._maybe_fail("read_back")
        data = self.objects.get(object_name)
        if data is None:
            raise publish.PublishError("missing")
        if self.corrupt == object_name:
            return data + b"x"
        return data

    def insert_generation(self, plan, actor):
        self.calls.append("insert_generation")
        self._maybe_fail("insert_generation")

    def commit_generation(self, plan):
        self.calls.append("commit_generation")
        self._maybe_fail("commit_generation")

    def activate(self, generation, actor, expected_epoch):
        self.calls.append(f"activate {generation} {expected_epoch}")
        self._maybe_fail("activate")
        if self.activate_epoch is not None and self.activate_epoch != expected_epoch:
            raise publish.PublishError("stale activation epoch")
        return {"generation": generation, "previous1": None, "previous2": None, "generation_epoch": expected_epoch + 1}


class PlannerTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "catalog" / "items.json").write_bytes(b'{"items":[]}')

    def test_plan_is_deterministic_and_validates(self):
        first = publish.plan(self.root, ["catalog/items.json", "catalog/heroes.json"], GENERATION)
        second = publish.plan(self.root, ["catalog/heroes.json", "catalog/items.json"], GENERATION)
        self.assertEqual(first.manifest_bytes, second.manifest_bytes)
        self.assertEqual(first.manifest_sha256, hashlib.sha256(first.manifest_bytes).hexdigest())
        self.assertEqual(first.file_count, 2)
        contract.validate_manifest(first.manifest, expected_generation=GENERATION)

    def test_plan_rejects_missing_unexpected_unsafe_and_symlink_inputs(self):
        with self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["catalog/heroes.json", "catalog/missing.json"], GENERATION)
        with self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["catalog/heroes.json"], GENERATION)  # items.json is unexpected
        with self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["../escape.json"], GENERATION)
        os.symlink(self.root / "catalog" / "heroes.json", self.root / "linked.json")
        with self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["linked.json"], GENERATION)

    def test_plan_rejects_duplicate_and_oversized_sets(self):
        with self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["catalog/heroes.json", "catalog/heroes.json"], GENERATION)
        with patch.object(contract, "MAX_FILE_BYTES", 2), self.assertRaises(publish.PublishError):
            publish.plan(self.root, ["catalog/heroes.json"], GENERATION)

    def test_expected_set_mismatch_is_refused(self):
        built = publish.plan(self.root, ["catalog/heroes.json", "catalog/items.json"], GENERATION)
        publish.verify_expected_set(built, ["catalog/heroes.json", "catalog/items.json"])
        with self.assertRaises(publish.PublishError):
            publish.verify_expected_set(built, ["catalog/heroes.json"])

    def test_generation_is_minted_and_valid(self):
        generation = publish.new_generation()
        contract.validate_generation(generation)
        self.assertNotEqual(generation, publish.new_generation())


class PublishSequenceTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "catalog" / "items.json").write_bytes(b'{"items":[]}')
        self.expected = ["catalog/heroes.json", "catalog/items.json"]

    def test_dry_run_uploads_nothing(self):
        publisher = FakePublisher()
        result = publish.publish(
            self.root, self.expected, publisher, actor="test", confirm=False, generation=GENERATION
        )
        self.assertTrue(result.dry_run)
        self.assertFalse(result.activated)
        self.assertEqual(publisher.calls, [])

    def test_successful_publish_order_is_file_readback_then_manifest_then_commit_then_activate(self):
        publisher = FakePublisher(epoch=3)
        result = publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertTrue(result.activated)
        self.assertEqual(result.epoch, 4)
        calls = publisher.calls
        self.assertEqual(calls[0], "current_epoch")
        manifest_upload = calls.index(f"upload datasets/{GENERATION}/manifest.json")
        self.assertEqual(calls[-2], "commit_generation")
        self.assertEqual(calls[-1], f"activate {GENERATION} 3")
        # Every file upload is immediately read back, and every file comes before the manifest.
        for entry in self.expected:
            upload_index = calls.index(f"upload datasets/{GENERATION}/files/{entry}")
            self.assertEqual(calls[upload_index + 1], f"read_back datasets/{GENERATION}/files/{entry}")
            self.assertLess(upload_index, manifest_upload)
        self.assertLess(manifest_upload, calls.index("commit_generation"))
        self.assertEqual(calls.index("insert_generation"), manifest_upload - 1)

    def test_epoch_mismatch_refuses_before_any_upload(self):
        publisher = FakePublisher(epoch=9)
        with self.assertRaises(publish.PublishError):
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True,
                            expected_epoch=3, generation=GENERATION)
        self.assertEqual(publisher.calls, ["current_epoch"])
        self.assertEqual(publisher.objects, {})

    def test_readback_mismatch_never_commits_or_activates(self):
        publisher = FakePublisher(corrupt=f"datasets/{GENERATION}/files/catalog/items.json")
        with self.assertRaises(publish.PublishError):
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertNotIn("commit_generation", publisher.calls)
        self.assertFalse(any(call.startswith("activate") for call in publisher.calls))
        self.assertNotIn(f"upload datasets/{GENERATION}/manifest.json", publisher.calls)

    def test_manifest_upload_failure_never_commits(self):
        publisher = FakePublisher(fail_on="upload")
        with self.assertRaises(publish.PublishError):
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertNotIn("commit_generation", publisher.calls)

    def test_activation_failure_reports_that_the_generation_was_committed(self):
        publisher = FakePublisher(fail_on="activate")
        with self.assertRaises(publish.PublishError) as caught:
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertIn("committed", str(caught.exception))
        self.assertIn("activation not confirmed", str(caught.exception))

    def test_commit_failure_says_the_pointer_is_untouched(self):
        publisher = FakePublisher(fail_on="commit_generation")
        with self.assertRaises(publish.PublishError) as caught:
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertIn("pointer untouched", str(caught.exception))

    def test_semantic_validator_runs_before_upload_and_can_refuse(self):
        seen = []

        def validator(root):
            seen.append(root)
            raise publish.PublishError("semantics failed")

        publisher = FakePublisher()
        with self.assertRaises(publish.PublishError):
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True,
                            semantic_validator=validator, generation=GENERATION)
        self.assertEqual(seen, [self.root.resolve()])
        self.assertEqual(publisher.calls, [])

    def test_a_changed_file_is_refused_before_upload(self):
        publisher = FakePublisher()
        original = publish.plan

        def plan_then_change(*args, **kwargs):
            result = original(*args, **kwargs)
            (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[1]}')
            return result

        with patch.object(publish, "plan", side_effect=plan_then_change), self.assertRaises(publish.PublishError):
            publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        self.assertEqual(publisher.objects, {})

    def test_upload_builds_only_contract_object_names(self):
        publisher = FakePublisher()
        publish.publish(self.root, self.expected, publisher, actor="test", confirm=True, generation=GENERATION)
        for name in publisher.objects:
            self.assertTrue(name.startswith(f"datasets/{GENERATION}/"), name)
            self.assertNotIn("..", name)
            self.assertNotIn("//", name)


class CredentialTests(unittest.TestCase):
    def test_secret_validation_and_origin(self):
        env = {"SUPABASE_URL": "https://abc.supabase.co", "SUPABASE_SECRET_KEY": "sb_secret_x"}
        with patch.dict(os.environ, env, clear=False):
            publisher = publish.Publisher.from_env()
            self.assertEqual(publisher.origin, "https://abc.supabase.co")
        for origin in ("http://abc.supabase.co", "https://abc.supabase.co.evil.com", "https://user@abc.supabase.co"):
            with self.subTest(origin=origin), patch.dict(os.environ, {"SUPABASE_URL": origin}, clear=False), \
                    self.assertRaises(publish.PublishError):
                publish.Publisher.from_env()

    def test_requests_never_carry_the_secret_in_the_url(self):
        publisher = publish.Publisher(origin="https://abc.supabase.co", secret="sb_secret_value")
        captured = []

        class Response:
            status = 204

            def read(self, _n):
                return b""

            def __enter__(self):
                return self

            def __exit__(self, *_):
                return False

        def fake_open(request, timeout):
            captured.append(request)
            return Response()

        with patch.object(publish, "build_opener") as opener:
            opener.return_value.open = fake_open
            publisher.commit_generation(
                publish.plan(Path("scripts/testdata/private-dataset/fixtures"), None, GENERATION)
            )
        request = captured[0]
        self.assertNotIn("sb_secret_value", request.full_url)
        self.assertEqual(request.get_header("Apikey"), "sb_secret_value")


if __name__ == "__main__":
    unittest.main()
