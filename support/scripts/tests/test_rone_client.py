#!/usr/bin/env python3
"""Offline tests for the shared Rone HTTP client.

No test touches the network: the transport and the sleep function are injected,
so retries, failover and throttling are asserted directly.
"""
from __future__ import annotations

import io
import json
import sys
import unittest
import urllib.error
from pathlib import Path

if str(Path(__file__).resolve().parents[3]) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parents[3]))

from support.scripts.datasets.rone_client import (
    API_BASES,
    MAX_ATTEMPTS,
    MAX_RESPONSE_BYTES,
    MIN_REQUEST_INTERVAL_SECONDS,
    AllowlistedRedirectHandler,
    RoneError,
    build_url,
    decode_json_object,
    fetch_pages,
    request_json,
    validated_base,
)


def envelope(records: list[dict[str, object]], total: int | None = None) -> dict[str, object]:
    return {
        "code": 0,
        "message": "OK",
        "data": {"records": records, "total": len(records) if total is None else total},
    }


class BaseAndUrlTests(unittest.TestCase):
    def test_documented_hosts_are_normalised(self) -> None:
        self.assertEqual(validated_base("https://arena.rone.dev/api"), "https://arena.rone.dev")
        self.assertEqual(validated_base(API_BASES[0]), API_BASES[0])

    def test_rejects_unknown_host_plain_http_credentials_and_odd_ports(self) -> None:
        for value, message in (
            ("https://attacker.invalid/api", "documented HTTPS Rone hosts"),
            ("http://arena.rone.dev/api", "documented HTTPS Rone hosts"),
            ("https://user:pass@arena.rone.dev/api", "documented HTTPS Rone hosts"),
            ("https://arena.rone.dev:8443/api", "standard HTTPS port"),
        ):
            with self.subTest(value=value), self.assertRaisesRegex(RoneError, message):
                validated_base(value)

    def test_build_url_keeps_path_and_query(self) -> None:
        url = build_url(API_BASES[0], "/api/heroes/rank", {"days": 7, "rank": "all", "index": 1})
        self.assertTrue(url.startswith("https://arena.fastapicloud.dev/api/heroes/rank?"))
        self.assertIn("days=7", url)
        self.assertIn("index=1", url)

    def test_redirect_handler_rejects_unapproved_hosts(self) -> None:
        handler = AllowlistedRedirectHandler()
        request = urllib.request.Request("https://arena.fastapicloud.dev/api")
        with self.assertRaisesRegex(RoneError, "documented HTTPS Rone hosts"):
            handler.redirect_request(request, None, 302, "Found", {}, "https://attacker.invalid/steal")

    def test_decode_requires_an_object_root(self) -> None:
        with self.assertRaisesRegex(RoneError, "root must be an object"):
            decode_json_object(b"[1, 2]", "/api/heroes")
        with self.assertRaisesRegex(RoneError, "invalid UTF-8 JSON"):
            decode_json_object(b"{not json", "/api/heroes")
        self.assertEqual(decode_json_object(b'{"code": 0}', "/api/heroes"), {"code": 0})


class RequestJsonTests(unittest.TestCase):
    def test_returns_the_envelope_and_passes_params(self) -> None:
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            self.assertEqual(timeout, 15)
            return json.dumps(envelope([{"data": {"hero_id": 122}}])).encode("utf-8")

        payload = request_json("/api/heroes/122", {"lang": "en"}, transport=transport, sleeper=lambda _: None)
        self.assertEqual(payload["data"]["records"][0]["data"]["hero_id"], 122)
        self.assertIn("lang=en", requested[0])

    def test_rejects_a_non_zero_api_code(self) -> None:
        def transport(url: str, timeout: float) -> bytes:
            return json.dumps({"code": 1, "message": "nope"}).encode("utf-8")

        with self.assertRaisesRegex(RoneError, "API code is not integer zero"):
            request_json("/api/heroes/122", transport=transport, sleeper=lambda _: None)


