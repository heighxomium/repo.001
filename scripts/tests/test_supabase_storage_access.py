"""Offline tests for the manual Supabase access check."""
import unittest
from unittest.mock import patch

from scripts.probes import test_supabase_storage_access as access


class SupabaseAccessTests(unittest.TestCase):
    def setUp(self):
        self.config = access.Config(
            "https://example.supabase.co", "publishable", "a@example.com", "one", "b@example.com", "two"
        )

    def test_denied_error_responses(self):
        self.assertTrue(access.clearly_denied(400, b'{"statusCode":"404"}'))
        self.assertFalse(access.clearly_denied(400, b'{"message":"bad request"}'))
        self.assertFalse(access.clearly_denied(500, b""))

    def test_positive_and_negative_requests(self):
        with patch.object(access, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            access, "download", side_effect=[(200, b"test"), (404, b""), (401, b"")]
        ):
            access.run(self.config)

    def test_existing_session_baseline_then_same_token_denied(self):
        with patch.object(access, "token_expiry", return_value=10_000), patch.object(
            access.time, "time", return_value=1_000
        ), patch.object(access.time, "sleep"), patch.object(
            access, "download", side_effect=[(200, b"test"), (200, b"test"), (404, b"")]
        ) as download:
            access.test_existing_session(self.config, "same-token")
            self.assertEqual([call.args[1] for call in download.call_args_list], ["same-token"] * 3)

    def test_existing_session_auth_failure_is_inconclusive(self):
        with patch.object(access, "token_expiry", return_value=10_000), patch.object(
            access.time, "time", return_value=1_000
        ), patch.object(access.time, "sleep"), patch.object(
            access, "download", side_effect=[(200, b"test"), (401, b"")]
        ), self.assertRaises(access.TestFailure):
            access.test_existing_session(self.config, "same-token")

    def test_cache_headers_are_allowlisted_and_validated(self):
        captured = {}
        access.capture_cache_headers({
            "Cache-Control": "private, max-age=60", "Age": "42", "CF-Cache-Status": "HIT",
            "Set-Cookie": "secret",
        }, captured)
        self.assertEqual(captured, {
            "Cache-Control": "private, max-age=60", "Age": "42", "CF-Cache-Status": "HIT"
        })
        captured = {}
        access.capture_cache_headers({"Cache-Control": "secret\nvalue", "Age": "12x",
                                      "CF-Cache-Status": "secret"}, captured)
        self.assertEqual(captured, {})

    def test_diagnostics_compare_original_and_fresh_sessions(self):
        with patch.object(access, "token_expiry", return_value=10_000), patch.object(
            access.time, "time", return_value=1_000
        ), patch.object(access.time, "sleep"), patch.object(
            access, "sign_in", return_value="fresh-token"
        ), patch.object(access, "download", side_effect=[
            (200, b"file"), (200, b"file"), (200, b"file"),
            (404, b""), (404, b"")
        ]) as download:
            access.test_cache_diagnostics(self.config, "original-token")
            self.assertEqual([c.args[1] for c in download.call_args_list],
                             ["original-token"] * 4 + ["fresh-token"])
            self.assertEqual([c.kwargs["cache_bust"] for c in download.call_args_list],
                             [False, True, False, True, True])

    def test_diagnostic_auth_failure_is_inconclusive(self):
        with patch.object(access, "download", return_value=(401, b"")):
            self.assertIn("inconclusive", access.diagnostic_result(self.config, "token", "control"))

    def test_download_adds_random_cache_buster(self):
        with patch.object(access, "request", return_value=(200, b"file")) as request:
            access.download(self.config, "token", cache_bust=True, response_headers={})
            self.assertRegex(request.call_args.args[0], r"/test\.txt\?diagnostic=[0-9a-f]{32}$")

    def test_access_endpoint_baseline_and_same_session_revocation(self):
        with patch.object(access, "sign_in", return_value="unapproved"), patch.object(
            access, "access_response", side_effect=[(200, "approved"), (403, "not_approved"),
                (401, "unauthorized"), (200, "approved"), (403, "access_revoked")]
        ) as fetch, patch.object(access, "token_expiry", return_value=10_000), patch.object(
            access.time, "time", return_value=1_000
        ), patch.object(access.time, "sleep"):
            access.test_access_endpoint(self.config, "same-token", "access_existing_session")
            self.assertEqual([call.args[1] for call in fetch.call_args_list],
                             ["same-token", "unapproved", None, "same-token", "same-token"])

    def test_access_other_denial_is_not_revocation(self):
        with patch.object(access, "sign_in", return_value="unapproved"), patch.object(
            access, "access_response", side_effect=[(200, "approved"), (403, "not_approved"),
                (401, "unauthorized"), (403, "not_approved")]
        ), patch.object(access, "token_expiry", return_value=10_000), patch.object(
            access.time, "time", return_value=1_000
        ), patch.object(access.time, "sleep"), self.assertRaises(access.TestFailure):
            access.test_access_endpoint(self.config, "same-token", "access_existing_session")

    def test_direct_denied_requires_both_denials(self):
        with patch.object(access, "sign_in", return_value="approved"), patch.object(
            access, "download", side_effect=[(404, b""), (400, b'{"statusCode":"404"}')]
        ):
            access.run(self.config, "direct_denied")
        with patch.object(access, "sign_in", return_value="approved"), patch.object(
            access, "download", return_value=(200, b"file")
        ), self.assertRaises(access.TestFailure):
            access.run(self.config, "direct_denied")

    def test_function_access_and_direct_checks(self):
        with patch.object(access, "sign_in", return_value="unapproved"), patch.object(
            access, "function_download", side_effect=[(200, b"file"), (403, b""), (401, b"")]
        ), patch.object(access, "download", side_effect=[(200, b"file"), (404, b"")]):
            access.test_function(self.config, "approved", "function_approved")

    def test_function_requires_exact_denial(self):
        with patch.object(access, "sign_in", return_value="unapproved"), patch.object(
            access, "function_download", side_effect=[(200, b"file"), (500, b"")]
        ), self.assertRaises(access.TestFailure):
            access.test_function(self.config, "approved", "function_approved")

    def test_function_same_session_revocation(self):
        with patch.object(access, "sign_in", return_value="unapproved"), patch.object(
            access, "function_download", side_effect=[(200, b"file"), (403, b""), (401, b""),
                                                       (200, b"file"), (403, b"")]
        ) as function_download, patch.object(access, "download", return_value=(404, b"")), patch.object(
            access, "token_expiry", return_value=10_000
        ), patch.object(access.time, "time", return_value=1_000), patch.object(access.time, "sleep"):
            access.test_function(self.config, "same-token", "function_existing_session")
            self.assertEqual([c.args[1] for c in function_download.call_args_list],
                             ["same-token", "unapproved", None, "same-token", "same-token"])

    def test_revoked_user_is_denied(self):
        with patch.object(access, "sign_in", side_effect=["first", "second"]), patch.object(
            access, "download", side_effect=[(404, b""), (404, b""), (401, b"")]
        ):
            access.run(self.config, "revoked")

    def test_revoked_user_still_allowed_fails(self):
        with patch.object(access, "sign_in", side_effect=["first", "second"]), patch.object(
            access, "download", return_value=(200, b"test")
        ), self.assertRaises(access.TestFailure):
            access.run(self.config, "revoked")

    def test_invalid_state_fails(self):
        with self.assertRaises(access.TestFailure):
            access.run(self.config, "unexpected")

    def test_unauthorized_success_fails(self):
        with patch.object(access, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            access, "download", side_effect=[(200, b"test"), (200, b"test")]
        ), self.assertRaises(access.TestFailure):
            access.run(self.config)

    def test_positive_control_must_succeed_before_denials(self):
        with patch.object(access, "sign_in", side_effect=["approved", "unapproved"]), patch.object(
            access, "download", return_value=(404, b"")
        ) as download:
            with self.assertRaises(access.TestFailure):
                access.run(self.config)
            self.assertEqual(download.call_count, 1)

    def test_only_supabase_origin_and_distinct_users(self):
        env = {
            "SUPABASE_URL": "https://example.supabase.co",
            "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
            "TEST_APPROVED_EMAIL": "a@example.com", "TEST_APPROVED_PASSWORD": "one",
            "TEST_UNAPPROVED_EMAIL": "b@example.com", "TEST_UNAPPROVED_PASSWORD": "two",
        }
        with patch.dict("os.environ", env, clear=True):
            self.assertEqual(access.Config.from_env().url, env["SUPABASE_URL"])
            for bad in (
                "http://example.supabase.co", "https://example.supabase.co.evil.test",
                "https://example.supabase.co/path", "https://u@example.supabase.co",
            ):
                with (self.subTest(url=bad), patch.dict("os.environ", {"SUPABASE_URL": bad}),
                      self.assertRaises(access.TestFailure)):
                    access.Config.from_env()
            with patch.dict("os.environ", {"TEST_UNAPPROVED_EMAIL": "A@example.com"}), \
                    self.assertRaises(access.TestFailure):
                access.Config.from_env()


if __name__ == "__main__":
    unittest.main()
