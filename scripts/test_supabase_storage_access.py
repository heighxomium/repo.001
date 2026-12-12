#!/usr/bin/env python3
"""Check real Supabase Storage access with two disposable test accounts.

Configuration is passed only through environment variables; no credentials, tokens,
response bodies or full request URLs are printed. Run against test data only.
"""
from __future__ import annotations

import base64
import json
import os
import re
import secrets
import sys
import time
from dataclasses import dataclass
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

MAX_BODY_BYTES = 1024 * 1024
TIMEOUT_SECONDS = 20


class TestFailure(Exception):
    """An intentionally non-sensitive failure message."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


@dataclass(frozen=True)
class Config:
    url: str
    publishable_key: str
    approved_email: str
    approved_password: str
    unapproved_email: str
    unapproved_password: str

    @classmethod
    def from_env(cls) -> Config:
        names = (
            "SUPABASE_URL", "SUPABASE_PUBLISHABLE_KEY", "TEST_APPROVED_EMAIL",
            "TEST_APPROVED_PASSWORD", "TEST_UNAPPROVED_EMAIL", "TEST_UNAPPROVED_PASSWORD",
        )
        values = [os.environ.get(name, "").strip() for name in names]
        missing = [name for name, value in zip(names, values, strict=True) if not value]
        if missing:
            raise TestFailure("Missing configuration: " + ", ".join(missing))
        try:
            url = urlsplit(values[0])
            port = url.port
        except ValueError:
            raise TestFailure("SUPABASE_URL must be a valid HTTPS project origin.") from None
        if (
            url.scheme != "https" or url.username is not None or url.password is not None
            or port is not None or url.path not in ("", "/") or url.query or url.fragment
            or not re.fullmatch(r"[a-z0-9-]+\.supabase\.co", url.hostname or "")
        ):
            raise TestFailure("SUPABASE_URL must be the HTTPS project origin on supabase.co.")
        if values[2].casefold() == values[4].casefold():
            raise TestFailure("Approved and unapproved test accounts must be different.")
        if not values[1].startswith("sb_publishable_"):
            raise TestFailure("Use a Supabase sb_publishable_ key, not a secret or legacy key.")
        return cls(values[0].rstrip("/"), *values[1:])


def request(
    url: str, headers: dict[str, str], body: bytes | None = None,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    """Perform one bounded HTTPS request; never propagate request/response details."""
    req = Request(url, data=body, headers=headers, method="POST" if body is not None else "GET")
    try:
        with build_opener(NoRedirect()).open(req, timeout=TIMEOUT_SECONDS) as response:
            if response_headers is not None:
                capture_cache_headers(response.headers, response_headers)
            data = response.read(MAX_BODY_BYTES + 1)
            if len(data) > MAX_BODY_BYTES:
                raise TestFailure("Response exceeded the 1 MiB test limit.")
            return response.status, data
    except HTTPError as exc:
        try:
            if response_headers is not None:
                capture_cache_headers(exc.headers, response_headers)
            data = exc.read(MAX_BODY_BYTES + 1)
            if len(data) > MAX_BODY_BYTES:
                raise TestFailure("Response exceeded the 1 MiB test limit.")
            return exc.code, data
        finally:
            exc.close()
    except (URLError, OSError, ValueError):
        raise TestFailure("Network request failed; check project URL and connectivity.") from None


def capture_cache_headers(source, target: dict[str, str]) -> None:
    """Capture only narrowly validated cache metadata, never arbitrary headers."""
    cache_control = source.get("Cache-Control", "")
    age = source.get("Age", "")
    cf_status = source.get("CF-Cache-Status", "").upper()
    if len(cache_control) <= 160 and re.fullmatch(r"[a-zA-Z0-9 ,=._-]+", cache_control):
        target["Cache-Control"] = cache_control
    if re.fullmatch(r"[0-9]{1,12}", age):
        target["Age"] = age
    if cf_status in {"HIT", "MISS", "BYPASS", "EXPIRED", "STALE", "DYNAMIC", "REVALIDATED", "UPDATING"}:
        target["CF-Cache-Status"] = cf_status


def sign_in(config: Config, email: str, password: str, label: str) -> str:
    headers = {"apikey": config.publishable_key, "Content-Type": "application/json"}
    body = json.dumps({"email": email, "password": password}).encode()
    status, data = request(config.url + "/auth/v1/token?grant_type=password", headers, body)
    if status != 200:
        raise TestFailure(f"{label} sign-in failed (HTTP {status}).")
    try:
        token = json.loads(data)["access_token"]
        if not isinstance(token, str) or not token:
            raise ValueError("invalid token")
        return token
    except (ValueError, KeyError, TypeError):
        raise TestFailure(f"{label} sign-in returned an invalid response.") from None


def download(
    config: Config, token: str | None, *, cache_bust: bool = False,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    path = "/storage/v1/object/authenticated/" + quote("default", safe="") + "/" + quote("test.txt", safe="")
    if cache_bust:
        path += "?diagnostic=" + secrets.token_hex(16)
    if response_headers is None:
        return request(config.url + path, headers)
    return request(config.url + path, headers, response_headers=response_headers)


def clearly_denied(status: int, data: bytes) -> bool:
    if status in (401, 403, 404):
        return True
    # Storage may encode a missing or inaccessible object as HTTP 400 with a
    # structured 404 status in the body. Do not accept arbitrary bad requests.
    if status == 400:
        try:
            body = json.loads(data)
            return str(body.get("statusCode")) in ("403", "404")
        except (ValueError, AttributeError, TypeError):
            return False
    return False


def token_expiry(token: str) -> float:
    """Read expiry only to avoid mistaking an expired session for revocation.

    This is diagnostic only; the Storage server verifies the JWT signature.
    """
    try:
        payload = token.split(".")[1]
        decoded = base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4))
        expiry = json.loads(decoded)["exp"]
        if isinstance(expiry, bool) or not isinstance(expiry, (int, float)):
            raise ValueError("invalid expiry")
        return float(expiry)
    except (ValueError, IndexError, TypeError, KeyError):
        raise TestFailure("Could not check session expiration; stopping test.") from None


def test_existing_session(config: Config, approved: str) -> None:
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise TestFailure("Session expires too soon to test revocation.")
    status, data = download(config, approved)
    if status != 200 or not data:
        raise TestFailure(f"Existing-session baseline failed (HTTP {status}).")
    print("PASS baseline: approved user downloaded the file.", flush=True)
    print("READY: Revoke the test user's approval now; this run will retry with the SAME session.", flush=True)
    started = time.monotonic()
    deadline = started + 600
    attempts = 0
    while time.monotonic() < deadline:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise TestFailure("Session is expiring; cannot attribute denial to revocation.")
        attempts += 1
        status, body = download(config, approved)
        if status == 200 and body:
            if attempts % 6 == 0:
                elapsed = int(time.monotonic() - started)
                print(f"Waiting for revocation: still accessible after {elapsed} seconds.", flush=True)
            continue
        # An authentication failure is not proof that the file policy revoked access.
        if status == 401:
            raise TestFailure("Session authentication failed; revocation result is inconclusive.")
        if clearly_denied(status, body):
            elapsed = int(time.monotonic() - started)
            print(f"PASS same-session download was denied (HTTP {status}) after {elapsed} seconds.", flush=True)
            print("Confirm test.txt still exists, then restore approval. This cannot recall downloaded copies.")
            return
        raise TestFailure(f"Unexpected response during revocation test (HTTP {status}).")
    raise TestFailure("Timed out waiting for denial. Restore approval; check caching and test-file availability.")


def diagnostic_result(config: Config, token: str, label: str, cache_bust: bool = False) -> str:
    headers: dict[str, str] = {}
    status, body = download(config, token, cache_bust=cache_bust, response_headers=headers)
    if status == 200 and body:
        outcome = "accessible"
    elif status == 401:
        outcome = "authentication failure (inconclusive)"
    elif clearly_denied(status, body):
        outcome = "denied (verify file still exists)"
    else:
        outcome = "unexpected response (inconclusive)"
    metadata = ", ".join(f"{key}={headers.get(key, 'not reported')}" for key in
                         ("Cache-Control", "Age", "CF-Cache-Status"))
    print(f"{label}: HTTP {status}, {outcome}; {metadata}", flush=True)
    return outcome


def test_cache_diagnostics(config: Config, approved: str) -> None:
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise TestFailure("Session expires too soon for diagnostics.")
    if diagnostic_result(config, approved, "Baseline same URL") != "accessible":
        raise TestFailure("Diagnostic baseline must be accessible.")
    if diagnostic_result(config, approved, "Baseline cache-busted", True) != "accessible":
        raise TestFailure("Cache-busted baseline failed; query parameter may not be supported.")
    print("READY: Revoke approval now. Diagnostics compare the same session and a new sign-in every 30 seconds.",
          flush=True)
    deadline = time.monotonic() + 600
    while time.monotonic() < deadline:
        time.sleep(30)
        if time.time() + 10 >= expiry:
            raise TestFailure("Original session is expiring; diagnostics inconclusive.")
        same = diagnostic_result(config, approved, "Same session, same URL")
        busted = diagnostic_result(config, approved, "Same session, cache-busted", True)
        fresh_token = sign_in(config, config.approved_email, config.approved_password, "Fresh session")
        fresh = diagnostic_result(config, fresh_token, "Fresh session, cache-busted", True)
        if any("inconclusive" in result for result in (same, busted, fresh)):
            raise TestFailure("Unexpected diagnostic response; restore approval and investigate.")
        if fresh.startswith("denied"):
            print("Fresh-session denial observed. Confirm the file exists, restore approval, and rerun approved mode.",
                  flush=True)
            return
    raise TestFailure("No fresh-session denial within ten minutes. Restore approval and verify revocation.")


def function_download(config: Config, token: str | None) -> tuple[int, bytes]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    return request(config.url + "/functions/v1/dataset-test-download", headers)


def test_function(config: Config, approved: str, mode: str) -> None:
    unapproved = sign_in(config, config.unapproved_email, config.unapproved_password, "Unapproved user")
    for label, token, expected in (("approved", approved, 200), ("unapproved", unapproved, 403),
                                   ("unsigned-in", None, 401)):
        status, body = function_download(config, token)
        if status != expected or (expected == 200 and not body):
            raise TestFailure(f"Function {label} check failed (HTTP {status}, expected {expected}).")
        print(f"PASS function {label}: HTTP {status}", flush=True)
    # Cache hits may survive policy removal. A fresh query gives an additional control,
    # not proof that every prior URL or cached response is inaccessible.
    for label, cache_bust in (("direct same URL", False), ("direct cache-busted", True)):
        status, body = download(config, approved, cache_bust=cache_bust)
        if status == 200 and body:
            print(f"WARNING {label}: still accessible (HTTP 200); bypass is not closed.", flush=True)
        elif clearly_denied(status, body) and status != 401:
            print(f"PASS {label}: denied (HTTP {status}); cached URLs may differ.", flush=True)
        else:
            raise TestFailure(f"Unexpected direct Storage response (HTTP {status}).")
    if mode == "function_approved":
        return
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise TestFailure("Session expires too soon to test revocation.")
    print("READY: Revoke approval now; function requests will reuse the SAME session.", flush=True)
    started = time.monotonic()
    while time.monotonic() - started < 600:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise TestFailure("Session is expiring; revocation result is inconclusive.")
        status, body = function_download(config, approved)
        if status == 403:
            print(f"PASS function same-session revocation: HTTP 403 after {int(time.monotonic() - started)} seconds.",
                  flush=True)
            print("Restore approval, then rerun function_approved.", flush=True)
            return
        if status != 200 or not body:
            raise TestFailure(f"Function revocation result inconclusive (HTTP {status}).")
    raise TestFailure("Timed out waiting for function denial. Restore approval.")


def access_response(config: Config, token: str | None) -> tuple[int, str]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    status, body = request(config.url + "/functions/v1/dataset-access", headers)
    try:
        value = json.loads(body).get("status")
    except (ValueError, AttributeError, TypeError):
        raise TestFailure("Access endpoint returned invalid JSON.") from None
    if not isinstance(value, str):
        raise TestFailure("Access endpoint returned an invalid status.")
    return status, value


def test_access_endpoint(config: Config, approved: str, mode: str) -> None:
    unapproved = sign_in(config, config.unapproved_email, config.unapproved_password, "Unapproved user")
    for label, token, expected in (
        ("approved", approved, (200, "approved")),
        ("unapproved", unapproved, (403, "not_approved")),
        ("unsigned-in", None, (401, "unauthorized")),
    ):
        if access_response(config, token) != expected:
            raise TestFailure(f"Access endpoint {label} check failed.")
        print(f"PASS access {label}: HTTP {expected[0]}", flush=True)
    if mode == "access_approved":
        return
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise TestFailure("Session expires too soon to test revocation.")
    print("READY: Set test-phase approval to revoked; requests reuse the SAME session.", flush=True)
    started = time.monotonic()
    while time.monotonic() - started < 600:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise TestFailure("Session expiring; result inconclusive.")
        status = access_response(config, approved)
        if status == (403, "access_revoked"):
            print(f"PASS explicit same-session revocation after {int(time.monotonic() - started)} seconds.",
                  flush=True)
            print("Restore test-phase approval and rerun access_approved.", flush=True)
            return
        if status != (200, "approved"):
            raise TestFailure("Access revocation result inconclusive; restore test-phase approval.")
    raise TestFailure("Timed out waiting for revocation; restore test-phase approval.")


def run(config: Config, access_state: str = "approved") -> None:
    if access_state not in (
        "approved", "revoked", "existing_session", "cache_diagnostics",
        "function_approved", "function_existing_session", "direct_denied",
        "access_approved", "access_existing_session",
    ):
        raise TestFailure("Invalid expected access state.")
    # Each workflow run creates new sessions; this does not test an existing JWT.
    approved = sign_in(config, config.approved_email, config.approved_password, "Approved user")
    if access_state in ("access_approved", "access_existing_session"):
        test_access_endpoint(config, approved, access_state)
        return
    if access_state == "direct_denied":
        for cache_bust in (False, True):
            status, body = download(config, approved, cache_bust=cache_bust)
            if status == 401 or not clearly_denied(status, body):
                raise TestFailure(f"Direct Storage not clearly denied (HTTP {status}).")
        print("PASS direct Storage denied for the new session, with and without a query parameter.")
        print("This does not establish that earlier cached sessions or URLs are denied.")
        return
    if access_state in ("function_approved", "function_existing_session"):
        test_function(config, approved, access_state)
        return
    if access_state == "cache_diagnostics":
        test_cache_diagnostics(config, approved)
        return
    if access_state == "existing_session":
        test_existing_session(config, approved)
        return
    unapproved = sign_in(config, config.unapproved_email, config.unapproved_password, "Unapproved user")
    status, content = download(config, approved)
    if access_state == "approved":
        if status != 200 or not content:
            raise TestFailure(f"Approved download failed or was empty (HTTP {status}).")
        print(f"PASS approved user: HTTP {status}, non-empty file")
    else:
        if not clearly_denied(status, content):
            raise TestFailure(f"Revoked user was not clearly denied (HTTP {status}).")
        print(f"PASS revoked user: denied (HTTP {status})")
        print("WARNING: No positive file control in revoked mode; confirm a baseline and that the file still exists.")
    for label, token in (("unapproved user", unapproved), ("no session", None)):
        status, body = download(config, token)
        if not clearly_denied(status, body):
            raise TestFailure(f"{label.capitalize()} was not clearly denied (HTTP {status}).")
        print(f"PASS {label}: denied (HTTP {status})")
    print("Access test complete. Each run uses new sessions; existing sessions and app integrity are not tested.")


def main() -> int:
    try:
        run(Config.from_env(), os.environ.get("TEST_ACCESS_STATE", "approved"))
    except TestFailure as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
