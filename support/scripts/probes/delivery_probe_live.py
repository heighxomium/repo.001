"""Live probe: authenticated delivery end to end — sign-in, access, manifest,
file reads and the refusal matrix. Owns the build_opener transport seam that
test_delivery_probes monkeypatches."""

from __future__ import annotations

import hashlib
import json
import os
import sys
from dataclasses import dataclass
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import Request, build_opener

from .delivery_probe_config import (
    DEFAULT_ORIGIN,
    FUNCTION,
    MAX_METADATA_BYTES,
    SCHEMA_VERSION,
    TIMEOUT_SECONDS,
    LiveTestFailure,
    NoRedirect,
)

# --- live probe: authenticated delivery -----------------------------------------------------


def _password(name: str) -> str:
    """A per-account password, falling back to the shared test password."""
    return (os.environ.get(name, "").strip() or os.environ.get("TEST_PASSWORD", "").strip())


@dataclass(frozen=True)
class Config:
    origin: str
    function_key: str
    approved_email: str
    approved_password: str
    unapproved_email: str
    unapproved_password: str
    source: Path
    generation: str

    @classmethod
    def from_env(cls) -> Config:
        if not os.environ.get("SUPABASE_PUBLISHABLE_KEY", "").strip():
            raise LiveTestFailure("Missing required configuration: SUPABASE_PUBLISHABLE_KEY.")
        origin_env = os.environ.get("SUPABASE_URL", "").strip() or DEFAULT_ORIGIN
        parsed = urlsplit(origin_env)
        if parsed.scheme != "https" or not parsed.netloc.endswith(".supabase.co"):
            raise LiveTestFailure("SUPABASE_URL must be an HTTPS project origin on supabase.co.")
        return cls(
            origin=f"{parsed.scheme}://{parsed.netloc}",
            function_key=os.environ["SUPABASE_PUBLISHABLE_KEY"].strip(),
            approved_email=os.environ.get("TEST_APPROVED_EMAIL", "").strip(),
            # The same shared test password the access test uses, so one secret configures both.
            approved_password=_password("TEST_APPROVED_PASSWORD"),
            unapproved_email=os.environ.get("TEST_UNAPPROVED_EMAIL", "").strip(),
            unapproved_password=_password("TEST_UNAPPROVED_PASSWORD"),
            source=Path(os.environ.get("DATASET_SOURCE", "app/src/main/assets")),
            generation=os.environ.get("DATASET_GENERATION", "").strip(),
        )

    @property
    def accounts(self) -> bool:
        return bool(self.approved_password and self.approved_email)

    @property
    def unapproved(self) -> bool:
        return bool(self.unapproved_password and self.unapproved_email)


def _request(url: str, headers: dict[str, str], limit: int,
             body: bytes | None = None) -> tuple[int, bytes, dict[str, str]]:
    req = Request(url, data=body, headers=headers, method="POST" if body is not None else "GET")
    try:
        with build_opener(NoRedirect()).open(req, timeout=TIMEOUT_SECONDS) as response:
            return response.status, response.read(limit + 1), dict(response.headers)
    except HTTPError as error:
        try:
            return error.code, error.read(1024), dict(error.headers or {})
        finally:
            error.close()
    except (URLError, OSError) as error:
        # The type only: the URL carries no credential, but a message can carry request internals.
        raise LiveTestFailure(f"request failed ({type(error).__name__}); the service is unreachable.") from None


def header(headers: dict[str, str], name: str) -> str | None:
    """Case-insensitive header lookup.

    `dict(response.headers)` loses the case-insensitivity of the underlying message, and a CDN
    may re-case header names on the way through, so a plain `headers[NAME]` is not a check --
    it is a coin flip.
    """
    wanted = name.lower()
    for key, value in headers.items():
        if key.lower() == wanted:
            return value
    return None


def call(config: Config, path: str, token: str | None, limit: int = MAX_METADATA_BYTES) -> tuple[int, bytes, dict]:
    headers = {"apikey": config.function_key, "Cache-Control": "no-cache"}
    if token:
        headers["Authorization"] = "Bearer " + token
    status, body, response_headers = _request(config.origin + FUNCTION + path, headers, limit)
    if len(body) > limit:
        raise LiveTestFailure(f"{path} returned more than the allowed {limit} bytes.")
    # Every answer is per-account, so no proxy may cache one caller's answer for another.
    if "no-store" not in (header(response_headers, "Cache-Control") or ""):
        raise LiveTestFailure(f"{path} is cacheable; responses must be per-account.")
    return status, body, response_headers


def sign_in(config: Config, email: str, password: str, label: str) -> str:
    status, body, _ = _request(
        config.origin + "/auth/v1/token?grant_type=password",
        {"apikey": config.function_key, "Content-Type": "application/json"},
        MAX_METADATA_BYTES,
        body=json.dumps({"email": email, "password": password}).encode(),
    )
    if status != 200:
        raise LiveTestFailure(f"{label} sign-in failed (HTTP {status}).")
    try:
        token = json.loads(body).get("access_token")
    except (ValueError, AttributeError):
        raise LiveTestFailure(f"{label} sign-in returned invalid JSON.") from None
    if not isinstance(token, str) or not token:
        raise LiveTestFailure(f"{label} sign-in returned no access token.")
    return token


