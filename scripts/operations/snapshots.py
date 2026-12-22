"""Snapshot format, filesystem boundaries and offline archive verification."""
from datetime import datetime, timezone
import gzip
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import re
import secrets
import shutil
import stat
import tarfile
import tempfile

from .config import Error, ROOT, RUNTIME

AREAS = ("incoming", "quarantine", "ready/images", "ready/documents")
ARTIFACTS = ("database.dump", "media.tar.gz", "manifest.json")
SNAPSHOT_ID = re.compile(r"[0-9]{8}T[0-9]{6}Z-[a-f0-9]{12}")
UUID = r"[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}"


def timestamp():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def new_id():
    return datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ") + "-" + secrets.token_hex(6)


def digest(stream):
    return sha256_stream(stream).hexdigest()


def sha256_stream(stream):
    result = sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        result.update(block)
    return result


def file_hash(path):
    with path.open("rb") as stream:
        return digest(stream)


def safe_path(path):
    for item in (path, *path.parents):
        try:
            attributes = item.lstat()
        except FileNotFoundError:
            continue
        if stat.S_ISLNK(attributes.st_mode) or getattr(attributes, "st_file_attributes", 0) & 0x400:
            raise Error(f"Unsafe symbolic link or junction in {path.name} path.")
    return path.resolve()


def storage_path(settings, key, default):
    return Path(os.path.abspath(ROOT / "server" / (settings[key] or default)))


def media_root(settings):
    root = storage_path(settings, "OAS_MEDIA_ROOT", "storage/media")
    protected = [ROOT, Path.home(), RUNTIME, *settings.paths(),
                 storage_path(settings, "OAS_LOG_ROOT", "storage/logs")]
    if any(other.is_relative_to(root) for other in protected) or root.is_relative_to(RUNTIME):
        raise Error("Dev media storage overlaps the checkout, home, keys, logs or runtime.")
    if root.is_relative_to(ROOT) and not root.is_relative_to(ROOT / "server/storage"):
        raise Error("Use server/storage or a dedicated media directory outside the checkout.")
    return safe_path(root)


def destination(settings, *, write=False, create=False):
    configured = settings["OAS_BACKUP_ROOT"]
    root = safe_path(Path(os.path.abspath(ROOT / (configured or "backups"))))
    protected = [RUNTIME, ROOT / ".git", ROOT / "client", ROOT / "server",
                 storage_path(settings, "OAS_LOG_ROOT", "storage/logs"), *settings.paths()]
    if settings.env == "dev":
        protected.append(media_root(settings))
    inside_checkout = root.is_relative_to(ROOT) and not root.is_relative_to(ROOT / "backups")
    if inside_checkout or ROOT.is_relative_to(root) or any(
        root.is_relative_to(other) or other.is_relative_to(root) for other in protected
    ):
        raise Error("Backup destination overlaps application data, source, logs or deployment keys.")
    if configured and not root.is_dir():
        raise Error("OAS_BACKUP_ROOT must be an existing directory. Check the configured disk or mount.")
    folder = safe_path(root / settings.env)
    try:
        if create:
            folder.mkdir(mode=0o700, parents=True, exist_ok=True)
        if folder.exists() and not folder.is_dir():
            raise Error("Environment backup path must be a directory.")
        if write and folder.exists():
            with tempfile.NamedTemporaryFile(dir=folder, prefix=".oas-access-"):
                pass
    except OSError:
        raise Error("Backup destination needs read, write, traversal and cleanup access.") from None
    return folder


def require_space(path, required):
    if shutil.disk_usage(path).free < required:
        raise Error("Insufficient disk space for the operation and its recovery artifacts.")


def artifact_path(folder, snapshot_id):
    if not isinstance(snapshot_id, str) or not SNAPSHOT_ID.fullmatch(snapshot_id):
        raise Error("Invalid snapshot ID. Use the ID returned by backup --list.")
    return safe_path(folder / snapshot_id)


