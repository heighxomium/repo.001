"""Offline publisher tests: ordering, bounds, refusal and failure semantics (contract §7)."""
import contextlib
import hashlib
import io
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from support.scripts.delivery import private_dataset_contract as contract
from support.scripts.delivery import private_dataset_publish as publish

GENERATION = "g-" + "c" * 32
DEFAULT_ORIGIN_UNDER_TEST = "https://project.supabase.co"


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

    def active_pointer(self):
        self.calls.append("active_pointer")
        self._maybe_fail("active_pointer")
        return {
            "generation": "g-active",
            "previous1": "g-previous",
            "previous2": None,
            "generation_epoch": self.epoch,
        }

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

    def test_build_only_provenance_on_disk_is_not_an_unexpected_file(self):
        """``icons/manifest.json`` is build-time provenance the app never reads.

        It is written by build_image_assets.py and its ``.webp`` subjects are bundled, so it is not
        in DatasetStore.allPaths and must never be uploaded. Counting it as "unexpected" blocked the
        first real publish (run 48969782624) with 75 files on disk against 74 expected.
        """
        icons = self.root / "icons"
        icons.mkdir()
        (icons / "manifest.json").write_bytes(b'{"files":{}}')
        plan = publish.plan(self.root, ["catalog/heroes.json", "catalog/items.json"], GENERATION)
        self.assertEqual(plan.file_count, 2)
        self.assertNotIn("icons/manifest.json", [entry["path"] for entry in plan.entries])
        self.assertNotIn(b"icons/manifest.json", plan.manifest_bytes)

    def test_any_other_unexpected_json_is_still_refused(self):
        icons = self.root / "icons"
        icons.mkdir()
        (icons / "manifest.json").write_bytes(b'{"files":{}}')
        (icons / "stray.json").write_bytes(b'{}')
        with self.assertRaises(publish.PublishError) as caught:
            publish.plan(self.root, ["catalog/heroes.json", "catalog/items.json"], GENERATION)
        self.assertIn("icons/stray.json", str(caught.exception))
        self.assertNotIn("icons/manifest.json", str(caught.exception))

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

    def test_a_dry_run_needs_no_publisher_but_a_publish_does(self):
        # The key is a capability, and a dry run uses none of it: it plans and reports only. The
        # confirmed path is where the secret must exist, so that is where it is demanded.
        result = publish.publish(
            self.root, self.expected, None, actor="test", confirm=False, generation=GENERATION
        )
        self.assertTrue(result.dry_run)
        self.assertEqual(result.summary["file_count"], len(self.expected))
        with self.assertRaises(publish.PublishError) as caught:
            publish.publish(
                self.root, self.expected, None, actor="test", confirm=True, generation=GENERATION
            )
        self.assertIn("SUPABASE_SECRET_KEY", str(caught.exception))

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
                publish.plan(Path("support/scripts/testdata/private-dataset/fixtures"), None, GENERATION)
            )
        request = captured[0]
        self.assertNotIn("sb_secret_value", request.full_url)
        self.assertEqual(request.get_header("Apikey"), "sb_secret_value")


