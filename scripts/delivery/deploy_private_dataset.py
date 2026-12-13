#!/usr/bin/env python3
"""Check (and optionally deploy) the private dataset Edge Function without drift.

The function's source is ``supabase/functions/dataset-delivery/`` plus ``_shared/``. Deployments
made through this project's connector accept ONE inline file, so what is deployed is the esbuild
bundle from ``scripts/delivery/build_private_dataset_function.py`` (``build/private-dataset/dataset-delivery.ts``).
Editing a source file without redeploying -- or redeploying a hand-edited bundle -- is exactly the
drift this script exists to make impossible to miss, so every mode below starts from a fresh
bundle and compares bytes, never just a version number.

Modes
-----
``--check`` (default)
    Rebuild the bundle and compare its SHA-256 with the deployed body. Exit 0 when identical,
    1 when the deployed function differs from the checkout (drift), 2 when the comparison
    could not be made (missing credentials, network, upstream error). Intended for CI: a
    non-zero exit is a failure, and the message says which of the two it is, because "could not
    check" and "is out of date" need different fixes.

``--print``
    Write the rebuild to stdout and nothing else. This is what a deploy step pipes into the
    connector, so it never has to re-derive the bundle itself.

``--deploy``
    Print the exact body to deploy plus a human summary on stderr. It deliberately does NOT
    call the Management API: this repository's only authenticated deployment path is the
    connector, which cannot be invoked from a shell. Printing is the honest action; pretending
    to deploy from here would be a silent no-op.

Credentials: ``SUPABASE_URL`` (project origin) and ``SUPABASE_SECRET_KEY`` (``sb_secret_...``).
For a read-only check the service key is required because the function's body is not public.
Neither value is ever printed, logged or placed in a URL: the key travels only in an
``Authorization``/``apikey`` header, which is what the Management API expects.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BUNDLE = ROOT / "build/private-dataset/dataset-delivery.ts"
BUILD_SCRIPT = ROOT / "scripts/delivery/build_private_dataset_function.py"
FUNCTION_SLUG = "dataset-delivery"

ORIGIN_PATTERN = re.compile(r"^https://[a-z0-9-]+\.supabase\.co$")
SECRET_PATTERN = re.compile(r"^sb_secret_[A-Za-z0-9_-]{8,}$")

EXIT_MATCH = 0
EXIT_DRIFT = 1
EXIT_UNKNOWN = 2


class DeployError(RuntimeError):
    """A condition the operator must fix; the message never contains a credential."""


def rebuild() -> bytes:
    """Run the build script and return the bundle bytes it produced."""
    if not BUILD_SCRIPT.is_file():
        raise DeployError(f"missing build script: {BUILD_SCRIPT.relative_to(ROOT)}")
    result = subprocess.run(
        [sys.executable, str(BUILD_SCRIPT)],
        cwd=ROOT,
        check=False,
        capture_output=True,
        text=True,
    )
    if result.returncode != 0:
        detail = (result.stderr or result.stdout or "").strip().splitlines()
        raise DeployError("could not build the bundle: " + (detail[-1] if detail else "unknown error"))
    if not BUNDLE.is_file():
        raise DeployError(f"the build produced no {BUNDLE.relative_to(ROOT)}")
    return BUNDLE.read_bytes()


def digest(body: bytes) -> str:
    return hashlib.sha256(body).hexdigest()


def credentials() -> tuple[str, str]:
    """Validate and return (origin, secret). Raises without ever echoing either value."""
    origin = os.environ.get("SUPABASE_URL", "").strip()
    secret = os.environ.get("SUPABASE_SECRET_KEY", "").strip()
    if not origin or not secret:
        raise DeployError("SUPABASE_URL and SUPABASE_SECRET_KEY are required for this mode")
    if not ORIGIN_PATTERN.fullmatch(origin):
        raise DeployError("SUPABASE_URL must be the bare project origin (https://<ref>.supabase.co)")
    if not SECRET_PATTERN.fullmatch(secret):
        raise DeployError("SUPABASE_SECRET_KEY must be a server-side sb_secret_... key")
    return origin, secret


def deployed_body(origin: str, secret: str, timeout: float = 30.0) -> bytes:
    """Fetch the deployed function's body through the Management API."""
    url = f"{origin}/functions/v1/_management/functions/{FUNCTION_SLUG}"
    # The origin comes from credentials(), which enforces the project-origin pattern above.
    request = urllib.request.Request(
        url,
        method="GET",
        headers={
            "Authorization": f"Bearer {secret}",
            "apikey": secret,
            "Accept": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            payload = response.read(4 * 1024 * 1024)
    except urllib.error.HTTPError as error:
        raise DeployError(f"the management API answered HTTP {error.code} for {FUNCTION_SLUG}") from error
    except (urllib.error.URLError, TimeoutError, OSError) as error:
        raise DeployError(f"could not reach the management API: {type(error).__name__}") from error
    try:
        document = json.loads(payload)
    except json.JSONDecodeError as error:
        raise DeployError("the management API returned something that is not JSON") from error
    # The field name has varied across API revisions; accept the documented shapes only.
    for key in ("body", "source", "code"):
        value = document.get(key) if isinstance(document, dict) else None
        if isinstance(value, str):
            return value.encode("utf-8")
    raise DeployError("the management API response had no function body")


def check(rebuild_body: bytes) -> int:
    origin, secret = credentials()
    live = deployed_body(origin, secret)
    if live == rebuild_body:
        print(
            f"OK {FUNCTION_SLUG} matches the checkout "
            f"(sha256 {digest(rebuild_body)}, {len(rebuild_body)} bytes)"
        )
        return EXIT_MATCH
    print(
        "DRIFT "
        f"{FUNCTION_SLUG} does not match the checkout: "
        f"deployed sha256 {digest(live)} ({len(live)} bytes), "
        f"rebuilt sha256 {digest(rebuild_body)} ({len(rebuild_body)} bytes). "
        "Redeploy build/private-dataset/dataset-delivery.ts.",
        file=sys.stderr,
    )
    return EXIT_DRIFT


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="compare the rebuild with what is deployed (default)")
    mode.add_argument("--print", dest="print_body", action="store_true", help="write the rebuild to stdout")
    mode.add_argument("--deploy", action="store_true", help="print the body to deploy plus a summary")
    arguments = parser.parse_args(argv)

    try:
        body = rebuild()
        if arguments.print_body:
            sys.stdout.buffer.write(body)
            return EXIT_MATCH
        if arguments.deploy:
            sys.stdout.buffer.write(body)
            print(
                f"\ndeploy {FUNCTION_SLUG}: {len(body)} bytes, sha256 {digest(body)}\n"
                "This script cannot call the connector; deploy this exact body through it, then\n"
                "run `python3 -m scripts.delivery.deploy_private_dataset --check` to confirm zero drift.",
                file=sys.stderr,
            )
            return EXIT_MATCH
        return check(body)
    except DeployError as error:
        print(f"error: {error}", file=sys.stderr)
        return EXIT_UNKNOWN


if __name__ == "__main__":
    raise SystemExit(main())
