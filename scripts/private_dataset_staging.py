"""Stage and verify private dataset generations; never activate or delete them.

The caller must validate dataset semantics and the expected set before calling.
This is a staging primitive, not a completed publisher or an authorization system.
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

from scripts import private_dataset_manifest as manifest

ORIGIN = "https://gtevquouqrbubcimpnmn.supabase.co"
BUCKET = "default"


class StagingError(Exception):
    """A deliberately non-sensitive staging failure."""


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def storage_request(method: str, object_name: str, secret: str, data: bytes | None = None) -> tuple[int, bytes]:
    """Send an exact generated Storage object name; never send or log a bearer key."""
    if (
        method not in ("GET", "POST")
        or not re.fullmatch(r"dataset-staging/g-[a-f0-9]{32}/[A-Za-z0-9_./-]+", object_name)
        or any(part in ("", ".", "..") for part in object_name.split("/"))
    ):
        raise StagingError("Invalid staging request.")
    prefix = "/storage/v1/object/" if method == "POST" else "/storage/v1/object/authenticated/"
    url = ORIGIN + prefix + BUCKET + "/" + quote(object_name, safe="/")
    headers = {"apikey": secret, "Cache-Control": "no-cache", "User-Agent": "private-dataset-stager/1"}
    if data is not None:
        headers.update({"Content-Type": "application/json", "x-upsert": "false"})
    request = Request(url, data=data, headers=headers, method=method)
    try:
        with build_opener(NoRedirect()).open(request, timeout=30) as response:
            limit = manifest.MAX_FILE_BYTES if method == "GET" else manifest.MAX_MANIFEST_BYTES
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
    path = manifest.validate_path(entry["path"])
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
                if total > manifest.MAX_FILE_BYTES:
                    raise StagingError("Dataset exceeds the file size limit.")
                chunks.append(chunk)
                digest.update(chunk)
            if total != entry["size"] or digest.hexdigest() != entry["sha256"]:
                raise StagingError("Dataset changed after manifest creation.")
            return b"".join(chunks)
        finally:
            os.close(fd)
    except (KeyError, TypeError, OSError, manifest.ManifestError):
        raise StagingError("Dataset could not be safely read.") from None
    finally:
        os.close(parent_fd)


def stage(root: Path, expected_paths: list[str], secret: str) -> tuple[str, dict]:
    """Upload immutable objects, verify every byte, and upload the manifest last.

    A successful return does not make the generation active or prove semantic validity.
    Any failure can leave a partial staging prefix; no deletion is attempted.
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
                object_name = f"dataset-staging/{generation}/files/{entry['path']}"
                status, _ = storage_request("POST", object_name, secret, payload)
                if status not in (200, 201):
                    raise StagingError(f"Object upload returned HTTP {status}.")
                status, returned = storage_request("GET", object_name, secret)
                if (
                    status != 200 or len(returned) != entry["size"]
                    or hashlib.sha256(returned).hexdigest() != entry["sha256"]
                ):
                    raise StagingError(f"Object verification failed (HTTP {status}).")
        finally:
            os.close(root_fd)
        manifest_bytes = manifest.encode_manifest(built)
        object_name = f"dataset-staging/{generation}/manifest.json"
        status, _ = storage_request("POST", object_name, secret, manifest_bytes)
        if status not in (200, 201):
            raise StagingError(f"Manifest upload returned HTTP {status}.")
        status, returned = storage_request("GET", object_name, secret)
        if status != 200 or returned != manifest_bytes:
            raise StagingError(f"Manifest verification failed (HTTP {status}).")
        return generation, built
    except (OSError, manifest.ManifestError, StagingError) as error:
        # Generated prefix is non-sensitive and allows an operator to inspect leftovers.
        raise StagingError(f"Staging failed for {generation}: {error}") from None
