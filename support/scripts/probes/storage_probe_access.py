"""Account access probe: sign-in, downloads, token expiry and cache
diagnostics across approved/unapproved/anonymous callers."""

from __future__ import annotations

import base64
import json
import os
import re
import secrets
import sys
import time
from dataclasses import dataclass
from urllib.parse import quote, urlsplit

from .storage_probe_http import (
    BUCKET,
    ProbeFailure,
    _http,
    clearly_denied,
)


def request(
    url: str, headers: dict[str, str], body: bytes | None = None,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    """The generic access-probe request: any project URL, 1 MiB bound."""
    return _http(url, headers, body, response_headers=response_headers)


# --- account access probe -------------------------------------------------------------------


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
            raise ProbeFailure("Missing configuration: " + ", ".join(missing))
        try:
            url = urlsplit(values[0])
            port = url.port
        except ValueError:
            raise ProbeFailure("SUPABASE_URL must be a valid HTTPS project origin.") from None
        if (
            url.scheme != "https" or url.username is not None or url.password is not None
            or port is not None or url.path not in ("", "/") or url.query or url.fragment
            or not re.fullmatch(r"[a-z0-9-]+\.supabase\.co", url.hostname or "")
        ):
            raise ProbeFailure("SUPABASE_URL must be the HTTPS project origin on supabase.co.")
        if values[2].casefold() == values[4].casefold():
            raise ProbeFailure("Approved and unapproved test accounts must be different.")
        if not values[1].startswith("sb_publishable_"):
            raise ProbeFailure("Use a Supabase sb_publishable_ key, not a secret or legacy key.")
        return cls(values[0].rstrip("/"), *values[1:])


def sign_in(config: Config, email: str, password: str, label: str) -> str:
    headers = {"apikey": config.publishable_key, "Content-Type": "application/json"}
    body = json.dumps({"email": email, "password": password}).encode()
    status, data = request(config.url + "/auth/v1/token?grant_type=password", headers, body)
    if status != 200:
        raise ProbeFailure(f"{label} sign-in failed (HTTP {status}).")
    try:
        token = json.loads(data)["access_token"]
        if not isinstance(token, str) or not token:
            raise ValueError("invalid token")
        return token
    except (ValueError, KeyError, TypeError):
        raise ProbeFailure(f"{label} sign-in returned an invalid response.") from None


def download(
    config: Config, token: str | None, *, cache_bust: bool = False,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    path = "/storage/v1/object/authenticated/" + quote(BUCKET, safe="") + "/" + quote("test.txt", safe="")
    if cache_bust:
        path += "?diagnostic=" + secrets.token_hex(16)
    if response_headers is None:
        return request(config.url + path, headers)
    return request(config.url + path, headers, response_headers=response_headers)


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
        raise ProbeFailure("Could not check session expiration; stopping test.") from None


def test_existing_session(config: Config, approved: str) -> None:
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise ProbeFailure("Session expires too soon to test revocation.")
    status, data = download(config, approved)
    if status != 200 or not data:
        raise ProbeFailure(f"Existing-session baseline failed (HTTP {status}).")
    print("PASS baseline: approved user downloaded the file.", flush=True)
    print("READY: Revoke the test user's approval now; this run will retry with the SAME session.", flush=True)
    started = time.monotonic()
    deadline = started + 600
    attempts = 0
    while time.monotonic() < deadline:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise ProbeFailure("Session is expiring; cannot attribute denial to revocation.")
        attempts += 1
        status, body = download(config, approved)
        if status == 200 and body:
            if attempts % 6 == 0:
                elapsed = int(time.monotonic() - started)
                print(f"Waiting for revocation: still accessible after {elapsed} seconds.", flush=True)
            continue
        # An authentication failure is not proof that the file policy revoked access.
        if status == 401:
            raise ProbeFailure("Session authentication failed; revocation result is inconclusive.")
        if clearly_denied(status, body):
            elapsed = int(time.monotonic() - started)
            print(f"PASS same-session download was denied (HTTP {status}) after {elapsed} seconds.", flush=True)
            print("Confirm test.txt still exists, then restore approval. This cannot recall downloaded copies.")
            return
        raise ProbeFailure(f"Unexpected response during revocation test (HTTP {status}).")
    raise ProbeFailure("Timed out waiting for denial. Restore approval; check caching and test-file availability.")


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
        raise ProbeFailure("Session expires too soon for diagnostics.")
    if diagnostic_result(config, approved, "Baseline same URL") != "accessible":
        raise ProbeFailure("Diagnostic baseline must be accessible.")
    if diagnostic_result(config, approved, "Baseline cache-busted", True) != "accessible":
        raise ProbeFailure("Cache-busted baseline failed; query parameter may not be supported.")
    print("READY: Revoke approval now. Diagnostics compare the same session and a new sign-in every 30 seconds.",
          flush=True)
    deadline = time.monotonic() + 600
    while time.monotonic() < deadline:
        time.sleep(30)
        if time.time() + 10 >= expiry:
            raise ProbeFailure("Original session is expiring; diagnostics inconclusive.")
        same = diagnostic_result(config, approved, "Same session, same URL")
        busted = diagnostic_result(config, approved, "Same session, cache-busted", True)
        fresh_token = sign_in(config, config.approved_email, config.approved_password, "Fresh session")
        fresh = diagnostic_result(config, fresh_token, "Fresh session, cache-busted", True)
        if any("inconclusive" in result for result in (same, busted, fresh)):
            raise ProbeFailure("Unexpected diagnostic response; restore approval and investigate.")
        if fresh.startswith("denied"):
            print("Fresh-session denial observed. Confirm the file exists, restore approval, and rerun approved mode.",
                  flush=True)
            return
    raise ProbeFailure("No fresh-session denial within ten minutes. Restore approval and verify revocation.")


def run_access(config: Config, access_state: str = "approved") -> None:
    if access_state not in (
        "approved", "revoked", "existing_session", "cache_diagnostics",
        "direct_denied",
    ):
        raise ProbeFailure("Invalid expected access state.")
    # Each workflow run creates new sessions; this does not test an existing JWT.
    approved = sign_in(config, config.approved_email, config.approved_password, "Approved user")
    if access_state == "direct_denied":
        for cache_bust in (False, True):
            status, body = download(config, approved, cache_bust=cache_bust)
            if status == 401 or not clearly_denied(status, body):
                raise ProbeFailure(f"Direct Storage not clearly denied (HTTP {status}).")
        print("PASS direct Storage denied for the new session, with and without a query parameter.")
        print("This does not establish that earlier cached sessions or URLs are denied.")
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
            raise ProbeFailure(f"Approved download failed or was empty (HTTP {status}).")
        print(f"PASS approved user: HTTP {status}, non-empty file")
    else:
        if not clearly_denied(status, content):
            raise ProbeFailure(f"Revoked user was not clearly denied (HTTP {status}).")
        print(f"PASS revoked user: denied (HTTP {status})")
        print("WARNING: No positive file control in revoked mode; confirm a baseline and that the file still exists.")
    for label, token in (("unapproved user", unapproved), ("no session", None)):
        status, body = download(config, token)
        if not clearly_denied(status, body):
            raise ProbeFailure(f"{label.capitalize()} was not clearly denied (HTTP {status}).")
        print(f"PASS {label}: denied (HTTP {status})")
    print("Access test complete. Each run uses new sessions; existing sessions and app integrity are not tested.")


def access_probe() -> int:
    """Download as approved, unapproved and unsigned callers; optional revocation diagnostics."""
    try:
        run_access(Config.from_env(), os.environ.get("TEST_ACCESS_STATE", "approved"))
    except ProbeFailure as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    return 0

