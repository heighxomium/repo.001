"""Publisher probe: upload/read/deny/delete one synthetic object with the
service key. send() lives here because this probe is its only caller and
the tests monkeypatch it on this module."""

from __future__ import annotations

import json
import os
import re
import secrets
import sys

from .storage_probe_http import (
    BUCKET,
    MAX_RESPONSE,
    ORIGIN,
    PUBLISHER_PAYLOAD,
    ProbeFailure,
    _http,
    clearly_denied,
)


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

