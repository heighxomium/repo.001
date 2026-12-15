"""Publish one private dataset generation: validate, stage, verify, commit, activate.

Implements contract §7. The module is deliberately split into a pure planner (``plan``, offline
and fully testable) and the HTTP calls (``Publisher``) so the ordering rules -- manifest last, no
activation before every byte is read back, commit before activate, CAS on the epoch -- are pinned
by offline tests rather than trusted to a live run.

This module is also the CLI (``python3 -m support.scripts publish-private-dataset``):

    # validate only: prints the generation, count, bytes and manifest digest; uploads nothing
    python3 -m support.scripts publish-private-dataset --source app/src/main/assets --dry-run

    # publish: stage, read back every byte, commit, then activate with a CAS on the epoch
    python3 -m support.scripts publish-private-dataset --source app/src/main/assets \
        --confirm-publish --actor ci:github-actions --expected-epoch 3

The expected set is read from ``DatasetStore.kt`` (the client's own manifest) unless
``--expected-file`` supplies a newline-separated list. Never pass credentials on the command line:
``SUPABASE_URL`` and ``SUPABASE_SECRET_KEY`` come from the environment.

What a successful ``publish`` does NOT do: delete anything, write a public copy, or activate a
generation whose bytes were not read back from Storage. A failure leaves the previous active
generation in place and reports the exact, non-secret object names of any quarantine prefix.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import sys
import uuid
from dataclasses import dataclass, field
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

from support.scripts.delivery import private_dataset_contract as contract
from support.scripts.validation import validate_assets
from support.scripts.validation.validate_assets import BUILD_ONLY_ASSET_JSON_PATHS as BUILD_ONLY_ASSET_JSON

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


@dataclass
class Plan:
    generation: str
    entries: list[dict]
    manifest: dict
    manifest_bytes: bytes
    manifest_sha256: str

    @property
    def file_count(self) -> int:
        return len(self.entries)

    @property
    def total_bytes(self) -> int:
        return sum(entry["size"] for entry in self.entries)

    def summary(self) -> dict:
        return {
            "generation": self.generation,
            "schema_version": contract.SCHEMA_VERSION,
            "file_count": self.file_count,
            "total_bytes": self.total_bytes,
            "manifest_sha256": self.manifest_sha256,
        }


def _is_regular_without_symlinks(root: Path, path: str) -> bool:
    """True when every component is a real directory/file, not a symlink."""
    current = root
    for segment in path.split("/"):
        current = current / segment
        try:
            if current.is_symlink():
                return False
        except OSError:
            return False
    return current.is_file()


def expand_expected(root: Path, expected_paths: list[str] | None) -> list[str]:
    """The exact expected set: an explicit list, or every .json under ``root``."""
    if expected_paths is None:
        found = sorted(
            candidate.relative_to(root).as_posix()
            for candidate in root.rglob("*.json")
            if candidate.is_file() and not candidate.is_symlink()
        )
        if not found:
            raise PublishError("No dataset files found under the source directory.")
        return found
    return sorted(expected_paths)


def plan(source: Path, expected: list[str] | None, generation: str | None = None) -> Plan:
    """Validate the exact set and build the manifest. No network access."""
    root = source.expanduser().resolve()
    if not root.is_dir() or root.is_symlink():
        raise PublishError("Source must be a real directory.")
    paths = expand_expected(root, expected)
    if len(paths) > contract.MAX_FILES:
        raise PublishError(f"Too many files ({len(paths)} > {contract.MAX_FILES}).")
    if len(paths) != len(set(paths)):
        raise PublishError("Duplicate path in the expected set.")
    for path in paths:
        try:
            contract.validate_path(path)
        except contract.ContractError:
            raise PublishError(f"Unsafe dataset path in the expected set: {path!r}") from None
        if not _is_regular_without_symlinks(root, path):
            raise PublishError(f"Expected file is missing, a symlink or not a regular file: {path}")
    # Refuse unexpected files: a generation is exactly the expected set, never a superset.
    # Build-time provenance is exempt for the same reason validate_assets.py exempts it: the app
    # never reads it, so uploading it would put a file in the generation that no client expects.
    if expected is not None:
        on_disk = {
            candidate.relative_to(root).as_posix()
            for candidate in root.rglob("*.json")
            if candidate.is_file() and not candidate.is_symlink()
            and candidate.relative_to(root).as_posix() not in BUILD_ONLY_ASSET_JSON
        }
        unexpected = sorted(on_disk - set(paths))
        if unexpected:
            raise PublishError(f"Unexpected files are not part of the expected set: {unexpected[:5]}")
    generation = generation or new_generation()
    try:
        contract.validate_generation(generation)
        built = contract.build_manifest(root, generation, paths)
    except contract.ContractError:
        raise PublishError("The manifest could not be built from the expected set.") from None
    if built["generation"] != generation:
        raise PublishError("Manifest generation does not match the planned generation.")
    entries = built["files"]
    if len(entries) != len(paths):
        raise PublishError("Manifest does not list the expected set.")
    if [entry["path"] for entry in entries] != sorted(paths):
        raise PublishError("Manifest is not the sorted expected set.")
    encoded = contract.encode_manifest(built)
    return Plan(
        generation=generation,
        entries=entries,
        manifest=built,
        manifest_bytes=encoded,
        manifest_sha256=hashlib.sha256(encoded).hexdigest(),
    )


def verify_expected_set(plan: Plan, expected: list[str]) -> None:
    """A generation is only valid for the exact client set (contract §8.1)."""
    if [entry["path"] for entry in plan.entries] != sorted(expected):
        missing = sorted(set(expected) - {entry["path"] for entry in plan.entries})
        extra = sorted({entry["path"] for entry in plan.entries} - set(expected))
        raise PublishError(f"Generation does not match the expected set (missing {missing[:3]}, extra {extra[:3]}).")


@dataclass
class Publisher:
    """Thin bounds-checked HTTP client. Never logs or returns a credential."""

    origin: str
    secret: str
    calls: list[str] = field(default_factory=list)

    @classmethod
    def from_env(cls, origin: str | None = None, secret: str | None = None) -> Publisher:
        # The project origin is not a secret -- it is baked into the app's build config -- so it
        # defaults to this project's origin instead of being a second thing an operator must set.
        # The secret is the authorization, and it has no default.
        origin = (origin or os.environ.get("SUPABASE_URL") or DEFAULT_ORIGIN).rstrip("/")
        secret = secret if secret is not None else os.environ.get("SUPABASE_SECRET_KEY", "")
        if not ORIGIN_PATTERN.fullmatch(origin):
            raise PublishError("SUPABASE_URL must be an HTTPS project origin on supabase.co.")
        return cls(origin=origin, secret=secret)

    def _send(self, method: str, path: str, body: bytes | None = None,
              headers: dict[str, str] | None = None,
              limit: int | None = None) -> tuple[int, bytes]:
        if not path.startswith("/"):
            raise PublishError("Invalid endpoint.")
        merged = {"apikey": self.secret, "Cache-Control": "no-cache", "User-Agent": "private-dataset-publisher/1"}
        merged.update(headers or {})
        if body is not None:
            merged.setdefault("Content-Type", "application/json")
        request = Request(self.origin + path, data=body, headers=merged, method=method)
        self.calls.append(f"{method} {path.split('?')[0]}")
        # One byte past the limit, so an oversized body is detectable without buffering it all.
        # The limit is per call: a dataset file can be up to MAX_FILE_BYTES, so capping every
        # response at the manifest size silently truncated read-back verification of any file
        # larger than 128 KiB (run 48974302148 failed on heroes/academy.json at 395,391 bytes).
        read_limit = contract.MAX_MANIFEST_BYTES if limit is None else limit
        try:
            with build_opener(NoRedirect()).open(request, timeout=TIMEOUT_SECONDS) as response:
                return response.status, response.read(read_limit + 1)
        except HTTPError as error:
            try:
                return error.code, error.read(1024)
            finally:
                error.close()
        except (URLError, OSError, ValueError) as error:
            # The type only: the URL carries no credential, but the exception text can carry
            # request internals, so it is not echoed.
            raise PublishError(
                f"{method} request failed ({type(error).__name__}); the outcome may be unknown."
            ) from None

    def active_pointer(self) -> dict:
        """The pointer row: active generation, its two retained predecessors, and the epoch."""
        status, body = self._send(
            "GET",
            "/rest/v1/dataset_active_generation"
            "?select=generation,previous1,previous2,generation_epoch&limit=1",
        )
        if status != 200:
            raise PublishError(f"Could not read the active generation pointer (HTTP {status}).")
        rows = _json(body)
        if not isinstance(rows, list):
            raise PublishError("Active generation pointer response was malformed.")
        if not rows:
            return {}
        row = rows[0]
        if not isinstance(row, dict):
            raise PublishError("Active generation pointer response was malformed.")
        return row

    def current_epoch(self) -> int:
        status, body = self._send(
            "GET", "/rest/v1/dataset_active_generation?select=generation_epoch&limit=1"
        )
        if status != 200:
            raise PublishError(f"Could not read the active generation pointer (HTTP {status}).")
        rows = _json(body)
        if not isinstance(rows, list):
            raise PublishError("Active generation pointer response was malformed.")
        if not rows:
            return 0
        epoch = rows[0].get("generation_epoch") if isinstance(rows[0], dict) else None
        if not isinstance(epoch, int) or epoch < 1:
            raise PublishError("Active generation pointer is malformed.")
        return epoch

    def upload(self, object_name: str, payload: bytes) -> None:
        if not object_name.startswith("datasets/"):
            raise PublishError("Refusing to write outside the dataset namespace.")
        status, _ = self._send(
            "POST",
            f"/storage/v1/object/{BUCKET}/{quote(object_name, safe='/')}",
            payload,
            {"Content-Type": "application/json", "x-upsert": "false"},
        )
        if status not in (200, 201):
            raise PublishError(f"Upload of {object_name} returned HTTP {status}.")

    def read_back(self, object_name: str, limit: int) -> bytes:
        status, body = self._send(
            "GET",
            f"/storage/v1/object/authenticated/{BUCKET}/{quote(object_name, safe='/')}",
            limit=limit,
        )
        if status != 200:
            raise PublishError(f"Read-back of {object_name} returned HTTP {status}.")
        if len(body) > limit:
            raise PublishError(f"Read-back of {object_name} exceeded its size limit.")
        return body

    def insert_generation(self, plan: Plan, actor: str) -> None:
        payload = {
            "generation": plan.generation,
            "status": "staged",
            "file_count": plan.file_count,
            "total_bytes": plan.total_bytes,
            "manifest_sha256": plan.manifest_sha256,
            "manifest_path": f"datasets/{plan.generation}/manifest.json",
            "created_by": actor,
        }
        status, _ = self._send(
            "POST", "/rest/v1/dataset_generations", json.dumps(payload).encode(),
            {"Prefer": "return=minimal"},
        )
        if status not in (200, 201, 204):
            raise PublishError(f"Could not register the generation row (HTTP {status}).")

    def commit_generation(self, plan: Plan) -> None:
        """staged -> committed, only after every byte was verified. Guarded in SQL."""
        status, _ = self._send(
            "PATCH",
            f"/rest/v1/dataset_generations?generation=eq.{quote(plan.generation)}&status=eq.staged",
            json.dumps({"status": "committed"}).encode(),
            {"Prefer": "return=minimal"},
        )
        if status not in (200, 204):
            raise PublishError(f"Could not commit the generation (HTTP {status}).")

    def activate(self, generation: str, actor: str, expected_epoch: int) -> dict:
        status, body = self._send(
            "POST",
            "/rest/v1/rpc/dataset_activate",
            json.dumps({"candidate": generation, "actor": actor, "expected_epoch": expected_epoch}).encode(),
        )
        if status not in (200, 204):
            raise PublishError(f"Activation was refused (HTTP {status}).")
        rows = _json(body)
        if isinstance(rows, list) and rows and isinstance(rows[0], dict):
            return rows[0]
        return {}


def rollback(publisher: Publisher, actor: str) -> int:
    """Put the active generation's predecessor back (contract §7.4).

    A publish that activates a generation but fails its post-activation delivery sweep leaves the
    new generation serving. This is the defined way back: the retained predecessor is re-activated
    through the same CAS-guarded RPC, which records the event as `rollback` and keeps the epoch
    monotonic, so a pointer that moved underneath the operator is refused instead of overwritten.
    """
    try:
        pointer = publisher.active_pointer()
    except PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    previous = pointer.get("previous1")
    epoch = pointer.get("generation_epoch")
    if not isinstance(previous, str) or not previous:
        print(
            "FAIL: the active generation has no retained predecessor, so there is nothing to "
            "roll back to. Publish a known-good generation instead.",
            file=sys.stderr,
        )
        return 1
    if not isinstance(epoch, int) or epoch < 1:
        print("FAIL: the active pointer reported no usable epoch.", file=sys.stderr)
        return 1
    try:
        result = publisher.activate(previous, actor, epoch)
    except PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    summary = {
        "action": "rollback",
        "generation": result.get("generation", previous),
        "replaced": pointer.get("generation"),
        "epoch": result.get("generation_epoch", epoch + 1),
    }
    print("PUBLISH_SUMMARY " + json.dumps(summary, sort_keys=True))
    print(json.dumps(summary, indent=2))
    return 0


def _json(body: bytes) -> object:
    try:
        return json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return None


@dataclass
class Result:
    generation: str
    epoch: int
    activated: bool
    dry_run: bool
    summary: dict
    quarantine: list[str] = field(default_factory=list)


def publish(
    source: Path,
    expected: list[str] | None,
    publisher: Publisher | None,
    *,
    actor: str,
    confirm: bool,
    expected_epoch: int | None = None,
    semantic_validator=None,
    generation: str | None = None,
) -> Result:
    """Validate, stage, verify, commit and (when confirmed) activate one generation.

    A dry run (``confirm=False``) needs no publisher at all: it authorizes nothing and writes
    nothing, so requiring a service key to run it would be requiring a secret for a read-only
    check. The key is required exactly where it is used -- on the confirmed path.
    """
    if not actor or len(actor) > 128:
        raise PublishError("An actor label is required (1-128 characters).")
    if confirm and (publisher is None or not SECRET_PATTERN.fullmatch(publisher.secret)):
        raise PublishError("SUPABASE_SECRET_KEY is missing or is not a secret API key.")
    built = plan(source, expected, generation)
    if semantic_validator is not None:
        semantic_validator(source.resolve())
    if not confirm:
        return Result(built.generation, 0, False, True, built.summary())
    assert publisher is not None  # narrowed by the confirm guard above
    observed = publisher.current_epoch()
    if expected_epoch is not None and observed != expected_epoch:
        raise PublishError(f"Refusing: the active epoch is {observed}, not the expected {expected_epoch}.")
    root = source.expanduser().resolve()
    uploaded: list[str] = []
    committed = False
    try:
        for entry in built.entries:
            payload = _read_exact(root, entry)
            name = contract.object_name_for_file(built.generation, entry["path"])
            publisher.upload(name, payload)
            uploaded.append(name)
            returned = publisher.read_back(name, entry["size"])
            if len(returned) != entry["size"] or hashlib.sha256(returned).hexdigest() != entry["sha256"]:
                raise PublishError(f"Read-back of {entry['path']} did not match the manifest.")
        publisher.insert_generation(built, actor)
        manifest_name = contract.object_name_for_manifest(built.generation)
        publisher.upload(manifest_name, built.manifest_bytes)
        uploaded.append(manifest_name)
        if publisher.read_back(manifest_name, contract.MAX_MANIFEST_BYTES) != built.manifest_bytes:
            raise PublishError("Manifest read-back did not match the staged bytes.")
        publisher.commit_generation(built)
        committed = True
        pointer = publisher.activate(built.generation, actor, observed)
    except PublishError as error:
        # Report exactly how far it got: a committed-but-not-activated generation is inspectable
        # and retryable (the next run's dataset_activate call is idempotent), and a failure is
        # never described as "nothing happened" when a commit did happen.
        state = (
            "generation committed, activation not confirmed"
            if committed
            else "no generation committed, pointer untouched"
        )
        raise PublishError(
            f"Publish failed for {built.generation} ({state}): {error}. Staged objects, if any: "
            f"{uploaded[:3]}{'…' if len(uploaded) > 3 else ''}"
        ) from None
    epoch = pointer.get("generation_epoch")
    return Result(
        generation=built.generation,
        epoch=epoch if isinstance(epoch, int) else observed + 1,
        activated=True,
        dry_run=False,
        summary=built.summary(),
    )


def _read_exact(root: Path, entry: dict) -> bytes:
    path = root / entry["path"]
    if path.is_symlink() or not path.is_file():
        raise PublishError(f"{entry['path']} is no longer a regular file.")
    data = path.read_bytes()
    if len(data) != entry["size"] or hashlib.sha256(data).hexdigest() != entry["sha256"]:
        raise PublishError(f"{entry['path']} changed after the manifest was built.")
    return data


def origin_from_env(name: str = "SUPABASE_URL") -> str:
    origin = urlsplit(os.environ.get(name, ""))
    if origin.scheme != "https" or not ORIGIN_PATTERN.fullmatch(f"{origin.scheme}://{origin.netloc}"):
        raise PublishError(f"{name} must be an HTTPS project origin on supabase.co.")
    return f"{origin.scheme}://{origin.netloc}"


# --- command line ---------------------------------------------------------------------------


def default_expected() -> list[str]:
    return contract.expected_bundled_paths()


def semantic_validator(assets: Path):
    """Reuse the repository's asset validator over the same tree the publisher uploads."""

    def validate(root: Path) -> None:
        if root.resolve() != assets.resolve():
            # Only the bundled tree has the validator's cross-reference knowledge.
            return
        code = validate_assets.validate(root)
        if code:
            raise PublishError("Semantic validation failed; refusing to publish.")

    return validate


