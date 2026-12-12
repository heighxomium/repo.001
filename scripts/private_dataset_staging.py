"""Stage and verify private dataset generations; never activate or delete them.

The caller must validate dataset semantics and the expected set before calling. This is a
staging primitive, not a completed publisher or an authorization system: it writes objects into
``datasets/<generation>/`` (contract §2), uploads the manifest last, and stops there. It never
registers, commits or activates a generation and never deletes anything, so a failure can leave
a quarantine prefix whose exact names this module reports.
"""
from __future__ import annotations

import hashlib
import os
import re
import stat
import uuid
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote
from urllib.request import HTTPRedirectHandler, Request, build_opener

from scripts import private_dataset_contract as contract
from scripts import private_dataset_manifest as manifest

ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
BUCKET = "default"
# Generated, non-sensitive object names this module is allowed to write or read back.
_STAGED_OBJECT = re.compile(r"datasets/g-[0-9a-f]{32}/(files/(?!/)|manifest\.json)")


class StagingError(Exception):
    """A deliberately non-sensitive staging failure."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def storage_request(method: str, object_name: str, secret: str, data: bytes | None = None) -> tuple[int, bytes]:
    """Send an exact generated Storage object name; never send or log a bearer key."""
    if method not in ("GET", "POST") or not object_name.startswith("datasets/"):
        raise StagingError("Invalid staging request.")
    # Re-validate through the one contract implementation, then require the namespace.
    generation, _, remainder = object_name[len("datasets/"):].partition("/")
    try:
        contract.validate_generation(generation)
        if remainder.startswith("files/"):
            contract.validate_path(remainder[len("files/"):])
        elif remainder != "manifest.json":
            raise contract.ContractError("Invalid dataset object name.")
    except contract.ContractError:
        raise StagingError("Invalid staging request.") from None
    prefix = "/storage/v1/object/" if method == "POST" else "/storage/v1/object/authenticated/"
    url = ORIGIN + prefix + BUCKET + "/" + quote(object_name, safe="/")
    headers = {"apikey": secret, "Cache-Control": "no-cache", "User-Agent": "private-dataset-publisher/1"}
    if data is not None:
        headers.update({"Content-Type": "application/json", "x-upsert": "false"})
    request = Request(url, data=data, headers=headers, method=method)
    try:
        with build_opener(NoRedirect()).open(request, timeout=30) as response:
            is_file_object = method == "GET" and "/files/" in object_name
            limit = contract.MAX_FILE_BYTES if is_file_object else contract.MAX_MANIFEST_BYTES
            body = response.read(limit + 1)
            if len(body) > limit:
                raise StagingError("Storage response exceeded its size limit.")
            return response.status, body
    except HTTPError as error:
        try:
            return error.code, b""
        finally:
            error.close()
    except (URLError, OSError, ValueError):
        raise StagingError("Storage request failed; upload outcome may be unknown.") from None


def read_verified(root_fd: int, entry: dict) -> bytes:
    """Reopen safely and check the exact bytes against the previously built manifest."""
    path = contract.validate_path(entry["path"])
    parent_fd = os.dup(root_fd)
    try:
        segments = path.split("/")
        for segment in segments[:-1]:
            child = os.open(segment, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW, dir_fd=parent_fd)
            os.close(parent_fd)
            parent_fd = child
        fd = os.open(segments[-1], os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK, dir_fd=parent_fd)
        try:
            info = os.fstat(fd)
            if not stat.S_ISREG(info.st_mode) or info.st_size != entry["size"]:
                raise StagingError("Dataset changed after manifest creation.")
            chunks = []
            total = 0
            digest = hashlib.sha256()
            while True:
                chunk = os.read(fd, 64 * 1024)
                if not chunk:
                    break
                total += len(chunk)
                if total > contract.MAX_FILE_BYTES:
                    raise StagingError("Dataset exceeds the file size limit.")
                chunks.append(chunk)
                digest.update(chunk)
            if total != entry["size"] or digest.hexdigest() != entry["sha256"]:
                raise StagingError("Dataset changed after manifest creation.")
            return b"".join(chunks)
        finally:
            os.close(fd)
    except (KeyError, TypeError, OSError, contract.ContractError):
        raise StagingError("Dataset could not be safely read.") from None
    finally:
        os.close(parent_fd)


def _upload_verified(name: str, payload: bytes, secret: str) -> None:
    status, _ = storage_request("POST", name, secret, payload)
    if status not in (200, 201):
        raise StagingError(f"Object upload returned HTTP {status}.")
    status, returned = storage_request("GET", name, secret)
    if status != 200 or hashlib.sha256(returned).hexdigest() != hashlib.sha256(payload).hexdigest():
        raise StagingError(f"Object verification failed (HTTP {status}).")


def stage(root: Path, expected_paths: list[str], secret: str) -> tuple[str, dict]:
    """Upload immutable objects, verify every byte, and upload the manifest last.

    A successful return does not make the generation active or prove semantic validity. Any
    failure can leave a partial ``datasets/<generation>/`` prefix; no deletion is attempted and
    the raised error names the generation so an operator can find it.
    """
    if not re.fullmatch(r"sb_secret_[A-Za-z0-9_-]+", secret):
        raise StagingError("Missing or invalid Supabase secret key.")
    generation = "g-" + uuid.uuid4().hex
    try:
        built = manifest.build_manifest(root, generation, expected_paths)
        root_fd = os.open(root, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
        try:
            for entry in built["files"]:
                payload = read_verified(root_fd, entry)
                _upload_verified(contract.object_name_for_file(generation, entry["path"]), payload, secret)
        finally:
            os.close(root_fd)
        manifest_bytes = contract.encode_manifest(built)
        _upload_verified(contract.object_name_for_manifest(generation), manifest_bytes, secret)
        return generation, built
    except (OSError, contract.ContractError, StagingError) as error:
        # The generated prefix is non-sensitive and lets an operator inspect leftovers.
        raise StagingError(f"Staging failed for {generation}: {error}") from None
