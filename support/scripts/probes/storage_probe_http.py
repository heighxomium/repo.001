"""Shared configuration, error types and the one bounded HTTP layer every
storage probe goes through. Owns the build_opener seam the tests patch."""

from __future__ import annotations

import json
import re
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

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

