"""Offline tests for the grouped Supabase Storage probes: publisher, staging and access.

None of these touch the network: every request goes through a patched opener, and what is asserted
is the verdict the probe would print -- permissions, byte-identical read-back, and a clean removal.
"""

import json
import unittest
from unittest.mock import patch

from support.scripts.probes import storage_probes as probe


class PublisherProbeTests(unittest.TestCase):
    def test_success_removes_only_exact_generated_object(self):
        def send(method, path, key, body=None):
            if method == "POST":
                self.assertEqual(body, probe.PUBLISHER_PAYLOAD)
                return 200, b"{}"
            if method == "GET" and key == "sb_secret_test":
                return 200, probe.PUBLISHER_PAYLOAD
            if method == "GET":
                return 400, b'{"statusCode":"404"}'
            self.assertEqual(method, "DELETE")
            prefixes = json.loads(body)["prefixes"]
            self.assertEqual(len(prefixes), 1)
            self.assertRegex(prefixes[0], r"^publisher-probe/[0-9a-f]{32}\.json$")
            return 200, json.dumps([{"name": prefixes[0]}]).encode()

        with patch.object(probe, "send", side_effect=send):
            probe.run_publisher("sb_secret_test", "sb_publishable_test")

    def test_read_failure_still_cleans_up(self):
        def send(method, path, key, body=None):
            if method == "POST":
                return 200, b"{}"
            if method == "GET":
                return 500, b""
            return 200, json.dumps([{"name": json.loads(body)["prefixes"][0]}]).encode()

        with patch.object(probe, "send", side_effect=send) as send_mock, self.assertRaises(probe.ProbeFailure):
            probe.run_publisher("sb_secret_test", "sb_publishable_test")
        self.assertEqual(send_mock.call_args_list[-1].args[0], "DELETE")

    def test_unconfirmed_upload_is_not_deleted(self):
        with patch.object(probe, "send", return_value=(400, b"")) as send, self.assertRaises(probe.ProbeFailure):
            probe.run_publisher("sb_secret_test", "sb_publishable_test")
        self.assertEqual(send.call_count, 1)

    def test_cleanup_without_exact_confirmation_fails(self):
        with patch.object(probe, "send", side_effect=[(200, b""), (200, probe.PUBLISHER_PAYLOAD),
                                                     (404, b""), (200, b"[]")]), \
                self.assertRaises(probe.ProbeFailure):
            probe.run_publisher("sb_secret_test", "sb_publishable_test")

    def test_bad_credentials_fail_without_network(self):
        with patch.object(probe, "send") as send, self.assertRaises(probe.ProbeFailure):
            probe.run_publisher("wrong", "sb_publishable_test")
        send.assert_not_called()

    def test_secret_uses_apikey_header_not_bearer_or_url(self):
        class Response:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def read(self, limit):
                return b"{}"

        class Opener:
            def open(self, request, timeout):
                self_test.assertEqual(request.get_header("Apikey"), "sb_secret_test")
                self_test.assertIsNone(request.get_header("Authorization"))
                self_test.assertNotIn("sb_secret_test", request.full_url)
                return Response()

        self_test = self
        with patch.object(probe, "build_opener", return_value=Opener()):
            self.assertEqual(probe.send("GET", "/storage/v1/object/default/probe", "sb_secret_test"), (200, b"{}"))

    def test_private_denial_requires_structured_400(self):
        self.assertTrue(probe.clearly_denied(400, b'{"statusCode":404}'))
        self.assertFalse(probe.clearly_denied(400, b'{"message":"bad"}'))
        self.assertFalse(probe.clearly_denied(200, b""))


