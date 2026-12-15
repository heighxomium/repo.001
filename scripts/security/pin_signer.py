#!/usr/bin/env python3
"""Resolve the signer pin the release is built to expect (`EXPECTED_CERT_SHA256`).

The pin is the SHA-256 of the certificate the app expects to be **installed** with. It is
compiled into the app twice — `BuildConfig.EXPECTED_CERT_SHA256` and the native sentinel
(`SENTINEL_PIN_HEX`) — so it has to be right at build time, and a wrong value is not a build
failure but a launch crash on every honest install (`IntegrityVerdict.RESIGNED_BUILD`).

This module is the one place that decides the value. It prefers, in order:

1. ``EXPECTED_CERT_SHA256`` from the environment — the explicit answer, and the only correct
   one when the installed signer is not the upload key (Play App Signing re-signs with the
   app-signing certificate, so pinning the upload key would flag every Play install).
2. The upload keystore itself (``KEYSTORE_PATH`` + ``STORE_PASSWORD`` + ``KEY_ALIAS``, read
   with ``keytool``) — right for the sideload path this repository ships: the APK on the
   release page is signed by that key and installed as-is.
3. Nothing, when neither is available (a debug-only run, or a knowingly test-signed build).
   That is a warning, not an error: `release` already refuses to publish without the
   keystore, and an honest local build must still assemble.

A value that *is* supplied but is not a SHA-256 (or is the literal ``UNPINNED``) is an error:
it means the release is about to be pinned to something no install can match.

Writes ``EXPECTED_CERT_SHA256=<pin>`` to ``$GITHUB_ENV`` when that is set — so Gradle and
the hardening gate in later steps see the same value — and prints it otherwise.

It does **not** check the pin against the APK it just built; `hardening_lanes.verify` reports
the pin as a build input for exactly that reason (docs/main/hardening.md, "Finished-APK
verification boundary").

Exit codes: 0 = a pin was resolved, or none is available (warning); 1 = a pin was expected
but could not be read or validated.
"""
from __future__ import annotations

import os
import re
import subprocess
import sys
from collections.abc import Callable, Mapping, Sequence
from pathlib import Path

PIN_ENV = "EXPECTED_CERT_SHA256"
KEYSTORE_ENV = "KEYSTORE_PATH"
STORE_PASSWORD_ENV = "STORE_PASSWORD"
KEY_ALIAS_ENV = "KEY_ALIAS"
DEFAULT_ALIAS = "upload"

# The value the Gradle build substitutes when nothing was pinned (see app/build.gradle.kts);
# it is not a fingerprint and must never be resolved into one.
UNPINNED = "UNPINNED"

PIN_LENGTH = 64
HEX = frozenset("0123456789ABCDEF")
# `keytool -list -v` prints `SHA256: 12:34:…` (upper case, colon separated, 32 groups).
SHA256_LINE = re.compile(r"SHA256:\s*([0-9A-Fa-f:]+)")

Runner = Callable[..., subprocess.CompletedProcess]


class SignerPinError(RuntimeError):
    """A pin was expected but could not be read or validated."""


def normalise(value: str) -> str:
    """`AA:BB:…` or `aabb…` → 64 upper-case hex characters, or [SignerPinError].

    Upper case matches what `keytool` prints and what a human compares by eye. Every
    consumer accepts either case (`hex_equals` in the sentinel, `ignoreCase` in
    `SignerKind.resolve`, `hardening_lanes`' own shape check), so this is presentation, not
    semantics — but one spelling is easier to diff in a run log.
    """
    pin = "".join(character for character in value if character not in ": \t\r\n").upper()
    if pin == UNPINNED:
        raise SignerPinError(f"{PIN_ENV} is set to {UNPINNED!r}, which pins nothing")
    if len(pin) != PIN_LENGTH or any(character not in HEX for character in pin):
        shown = value.strip()[:24]
        raise SignerPinError(
            f"{PIN_ENV} is not a SHA-256 certificate fingerprint ({shown!r}…): expected "
            f"{PIN_LENGTH} hex characters, optionally colon separated"
        )
    return pin


def from_keystore(
    keystore: str | Path,
    *,
    alias: str = DEFAULT_ALIAS,
    store_password: str = "",
    keytool: str = "keytool",
    runner: Runner | None = None,
) -> str:
    """Read the certificate fingerprint out of [keystore] with `keytool`.

    The password is offered through `-storepass:env` first so it never reaches the child's
    argv; the literal flag is the fallback for a `keytool` too old to support that form, and
    a keystore with no password is tried last.
    """
    path = Path(keystore)
    if not path.is_file():
        raise SignerPinError(f"keystore {path} does not exist")
    run = runner or subprocess.run
    base: list[str] = [keytool, "-list", "-v", "-keystore", str(path), "-alias", alias]
    attempts: list[list[str]] = []
    if store_password:
        attempts.append([*base, "-storepass:env", STORE_PASSWORD_ENV])
        attempts.append([*base, "-storepass", store_password])
    attempts.append(base)

    problems: list[str] = []
    for command in attempts:
        result = run(command, capture_output=True, text=True)
        if result.returncode != 0:
            problems.append((result.stderr or result.stdout or "").strip()[:200])
            continue
        match = SHA256_LINE.search(result.stdout or "")
        if match is None:
            problems.append("keytool printed no SHA256 line")
            continue
        return normalise(match.group(1))
    raise SignerPinError(
        f"could not read a certificate fingerprint from {path}: "
        f"{problems[-1] if problems else 'keytool produced no output'}"
    )


def resolve(
    env: Mapping[str, str] | None = None,
    *,
    keytool: str = "keytool",
    runner: Runner | None = None,
) -> tuple[str | None, str]:
    """The pin and where it came from, or (None, why-it-is-unpinned)."""
    environment = os.environ if env is None else env
    explicit = (environment.get(PIN_ENV) or "").strip()
    if explicit and explicit != UNPINNED:
        return normalise(explicit), f"the {PIN_ENV} environment (an explicit pin)"
    keystore = (environment.get(KEYSTORE_ENV) or "").strip()
    if not keystore:
        return None, (
            f"no {PIN_ENV} and no {KEYSTORE_ENV}: this build ships {UNPINNED}, so a re-signed "
            "copy would report itself as the real build. Set the secret, or publish from a "
            "run with the upload keystore."
        )
    pin = from_keystore(
        keystore,
        alias=(environment.get(KEY_ALIAS_ENV) or DEFAULT_ALIAS).strip() or DEFAULT_ALIAS,
        store_password=(environment.get(STORE_PASSWORD_ENV) or "").strip(),
        keytool=keytool,
        runner=runner,
    )
    return pin, "the upload keystore (sideload signing)"


def run(env: Mapping[str, str] | None = None) -> int:
    """Resolve, export and report. Never pins anything it could not validate."""
    environment = dict(os.environ if env is None else env)
    try:
        pin, source = resolve(environment)
    except SignerPinError as error:
        print(f"::error::{error}", file=sys.stderr)
        return 1
    if pin is None:
        print(f"::warning::{source}")
        return 0
    print(f"Signer pin {pin[:16]}… from {source}")
    github_env = environment.get("GITHUB_ENV")
    if github_env:
        with open(github_env, "a", encoding="utf-8") as handle:
            handle.write(f"{PIN_ENV}={pin}\n")
        print(f"exported {PIN_ENV} for the remaining steps")
    else:
        print(f"{PIN_ENV}={pin}")
    return 0


if __name__ == "__main__":
    raise SystemExit(run())