def run(
    *,
    source: Path = Path("app/src/main/assets"),
    expected_file: Path | None = None,
    confirm: bool = True,
    inspect: bool = False,
    actor: str | None = None,
    expected_epoch: int | None = None,
    generation: str | None = None,
    skip_semantic_validation: bool = False,
) -> int:
    """Publish one generation of the bundled assets: 0 ok, 1 refused or failed.

    Run with no arguments to do the script's whole job. The workflow's read-only modes come
    from the environment, because inspecting the active epoch and then publishing it is one
    operator step with two runs: ``PUBLISH_MODE=inspect|dry-run``, ``EXPECTED_EPOCH=<n>`` for
    the compare-and-swap, ``PUBLISH_ACTOR=<label>`` for the audit trail.

    A dry run is ``confirm=False``: there is no separate switch for it, because "publish
    without activating" and "do not publish" are the same instruction.
    """
    mode = os.environ.get("PUBLISH_MODE", "").strip().lower()
    # An unknown mode must not fall through to "publish": a typo would then do the destructive
    # thing. Only these names are modes; anything else is refused before a request is made.
    if mode not in {"", "publish", "inspect", "dry-run", "dry", "rollback"}:
        print(
            f"FAIL: unknown PUBLISH_MODE '{mode}' (choose from publish, inspect, dry-run, rollback).",
            file=sys.stderr,
        )
        return 1
    if mode in {"inspect", "dry-run", "dry"}:
        inspect = mode == "inspect"
        confirm = False
    actor = actor or os.environ.get("PUBLISH_ACTOR", "").strip() or "publisher:unknown"
    if expected_epoch is None:
        raw_epoch = os.environ.get("EXPECTED_EPOCH", "").strip()
        if raw_epoch:
            if not raw_epoch.isdigit():
                print("FAIL: EXPECTED_EPOCH must be a whole number.", file=sys.stderr)
                return 1
            expected_epoch = int(raw_epoch)
    expected = (
        [line.strip() for line in expected_file.read_text(encoding="utf-8").splitlines() if line.strip()]
        if expected_file
        else default_expected()
    )
    if not expected:
        print("FAIL: the expected set is empty.", file=sys.stderr)
        return 1
    publisher = None
    try:
        publisher = Publisher.from_env()
    except PublishError as error:
        if confirm or inspect:
            print(f"FAIL: {error}", file=sys.stderr)
            return 1
    if inspect:
        # Read-only: the operator needs the current epoch to pass --expected-epoch, and guessing it
        # (or omitting the CAS) is how a publish overwrites a generation someone else activated.
        assert publisher is not None
        try:
            epoch = publisher.current_epoch()
        except PublishError as error:
            print(f"FAIL: {error}", file=sys.stderr)
            return 1
        print(json.dumps({"active_epoch": epoch, "expected_paths": len(expected)}, indent=2))
        return 0
    if mode == "rollback":
        assert publisher is not None
        return rollback(publisher, actor)
    try:
        result = publish(
            source,
            expected,
            publisher,
            actor=actor,
            confirm=confirm,
            expected_epoch=expected_epoch,
            semantic_validator=None if skip_semantic_validation else semantic_validator(source),
            generation=generation,
        )
    except PublishError as error:
        print(f"FAIL: {error}", file=sys.stderr)
        return 1
    # `Result.summary` is a field holding the plan's counts; calling it raised TypeError, so a
    # successful dry run printed no summary at all and exited 1.
    summary = {"activated": result.activated, "dry_run": result.dry_run, "epoch": result.epoch, **result.summary}
    # A stable, machine-readable line so a workflow can show the result without parsing prose.
    print("PUBLISH_SUMMARY " + json.dumps(summary, sort_keys=True))
    print(json.dumps(summary, indent=2))
    return 0

if __name__ == "__main__":
    raise SystemExit(run())