class SyntheticStagingTests(unittest.TestCase):
    generation = "g-" + "a" * 32

    def _stage(self, created):
        """A stand-in for staging.stage that records the objects it 'uploaded'."""

        def fake_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            return type(self).generation, {
                "files": [{"path": path} for path in expected]
            }

        return fake_stage

    def test_success_path_removes_exactly_what_the_attempt_created(self):
        created = [
            f"datasets/{self.generation}/files/sample/one.json",
            f"datasets/{self.generation}/files/sample/two.json",
            f"datasets/{self.generation}/manifest.json",
        ]
        discarded = {}

        def fake_discard(generation, names, secret):
            discarded["generation"] = generation
            discarded["names"] = list(names)
            return []  # every removal confirmed

        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", side_effect=fake_discard):
            self.assertEqual(probe.staging_probe(), 0)

        self.assertEqual(discarded["generation"], self.generation)
        # Only the recorded objects are passed on, and everything that was created is included.
        self.assertEqual(discarded["names"], created)

    def test_a_clean_stage_can_still_fail_on_cleanup(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]
        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", return_value=[created[0]]):
            self.assertEqual(probe.staging_probe(), 1)

    def test_cleanup_that_cannot_run_is_a_failure(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]

        def boom(generation, names, secret):
            raise probe.staging.StagingError("Bulk delete returned HTTP 403.")

        with patch.object(probe.staging, "stage", side_effect=self._stage(created)), \
                patch.object(probe.staging, "discard", side_effect=boom):
            self.assertEqual(probe.staging_probe(), 1)

    def test_a_failed_stage_rolls_back_what_it_wrote(self):
        created = [
            f"datasets/{self.generation}/files/sample/one.json",
            f"datasets/{self.generation}/files/sample/two.json",
        ]
        rolled_back = {}

        def failing_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            raise probe.staging.StagingError("Upload of the file object returned HTTP 500.")

        def fake_discard(generation, names, secret):
            rolled_back["names"] = list(names)
            return []

        with patch.object(probe.staging, "stage", side_effect=failing_stage), \
                patch.object(probe.staging, "discard", side_effect=fake_discard):
            # The stage failed, so the probe exits non-zero -- but it must not leave orphans.
            self.assertEqual(probe.staging_probe(), 1)
        self.assertEqual(rolled_back["names"], created)

    def test_a_failed_stage_that_cannot_roll_back_says_so(self):
        created = [f"datasets/{self.generation}/files/sample/one.json"]

        def failing_stage(root, expected, secret, created_out=None):
            if created_out is not None:
                created_out.extend(created)
            raise probe.staging.StagingError("Upload of the manifest object returned HTTP 500.")

        def boom(generation, names, secret):
            raise probe.staging.StagingError("Bulk delete returned HTTP 403.")

        with patch.object(probe.staging, "stage", side_effect=failing_stage), \
                patch.object(probe.staging, "discard", side_effect=boom):
            self.assertEqual(probe.staging_probe(), 1)


