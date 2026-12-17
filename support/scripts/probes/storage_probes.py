#!/usr/bin/env python3
"""Live Supabase Storage probes: object permissions, publisher staging, account access.

One module, three subcommands, one bounded HTTP layer. Every probe is configuration-gated through
the environment, prints only non-sensitive verdicts, and refuses to follow a redirect with a
credential attached.

``publisher``  upload one synthetic object with the service key, read it back, confirm an
               unsigned-in read is denied, then delete exactly that object. Needs
               ``SUPABASE_SECRET_KEY`` and ``SUPABASE_PUBLISHABLE_KEY``. Never uploads dataset
               files and never accepts a caller-supplied bucket, path or project; the project-wide
               secret is not sent in URLs, Authorization headers or logs.

``staging``    stage two synthetic files through the *publishing* code
               (``private_dataset_staging.stage``/``.discard``) with no publish: proves the service
               key can write ``datasets/<generation>/``, every byte reads back identical, the
               manifest is written last, nothing is activated, and the exact objects can be
               removed with the removal independently confirmed. Needs ``SUPABASE_SECRET_KEY``.

``access``     download ``default/test.txt`` as an approved, an unapproved and an unsigned caller,
               and (with ``TEST_ACCESS_STATE``) re-use one session across a revocation, compare
               cache behaviour. Needs
               ``SUPABASE_URL``, ``SUPABASE_PUBLISHABLE_KEY`` and both test accounts.

Usage::

    python3 -m support.scripts probe-storage publisher
    python3 -m support.scripts probe-storage staging
    python3 -m support.scripts probe-storage access

Exit codes per subcommand: 0 every check passed, 1 a check failed, 2 the probe could not run.
"""
from __future__ import annotations

import os
import time  # noqa: F401 -- tests patch probe.time.sleep via this module

from support.scripts.delivery import private_dataset_staging as staging

from .storage_probe_access import (
    Config,
    access_probe,
    diagnostic_result,
    download,
    request,
    run_access,
    sign_in,
    test_cache_diagnostics,
    test_existing_session,
    token_expiry,
)
from .storage_probe_http import (
    PUBLISHER_PAYLOAD,
    ProbeFailure,
    capture_cache_headers,
    clearly_denied,
)
from .storage_probe_publisher import publisher_probe, run_publisher, send
from .storage_probe_staging import staging_probe

# The probe's public surface: everything tests import from here.
__all__ = [
    "PUBLISHER_PAYLOAD",
    "Config",
    "ProbeFailure",
    "capture_cache_headers",
    "clearly_denied",
    "diagnostic_result",
    "download",
    "request",
    "run_access",
    "run_publisher",
    "send",
    "sign_in",
    "staging",
    "staging_probe",
    "test_cache_diagnostics",
    "test_existing_session",
    "token_expiry",
]

# The registry; the names are the probes the workflow can name.
PROBES = {"publisher": publisher_probe, "staging": staging_probe, "access": access_probe}

def run() -> int:
    """Run the probes this module owns; 0 when every one passed, 1 when any did not.

    A workflow that runs one probe names it in ``PROBE`` (``endpoint``/``live`` here); with no
    ``PROBE`` in the environment every probe runs, in the order of the registry.
    """
    requested = os.environ.get("PROBE", "").strip()
    names = (requested,) if requested else tuple(PROBES)
    if any(name not in PROBES for name in names):
        raise ValueError(f"unknown probe: {requested} (choose from {', '.join(PROBES)})")
    code = 0
    for name in names:
        print(f"probe: {name}", flush=True)
        code |= PROBES[name]()
    return code


if __name__ == "__main__":
    raise SystemExit(run())
