"""Shared primitives for the private-dataset publisher: origins, secret patterns,
the family error type and generation ids."""

from __future__ import annotations

import re
import uuid
from urllib.request import HTTPRedirectHandler

DEFAULT_ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
ORIGIN_PATTERN = re.compile(r"^https://[a-z0-9-]+\.supabase\.co$")
SECRET_PATTERN = re.compile(r"^sb_secret_[A-Za-z0-9_-]+$")
BUCKET = "default"
TIMEOUT_SECONDS = 60


class PublishError(Exception):
    """An intentionally non-sensitive publishing failure."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def new_generation() -> str:
    """A fresh immutable identifier; the only place one is minted."""
    return "g-" + uuid.uuid4().hex

