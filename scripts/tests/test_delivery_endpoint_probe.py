#!/usr/bin/env python3
"""Offline tests for the delivery-endpoint probe's classification logic.

The probe itself talks to the live project, so what is testable here is the part that decides
whether an answer is acceptable. That decision is what a real run reports, so it must not be
lenient: a missing `no-store`, an unexpected 200 or an unclassified body all have to come out as
problems.
"""
from __future__ import annotations

import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.probes import test_delivery_endpoint as probe


def _answer(status: int, cache: str = "no-store, private", body: bytes = b"{}") -> probe.Answer:
    return probe.Answer(status=status, cache_control=cache, body=body)


class ClassificationTests(unittest.TestCase):
    def test_a_refusal_with_no_store_passes(self) -> None:
        for status in (401, 403, 404, 405):
            with self.subTest(status=status):
                self.assertEqual(probe.check("case", _answer(status), allowed=(401, 403, 404, 405)), [])

    def test_a_missing_no_store_fails_even_when_the_status_is_right(self) -> None:
        problems = probe.check("case", _answer(401, cache="public, max-age=60"), allowed=(401,))
        self.assertEqual(len(problems), 1)
        self.assertIn("no-store", problems[0])

    def test_an_empty_cache_control_fails(self) -> None:
        self.assertTrue(probe.check("case", _answer(401, cache=""), allowed=(401,)))

    def test_a_success_is_not_accepted_where_a_refusal_is_required(self) -> None:
        problems = probe.check("case", _answer(200), allowed=(401,))
        self.assertEqual(len(problems), 1)
        self.assertIn("HTTP 200", problems[0])

    def test_no_store_is_matched_case_insensitively(self) -> None:
        self.assertEqual(probe.check("case", _answer(401, cache="NO-STORE"), allowed=(401,)), [])

    def test_nearing_cache_directives_do_not_count_as_no_store(self) -> None:
        # A proxy directive that merely mentions the substring must not satisfy the check.
        self.assertTrue(probe.check("case", _answer(401, cache="no-store-not") , allowed=(401,)))
        # ... except that the contract header is exactly "no-store, private", which does pass.
        self.assertEqual(probe.check("case", _answer(401, cache="no-store, private"), allowed=(401,)), [])


class BodyClassificationTests(unittest.TestCase):
    def test_the_body_is_classified_never_echoed(self) -> None:
        secret = b'{"error":"access_revoked","detail":"user 1409ff03 secret value"}'
        # The classified form names the discriminator keys only: no value from the body leaks.
        self.assertEqual(_answer(403, body=secret).classified(), "json{error}")
        self.assertNotIn("1409ff03", _answer(403, body=secret).classified())

    def test_non_json_and_json_shapes_are_described_safely(self) -> None:
        self.assertEqual(_answer(500, body=b"<html>oops</html>").classified(), "non-json")
        self.assertEqual(_answer(200, body=b"[]").classified(), "json[]")
        self.assertEqual(_answer(200, body=b'{"a":1}').classified(), "json{}")

    def test_is_refusal_covers_client_errors_only(self) -> None:
        self.assertTrue(all(probe.is_refusal(status) for status in (400, 401, 403, 404, 429)))
        self.assertFalse(any(probe.is_refusal(status) for status in (200, 201, 204, 500, 503)))


class CredentialShapeTests(unittest.TestCase):
    def test_only_a_publishable_key_is_accepted(self) -> None:
        self.assertTrue(probe.PUBLISHABLE_PATTERN.fullmatch("sb_publishable_SEwCGgolyYpFoS_jZmzsQw_mS2SH53K"))
        self.assertTrue(probe.PUBLISHABLE_PATTERN.fullmatch("sb_anon_abcdefgh12345"))
        # A service key must never be accepted: it would make the probe exercise the wrong path.
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch("sb_secret_abcdefgh12345"))
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch(""))
        self.assertIsNone(probe.PUBLISHABLE_PATTERN.fullmatch("eyJhbGciOiJIUzI1NiJ9.e30.x"))


if __name__ == "__main__":
    unittest.main()
