#!/usr/bin/env python3
"""Shared HTTP client for the Rone Arena Heroes API.

Every producer in this repository that talks to Rone goes through this module,
so the transport rules live in exactly one place: documented HTTPS hosts only,
bounded response bodies, bounded retries that honour ``Retry-After``, primary
host ``https://arena.fastapicloud.dev`` with fallback to ``https://arena.rone.dev``
only after 10 failures on the primary, redirects restricted to the documented
hosts, and a request throttle that stays inside the published 50 requests / 10
seconds limit.

The transport and the sleep function are injectable, so unit tests run offline
and deterministically. Importing this module has no side effects.
"""
from __future__ import annotations

import json
import logging
import time
from collections.abc import Callable, Mapping
from email.utils import parsedate_to_datetime
from pathlib import Path
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlparse, urlunparse
from urllib.request import HTTPRedirectHandler, Request, build_opener

ROOT = Path(__file__).resolve().parents[3]
API_BASES = (
    "https://arena.fastapicloud.dev",
    "https://arena.rone.dev",
)
# The hosted-API terms ask for a User-Agent that names the app *and* carries a contact
# address (support/docs/main/links.md §4). "contact via repository" was not one: this repository
# is private, so the operator could not reach the maintainer through it.
USER_AGENT = "MLBBPlus-DataBuilder/1.0 (dataset snapshot; contact: heighxomium@users.noreply.github.com)"
MAX_RESPONSE_BYTES = 4 * 1024 * 1024
HTTP_TIMEOUT_SECONDS = 15
# Primary host (arena.fastapicloud.dev) must fail this many times before falling
# back to the mirror host (arena.rone.dev).
PRIMARY_FAILURE_THRESHOLD = 10
MIRROR_ATTEMPTS = 2
MAX_ATTEMPTS = PRIMARY_FAILURE_THRESHOLD + MIRROR_ATTEMPTS
MAX_RETRY_AFTER_SECONDS = 20
# The hosted service documents a limit of 50 requests / 10 seconds.
MIN_REQUEST_INTERVAL_SECONDS = 0.2
MAX_PAGES = 1000
# After the primary hits PRIMARY_FAILURE_THRESHOLD failures, stay on the mirror
# for this cooldown window before probing the primary again.
HOST_COOLDOWN_SECONDS = 300.0
_primary_state: dict[str, float] = {"failures": 0.0, "cooldown_until": 0.0}

LOGGER = logging.getLogger("rone_client")
Transport = Callable[[str, float], bytes]
Sleeper = Callable[[float], None]


class RoneError(ValueError):
    """Invalid or incomplete source data, or a failed request.

    Producers raise this instead of writing partial output: the previously
    generated asset must survive a failed build untouched.
    """


def validated_base(value: str) -> str:
    """Return the normalised base URL, or raise when it is not a documented host."""
    try:
        parsed = urlparse(value)
        hostname = parsed.hostname
        port = parsed.port
    except ValueError as exc:
        raise RoneError("API base URL is malformed") from exc
    allowed_hosts = {urlparse(base).hostname for base in API_BASES}
    if parsed.scheme != "https" or hostname not in allowed_hosts or parsed.username or parsed.password:
        raise RoneError("API base must be one of the documented HTTPS Rone hosts")
    if port not in (None, 443):
        raise RoneError("API base must use the standard HTTPS port")
    return f"https://{parsed.netloc}"


class AllowlistedRedirectHandler(HTTPRedirectHandler):
    """Reject redirects to hosts outside the explicitly documented Rone domains."""

    def redirect_request(
        self,
        request: Request,
        file: Any,
        code: int,
        message: str,
        headers: Any,
        new_url: str,
    ) -> Request | None:
        parsed = urlparse(new_url)
        validated_base(f"{parsed.scheme}://{parsed.netloc}")
        return super().redirect_request(request, file, code, message, headers, new_url)


def http_get(url: str, timeout: float) -> bytes:
    """Perform one GET with a hard cap on the response size."""
    request = Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    opener = build_opener(AllowlistedRedirectHandler())
    with opener.open(request, timeout=timeout) as response:
        body = response.read(MAX_RESPONSE_BYTES + 1)
    if len(body) > MAX_RESPONSE_BYTES:
        raise RoneError("API response exceeded the 4 MiB safety limit")
    return body


def build_url(base: str, path: str, params: Mapping[str, Any]) -> str:
    """Join a validated base, an API path and query parameters."""
    normalized = validated_base(base)
    parsed = urlparse(normalized)
    query = urlencode(dict(params))
    return urlunparse((parsed.scheme, parsed.netloc, path, "", query, ""))


def decode_json_object(body: bytes, context: str) -> Mapping[str, Any]:
    """Decode one response body; the JSON root must be an object."""
    try:
        payload = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RoneError(f"{context}: invalid UTF-8 JSON: {exc}") from exc
    if not isinstance(payload, dict):
        raise RoneError(f"{context}: JSON root must be an object")
    return payload