class ReadBackLimitTests(unittest.TestCase):
    """A read-back must be able to verify a whole dataset file, not just a manifest-sized one.

    Every response used to be read with a manifest-sized cap, so read-back verification of any
    file over 128 KiB compared a truncated body against the manifest and failed. The real publish
    hit this on heroes/academy.json (395,391 bytes) after uploading 74 files.
    """

    def _publisher_with_body(self, body, requested_limits):
        class Response:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *_):
                return False

            def read(self, limit):
                requested_limits.append(limit)
                return body[:limit]

        class Opener:
            def open(self, request, timeout):
                return Response()

        # Stay patched for the whole test: the call happens after this helper returns.
        patcher = patch.object(publish, "build_opener", return_value=Opener())
        patcher.start()
        self.addCleanup(patcher.stop)
        return publish.Publisher(DEFAULT_ORIGIN_UNDER_TEST, "sb_secret_test_value")

    def test_a_file_larger_than_the_manifest_limit_reads_back_whole(self):
        body = b"x" * (contract.MAX_MANIFEST_BYTES * 2 + 17)
        limits = []
        returned = self._publisher_with_body(body, limits).read_back(
            f"datasets/{GENERATION}/files/heroes/academy.json", len(body)
        )
        self.assertEqual(returned, body)
        self.assertEqual(len(returned), len(body))
        self.assertGreater(limits[0], contract.MAX_MANIFEST_BYTES)

    def test_a_body_past_its_limit_is_reported_not_silently_truncated(self):
        limits = []
        publisher = self._publisher_with_body(b"y" * 500, limits)
        with self.assertRaises(publish.PublishError) as caught:
            publisher.read_back(f"datasets/{GENERATION}/files/big.json", 400)
        self.assertIn("exceeded its size limit", str(caught.exception))

    def test_the_default_cap_still_bounds_metadata_calls(self):
        limits = []
        publisher = self._publisher_with_body(b"{}", limits)
        publisher._send("GET", "/rest/v1/dataset_active_generation")
        self.assertEqual(limits[0], contract.MAX_MANIFEST_BYTES + 1)


