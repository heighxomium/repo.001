#!/usr/bin/env python3
"""Exercise test-only upload/read/delete using existing GitHub Actions secrets.

Never uploads dataset files or accepts a caller-supplied bucket, path or project.
The project-wide secret key is not sent in URLs, Authorization headers, or logs.
"""
from __future__ import annotations

import json
import os
import re
import sys
import uuid
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
BUCKET = "default"
MAX_RESPONSE = 64 * 1024
PAYLOAD = b'{"purpose":"non-sensitive publisher connectivity test"}\n'


class Failure(Exception):
    """A non-sensitive diagnostic."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def send(method: str, path: str, key: str, body: bytes | None = None) -> tuple[int, bytes]:
    if not path.startswith("/storage/v1/object/") or "?" in path or "#" in path:
        raise Failure("Invalid test endpoint.")
    headers = {"apikey": key, "Cache-Control": "no-cache", "User-Agent": "dataset-publisher-test/1"}
    if body is not None:
        headers["Content-Type"] = "application/json"
    request = Request(ORIGIN + path, data=body, headers=headers, method=method)
    try:
        with build_opener(NoRedirect()).open(request, timeout=20) as response:
            data = response.read(MAX_RESPONSE + 1)
            if len(data) > MAX_RESPONSE:
                raise Failure("Response exceeded the test limit.")
            return response.status, data
    except HTTPError as error:
        try:
            data = error.read(MAX_RESPONSE + 1)
            if len(data) > MAX_RESPONSE:
                raise Failure("Response exceeded the test limit.")
            return error.code, data
        finally:
            error.close()
    except (URLError, OSError, ValueError):
        raise Failure("Storage request failed; outcome may be unknown.") from None


def is_private_denial(status: int, body: bytes) -> bool:
    if status in (401, 403, 404):
        return True
    if status == 400:
        try:
            return str(json.loads(body).get("statusCode")) in ("403", "404")
        except (ValueError, TypeError, AttributeError):
            pass
    return False


def run(secret: str, publishable: str) -> None:
    if not re.fullmatch(r"sb_secret_[A-Za-z0-9_-]+", secret):
        raise Failure("SUPABASE_SECRET_KEY is missing or is not a secret API key.")
    if not re.fullmatch(r"sb_publishable_[A-Za-z0-9_-]+", publishable):
        raise Failure("SUPABASE_PUBLISHABLE_KEY is missing or is not a publishable API key.")
    # Only this process chooses the exact object; never accept user-controlled prefixes.
    name = f"publisher-probe/{uuid.uuid4().hex}.json"
    object_path = f"/storage/v1/object/{BUCKET}/{name}"
    read_path = f"/storage/v1/object/authenticated/{BUCKET}/{name}"
    uploaded = False
    try:
        status, _ = send("POST", object_path, secret, PAYLOAD)
        if status not in (200, 201):
            raise Failure(f"Test upload rejected (HTTP {status}).")
        uploaded = True
        status, data = send("GET", read_path, secret)
        if status != 200 or data != PAYLOAD:
            raise Failure(f"Test object read-back failed or did not match (HTTP {status}).")
        print("PASS: test object uploaded and verified.", flush=True)
        status, data = send("GET", read_path, publishable)
        if not is_private_denial(status, data):
            raise Failure(f"Unsigned-in private read was not clearly denied (HTTP {status}).")
        print("PASS: unsigned-in request was denied.", flush=True)
    except Failure:
        if not uploaded:
            print(f"Upload outcome may be unknown; inspect test-only object {name} if needed.", flush=True)
        raise
    finally:
        if uploaded:
            try:
                body = json.dumps({"prefixes": [name]}).encode()
                status, data = send("DELETE", f"/storage/v1/object/{BUCKET}", secret, body)
                if status != 200:
                    raise Failure(f"Cleanup returned HTTP {status}.")
                try:
                    removed = json.loads(data)
                    if not isinstance(removed, list) or not any(
                        isinstance(item, dict) and item.get("name") == name for item in removed
                    ):
                        raise Failure("Cleanup response did not confirm the exact object.")
                except (TypeError, ValueError):
                    raise Failure("Cleanup response was invalid.") from None
                print("PASS: exact test object cleanup confirmed.", flush=True)
            except Failure as error:
                raise Failure(f"{error} Inspect test-only object {name}.") from None


def main() -> int:
    try:
        run(os.environ.get("SUPABASE_SECRET_KEY", ""), os.environ.get("SUPABASE_PUBLISHABLE_KEY", ""))
    except Failure as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