def _retry_delay(exc: HTTPError, attempt: int = 0) -> float:
    """Honour Retry-After (seconds or HTTP-date); default to exponential backoff for 429."""
    raw = exc.headers.get("Retry-After") if exc.headers else None
    if raw is None or not str(raw).strip():
        default = float(min(5 * (2 ** attempt), MAX_RETRY_AFTER_SECONDS)) if exc.code == 429 else 1.0
        return default
    retry_after = str(raw).strip()
    try:
        delay = max(0.0, float(retry_after))
    except ValueError:
        try:
            retry_time = parsedate_to_datetime(retry_after)
            delay = max(0.0, retry_time.timestamp() - time.time())
        except (TypeError, ValueError, OverflowError):
            delay = 1.0
    return min(MAX_RETRY_AFTER_SECONDS, delay)


def _alternative_base(exc: HTTPError) -> str | None:
    """Read the 503 body's ``alternative_endpoint`` when it names a documented host."""
    try:
        error_body = exc.read(MAX_RESPONSE_BYTES)
        error_payload = json.loads(error_body.decode("utf-8"))
        endpoint = error_payload.get("alternative_endpoint") if isinstance(error_payload, dict) else None
        return validated_base(endpoint) if isinstance(endpoint, str) else None
    except (UnicodeDecodeError, json.JSONDecodeError, RoneError):
        return None


def _failover_base(base: str) -> str | None:
    """The next documented host to try, or None when [base] is already the last one.

    The two hosts are documented as mirrors serving the same code and data
    (support/docs/main/links.md), so a connection-level failure on one is the case the
    mirror exists for. Without this a TLS/connection error on the primary was
    retried three times against the *same* dead host and aborted the run.
    """
    try:
        index = API_BASES.index(base)
    except ValueError:
        return None
    return API_BASES[index + 1] if index + 1 < len(API_BASES) else None


def reset_host_state() -> None:
    """Clear remembered primary failure count and mirror cooldown (for tests)."""
    _primary_state["failures"] = 0.0
    _primary_state["cooldown_until"] = 0.0


def _select_base(base: str, *, now: float | None = None) -> str:
    """Prefer the primary unless it is inside its post-fallback cooldown window."""
    if base != API_BASES[0]:
        return base
    current = time.monotonic() if now is None else now
    if _primary_state["cooldown_until"] > current:
        return API_BASES[1]
    return base


def _get_with_retries(
    base: str,
    path: str,
    params: Mapping[str, Any],
    *,
    transport: Transport,
    sleeper: Sleeper,
) -> tuple[bytes, str]:
    """GET one URL, retrying the primary up to 10 failures before falling back.

    ``https://arena.fastapicloud.dev`` (``API_BASES[0]``) is the primary host and
    is retried on transient failures (HTTP 429/503, DNS/TLS/timeout errors) until
    it has failed ``PRIMARY_FAILURE_THRESHOLD`` (10) times. Only then does the
    client fall back to ``https://arena.rone.dev`` (``API_BASES[1]``), keeping
    that mirror for ``HOST_COOLDOWN_SECONDS`` so subsequent requests in the same
    run do not stall repeatedly on a down primary.

    Non-transient HTTP errors (such as 404) fail immediately. Returns the response
    body together with the base that produced it, so a paginating caller keeps
    using the host that answered.
    """
    track_health = transport is http_get
    if track_health:
        base = _select_base(base)
    local_primary_failures = 0
    mirror_attempts = 0
    primary_attempt = 0

    for attempt in range(MAX_ATTEMPTS):
        url = build_url(base, path, params)
        is_primary = base == API_BASES[0]
        if not is_primary:
            mirror_attempts += 1
        try:
            body = transport(url, HTTP_TIMEOUT_SECONDS)
            if track_health and is_primary:
                _primary_state["failures"] = 0.0
            return body, base
        except HTTPError as exc:
            if exc.code not in (429, 503):
                exc.close()
                raise RoneError(f"Rone API returned HTTP {exc.code} for {path}") from exc
            if is_primary:
                if track_health:
                    _primary_state["failures"] += 1.0
                    failures = int(_primary_state["failures"])
                else:
                    local_primary_failures += 1
                    failures = local_primary_failures
                delay = _retry_delay(exc, primary_attempt)
                primary_attempt += 1
                if failures >= PRIMARY_FAILURE_THRESHOLD:
                    alternative = _alternative_base(exc) if exc.code == 503 else None
                    mirror = alternative if alternative is not None else _failover_base(base)
                    exc.close()
                    if mirror is not None and mirror != base:
                        if track_health:
                            _primary_state["cooldown_until"] = time.monotonic() + HOST_COOLDOWN_SECONDS
                        LOGGER.warning(
                            "Rone API primary %s failed %d time(s) (HTTP %d); falling back to %s",
                            base,
                            failures,
                            exc.code,
                            mirror,
                        )
                        base = mirror
                        continue
                    raise RoneError(f"Rone API returned HTTP {exc.code} for {path}") from exc
                exc.close()
                LOGGER.warning(
                    "Rone API HTTP %d on %s; retrying in %.1fs (primary failure %d/%d)",
                    exc.code,
                    base,
                    delay,
                    failures,
                    PRIMARY_FAILURE_THRESHOLD,
                )
                sleeper(delay)
                continue

            if mirror_attempts >= MIRROR_ATTEMPTS or attempt + 1 >= MAX_ATTEMPTS:
                exc.close()
                raise RoneError(f"Rone API returned HTTP {exc.code} for {path}") from exc
            delay = _retry_delay(exc, mirror_attempts - 1)
            exc.close()
            LOGGER.warning(
                "Rone API HTTP %d on mirror %s; retrying in %.1fs (attempt %d/%d)",
                exc.code,
                base,
                delay,
                mirror_attempts,
                MIRROR_ATTEMPTS,
            )
            sleeper(delay)
        except (URLError, TimeoutError) as exc:
            if is_primary:
                if track_health:
                    _primary_state["failures"] += 1.0
                    failures = int(_primary_state["failures"])
                else:
                    local_primary_failures += 1
                    failures = local_primary_failures
                delay = min(float(2 ** primary_attempt), MAX_RETRY_AFTER_SECONDS)
                primary_attempt += 1
                if failures >= PRIMARY_FAILURE_THRESHOLD:
                    mirror = _failover_base(base)
                    if mirror is not None and mirror != base:
                        if track_health:
                            _primary_state["cooldown_until"] = time.monotonic() + HOST_COOLDOWN_SECONDS
                        LOGGER.warning(
                            "Rone API primary %s failed %d time(s) (%s); falling back to %s",
                            base,
                            failures,
                            exc,
                            mirror,
                        )
                        base = mirror
                        continue
                    raise RoneError(f"Rone API request failed: {exc}") from exc
                LOGGER.warning(
                    "Rone API request failed on %s (%s); retrying in %.1fs (primary failure %d/%d)",
                    base,
                    exc,
                    delay,
                    failures,
                    PRIMARY_FAILURE_THRESHOLD,
                )
                sleeper(delay)
                continue

            if mirror_attempts >= MIRROR_ATTEMPTS or attempt + 1 >= MAX_ATTEMPTS:
                raise RoneError(f"Rone API request failed: {exc}") from exc
            delay = min(float(2 ** (mirror_attempts - 1)), MAX_RETRY_AFTER_SECONDS)
            LOGGER.warning(
                "Rone API request failed on mirror %s; retrying in %.1fs (attempt %d/%d)",
                base,
                delay,
                mirror_attempts,
                MIRROR_ATTEMPTS,
            )
            sleeper(delay)
    raise RoneError("Rone API returned no response body")