class RetryTests(unittest.TestCase):
    def test_honours_retry_after_on_429_then_succeeds(self) -> None:
        error = urllib.error.HTTPError(
            "https://arena.fastapicloud.dev/api/heroes/122", 429, "slow down", {"Retry-After": "3"}, io.BytesIO(b"")
        )
        calls: list[str] = []
        slept: list[float] = []

        def transport(url: str, timeout: float) -> bytes:
            calls.append(url)
            if len(calls) == 1:
                raise error
            return json.dumps(envelope([])).encode("utf-8")

        request_json("/api/heroes/122", transport=transport, sleeper=slept.append)
        self.assertEqual(len(calls), 2)
        self.assertEqual(slept, [3.0])

    def test_429_without_retry_after_backs_off_and_fails_over_to_mirror(self) -> None:
        calls: list[str] = []
        slept: list[float] = []

        def transport(url: str, timeout: float) -> bytes:
            calls.append(url)
            if len(calls) == 1:
                raise urllib.error.HTTPError(url, 429, "rate limited", {}, io.BytesIO(b""))
            return json.dumps(envelope([])).encode("utf-8")

        request_json("/api/heroes/122", transport=transport, sleeper=slept.append)
        self.assertEqual(len(calls), 2)
        self.assertTrue(calls[0].startswith(API_BASES[0] + "/"))
        self.assertTrue(calls[1].startswith(API_BASES[1] + "/"))
        self.assertEqual(slept, [5.0])

    def test_non_transient_http_error_fails_without_sleeping(self) -> None:
        error = urllib.error.HTTPError(
            "https://arena.fastapicloud.dev/api/heroes/122", 404, "missing", {}, io.BytesIO(b"")
        )
        slept: list[float] = []

        def transport(url: str, timeout: float) -> bytes:
            raise error

        with self.assertRaisesRegex(RoneError, r"HTTP 404 for /api/heroes/122"):
            request_json("/api/heroes/122", transport=transport, sleeper=slept.append)
        self.assertEqual(slept, [])

    def test_503_switches_to_the_alternative_endpoint_the_service_names(self) -> None:
        body = json.dumps({"alternative_endpoint": "https://arena.rone.dev/api"}).encode()
        error = urllib.error.HTTPError(
            "https://arena.fastapicloud.dev/api/heroes/122", 503, "busy", {"Retry-After": "0"}, io.BytesIO(body)
        )
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            if len(requested) == 1:
                raise error
            return json.dumps(envelope([])).encode("utf-8")

        request_json("/api/heroes/122", transport=transport, sleeper=lambda _: None)
        self.assertTrue(requested[0].startswith("https://arena.fastapicloud.dev/"))
        self.assertTrue(requested[1].startswith("https://arena.rone.dev/"))

    def test_503_ignores_an_undocumented_alternative_endpoint(self) -> None:
        body = json.dumps({"alternative_endpoint": "https://attacker.invalid/api"}).encode()
        error = urllib.error.HTTPError(
            "https://arena.fastapicloud.dev/api/heroes/122", 503, "busy", {"Retry-After": "0"}, io.BytesIO(body)
        )
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            if len(requested) == 1:
                raise error
            return json.dumps(envelope([])).encode("utf-8")

        request_json("/api/heroes/122", transport=transport, sleeper=lambda _: None)
        self.assertTrue(all(url.startswith("https://arena.fastapicloud.dev/") for url in requested))

    def test_transport_failure_fails_over_then_gives_up_at_the_ceiling(self) -> None:
        # A transport failure means no response arrived, so there is no 503 body to
        # read a failover hint from: the documented mirror hosts are tried instead of
        # backing off against the same unreachable host.
        requested: list[str] = []
        slept: list[float] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            raise urllib.error.URLError("no route to host")

        with self.assertRaisesRegex(RoneError, "request failed"):
            request_json("/api/heroes/122", transport=transport, sleeper=slept.append)

        # MAX_ATTEMPTS is a ceiling on network calls: with two documented hosts the
        # second attempt fails over to the mirror, the third reuses it, then it stops.
        self.assertEqual(len(requested), MAX_ATTEMPTS)
        self.assertTrue(requested[0].startswith(API_BASES[0] + "/"))
        self.assertTrue(requested[1].startswith(API_BASES[1] + "/"))
        self.assertTrue(requested[2].startswith(API_BASES[1] + "/"))
        # Failover itself must not sleep; only a retry against the same host backs off.
        self.assertEqual(len(slept), 1)

    def test_transport_failure_fails_over_to_the_mirror_and_succeeds(self) -> None:
        # The exact CI shape: the primary's TLS handshake fails. The mirror serves the
        # same code and data (support/docs/main/links.md), so the fetch must not abort.
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            if url.startswith(API_BASES[0] + "/"):
                raise urllib.error.URLError("TLS/SSL connection has been closed (EOF)")
            return json.dumps(envelope([])).encode("utf-8")

        payload = request_json("/api/heroes/122", transport=transport, sleeper=lambda _: None)

        self.assertEqual(payload["code"], 0)
        self.assertEqual(len(requested), 2)
        self.assertTrue(requested[0].startswith(API_BASES[0] + "/"))
        self.assertTrue(requested[1].startswith(API_BASES[1] + "/"))

    def test_failover_host_is_the_one_kept_for_the_next_page(self) -> None:
        # Pagination must continue on whichever host answered, not fall back to the
        # primary for page 2 and fail again.
        requested: list[str] = []
        pages = [
            {"code": 0, "data": {"total": 2, "records": [{"data": {"hero_id": 1}}]}},
            {"code": 0, "data": {"total": 2, "records": [{"data": {"hero_id": 2}}]}},
        ]

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            if url.startswith(API_BASES[0] + "/"):
                raise urllib.error.URLError("connection reset")
            return json.dumps(pages[min(len(requested) - 2, 1)]).encode("utf-8")

        fetch_pages("/api/heroes/rank", {}, transport=transport, sleeper=lambda _: None)

        self.assertTrue(requested[-1].startswith(API_BASES[1] + "/"), requested)


