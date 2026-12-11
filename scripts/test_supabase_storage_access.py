#!/usr/bin/env python3
"""Check real Supabase Storage access with two disposable test accounts.

Configuration is passed only through environment variables; no credentials, tokens,
response bodies or full request URLs are printed. Run against test data only.
"""
from __future__ import annotations

import json
import os
import re
import sys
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


def request(url: str, headers: dict[str, str], body: bytes | None = None) -> tuple[int, bytes]:
    """Perform one bounded HTTPS request; never propagate request/response details."""
    req = Request(url, data=body, headers=headers, method="POST" if body is not None else "GET")
    try:
        with build_opener(NoRedirect()).open(req, timeout=TIMEOUT_SECONDS) as response:
            data = response.read(MAX_BODY_BYTES + 1)
            if len(data) > MAX_BODY_BYTES:
                raise TestFailure("Response exceeded the 1 MiB test limit.")
            return response.status, data
    except HTTPError as exc:
        try:
            data = exc.read(MAX_BODY_BYTES + 1)
            if len(data) > MAX_BODY_BYTES:
                raise TestFailure("Response exceeded the 1 MiB test limit.")
            return exc.code, data
        finally:
            exc.close()
    except (URLError, OSError, ValueError):
        raise TestFailure("Network request failed; check project URL and connectivity.") from None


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


def download(config: Config, token: str | None) -> tuple[int, bytes]:
    headers = {"apikey": config.publishable_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    path = "/storage/v1/object/authenticated/" + quote("default", safe="") + "/" + quote("test.txt", safe="")
    return request(config.url + path, headers)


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


def run(config: Config, access_state: str = "approved") -> None:
    if access_state not in ("approved", "revoked"):
        raise TestFailure("Invalid expected access state.")
    # Each workflow run creates new sessions; this does not test an existing JWT.
    approved = sign_in(config, config.approved_email, config.approved_password, "Approved user")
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