def request_json(
    path: str,
    params: Mapping[str, Any] | None = None,
    *,
    base_url: str = API_BASES[0],
    transport: Transport = http_get,
    sleeper: Sleeper = time.sleep,
) -> Mapping[str, Any]:
    """GET one endpoint and return its decoded ``code: 0`` envelope."""
    query = dict(params or {})
    body, _ = _get_with_retries(validated_base(base_url), path, query, transport=transport, sleeper=sleeper)
    payload = decode_json_object(body, path)
    if type(payload.get("code")) is not int or payload["code"] != 0:
        raise RoneError(f"{path}: API code is not integer zero")
    return payload


def fetch_pages(
    path: str,
    params: Mapping[str, Any],
    *,
    base_url: str = API_BASES[0],
    transport: Transport = http_get,
    sleeper: Sleeper = time.sleep,
) -> tuple[Mapping[str, Any], ...]:
    """Fetch every page of a paginated endpoint, sequentially and throttled.

    Pagination follows the service's own ``data.total`` and rejects a total
    that changes mid-fetch, an empty page before the total is satisfied, and
    any response whose row count disagrees with the advertised total.
    """
    base = validated_base(base_url)
    page = 1
    total: int | None = None
    pages: list[Mapping[str, Any]] = []
    received = 0
    while total is None or received < total:
        query = dict(params)
        query["index"] = page
        if page > 1:
            sleeper(MIN_REQUEST_INTERVAL_SECONDS)
        body, base = _get_with_retries(base, path, query, transport=transport, sleeper=sleeper)
        payload = decode_json_object(body, f"page {page}")
        data = payload.get("data")
        if not isinstance(data, dict) or type(data.get("total")) is not int:
            raise RoneError(f"page {page}: missing valid data.total")
        if total is None:
            total = data["total"]
        elif total != data["total"]:
            raise RoneError("source total changed while paginating")
        records = data.get("records")
        if not isinstance(records, list):
            raise RoneError(f"page {page}: data.records must be an array")
        pages.append(payload)
        received += len(records)
        if received < total and not records:
            raise RoneError("pagination stopped before data.total was satisfied")
        page += 1
        if page > MAX_PAGES:
            raise RoneError(f"refusing to fetch more than {MAX_PAGES} pages")
    if received != total:
        raise RoneError(f"pagination returned {received} rows, expected {total}")
    return tuple(pages)
