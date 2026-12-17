#!/usr/bin/env python3
"""Live probes of the deployed ``dataset-delivery`` Edge Function.

One module, two subcommands, one bounded HTTP layer. Neither probe prints a token, a response body
or a signed URL: only a classified verdict.

``endpoint``  the *shape* of the endpoint's answers, using only cases whose correct answer is a
              refusal, so it needs no approved account and never touches a generation. Safe to run
              before the first publish: it answers "does the deployed bundle enforce the
              contract?" separately from "is there data?".

              Cases (all expected to refuse): unsigned request -> 401; a publishable key used as a
              bearer token -> 401; a malformed Authorization header -> 401; an unsigned /file
              request -> 401; a path traversal in /file -> 401 or 403 (never 200, never 5xx); an
              unknown route -> 404/405-class answer, never 200. Every answer must also carry
              ``Cache-Control: no-store``, because a proxy must not hand one account's answer to
              another; a missing header is a failure.

``live``      end-to-end proof that a real device receives the generation CI published (contract
              §11), using the SAME session throughout: ``/access`` reports the generation this run
              published at epoch >= 1; ``/manifest`` is a valid manifest for that generation;
              every listed file downloads at exactly its recorded size and SHA-256 and is
              byte-identical to the checked-in file, so the served copy is the reviewed copy; an
              inactive generation, an unsigned caller and an unapproved account are all refused.

              Configuration is environment only. ``TEST_APPROVED_PASSWORD`` may be empty to skip
              the account checks, which is the CI default because a public repository should not
              depend on a stored password; run it locally with credentials for the full sweep.

Usage::

    python3 -m support.scripts probe-delivery endpoint
    python3 -m support.scripts probe-delivery live

Exit codes: ``endpoint`` 0 all refusals as expected, 1 a wrong answer, 2 the probe could not run.
``live`` 0 every executed check passed, 1 a check failed, 2 the test could not run.
"""
from __future__ import annotations

import os

from .delivery_probe_config import (
    DEFAULT_ORIGIN,
    LiveTestFailure,
    ProbeError,
)
from .delivery_probe_endpoint import (
    PUBLISHABLE_PATTERN,
    Answer,
    check,
    endpoint_probe,
    is_refusal,
)
from .delivery_probe_live import (
    Config,
    describe,
    header,
    live_probe,
    run_live,
    sign_in,
    validate_manifest,
)

# The probe's public surface: everything tests import from here.
__all__ = [
    "DEFAULT_ORIGIN",
    "PUBLISHABLE_PATTERN",
    "Answer",
    "Config",
    "LiveTestFailure",
    "ProbeError",
    "check",
    "describe",
    "endpoint_probe",
    "header",
    "is_refusal",
    "live_probe",
    "run_live",
    "sign_in",
    "validate_manifest",
]

# The registry; the names are the probes the workflow can name.
PROBES = {"endpoint": endpoint_probe, "live": live_probe}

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