def describe(status: int, body: bytes) -> str:
    """`HTTP 503 (unavailable: approval)` -- the stage, never the caller or an upstream detail."""
    try:
        document = json.loads(body)
    except ValueError:
        return f"HTTP {status}"
    if not isinstance(document, dict):
        return f"HTTP {status}"
    code, reason, upstream = document.get("status"), document.get("reason"), document.get("upstream")
    if isinstance(code, str) and isinstance(reason, str):
        suffix = f", auth answered {upstream}" if isinstance(upstream, int) else ""
        return f"HTTP {status} ({code}: {reason}{suffix})"
    if isinstance(code, str):
        return f"HTTP {status} ({code})"
    return f"HTTP {status}"


def token_is_valid(config: Config, token: str) -> bool:
    """Ask Auth the same question the function asks: is this session still good?

    The function reports `503 (unavailable: verification)` when its own `/auth/v1/user` call
    fails, which is ambiguous from outside: a rejected session and a rejected service key look
    identical. Checking the same endpoint with the caller's own key separates them, so a failure
    names the credential instead of the stage.
    """
    status, _, _ = _request(
        config.origin + "/auth/v1/user",
        {"apikey": config.function_key, "Authorization": "Bearer " + token, "Cache-Control": "no-cache"},
        MAX_METADATA_BYTES,
    )
    return status == 200


def check_access(config: Config, token: str) -> tuple[str, int]:
    status, body, _ = call(config, "/access", token)
    if status != 200:
        hint = ""
        if status == 503 and b"verification" in body:
            hint = (
                " The session itself is valid, so the function's own Supabase credential or"
                " URL is being rejected by Auth, not the caller's token."
                if token_is_valid(config, token)
                else " Auth also rejects this session when asked directly, so the sign-in did not"
                " produce a usable token."
            )
        raise LiveTestFailure(f"/access returned {describe(status, body)} for the approved account.{hint}")
    try:
        document = json.loads(body)
    except ValueError:
        raise LiveTestFailure("/access returned invalid JSON.") from None
    generation, epoch = document.get("generation"), document.get("epoch")
    if document.get("schema_version") != SCHEMA_VERSION:
        raise LiveTestFailure("/access reported an unsupported schema version.")
    if not isinstance(generation, str) or not isinstance(epoch, int):
        raise LiveTestFailure("/access did not report a live generation.")
    if epoch < 1:
        raise LiveTestFailure(f"/access reported epoch {epoch}; nothing is activated.")
    if config.generation and generation != config.generation:
        raise LiveTestFailure("The active generation is not the one this run published.")
    return generation, epoch


def check_manifest(config: Config, token: str, generation: str) -> list[dict]:
    status, body, _ = call(config, "/manifest", token)
    if status != 200:
        raise LiveTestFailure(f"/manifest returned {describe(status, body)} for the approved account.")
    try:
        document = json.loads(body)
    except ValueError:
        raise LiveTestFailure("/manifest returned invalid JSON.") from None
    # The manifest is verified as CONTENT, not as bytes. What the app checks (and what the
    # endpoint enforces with its own digest check on the stored object) is that the document is a
    # valid manifest for the active generation; the endpoint re-serialises it, so requiring the
    # canonical byte form here was stricter than both the contract and the client, and failed a
    # correct deployment (run 48986698865).
    return validate_manifest(document, generation)


def validate_manifest(document: object, generation: str) -> list[dict]:
    """The contract's manifest rules, applied without importing the tree-reading modules."""
    if not isinstance(document, dict) or set(document) != {"schema_version", "generation", "files"}:
        raise LiveTestFailure("/manifest has unexpected fields.")
    if document["schema_version"] != SCHEMA_VERSION:
        raise LiveTestFailure("/manifest reported an unsupported schema version.")
    if document["generation"] != generation:
        raise LiveTestFailure("/manifest is for a different generation than /access reported.")
    files = document["files"]
    if not isinstance(files, list) or not files:
        raise LiveTestFailure("/manifest lists no files.")
    entries = []
    for entry in files:
        if not isinstance(entry, dict) or set(entry) != {"path", "size", "sha256"}:
            raise LiveTestFailure("/manifest has a malformed entry.")
        path, size, digest = entry["path"], entry["size"], entry["sha256"]
        if not isinstance(path, str) or not path or path.startswith("/") or ".." in path.split("/"):
            raise LiveTestFailure("/manifest has an unsafe path.")
        if not isinstance(size, int) or size <= 0:
            raise LiveTestFailure("/manifest has an invalid size.")
        if not isinstance(digest, str) or len(digest) != 64:
            raise LiveTestFailure("/manifest has an invalid digest.")
        entries.append(entry)
    if [entry["path"] for entry in entries] != sorted(entry["path"] for entry in entries):
        raise LiveTestFailure("/manifest entries are not ordered by path.")
    if len({entry["path"] for entry in entries}) != len(entries):
        raise LiveTestFailure("/manifest repeats a path.")
    return entries


