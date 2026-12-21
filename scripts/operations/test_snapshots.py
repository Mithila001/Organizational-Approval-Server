"""Cheap snapshot and retention checks. No Docker or live application data."""
from io import BytesIO
import json
from pathlib import Path
import tarfile
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from scripts.operations.config import Error
from scripts.operations.maintenance import prune
from scripts.operations.snapshots import AREAS, ARTIFACTS, empty_media, file_hash, inspect_media, verify_snapshot


class SnapshotTest(unittest.TestCase):
    settings = SimpleNamespace(env="demo", identity="oas_demo")

    def create(self, root, suffix, kind):
        name = f"20261221T01000{suffix}Z-{'1' * 12}"
        path = root / name
        path.mkdir()
        (path / "database.dump").write_bytes(b"test dump")
        empty_media(path / "media.tar.gz")
        timestamp = f"2026-12-21T01:00:0{suffix}+00:00"
        manifest = {
            "format": 1, "id": name, "environment": "demo", "database": "oas_demo",
            "role": "oas_demo", "kind": kind, "state": "complete", "postgres_major": 18,
            "history": [], "database_bytes": 20, "created": timestamp, "completed": timestamp,
            "sizes": {name: (path / name).stat().st_size for name in ARTIFACTS[:2]},
        }
        (path / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
        (path / "checksums.sha256").write_text(
            "".join(f"{file_hash(path / name)}  {name}\n" for name in ARTIFACTS), encoding="ascii")
        return path

    def test_checksums_reject_equal_length_corruption_and_environment_mismatch(self):
        with tempfile.TemporaryDirectory() as directory:
            path = self.create(Path(directory), 1, "manual")
            self.assertEqual("manual", verify_snapshot(path, self.settings)["kind"])
            with self.assertRaisesRegex(Error, "environment"):
                verify_snapshot(path, SimpleNamespace(env="prod", identity="oas_prod"))
            (path / "database.dump").write_bytes(b"evil dump")
            with self.assertRaisesRegex(Error, "checksum mismatch"):
                verify_snapshot(path, self.settings)

    def test_archive_rejects_escape_and_link_entries(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "test.tar.gz"
            for name, kind in (("../escape", tarfile.REGTYPE), ("ready/images/00000000-0000-0000-0000-000000000000", tarfile.SYMTYPE)):
                with self.subTest(name=name), tarfile.open(path, "w:gz") as archive:
                    item = tarfile.TarInfo(name)
                    item.type = kind
                    item.linkname = "/tmp"
                    archive.addfile(item)
                with self.assertRaisesRegex(Error, "Unsafe"):
                    inspect_media(path)

    def test_canonical_archive_preserves_bytes(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "test.tar.gz"
            output = Path(directory) / "canonical.tar.gz"
            key = "ready/images/00000000-0000-0000-0000-000000000000"
            with tarfile.open(path, "w:gz") as archive:
                for area in AREAS:
                    item = tarfile.TarInfo(area)
                    item.type = tarfile.DIRTYPE
                    archive.addfile(item)
                item = tarfile.TarInfo(key)
                item.size = 3
                archive.addfile(item, BytesIO(b"abc"))
            with tarfile.open(output, "w:gz", format=tarfile.USTAR_FORMAT) as archive:
                expected = inspect_media(path, canonical=archive)
            self.assertEqual(expected, inspect_media(output))
            self.assertEqual(3, expected[key][0])

    def test_retention_removes_only_older_valid_automatic_snapshots(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            manual = self.create(root, 1, "manual")
            self.create(root, 2, "automatic")
            newest = self.create(root, 3, "automatic")
            invalid = self.create(root, 4, "automatic")
            (invalid / "database.dump").write_bytes(b"corrupted")
            unrelated = root / "work"
            unrelated.mkdir()
            with patch("scripts.operations.maintenance.dump_verified"):
                prune(root, SimpleNamespace(settings=self.settings), 1)
            self.assertEqual({manual, newest, invalid, unrelated}, set(root.iterdir()))


if __name__ == "__main__":
    unittest.main()
