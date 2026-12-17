"""Shared constants and error types for the delivery probes."""

from __future__ import annotations

from urllib.request import HTTPRedirectHandler

TIMEOUT_SECONDS = 20.0
# The project origin is not a secret -- it is baked into the app's build config -- so it has the
# same default as the publisher's. Only the keys are configuration.
DEFAULT_ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
FUNCTION = "/functions/v1/dataset-delivery"
SCHEMA_VERSION = 1
MAX_PROBE_BODY = 64 * 1024
MAX_METADATA_BYTES = 256 * 1024


class ProbeError(RuntimeError):
    """The probe could not run (not a verdict about the endpoint)."""


class LiveTestFailure(Exception):
    """An intentionally non-sensitive failure message."""


class NoRedirect(HTTPRedirectHandler):
    """A credential must never follow a 30x to another origin."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None