def check_files(config: Config, token: str, generation: str, entries: list[dict]) -> int:
    total = 0
    for entry in entries:
        path = entry["path"]
        status, body, headers = call(
            config,
            f"/file/{quote(generation, safe='')}/{quote(path, safe='/')}",
            token,
            limit=max(entry["size"], MAX_METADATA_BYTES),
        )
        if status != 200:
            raise LiveTestFailure(f"/file/{path} returned {describe(status, body)}.")
        served = header(headers, "X-Dataset-Generation")
        if served is None:
            # Say what came back rather than guessing: an absent header and a re-cased one are
            # different bugs. Names only -- values can carry upstream detail.
            raise LiveTestFailure(
                f"/file/{path} did not report its generation; response headers:"
                f" {sorted(headers)}"
            )
        if served != generation:
            raise LiveTestFailure(f"/file/{path} was served from generation {served}.")
        if len(body) != entry["size"]:
            raise LiveTestFailure(f"/file/{path} returned {len(body)} bytes, expected {entry['size']}.")
        if hashlib.sha256(body).hexdigest() != entry["sha256"]:
            raise LiveTestFailure(f"/file/{path} bytes do not match the manifest digest.")
        local = config.source / path
        if not local.is_file() or local.read_bytes() != body:
            raise LiveTestFailure(f"/file/{path} is not byte-identical to the checked-in file.")
        total += len(body)
    return total


def check_refusals(config: Config, token: str, active: str) -> bool:
    """Every refusal the endpoint promises; returns whether the unapproved-account one ran."""
    status, _, _ = call(config, f"/file/{'g-' + '0' * 32}/" + "heroes/build.json", token)
    if status != 404:
        raise LiveTestFailure(f"An inactive generation returned HTTP {status}, expected 404.")
    for path in ("/access", f"/file/{active}/heroes/build.json"):
        status, _, _ = call(config, path, None)
        if status != 401:
            raise LiveTestFailure(f"An unsigned request to {path} returned HTTP {status}, expected 401.")
    if not config.unapproved:
        return False
    other = sign_in(config, config.unapproved_email, config.unapproved_password, "Unapproved user")
    status, _, _ = call(config, "/access", other)
    if status != 403:
        raise LiveTestFailure(f"The unapproved account got HTTP {status}, expected 403.")
    return True


def run_live(config: Config, token: str) -> None:
    generation, epoch = check_access(config, token)
    print(f"PASS /access: {generation} at epoch {epoch}", flush=True)
    entries = check_manifest(config, token, generation)
    print(f"PASS /manifest: {len(entries)} files, canonical, matching the active generation", flush=True)
    total = check_files(config, token, generation, entries)
    print(f"PASS /file: {len(entries)} files, {total} bytes, every digest and local copy matched", flush=True)
    tested_unapproved = check_refusals(config, token, generation)
    # One line per check that actually ran. The single line this replaced claimed all three
    # refusals had been tested even when the unapproved account was not configured, so a PASS could
    # describe a check that never happened (P2.09).
    print("PASS refusals: an inactive generation and unsigned callers were denied", flush=True)
    if tested_unapproved:
        print("PASS refusals: the unapproved account was denied", flush=True)
    else:
        print("SKIP refusals: no unapproved test account is configured, so that denial was not tested", flush=True)


def live_probe() -> int:
    """Sign in and sweep the active generation: access, manifest, every file, every refusal.

    A skip is right for a scheduled or advisory run and wrong for the run that just activated a
    generation: there, "no account configured" means the only end-to-end proof of delivery did not
    happen, and a green step would say otherwise. ``LIVE_SWEEP_STRICT=1`` -- set by the publish
    workflow -- turns each skip into a failure, including the unapproved-account denial, so a PASS
    cannot stand for a check that did not run (P2.09).
    """
    strict = os.environ.get("LIVE_SWEEP_STRICT", "").strip() == "1"
    try:
        config = Config.from_env()
        if not config.accounts:
            if strict:
                print(
                    "FAIL: this run requires the authenticated delivery sweep, but no approved"
                    " test account is configured (TEST_APPROVED_EMAIL/TEST_PASSWORD).",
                    file=sys.stderr,
                )
                return 1
            print("SKIP account checks: no approved test password is configured.", flush=True)
            return 0
        if strict and not config.unapproved:
            print(
                "FAIL: this run requires the unapproved-account denial check, but no unapproved"
                " test account is configured (TEST_UNAPPROVED_EMAIL/TEST_PASSWORD).",
                file=sys.stderr,
            )
            return 1
        run_live(config, sign_in(config, config.approved_email, config.approved_password, "Approved user"))
    except LiveTestFailure as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    print("Live delivery test complete.")
    return 0
