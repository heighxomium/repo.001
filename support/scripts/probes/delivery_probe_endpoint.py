"""Endpoint probe: refusal shape, traversal/unknown-route answers and cache headers."""

from __future__ import annotations

import json
import os
import re
import sys
import urllib.request
from dataclasses import dataclass

from .delivery_probe_config import (
    DEFAULT_ORIGIN,
    FUNCTION,
    MAX_PROBE_BODY,
    TIMEOUT_SECONDS,
    NoRedirect,
    ProbeError,
)

# --- endpoint probe: refusal shape ----------------------------------------------------------


@dataclass
class Answer:
    status: int
    cache_control: str
    body: bytes

    def classified(self) -> str:
        """A short, safe description of the body: never echo it (it may reflect request state)."""
        try:
            document = json.loads(self.body)
        except (ValueError, UnicodeDecodeError):
            return "non-json"
        if isinstance(document, dict):
            # Report only the discriminator fields the contract defines.
            keys = [key for key in ("error", "code", "message", "statusCode") if key in document]
            return "json{" + ",".join(keys) + "}" if keys else "json{}"
        return "json[]" if isinstance(document, list) else "json"


def request(path: str, token: str | None = None, headers: dict[str, str] | None = None) -> Answer:
    url = DEFAULT_ORIGIN + path
    merged = {"Accept": "application/json", "User-Agent": "dataset-delivery-probe/1"}
    if headers:
        merged.update(headers)
    if token:
        merged["Authorization"] = token
    opening = urllib.request.Request(url, headers=merged, method="GET")
    opener = urllib.request.build_opener(NoRedirect())
    try:
        with opener.open(opening, timeout=TIMEOUT_SECONDS) as response:
            body = response.read(MAX_PROBE_BODY + 1)
            if len(body) > MAX_PROBE_BODY:
                raise ProbeError("the endpoint answered with an oversized body")
            return Answer(response.status, response.headers.get("Cache-Control", ""), body)
    except urllib.error.HTTPError as error:
        try:
            body = error.read(MAX_PROBE_BODY + 1)
            return Answer(error.code, error.headers.get("Cache-Control", ""), body[:MAX_PROBE_BODY])
        finally:
            error.close()
    except (urllib.error.URLError, TimeoutError, OSError) as error:
        raise ProbeError(f"the endpoint could not be reached: {type(error).__name__}") from error


def is_refusal(status: int) -> bool:
    return 400 <= status < 500


def has_no_store(cache_control: str) -> bool:
    """True only for a literal `no-store` directive.

    A substring test would accept `no-store-not`, which is not a cache directive at all; split on
    commas and compare each token (dropping any `=value`) so only the real directive counts.
    """
    for directive in cache_control.split(","):
        name = directive.split("=", 1)[0].strip().lower()
        if name == "no-store":
            return True
    return False


def check(label: str, answer: Answer, *, allowed: tuple[int, ...]) -> list[str]:
    """Return the failures for one case (empty means it behaved)."""
    problems: list[str] = []
    if answer.status not in allowed:
        problems.append(f"{label}: got HTTP {answer.status}, expected one of {allowed} ({answer.classified()})")
    if not has_no_store(answer.cache_control):
        problems.append(f"{label}: Cache-Control was {answer.cache_control!r}, expected no-store")
    return problems


# A publishable/anon key presented as a bearer token must never be accepted as a user session.
PUBLISHABLE_PATTERN = re.compile(r"^sb_(publishable|anon)_[A-Za-z0-9_.-]{8,}$")


def run_endpoint(publishable: str) -> list[str]:
    """Run every refusal case; return the list of problems found."""
    problems: list[str] = []
    token = f"Bearer {publishable}"
    problems += check("unsigned /access", request(f"{FUNCTION}/access"), allowed=(401,))
    problems += check(
        "publishable key as bearer",
        request(f"{FUNCTION}/access", token=token),
        allowed=(401,),
    )
    problems += check(
        "malformed authorization",
        request(f"{FUNCTION}/access", headers={"Authorization": "not-a-scheme"}),
        allowed=(401,),
    )
    problems += check("unsigned /manifest", request(f"{FUNCTION}/manifest"), allowed=(401,))
    problems += check(
        "unsigned /file with traversal",
        request(f"{FUNCTION}/file/g-0123456789abcdef0123456789abcdef/..%2f..%2fsecret.json"),
        allowed=(401, 403, 404),
    )
    unknown = request(f"{FUNCTION}/not-a-route")
    problems += check("unknown route", unknown, allowed=(401, 403, 404, 405))
    if unknown.status == 200:
        problems.append("unknown route answered 200")
    return problems


def endpoint_probe() -> int:
    """Check the deployed function's refusal shape with a publishable key and no session."""
    publishable = os.environ.get("SUPABASE_PUBLISHABLE_KEY", "").strip()
    if not PUBLISHABLE_PATTERN.fullmatch(publishable):
        print(
            "error: SUPABASE_PUBLISHABLE_KEY is missing or is not a publishable key",
            file=sys.stderr,
        )
        return 2
    try:
        problems = run_endpoint(publishable)
    except ProbeError as error:
        print(f"error: {error}", file=sys.stderr)
        return 2
    if problems:
        for problem in problems:
            print(f"FAIL {problem}", file=sys.stderr)
        return 1
    print(
        "PASS: /access, /manifest and /file refuse unsigned and non-user credentials, "
        "a traversal attempt is refused, an unknown route is refused, and every answer carries "
        "Cache-Control: no-store."
    )
    return 0
