"""Offline tests for the isolated Supabase publisher probe."""
import json
import unittest
from unittest.mock import patch

from scripts.probes import test_supabase_publisher as probe


class PublisherProbeTests(unittest.TestCase):
    def test_success_removes_only_exact_generated_object(self):
        def send(method, path, key, body=None):
            if method == "POST":
                self.assertEqual(body, probe.PAYLOAD)
                return 200, b"{}"
            if method == "GET" and key == "sb_secret_test":
                return 200, probe.PAYLOAD
            if method == "GET":
                return 400, b'{"statusCode":"404"}'
            self.assertEqual(method, "DELETE")
            prefixes = json.loads(body)["prefixes"]
            self.assertEqual(len(prefixes), 1)
            self.assertRegex(prefixes[0], r"^publisher-probe/[0-9a-f]{32}\.json$")
            return 200, json.dumps([{"name": prefixes[0]}]).encode()

        with patch.object(probe, "send", side_effect=send):
            probe.run("sb_secret_test", "sb_publishable_test")

    def test_read_failure_still_cleans_up(self):
        def send(method, path, key, body=None):
            if method == "POST":
                return 200, b"{}"
            if method == "GET":
                return 500, b""
            return 200, json.dumps([{"name": json.loads(body)["prefixes"][0]}]).encode()

        with patch.object(probe, "send", side_effect=send) as send_mock, self.assertRaises(probe.Failure):
            probe.run("sb_secret_test", "sb_publishable_test")
        self.assertEqual(send_mock.call_args_list[-1].args[0], "DELETE")

    def test_unconfirmed_upload_is_not_deleted(self):
        with patch.object(probe, "send", return_value=(400, b"")) as send, self.assertRaises(probe.Failure):
            probe.run("sb_secret_test", "sb_publishable_test")
        self.assertEqual(send.call_count, 1)

    def test_cleanup_without_exact_confirmation_fails(self):
        with patch.object(probe, "send", side_effect=[(200, b""), (200, probe.PAYLOAD),
                                                     (404, b""), (200, b"[]")]), \
                self.assertRaises(probe.Failure):
            probe.run("sb_secret_test", "sb_publishable_test")

    def test_bad_credentials_fail_without_network(self):
        with patch.object(probe, "send") as send, self.assertRaises(probe.Failure):
            probe.run("wrong", "sb_publishable_test")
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
        self.assertTrue(probe.is_private_denial(400, b'{"statusCode":404}'))
        self.assertFalse(probe.is_private_denial(400, b'{"message":"bad"}'))
        self.assertFalse(probe.is_private_denial(200, b""))


if __name__ == "__main__":
    unittest.main()
