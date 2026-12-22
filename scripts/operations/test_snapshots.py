"""Cheap snapshot and retention checks. No Docker or live application data."""
from io import BytesIO
import json
from pathlib import Path
import tarfile
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, call, patch

from scripts.operations.config import Error
from scripts.operations.maintenance import execute_maintenance, prune, replace, stopped
from scripts.operations.snapshots import AREAS, ARTIFACTS, empty_media, file_hash, inspect_media, verify_snapshot


class SnapshotTest(unittest.TestCase):
    settings = SimpleNamespace(env="demo", identity="oas_demo")

    def test_backup_status_preserves_last_success_after_failure(self):
        from contextlib import nullcontext

        args = SimpleNamespace(command="backup", env="demo", list_snapshots=False,
                               verify=False, prune=False, automatic=True)
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with (patch("scripts.operations.maintenance.RUNTIME", root),
                  patch("scripts.operations.maintenance.lock", return_value=nullcontext()),
                  patch("scripts.operations.maintenance._execute_maintenance") as backup):
                execute_maintenance(args)
                status_file = root / "demo/status/backup.json"
                first = json.loads(status_file.read_text())
                self.assertEqual("SUCCESS", first["state"])
                self.assertEqual(first["lastSuccess"], first["lastAutomatic"])
                backup.side_effect = Error("Backup failed")
                with self.assertRaises(Error):
                    execute_maintenance(args)
                failed = json.loads(status_file.read_text())
                self.assertEqual("FAILED", failed["state"])
                self.assertEqual(first["lastSuccess"], failed["lastSuccess"])

    def test_backup_continues_when_status_directory_is_unavailable(self):
        from contextlib import nullcontext

        args = SimpleNamespace(command="backup", env="demo", list_snapshots=False,
                               verify=False, prune=False, automatic=False)
        with (patch("scripts.operations.maintenance.lock", return_value=nullcontext()),
              patch("scripts.operations.maintenance.safe_path", side_effect=Error("unsafe")),
              patch("scripts.operations.maintenance._execute_maintenance") as backup):
            execute_maintenance(args)
            backup.assert_called_once_with(args)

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

    def test_restore_distinguishes_database_identity_from_existence(self):
        stage = "oas_demo_stage_0123456789ab"
        previous = "oas_demo_previous_0123456789ab"
        for scenario in ("existing", "new", "database-reset", "failed-invalidation"):
            with self.subTest(scenario=scenario), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                (root / "demo").mkdir()
                snapshot = self.create(root, 1, "manual")
                recovery = self.create(root, 2, "recovery")
                docker = Mock(settings=self.settings)
                has_current = scenario != "new"
                docker.provision_role.return_value = has_current
                server = {"Id": "backend", "State": {"Running": True}}
                frontend = {"Id": "frontend", "State": {"Running": True}}
                docker.containers.return_value = {"server": server, "frontend": frontend}

                def sql(query, *, database=None, **kwargs):
                    self.assertTrue(database is None or isinstance(database, str))
                    if "to_regclass('public.users')" in query:
                        return "t"
                    if "to_regclass(" in query:
                        return "f"
                    if "max(credential_version)" in query:
                        return "7"
                    if "UPDATE users" in query and scenario == "failed-invalidation":
                        raise Error("Session invalidation failed")
                    if "pg_get_userbyid(datdba)" in query:
                        return "oas_demo"
                    return ""

                docker.sql.side_effect = sql
                with (
                    patch("scripts.operations.maintenance.RUNTIME", root),
                    patch("scripts.operations.maintenance.identifiers",
                          return_value=("0123456789ab", stage, previous)),
                    patch("scripts.operations.maintenance.pg"),
                    patch("scripts.operations.maintenance.run_staging_validation"),
                    patch("scripts.operations.maintenance.Media") as media,
                    patch("scripts.operations.maintenance.swap") as swap,
                    patch("scripts.operations.maintenance.start_original") as start,
                ):
                    if scenario == "failed-invalidation":
                        with self.assertRaisesRegex(Error, "Session invalidation failed"):
                            with stopped(docker, restart="stack"):
                                replace(docker, snapshot, {"history": []})
                        media.assert_not_called()
                        swap.assert_not_called()
                        self.assertEqual(start.call_args_list, [call(docker, server), call(docker, frontend)])
                    elif scenario == "database-reset":
                        replace(docker, None, None, empty=True)
                    else:
                        replace(docker, snapshot, {"history": []})

                queries = docker.sql.call_args_list
                session_reads = [query for query in queries if "max(credential_version)" in query.args[0]]
                invalidations = [query for query in queries if "UPDATE users" in query.args[0]]
                if scenario in {"existing", "failed-invalidation"}:
                    self.assertEqual([query.kwargs["database"] for query in session_reads], ["oas_demo"])
                    self.assertIn("greatest(credential_version,7)+1", invalidations[0].args[0])
                else:
                    self.assertEqual(session_reads, [])
                self.assertEqual([query.kwargs["database"] for query in invalidations],
                                 [] if scenario == "database-reset" else [stage])
                docker.sql.assert_any_call(f"DROP DATABASE {stage};", admin=True)
                if scenario != "failed-invalidation":
                    swap.assert_called_once_with(
                        docker, media.return_value, "0123456789ab", stage, previous, has_current,
                        empty=scenario == "database-reset", server=None,
                    )
                self.assertTrue(snapshot.is_dir() and recovery.is_dir())


if __name__ == "__main__":
    unittest.main()
