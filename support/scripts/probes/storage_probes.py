#!/usr/bin/env python3
"""Live Supabase Storage probes: object permissions, publisher staging, account access.

One module, three subcommands, one bounded HTTP layer. Every probe is configuration-gated through
the environment, prints only non-sensitive verdicts, and refuses to follow a redirect with a
credential attached.

``publisher``  upload one synthetic object with the service key, read it back, confirm an
               unsigned-in read is denied, then delete exactly that object. Needs
               ``SUPABASE_SECRET_KEY`` and ``SUPABASE_PUBLISHABLE_KEY``. Never uploads dataset
               files and never accepts a caller-supplied bucket, path or project; the project-wide
               secret is not sent in URLs, Authorization headers or logs.

``staging``    stage two synthetic files through the *publishing* code
               (``private_dataset_staging.stage``/``.discard``) with no publish: proves the service
               key can write ``datasets/<generation>/``, every byte reads back identical, the
               manifest is written last, nothing is activated, and the exact objects can be
               removed with the removal independently confirmed. Needs ``SUPABASE_SECRET_KEY``.

``access``     download ``default/test.txt`` as an approved, an unapproved and an unsigned caller,
               and (with ``TEST_ACCESS_STATE``) re-use one session across a revocation, compare
               cache behaviour, or probe the retired ``dataset-test-download`` function. Needs
               ``SUPABASE_URL``, ``SUPABASE_PUBLISHABLE_KEY`` and both test accounts.

Usage::

    python3 -m support.scripts probe-storage publisher
    python3 -m support.scripts probe-storage staging
    python3 -m support.scripts probe-storage access

Exit codes per subcommand: 0 every check passed, 1 a check failed, 2 the probe could not run.
"""
from __future__ import annotations

import base64
import json
import os
import re
import secrets
import sys
import tempfile
import time
from dataclasses import dataclass
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

from support.scripts.delivery import private_dataset_staging as staging

# --- shared configuration -------------------------------------------------------------------

ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
BUCKET = "default"
MAX_BODY_BYTES = 1024 * 1024
MAX_RESPONSE = 64 * 1024
TIMEOUT_SECONDS = 20
PUBLISHER_PAYLOAD = b'{"purpose":"non-sensitive publisher connectivity test"}\n'


class ProbeFailure(Exception):
    """An intentionally non-sensitive failure message."""