def verify_snapshot(path, settings, *, full=True):
    try:
        expected = set(ARTIFACTS) | {"checksums.sha256"}
        if not path.is_dir() or {file.name for file in path.iterdir()} != expected:
            raise Error("Snapshot is incomplete or contains unexpected files.")
        for name in expected:
            item = safe_path(path / name)
            if not item.is_file() or item.stat().st_nlink != 1:
                raise Error("Snapshot artifacts must be regular, independent files.")
        if (path / "manifest.json").stat().st_size > 1024 * 1024:
            raise Error("Snapshot manifest is too large.")
        manifest = json.loads((path / "manifest.json").read_text(encoding="utf-8"))
        if (manifest["format"] != 1 or manifest["state"] != "complete"
            or manifest["id"] != path.name or manifest["environment"] != settings.env
            or manifest["database"] != settings.identity or manifest["role"] != settings.identity
            or manifest["kind"] not in {"manual", "automatic", "recovery"}
            or not isinstance(manifest["history"], list)
            or type(manifest["postgres_major"]) is not int
            or type(manifest["database_bytes"]) is not int or manifest["database_bytes"] < 0):
            raise Error("Snapshot format, lifecycle state or environment identity does not match.")
        created = datetime.fromisoformat(manifest["created"])
        completed = datetime.fromisoformat(manifest["completed"])
        if created.utcoffset() != timezone.utc.utcoffset(None) or completed < created:
            raise Error("Snapshot timestamps are invalid.")
        for name in ARTIFACTS[:2]:
            if manifest["sizes"][name] != (path / name).stat().st_size:
                raise Error("Snapshot artifact size differs from the manifest.")
        if (path / "checksums.sha256").stat().st_size > 512:
            raise Error("Snapshot checksum file is invalid.")
        hashes = (path / "checksums.sha256").read_text(encoding="ascii").splitlines()
        patterns = [re.fullmatch(r"([a-f0-9]{64})  " + re.escape(name), line)
                    for name, line in zip(ARTIFACTS, hashes)]
        if len(hashes) != len(ARTIFACTS) or not all(patterns):
            raise Error("Snapshot checksum file is invalid.")
        for name, match in zip(ARTIFACTS, patterns):
            if (full or name == "manifest.json") and file_hash(path / name) != match.group(1):
                raise Error(f"Snapshot checksum mismatch for {name}.")
        return manifest
    except (OSError, ValueError, TypeError, KeyError, OverflowError):
        raise Error("Snapshot is unreadable or has an invalid manifest.") from None


def inspect_media(path, *, canonical=None):
    """Read all bytes and reject anything outside the managed storage layout."""
    files, seen = {}, set()
    try:
        with gzip.open(path, "rb") as stream, tarfile.open(fileobj=stream, mode="r|") as archive:
            for item in archive:
                name = item.name
                if name in seen or str(PurePosixPath(name)) != name or item.sparse:
                    raise Error("Duplicate or noncanonical media archive member.")
                seen.add(name)
                if item.isdir() and name in (*AREAS, "ready"):
                    if canonical:
                        directory = tarfile.TarInfo(name)
                        directory.type = tarfile.DIRTYPE
                        directory.mode = 0o700
                        canonical.addfile(directory)
                    continue
                parent, _, filename = name.rpartition("/")
                if (item.type != tarfile.REGTYPE or parent not in AREAS
                    or not re.fullmatch(UUID + (r"\.part" if parent == "incoming" else ""), filename)):
                    raise Error("Unsafe media archive member. Only managed directories and files are allowed.")
                with archive.extractfile(item) as content:
                    if canonical:
                        clean = tarfile.TarInfo(name)
                        clean.mode = 0o600
                        clean.size = item.size
                        checked = sha256()

                        class HashReader:
                            def read(self, size):
                                block = content.read(size)
                                checked.update(block)
                                return block

                        canonical.addfile(clean, HashReader())
                        checksum = checked.hexdigest()
                    else:
                        checksum = digest(content)
                    files[name] = (item.size, checksum)
            while stream.read(1024 * 1024):
                pass  # Verify the gzip trailer as well as the tar members.
        if not set(AREAS) <= seen:
            raise Error("Archive is missing a managed media directory.")
        return files
    except (OSError, EOFError, tarfile.TarError):
        raise Error("Media archive integrity check failed.") from None


def empty_media(path):
    with tarfile.open(path, "w:gz") as archive:
        for name in AREAS:
            item = tarfile.TarInfo(name)
            item.type = tarfile.DIRTYPE
            item.mode = 0o700
            archive.addfile(item)
