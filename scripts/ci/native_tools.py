"""Install checksum-pinned native review tools without shell installers or system writes."""

from __future__ import annotations

import hashlib
import json
import os
import platform
import re
import stat
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = ROOT / "tooling/review/native-tools.json"
REPOSITORIES = {"gitleaks": "gitleaks/gitleaks", "actionlint": "rhysd/actionlint"}
MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
MAX_BINARY_BYTES = 64 * 1024 * 1024


class InstallError(ValueError):
    """A sanitized error safe to include in review reports."""


def platform_key() -> str:
    system = platform.system().lower()
    machine = platform.machine().lower()
    arch = {"x86_64": "amd64", "amd64": "amd64", "aarch64": "arm64", "arm64": "arm64"}.get(machine)
    if system not in {"linux", "darwin", "windows"} or arch is None:
        raise InstallError("Native scanner auto-install does not support this OS/architecture.")
    return f"{system}-{arch}"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def download(url: str, destination: Path, timeout: int) -> None:
    """Anonymous HTTPS download, bounded by bytes and wall time; no GitHub credentials."""
    deadline = time.monotonic() + timeout
    request = urllib.request.Request(url, headers={"User-Agent": "repo001-local-review"})
    try:
        with urllib.request.urlopen(request, timeout=min(timeout, 30)) as response, destination.open("wb") as stream:
            total = 0
            while True:
                if time.monotonic() >= deadline:
                    raise InstallError("Native scanner download timed out.")
                block = response.read(128 * 1024)
                if not block:
                    break
                total += len(block)
                if total > MAX_ARCHIVE_BYTES:
                    raise InstallError("Native scanner archive exceeds the download limit.")
                stream.write(block)
    except (OSError, urllib.error.URLError, TimeoutError) as error:
        raise InstallError("Native scanner download failed; network policy may block release assets.") from error


def binary_bytes(archive: Path, tool: str, windows: bool) -> bytes:
    """Read only one bounded regular executable; never extract archive paths or links."""
    wanted = tool + (".exe" if windows else "")
    found = []
    try:
        if windows:
            with zipfile.ZipFile(archive) as package:
                members = package.infolist()
                if len(members) > 256:
                    raise InstallError("Native scanner archive has too many entries.")
                for member in members:
                    if member.filename != wanted:
                        continue
                    mode = member.external_attr >> 16
                    if (stat.S_IFMT(mode) not in (0, stat.S_IFREG) or member.is_dir()
                            or member.file_size > MAX_BINARY_BYTES):
                        raise InstallError("Native scanner executable is not a bounded regular file.")
                    with package.open(member) as stream:
                        found.append(stream.read(MAX_BINARY_BYTES + 1))
        else:
            with tarfile.open(archive, mode="r|gz") as package:
                total = 0
                for index, member in enumerate(package):
                    total += member.size
                    if index >= 256 or total > 2 * MAX_ARCHIVE_BYTES:
                        raise InstallError("Native scanner archive exceeds extraction limits.")
                    if member.name != wanted:
                        continue
                    if not member.isfile() or member.size > MAX_BINARY_BYTES:
                        raise InstallError("Native scanner executable is not a bounded regular file.")
                    stream = package.extractfile(member)
                    if stream is None:
                        raise InstallError("Native scanner executable could not be read.")
                    with stream:
                        found.append(stream.read(MAX_BINARY_BYTES + 1))
    except (tarfile.TarError, zipfile.BadZipFile, EOFError) as error:
        raise InstallError("Native scanner archive is malformed.") from error
    if len(found) != 1 or not found[0] or len(found[0]) > MAX_BINARY_BYTES:
        raise InstallError("Native scanner archive must contain exactly one bounded executable.")
    return found[0]


def install(tool: str, version: str, *, timeout: int, offline: bool = False) -> Path:
    if tool not in REPOSITORIES or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        raise InstallError("Unknown native scanner or invalid version.")
    key = platform_key()
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    if not isinstance(manifest, dict):
        raise InstallError("Invalid native scanner manifest.")
    spec = manifest.get(tool)
    if not isinstance(spec, dict) or spec.get("version") != version:
        raise InstallError("Native scanner manifest does not match version pin.")
    platforms = spec.get("platforms")
    if not isinstance(platforms, dict):
        raise InstallError("Invalid native scanner platform map.")
    entry = platforms.get(key)
    if not isinstance(entry, dict):
        raise InstallError("No pinned native scanner release for this platform.")
    digest, url = entry.get("sha256"), entry.get("url")
    system, arch = key.split("-")
    vendor_arch = "x64" if tool == "gitleaks" and arch == "amd64" else arch
    suffix = "zip" if system == "windows" else "tar.gz"
    expected_url = (f"https://github.com/{REPOSITORIES[tool]}/releases/download/v{version}/"
                    f"{tool}_{version}_{system}_{vendor_arch}.{suffix}")
    if not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest) or url != expected_url:
        raise InstallError("Native scanner archive URL or checksum pin is invalid.")
    tooling = ROOT / ".tooling"
    directory = tooling / "review/native" / f"{tool}-{version}-{key}"
    if tooling.is_symlink() or not directory.resolve().is_relative_to(tooling.resolve()):
        raise InstallError("Unsafe native scanner cache directory.")
    directory.mkdir(parents=True, exist_ok=True, mode=0o700)
    lock = directory / "install.lock"
    try:
        descriptor = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    except FileExistsError as error:
        raise InstallError("Native scanner cache is locked; inspect before removing stale locks.") from error
    os.close(descriptor)
    temporary = None
    try:
        archive = directory / "archive"
        if archive.is_symlink():
            raise InstallError("Native scanner archive must not be a symlink.")
        if not archive.is_file() or archive.stat().st_size > MAX_ARCHIVE_BYTES or sha256(archive) != digest:
            if offline:
                raise InstallError("No verified native scanner archive cached; offline mode forbids downloads.")
            descriptor, path = tempfile.mkstemp(prefix=".download-", dir=directory)
            os.close(descriptor)
            temporary = Path(path)
            download(url, temporary, timeout)
            if temporary.stat().st_size > MAX_ARCHIVE_BYTES or sha256(temporary) != digest:
                raise InstallError("Native scanner archive checksum mismatch; nothing executed.")
            os.replace(temporary, archive)
        contents = binary_bytes(archive, tool, system == "windows")
        executable = directory / (tool + (".exe" if system == "windows" else ""))
        # Recheck executable against the independently pinned archive on every reuse.
        if (executable.is_symlink() or not executable.is_file()
                or sha256(executable) != hashlib.sha256(contents).hexdigest()):
            descriptor, path = tempfile.mkstemp(prefix=".binary-", dir=directory)
            try:
                with os.fdopen(descriptor, "wb") as stream:
                    stream.write(contents)
                os.chmod(path, 0o700)
                os.replace(path, executable)
            finally:
                Path(path).unlink(missing_ok=True)
        executable.chmod(0o700)
        return executable
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)
        lock.unlink(missing_ok=True)