class CliTests(unittest.TestCase):
    """The command line itself, not just the library under it.

    A dry run used to raise TypeError while printing its summary (`Result.summary` is a field,
    not a method), so it validated everything, printed nothing useful and exited 1. Library-level
    tests could not see it because they never call main().
    """

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "expected.txt").write_text("catalog/heroes.json\n", encoding="utf-8")
        # A confirmed publish proves the key; a dry run needs no key at all, which its own test
        # below covers by emptying this. Keep a well-formed dummy here so these tests exercise the
        # command line rather than credential plumbing.
        patcher = patch.dict(os.environ, {"SUPABASE_SECRET_KEY": "sb_secret_test_only_0000"})
        patcher.start()
        self.addCleanup(patcher.stop)

    def _run(self, **kwargs):
        buffer = io.StringIO()
        with contextlib.redirect_stdout(buffer):
            code = publish.run(**kwargs)
        return code, buffer.getvalue()

    def _dry_run(self, **kwargs):
        return self._run(
            source=self.root,
            expected_file=self.root / "expected.txt",
            confirm=False,
            skip_semantic_validation=True,
            **kwargs,
        )

    def test_a_dry_run_prints_a_machine_readable_summary_and_succeeds(self):
        code, output = self._dry_run()
        self.assertEqual(code, 0)
        line = next(line for line in output.splitlines() if line.startswith("PUBLISH_SUMMARY "))
        summary = json.loads(line[len("PUBLISH_SUMMARY "):])
        self.assertTrue(summary["dry_run"])
        self.assertFalse(summary["activated"])
        self.assertEqual(summary["file_count"], 1)
        self.assertEqual(summary["epoch"], 0)
        self.assertRegex(summary["generation"], r"^g-[0-9a-f]{32}$")
        self.assertRegex(summary["manifest_sha256"], r"^[0-9a-f]{64}$")
        # Still no network: a dry run never touches the transport.
        self.assertEqual(summary["total_bytes"], len(b'{"heroes":[]}'))

    def test_a_dry_run_needs_no_key_at_all(self):
        # A dry run authorizes nothing and writes nothing, so requiring a service key for it would
        # be requiring a secret to run a read-only check. It must work with the key empty or absent.
        for environment in ({"SUPABASE_SECRET_KEY": ""}, {"SUPABASE_SECRET_KEY": "not-a-secret"}):
            with self.subTest(environment=environment), patch.dict(os.environ, environment):
                code, output = self._dry_run()
                self.assertEqual(code, 0)
                self.assertIn("PUBLISH_SUMMARY ", output)

    def test_a_confirmed_publish_without_a_key_refuses(self):
        with patch.dict(os.environ, {"SUPABASE_SECRET_KEY": ""}):
            code, output = self._run(
                source=self.root,
                expected_file=self.root / "expected.txt",
                confirm=True,
                skip_semantic_validation=True,
            )
        self.assertEqual(code, 1)
        self.assertNotIn("PUBLISH_SUMMARY ", output)

    def _run_capturing_both(self, **kwargs):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = publish.run(**kwargs)
        return code, out.getvalue(), err.getvalue()

    def test_the_environment_selects_the_read_only_modes(self):
        """The workflow's mode input reaches the script as PUBLISH_MODE, not as a flag.

        `dry-run` validates and prints the plan without a key; `inspect` reads the active epoch
        and needs one. Same script, same call, different environment.
        """
        with patch.dict(os.environ, {"PUBLISH_MODE": "dry-run"}):
            code, out, _ = self._run_capturing_both(
                source=self.root, expected_file=self.root / "expected.txt",
                skip_semantic_validation=True,
            )
        self.assertEqual(code, 0)
        self.assertIn("PUBLISH_SUMMARY ", out)

        with patch.dict(os.environ, {"PUBLISH_MODE": "inspect", "SUPABASE_SECRET_KEY": ""}):
            code, _, err = self._run_capturing_both(skip_semantic_validation=True)
        self.assertEqual(code, 1)
        self.assertIn("FAIL", err)

    def test_an_expected_epoch_comes_from_the_environment(self):
        with patch.dict(os.environ, {"EXPECTED_EPOCH": "not-a-number"}):
            code, _, err = self._run_capturing_both(
                source=self.root, expected_file=self.root / "expected.txt", confirm=True,
            )
        self.assertEqual(code, 1)
        self.assertIn("EXPECTED_EPOCH", err)

    def test_rollback_reactivates_the_retained_predecessor(self):
        """A publish that activated but failed its sweep has one defined way back (P2.09)."""
        fake = FakePublisher(epoch=7)
        with patch.object(publish.Publisher, "from_env", return_value=fake), patch.dict(
            os.environ, {"PUBLISH_MODE": "rollback", "PUBLISH_ACTOR": "ci:test"}
        ):
            code, out = self._run(skip_semantic_validation=True)
        self.assertEqual(code, 0)
        # The same CAS-guarded call, with the epoch it just read: a pointer that moved in between
        # is refused rather than overwritten.
        self.assertIn("activate g-previous 7", fake.calls)
        summary = json.loads(out.split("PUBLISH_SUMMARY ", 1)[1].splitlines()[0])
        self.assertEqual(summary["action"], "rollback")
        self.assertEqual(summary["generation"], "g-previous")
        self.assertEqual(summary["replaced"], "g-active")

    def test_rollback_without_a_retained_predecessor_fails(self):
        fake = FakePublisher()
        fake.active_pointer = lambda: {
            "generation": "g-active",
            "previous1": None,
            "generation_epoch": 2,
        }
        with patch.object(publish.Publisher, "from_env", return_value=fake), patch.dict(
            os.environ, {"PUBLISH_MODE": "rollback"}
        ):
            code, _, err = self._run_capturing_both(skip_semantic_validation=True)
        self.assertEqual(code, 1)
        self.assertIn("no retained predecessor", err)
        self.assertFalse(any(call.startswith("activate ") for call in fake.calls))

    def test_an_unknown_mode_is_refused_before_any_request(self):
        """`PUBLISH_MODE=publsh` used to fall through to a real publish."""
        fake = FakePublisher()
        with patch.object(publish.Publisher, "from_env", return_value=fake), patch.dict(
            os.environ, {"PUBLISH_MODE": "publsh"}
        ):
            code, _, err = self._run_capturing_both(
                source=self.root,
                expected_file=self.root / "expected.txt",
                skip_semantic_validation=True,
            )
        self.assertEqual(code, 1)
        self.assertIn("unknown PUBLISH_MODE", err)
        self.assertEqual(fake.calls, [])

    def test_inspect_without_a_key_refuses(self):
        with patch.dict(os.environ, {"SUPABASE_SECRET_KEY": ""}):
            code, output = self._run(inspect=True, skip_semantic_validation=True)
        self.assertEqual(code, 1)
        self.assertNotIn("PUBLISH_SUMMARY ", output)


if __name__ == "__main__":
    unittest.main()
