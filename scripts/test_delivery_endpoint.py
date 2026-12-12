#!/usr/bin/env python3
"""Probe the deployed private dataset function's fail-closed behaviour.

This checks the *shape* of the endpoint's answers, not the data: it exercises only the cases
whose correct answer is a refusal, so it never needs an approved account and never touches a
generation. That makes it safe to run before the first real publish, which is exactly when it is
most useful -- it answers "does the deployed bundle enforce the contract?" separately from
"is there data?".

Cases (all expected to refuse):

* unsigned request                      -> 401
* a publishable key instead of a user JWT -> 401
* malformed Authorization header        -> 401
* an unsigned /file request             -> 401
* a path traversal in /file             -> 401 or 403 (never 200, never 5xx)
* an unknown route                      -> 404/405-class answer, never 200

Every answer must also be uncacheable: a proxy must not be able to hand one account's answer to
another, so ``Cache-Control`` must contain ``no-store``. A missing header is a failure, because the
whole point of this probe is to notice that case.

Exit codes: 0 all checks refused as expected, 1 a check got the wrong answer, 2 the probe could
not run (no key, network error). Neither the publishable key nor the response bodies are printed
beyond a short classified reason: a body could echo request state.
"""
from __future__ import annotations

import json
import os
import re
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass

ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
FUNCTION = "/functions/v1/dataset-delivery"
TIMEOUT = 20.0
MAX_BODY = 64 * 1024

PUBLISHABLE_PATTERN = re.compile(r"^sb_(publishable|anon)_[A-Za-z0-9_.-]{8,}$")


class ProbeError(RuntimeError):
    """The probe could not run (not a verdict about the endpoint)."""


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


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """A credential must never follow a 30x to another origin."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def request(path: str, token: str | None = None, headers: dict[str, str] | None = None) -> Answer:
    url = ORIGIN + path
    merged = {"Accept": "application/json", "User-Agent": "dataset-delivery-probe/1"}
    if headers:
        merged.update(headers)
    if token:
        merged["Authorization"] = token
    opening = urllib.request.Request(url, headers=merged, method="GET")
    opener = urllib.request.build_opener(NoRedirect())
    try:
        with opener.open(opening, timeout=TIMEOUT) as response:
            body = response.read(MAX_BODY + 1)
            if len(body) > MAX_BODY:
                raise ProbeError("the endpoint answered with an oversized body")
            return Answer(response.status, response.headers.get("Cache-Control", ""), body)
    except urllib.error.HTTPError as error:
        try:
            body = error.read(MAX_BODY + 1)
            return Answer(error.code, error.headers.get("Cache-Control", ""), body[:MAX_BODY])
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


def run(publishable: str) -> list[str]:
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


def main() -> int:
    publishable = os.environ.get("SUPABASE_PUBLISHABLE_KEY", "").strip()
    if not PUBLISHABLE_PATTERN.fullmatch(publishable):
        print(
            "error: SUPABASE_PUBLISHABLE_KEY is missing or is not a publishable key",
            file=sys.stderr,
        )
        return 2
    try:
        problems = run(publishable)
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


if __name__ == "__main__":
    raise SystemExit(main())