class PaginationTests(unittest.TestCase):
    def test_pages_are_fetched_sequentially_and_throttled(self) -> None:
        rows = [{"data": {"hero_id": hero_id}} for hero_id in (1, 2, 3)]
        bodies = [envelope(rows[:2], total=3), envelope(rows[2:], total=3)]
        requested: list[str] = []
        slept: list[float] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            return json.dumps(bodies[len(requested) - 1]).encode("utf-8")

        pages = fetch_pages("/api/heroes/rank", {"size": 2}, transport=transport, sleeper=slept.append)
        self.assertEqual(len(pages), 2)
        self.assertIn("index=1", requested[0])
        self.assertIn("index=2", requested[1])
        # One throttle pause between the two pages, and nothing else.
        self.assertEqual(slept, [MIN_REQUEST_INTERVAL_SECONDS])

    def test_rejects_a_total_that_changes_mid_fetch(self) -> None:
        bodies = [envelope([{"data": {}}], total=2), envelope([{"data": {}}], total=3)]
        requested: list[str] = []

        def transport(url: str, timeout: float) -> bytes:
            requested.append(url)
            return json.dumps(bodies[len(requested) - 1]).encode("utf-8")

        with self.assertRaisesRegex(RoneError, "total changed"):
            fetch_pages("/api/heroes/rank", {"size": 1}, transport=transport, sleeper=lambda _: None)

    def test_rejects_an_empty_page_before_the_total_is_satisfied(self) -> None:
        def transport(url: str, timeout: float) -> bytes:
            return json.dumps(envelope([], total=2)).encode("utf-8")

        with self.assertRaisesRegex(RoneError, "pagination stopped"):
            fetch_pages("/api/heroes/rank", {"size": 10}, transport=transport, sleeper=lambda _: None)

    def test_rejects_a_response_without_data_total(self) -> None:
        def transport(url: str, timeout: float) -> bytes:
            return json.dumps({"code": 0, "data": {"records": []}}).encode("utf-8")

        with self.assertRaisesRegex(RoneError, "missing valid data.total"):
            fetch_pages("/api/heroes/rank", {"size": 10}, transport=transport, sleeper=lambda _: None)

    def test_response_size_cap_is_exported_for_producers(self) -> None:
        self.assertEqual(MAX_RESPONSE_BYTES, 4 * 1024 * 1024)


if __name__ == "__main__":
    unittest.main()