class NoRedirect(HTTPRedirectHandler):
    """A credential must never follow a 30x to another origin."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _http(
    url: str,
    headers: dict[str, str],
    body: bytes | None = None,
    *,
    method: str | None = None,
    limit: int = MAX_BODY_BYTES,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    """One bounded HTTPS request; never propagate request or response internals."""
    req = Request(url, data=body, headers=headers, method=method or ("POST" if body is not None else "GET"))
    try:
        with build_opener(NoRedirect()).open(req, timeout=TIMEOUT_SECONDS) as response:
            if response_headers is not None:
                capture_cache_headers(response.headers, response_headers)
            data = response.read(limit + 1)
            if len(data) > limit:
                raise ProbeFailure("Response exceeded the test limit.")
            return response.status, data
    except HTTPError as error:
        try:
            if response_headers is not None:
                capture_cache_headers(error.headers, response_headers)
            data = error.read(limit + 1)
            if len(data) > limit:
                raise ProbeFailure("Response exceeded the test limit.")
            return error.code, data
        finally:
            error.close()
    except (URLError, OSError, ValueError):
        raise ProbeFailure("Request failed; the outcome may be unknown.") from None


def request(
    url: str, headers: dict[str, str], body: bytes | None = None,
    response_headers: dict[str, str] | None = None,
) -> tuple[int, bytes]:
    """The generic access-probe request: any project URL, 1 MiB bound."""
    return _http(url, headers, body, response_headers=response_headers)


def send(method: str, path: str, key: str, body: bytes | None = None) -> tuple[int, bytes]:
    """The publisher-probe request: fixed origin, Storage paths only, service key as ``apikey``.

    The secret never becomes a bearer header or part of the URL, and the caller cannot widen the
    target: only paths under ``/storage/v1/object/`` without a query or fragment are accepted.
    """
    if not path.startswith("/storage/v1/object/") or "?" in path or "#" in path:
        raise ProbeFailure("Invalid test endpoint.")
    headers = {"apikey": key, "Cache-Control": "no-cache", "User-Agent": "dataset-publisher-test/1"}
    if body is not None:
        headers["Content-Type"] = "application/json"
    return _http(ORIGIN + path, headers, body, method=method, limit=MAX_RESPONSE)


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


def clearly_denied(status: int, body: bytes) -> bool:
    """A private object is denied as 401/403/404, or as a 400 carrying a structured 403/404."""
    if status in (401, 403, 404):
        return True
    if status == 400:
        try:
            return str(json.loads(body).get("statusCode")) in ("403", "404")
        except (ValueError, TypeError, AttributeError):
            return False
    return False


# --- publisher probe ------------------------------------------------------------------------


def run_publisher(secret: str, publishable: str) -> None:
    if not re.fullmatch(r"sb_secret_[A-Za-z0-9_-]+", secret):
        raise ProbeFailure("SUPABASE_SECRET_KEY is missing or is not a secret API key.")
    if not re.fullmatch(r"sb_publishable_[A-Za-z0-9_-]+", publishable):
        raise ProbeFailure("SUPABASE_PUBLISHABLE_KEY is missing or is not a publishable API key.")
    # Only this process chooses the exact object; never accept user-controlled prefixes.
    name = f"publisher-probe/{secrets.token_hex(16)}.json"
    object_path = f"/storage/v1/object/{BUCKET}/{name}"
    read_path = f"/storage/v1/object/authenticated/{BUCKET}/{name}"
    uploaded = False
    try:
        status, _ = send("POST", object_path, secret, PUBLISHER_PAYLOAD)
        if status not in (200, 201):
            raise ProbeFailure(f"Test upload rejected (HTTP {status}).")
        uploaded = True
        status, data = send("GET", read_path, secret)
        if status != 200 or data != PUBLISHER_PAYLOAD:
            raise ProbeFailure(f"Test object read-back failed or did not match (HTTP {status}).")
        print("PASS: test object uploaded and verified.", flush=True)
        status, data = send("GET", read_path, publishable)
        if not clearly_denied(status, data):
            raise ProbeFailure(f"Unsigned-in private read was not clearly denied (HTTP {status}).")
        print("PASS: unsigned-in request was denied.", flush=True)
    except ProbeFailure:
        if not uploaded:
            print(f"Upload outcome may be unknown; inspect test-only object {name} if needed.", flush=True)
        raise
    finally:
        if uploaded:
            try:
                body = json.dumps({"prefixes": [name]}).encode()
                status, data = send("DELETE", f"/storage/v1/object/{BUCKET}", secret, body)
                if status != 200:
                    raise ProbeFailure(f"Cleanup returned HTTP {status}.")
                try:
                    removed = json.loads(data)
                    if not isinstance(removed, list) or not any(
                        isinstance(item, dict) and item.get("name") == name for item in removed
                    ):
                        raise ProbeFailure("Cleanup response did not confirm the exact object.")
                except (TypeError, ValueError):
                    raise ProbeFailure("Cleanup response was invalid.") from None
                print("PASS: exact test object cleanup confirmed.", flush=True)
            except ProbeFailure as error:
                raise ProbeFailure(f"{error} Inspect test-only object {name}.") from None


def publisher_probe() -> int:
    """Upload/read/deny/delete one synthetic object with the service key."""
    try:
        run_publisher(os.environ.get("SUPABASE_SECRET_KEY", ""), os.environ.get("SUPABASE_PUBLISHABLE_KEY", ""))
    except ProbeFailure as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    return 0


# --- staging probe --------------------------------------------------------------------------


def staging_probe() -> int:
    """Stage two synthetic files through the real staging code, then remove exactly them."""
    secret = os.environ.get("SUPABASE_SECRET_KEY", "")
    created: list[str] = []
    generation = ""
    try:
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / "sample").mkdir()
            (root / "sample" / "one.json").write_text('{"sample":1}\n', encoding="utf-8")
            (root / "sample" / "two.json").write_text('{"sample":2}\n', encoding="utf-8")
            # `created` is filled as objects land, so a failure mid-upload still knows exactly
            # which names exist; the generation comes back only on success, which is why the
            # rollback below also derives it from the recorded names.
            generation, _ = staging.stage(
                root, ["sample/one.json", "sample/two.json"], secret, created
            )
        print(
            f"PASS: staged {len(created)} synthetic object(s) for {generation}, every byte "
            "verified, manifest last, nothing activated.",
            flush=True,
        )
    except (staging.StagingError, ProbeFailure, OSError) as error:
        print(f"FAIL: staging failed: {error}", file=sys.stderr)
        # A failure mid-upload never returns a generation, but every recorded name starts with
        # `datasets/<generation>/`, so the prefix is recoverable from the names themselves.
        if not generation and created:
            generation = created[0].split("/")[1]
        # A partial prefix must never be left behind; rolling back is itself checked.
        if generation and created:
            try:
                leftovers = staging.discard(generation, created, secret)
            except staging.StagingError as cleanup_error:
                print(f"FAIL: rollback of {generation} could not run: {cleanup_error}", file=sys.stderr)
                return 1
            if leftovers:
                print(
                    f"FAIL: rollback of {generation} left {len(leftovers)} object(s) behind.",
                    file=sys.stderr,
                )
                return 1
            print(f"PASS: rolled back {len(created)} object(s) from the failed attempt.", flush=True)
        return 1

    # Success path: remove what this run created and confirm each removal.
    try:
        leftovers = staging.discard(generation, created, secret)
    except staging.StagingError as error:
        print(f"FAIL: cleanup of {generation} could not run: {error}", file=sys.stderr)
        return 1
    if leftovers:
        print(
            f"FAIL: cleanup of {generation} left {len(leftovers)} object(s) behind: "
            + ", ".join(leftovers[:3]),
            file=sys.stderr,
        )
        return 1
    print(f"PASS: exact synthetic objects removed and confirmed for {generation}.", flush=True)
    return 0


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
            raise ProbeFailure(f"Function {label} check failed (HTTP {status}, expected {expected}).")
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
            raise ProbeFailure(f"Unexpected direct Storage response (HTTP {status}).")
    if mode == "function_approved":
        return
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise ProbeFailure("Session expires too soon to test revocation.")
    print("READY: Revoke approval now; function requests will reuse the SAME session.", flush=True)
    started = time.monotonic()
    while time.monotonic() - started < 600:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise ProbeFailure("Session is expiring; revocation result is inconclusive.")
        status, body = function_download(config, approved)
        if status == 403:
            print(f"PASS function same-session revocation: HTTP 403 after {int(time.monotonic() - started)} seconds.",
                  flush=True)
            print("Restore approval, then rerun function_approved.", flush=True)
            return
        if status != 200 or not body:
            raise ProbeFailure(f"Function revocation result inconclusive (HTTP {status}).")
    raise ProbeFailure("Timed out waiting for function denial. Restore approval.")


def access_response(config: Config, token: str | None) -> tuple[int, str]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    status, body = request(config.url + "/functions/v1/dataset-access", headers)
    try:
        value = json.loads(body).get("status")
    except (ValueError, AttributeError, TypeError):
        raise ProbeFailure("Access endpoint returned invalid JSON.") from None
    if not isinstance(value, str):
        raise ProbeFailure("Access endpoint returned an invalid status.")
    return status, value


def test_access_endpoint(config: Config, approved: str, mode: str) -> None:
    unapproved = sign_in(config, config.unapproved_email, config.unapproved_password, "Unapproved user")
    for label, token, expected in (
        ("approved", approved, (200, "approved")),
        ("unapproved", unapproved, (403, "not_approved")),
        ("unsigned-in", None, (401, "unauthorized")),
    ):
        if access_response(config, token) != expected:
            raise ProbeFailure(f"Access endpoint {label} check failed.")
        print(f"PASS access {label}: HTTP {expected[0]}", flush=True)
    if mode == "access_approved":
        return
    expiry = token_expiry(approved)
    if expiry <= time.time() + 60:
        raise ProbeFailure("Session expires too soon to test revocation.")
    print("READY: Set test-phase approval to revoked; requests reuse the SAME session.", flush=True)
    started = time.monotonic()
    while time.monotonic() - started < 600:
        time.sleep(5)
        if time.time() + 10 >= expiry:
            raise ProbeFailure("Session expiring; result inconclusive.")
        status = access_response(config, approved)
        if status == (403, "access_revoked"):
            print(f"PASS explicit same-session revocation after {int(time.monotonic() - started)} seconds.",
                  flush=True)
            print("Restore test-phase approval and rerun access_approved.", flush=True)
            return
        if status != (200, "approved"):
            raise ProbeFailure("Access revocation result inconclusive; restore test-phase approval.")
    raise ProbeFailure("Timed out waiting for revocation; restore test-phase approval.")


def run_access(config: Config, access_state: str = "approved") -> None:
    if access_state not in (
        "approved", "revoked", "existing_session", "cache_diagnostics",
        "function_approved", "function_existing_session", "direct_denied",
        "access_approved", "access_existing_session",
    ):
        raise ProbeFailure("Invalid expected access state.")
    # Each workflow run creates new sessions; this does not test an existing JWT.
    approved = sign_in(config, config.approved_email, config.approved_password, "Approved user")
    if access_state in ("access_approved", "access_existing_session"):
        test_access_endpoint(config, approved, access_state)
        return
    if access_state == "direct_denied":
        for cache_bust in (False, True):
            status, body = download(config, approved, cache_bust=cache_bust)
            if status == 401 or not clearly_denied(status, body):
                raise ProbeFailure(f"Direct Storage not clearly denied (HTTP {status}).")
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


# The registry; the names are the probes the workflow can name.
PROBES = {"publisher": publisher_probe, "staging": staging_probe, "access": access_probe}

def run() -> int:
    """Run the probes this module owns; 0 when every one passed, 1 when any did not.

    A workflow that runs one probe names it in ``PROBE`` (``endpoint``/``live`` here); with no
    ``PROBE`` in the environment every probe runs, in the order of the registry.
    """
    requested = os.environ.get("PROBE", "").strip()
    names = (requested,) if requested else tuple(PROBES)
    if any(name not in PROBES for name in names):
        raise ValueError(f"unknown probe: {requested} (choose from {', '.join(PROBES)})")
    code = 0
    for name in names:
        print(f"probe: {name}", flush=True)
        code |= PROBES[name]()
    return code


if __name__ == "__main__":
    raise SystemExit(run())
