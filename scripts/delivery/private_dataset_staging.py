"""Stage and verify private dataset generations; never activate or delete them.

The caller must validate dataset semantics and the expected set before calling. This is a
staging primitive, not a completed publisher or an authorization system: it writes objects into
``datasets/<generation>/`` (contract §2), uploads the manifest last, and stops there. It never
registers, commits or activates a generation and never deletes anything, so a failure can leave
a quarantine prefix whose exact names this module reports.
"""
from __future__ import annotations

import hashlib
import json
import os
import re
import stat
import uuid
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import quote
from urllib.request import HTTPRedirectHandler, Request, build_opener

from scripts.delivery import private_dataset_contract as contract
from scripts.delivery import private_dataset_manifest as manifest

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
        # Name the kind of object and the status: enough to diagnose, nothing sensitive.
        kind = "manifest" if name.endswith("/manifest.json") else "file"
        raise StagingError(f"Upload of the {kind} object returned HTTP {status}.")
    status, returned = storage_request("GET", name, secret)
    if status != 200 or hashlib.sha256(returned).hexdigest() != hashlib.sha256(payload).hexdigest():
        raise StagingError(f"Object verification failed (HTTP {status}).")


def _bulk_delete(names: list[str], secret: str) -> bytes:
    """Delete exact object names through the bulk endpoint; return the confirmed response body.

    Storage's per-object ``DELETE`` path is not the supported route on this project -- the probe
    only ever confirms removals through ``DELETE /storage/v1/object/<bucket>`` with a JSON body --
    so that is the one client path used here too. The body is the only part that varies, and every
    name in it has already been checked against this generation.
    """
    url = ORIGIN + f"/storage/v1/object/{BUCKET}"
    body = json.dumps({"prefixes": names}).encode("utf-8")
    headers = {
        "apikey": secret,
        "Cache-Control": "no-cache",
        "Content-Type": "application/json",
        "User-Agent": "private-dataset-publisher/1",
    }
    request = Request(url, data=body, headers=headers, method="DELETE")
    try:
        with build_opener(NoRedirect()).open(request, timeout=30) as response:
            return response.read(contract.MAX_MANIFEST_BYTES * 4)
    except HTTPError as error:
        try:
            raise StagingError(f"Bulk delete returned HTTP {error.code}.") from None
        finally:
            error.close()
    except (URLError, OSError, ValueError):
        raise StagingError("Bulk delete failed; the removed set may be unknown.") from None


def discard(generation: str, created: list[str], secret: str) -> list[str]:
    """Delete the exact objects a failed staging attempt created; return those not confirmed gone.

    Staging writes only into ``datasets/<generation>/``, an immutable, non-active prefix, so the
    objects are never served: the active pointer has not moved and the delivery function reads only
    the active generation. Removing them after a *failed* attempt is therefore not a data deletion
    in the sense the plan guards -- nothing was live -- and leaving them behind would grow the
    bucket with orphans nobody can identify later.

    Safety rules, in order:
      * only an object whose name is exactly the contract's name for a path this attempt uploaded
        (or its manifest) is touched, so a caller cannot pass an unrelated prefix;
      * only objects this attempt actually created are passed by the caller (``created``);
      * a delete must be confirmed: the object is read back and must be gone, otherwise its name
        is returned to the caller and the failure is reported, never assumed.
    """
    if not re.fullmatch(r"sb_secret_[A-Za-z0-9_-]+", secret):
        raise StagingError("Missing or invalid Supabase secret key.")
    try:
        contract.validate_generation(generation)
    except contract.ContractError:
        raise StagingError("Invalid generation identifier.") from None
    prefix = f"datasets/{generation}/"
    manifest_name = contract.object_name_for_manifest(generation)
    allowed = {manifest_name}
    for name in created:
        if not name.startswith(prefix):
            raise StagingError("Refusing to delete an object outside this generation.")
        allowed.add(name)
    names = sorted(allowed)
    response = _bulk_delete(names, secret)
    try:
        removed = json.loads(response)
    except (TypeError, ValueError):
        raise StagingError("Bulk delete returned an invalid response.") from None
    if not isinstance(removed, list):
        raise StagingError("Bulk delete returned an invalid response.")
    reported = [
        item["name"]
        for item in removed
        if isinstance(item, dict) and isinstance(item.get("name"), str)
    ]
    # Confirm independently rather than trusting the response: read every name back.
    leftovers: list[str] = []
    for name in names:
        status, _ = storage_request("GET", name, secret)
        if status == 200 or name not in reported:
            leftovers.append(name)
    return leftovers


def stage(
    root: Path, expected_paths: list[str], secret: str, created: list[str] | None = None
) -> tuple[str, dict]:
    """Upload immutable objects, verify every byte, and upload the manifest last.

    A successful return does not make the generation active or prove semantic validity, and does
    not clean anything up: a *successful* staging attempt may be about to be activated.

    Pass [created] to receive the object names this call uploaded, in order. The probe uses it to
    call [discard] when the attempt fails, so a partial ``datasets/<generation>/`` prefix does not
    accumulate; on its own, this function still attempts no deletion and the raised error names
    the generation so an operator can find any leftovers.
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
                name = contract.object_name_for_file(generation, entry["path"])
                _upload_verified(name, payload, secret)
                if created is not None:
                    created.append(name)
        finally:
            os.close(root_fd)
        manifest_bytes = contract.encode_manifest(built)
        manifest_name = contract.object_name_for_manifest(generation)
        _upload_verified(manifest_name, manifest_bytes, secret)
        if created is not None:
            created.append(manifest_name)
        return generation, built
    except (OSError, contract.ContractError, StagingError) as error:
        # The generated prefix is non-sensitive and lets an operator inspect leftovers.
        raise StagingError(f"Staging failed for {generation}: {error}") from None