class SupabaseAccessTests(unittest.TestCase):
    def setUp(self):
        self.config = probe.Config(
            "https://example.supabase.co", "publishable", "a@example.com", "one", "b@example.com", "two"
        )

    def test_denied_error_responses(self):
        self.assertTrue(probe.clearly_denied(400, b'{"statusCode":"404"}'))
        self.assertFalse(probe.clearly_denied(400, b'{"message":"bad request"}'))
        self.assertFalse(probe.clearly_denied(500, b""))

    def test_positive_and_negative_requests(self):
        with patch.object(probe, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            probe, "download", side_effect=[(200, b"test"), (404, b""), (401, b"")]
        ):
            probe.run_access(self.config)

    def test_existing_session_baseline_then_same_token_denied(self):
        with patch.object(probe, "token_expiry", return_value=10_000), patch.object(
            probe.time, "time", return_value=1_000
        ), patch.object(probe.time, "sleep"), patch.object(
            probe, "download", side_effect=[(200, b"test"), (200, b"test"), (404, b"")]
        ) as download:
            probe.test_existing_session(self.config, "same-token")
            self.assertEqual([call.args[1] for call in download.call_args_list], ["same-token"] * 3)

    def test_existing_session_auth_failure_is_inconclusive(self):
        with patch.object(probe, "token_expiry", return_value=10_000), patch.object(
            probe.time, "time", return_value=1_000
        ), patch.object(probe.time, "sleep"), patch.object(
            probe, "download", side_effect=[(200, b"test"), (401, b"")]
        ), self.assertRaises(probe.ProbeFailure):
            probe.test_existing_session(self.config, "same-token")

    def test_cache_headers_are_allowlisted_and_validated(self):
        captured = {}
        probe.capture_cache_headers({
            "Cache-Control": "private, max-age=60", "Age": "42", "CF-Cache-Status": "HIT",
            "Set-Cookie": "secret",
        }, captured)
        self.assertEqual(captured, {
            "Cache-Control": "private, max-age=60", "Age": "42", "CF-Cache-Status": "HIT"
        })
        captured = {}
        probe.capture_cache_headers({"Cache-Control": "secret\nvalue", "Age": "12x",
                                      "CF-Cache-Status": "secret"}, captured)
        self.assertEqual(captured, {})

    def test_diagnostics_compare_original_and_fresh_sessions(self):
        with patch.object(probe, "token_expiry", return_value=10_000), patch.object(
            probe.time, "time", return_value=1_000
        ), patch.object(probe.time, "sleep"), patch.object(
            probe, "sign_in", return_value="fresh-token"
        ), patch.object(probe, "download", side_effect=[
            (200, b"file"), (200, b"file"), (200, b"file"),
            (404, b""), (404, b"")
        ]) as download:
            probe.test_cache_diagnostics(self.config, "original-token")
            self.assertEqual([c.args[1] for c in download.call_args_list],
                             ["original-token"] * 4 + ["fresh-token"])
            self.assertEqual([c.kwargs["cache_bust"] for c in download.call_args_list],
                             [False, True, False, True, True])

    def test_diagnostic_auth_failure_is_inconclusive(self):
        with patch.object(probe, "download", return_value=(401, b"")):
            self.assertIn("inconclusive", probe.diagnostic_result(self.config, "token", "control"))

    def test_download_adds_random_cache_buster(self):
        with patch.object(probe, "request", return_value=(200, b"file")) as request:
            probe.download(self.config, "token", cache_bust=True, response_headers={})
            self.assertRegex(request.call_args.args[0], r"/test\.txt\?diagnostic=[0-9a-f]{32}$")

    def test_access_endpoint_baseline_and_same_session_revocation(self):
        with patch.object(probe, "sign_in", return_value="unapproved"), patch.object(
            probe, "access_response", side_effect=[(200, "approved"), (403, "not_approved"),
                (401, "unauthorized"), (200, "approved"), (403, "access_revoked")]
        ) as fetch, patch.object(probe, "token_expiry", return_value=10_000), patch.object(
            probe.time, "time", return_value=1_000
        ), patch.object(probe.time, "sleep"):
            probe.test_access_endpoint(self.config, "same-token", "access_existing_session")
            self.assertEqual([call.args[1] for call in fetch.call_args_list],
                             ["same-token", "unapproved", None, "same-token", "same-token"])

    def test_access_other_denial_is_not_revocation(self):
        with patch.object(probe, "sign_in", return_value="unapproved"), patch.object(
            probe, "access_response", side_effect=[(200, "approved"), (403, "not_approved"),
                (401, "unauthorized"), (403, "not_approved")]
        ), patch.object(probe, "token_expiry", return_value=10_000), patch.object(
            probe.time, "time", return_value=1_000
        ), patch.object(probe.time, "sleep"), self.assertRaises(probe.ProbeFailure):
            probe.test_access_endpoint(self.config, "same-token", "access_existing_session")

    def test_direct_denied_requires_both_denials(self):
        with patch.object(probe, "sign_in", return_value="approved"), patch.object(
            probe, "download", side_effect=[(404, b""), (400, b'{"statusCode":"404"}')]
        ):
            probe.run_access(self.config, "direct_denied")
        with patch.object(probe, "sign_in", return_value="approved"), patch.object(
            probe, "download", return_value=(200, b"file")
        ), self.assertRaises(probe.ProbeFailure):
            probe.run_access(self.config, "direct_denied")

    def test_function_access_and_direct_checks(self):
        with patch.object(probe, "sign_in", return_value="unapproved"), patch.object(
            probe, "function_download", side_effect=[(200, b"file"), (403, b""), (401, b"")]
        ), patch.object(probe, "download", side_effect=[(200, b"file"), (404, b"")]):
            probe.test_function(self.config, "approved", "function_approved")

    def test_function_requires_exact_denial(self):
        with patch.object(probe, "sign_in", return_value="unapproved"), patch.object(
            probe, "function_download", side_effect=[(200, b"file"), (500, b"")]
        ), self.assertRaises(probe.ProbeFailure):
            probe.test_function(self.config, "approved", "function_approved")

    def test_function_same_session_revocation(self):
        with patch.object(probe, "sign_in", return_value="unapproved"), patch.object(
            probe, "function_download", side_effect=[(200, b"file"), (403, b""), (401, b""),
                                                       (200, b"file"), (403, b"")]
        ) as function_download, patch.object(probe, "download", return_value=(404, b"")), patch.object(
            probe, "token_expiry", return_value=10_000
        ), patch.object(probe.time, "time", return_value=1_000), patch.object(probe.time, "sleep"):
            probe.test_function(self.config, "same-token", "function_existing_session")
            self.assertEqual([c.args[1] for c in function_download.call_args_list],
                             ["same-token", "unapproved", None, "same-token", "same-token"])

    def test_revoked_user_is_denied(self):
        with patch.object(probe, "sign_in", side_effect=["first", "second"]), patch.object(
            probe, "download", side_effect=[(404, b""), (404, b""), (401, b"")]
        ):
            probe.run_access(self.config, "revoked")

    def test_revoked_user_still_allowed_fails(self):
        with patch.object(probe, "sign_in", side_effect=["first", "second"]), patch.object(
            probe, "download", return_value=(200, b"test")
        ), self.assertRaises(probe.ProbeFailure):
            probe.run_access(self.config, "revoked")

    def test_invalid_state_fails(self):
        with self.assertRaises(probe.ProbeFailure):
            probe.run_access(self.config, "unexpected")

    def test_unauthorized_success_fails(self):
        with patch.object(probe, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            probe, "download", side_effect=[(200, b"test"), (200, b"test")]
        ), self.assertRaises(probe.ProbeFailure):
            probe.run_access(self.config)

    def test_positive_control_must_succeed_before_denials(self):
        with patch.object(probe, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            probe, "download", return_value=(404, b"")
        ) as download:
            with self.assertRaises(probe.ProbeFailure):
                probe.run_access(self.config)
            self.assertEqual(download.call_count, 1)

    def test_only_supabase_origin_and_distinct_users(self):
        env = {
            "SUPABASE_URL": "https://example.supabase.co",
            "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
            "TEST_APPROVED_EMAIL": "a@example.com", "TEST_APPROVED_PASSWORD": "one",
            "TEST_UNAPPROVED_EMAIL": "b@example.com", "TEST_UNAPPROVED_PASSWORD": "two",
        }
        with patch.dict("os.environ", env, clear=True):
            self.assertEqual(probe.Config.from_env().url, env["SUPABASE_URL"])
            for bad in (
                "http://example.supabase.co", "https://example.supabase.co.evil.test",
                "https://example.supabase.co/path", "https://u@example.supabase.co",
            ):
                with (self.subTest(url=bad), patch.dict("os.environ", {"SUPABASE_URL": bad}),
                      self.assertRaises(probe.ProbeFailure)):
                    probe.Config.from_env()
            with patch.dict("os.environ", {"TEST_UNAPPROVED_EMAIL": "A@example.com"}), \
                    self.assertRaises(probe.ProbeFailure):
                probe.Config.from_env()

if __name__ == "__main__":
    unittest.main()
