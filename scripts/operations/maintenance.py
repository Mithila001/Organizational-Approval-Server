"""Coordinated backup, staged restore and scoped reset commands."""
from contextlib import ExitStack, contextmanager
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile
from xml.etree import ElementTree
import time

from .config import Error, ROOT, RUNTIME, Settings, lock
from .docker import Docker
from .lifecycle import native_tools, run_oneshot
from .media_backup import Media, binary
from .snapshots import (
    ARTIFACTS, SNAPSHOT_ID, artifact_path, destination, empty_media, file_hash,
    inspect_media, new_id, require_space, safe_path, timestamp, verify_snapshot,
)

MARGIN = 64 * 1024 * 1024


def identifiers(docker):
    token = new_id().rsplit("-", 1)[1]
    name = docker.settings.identity
    return token, f"{name}_stage_{token}", f"{name}_previous_{token}"


def pg(docker, tool, *args, admin=False, source=None, output=None):
    docker.require_db()
    container = docker.containers()["postgres"]["Id"]
    password = docker.settings["POSTGRES_ADMIN_PASSWORD" if admin else "OAS_DB_PASSWORD"]
    user = "postgres" if admin else docker.settings.identity
    connection = ["-h", "127.0.0.1", "-w", "-U", user]
    if tool == "pg_restore" and "--dbname" not in args:
        connection = []
    binary(["docker", "exec", "-i", "-e", "PGPASSWORD", "-e", "PGCONNECT_TIMEOUT",
            container, tool, *connection, *args],
           env=os.environ | {"PGPASSWORD": password, "PGCONNECT_TIMEOUT": "5"},
           source=source, output=output, action=tool)


def dump_verified(docker, snapshot):
    container = docker.containers().get("postgres", {})
    if container.get("State", {}).get("Running"):
        command = ["docker", "exec", "-i", container["Id"], "pg_restore"]
    else:
        command = ["docker", "run", "--rm", "--pull=never", "--network", "none", "-i",
                   "--entrypoint", "pg_restore", container.get("Image", "postgres:18.4")]
    with (snapshot / "database.dump").open("rb") as source:
        # --list sees the TOC only. Rendering to /dev/null also reads the compressed data blocks.
        binary([*command, "--file=/dev/null"], source=source, action="PostgreSQL dump verification")


def database_owner(docker, name):
    return docker.sql(f"SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname='{name}';", admin=True)


def no_clients(docker, name):
    result = docker.sql(f"SELECT count(*) FROM pg_stat_activity WHERE datname='{name}';", admin=True)
    if result != "0":
        raise Error("Application database still has sessions. Disconnect clients and writers, then retry.")


def table(docker, db, name):
    return docker.sql(f"SELECT to_regclass('public.{name}') IS NOT NULL;", admin=True, database=db) == "t"


def stable(docker, name):
    if table(docker, name, "organization_settings") and docker.sql(
        "SELECT EXISTS (SELECT 1 FROM organization_settings WHERE setup_state IN ('RESETTING','RESET_FAILED'));",
        admin=True, database=name,
    ) == "t":
        raise Error("Complete the protected factory reset recovery before maintenance.")


def history(docker, name):
    if not table(docker, name, "flyway_schema_history"):
        return []
    return json.loads(docker.sql("""
        SELECT coalesce(json_agg(json_build_array(version,type,script,checksum,success)
          ORDER BY installed_rank),'[]') FROM public.flyway_schema_history;
        """, admin=True, database=name))


def check_media(docker, name, archived):
    if not table(docker, name, "media_files"):
        return
    rows = docker.sql("SELECT storage_key,size_bytes,sha256 FROM media_files WHERE state='READY';",
                      admin=True, database=name)
    for row in rows.splitlines():
        key, size, checksum = row.split("|")
        if archived.get(key) != (int(size), checksum):
            raise Error("A READY media record does not match the archived file. Keep live state and investigate.")


def version(docker):
    return int(docker.sql("SHOW server_version_num;", admin=True)) // 10000


def journal_path(docker):
    return safe_path(RUNTIME / docker.settings.env / "maintenance.json")


def write_journal(docker, **entry):
    path = journal_path(docker)
    with path.open("x", encoding="utf-8") as stream:
        json.dump({"project": docker.project, "environment": docker.settings.env, **entry}, stream, indent=2)
        stream.flush()
        os.fsync(stream.fileno())
    return path


@contextmanager
def freeze(docker, name):
    limit = int(docker.sql(f"SELECT datconnlimit FROM pg_database WHERE datname='{name}';", admin=True))
    if limit == 0:
        raise Error("Application database is already fenced. Inspect interrupted maintenance.")
    oid = docker.sql(f"SELECT oid FROM pg_database WHERE datname='{name}';", admin=True)
    journal = write_journal(docker, operation="backup", database=name, oid=oid,
                            previous_connection_limit=limit)
    try:
        docker.sql(f"ALTER DATABASE {name} CONNECTION LIMIT 0;", admin=True)
        no_clients(docker, name)
        yield
        no_clients(docker, name)
    finally:
        docker.sql(f"ALTER DATABASE {name} CONNECTION LIMIT {limit};", admin=True)
        journal.unlink()


def revision():
    try:
        result = subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True, timeout=5)
        if result.returncode == 0 and re.fullmatch(r"[a-f0-9]{40}", result.stdout.strip()):
            return result.stdout.strip()
    except (OSError, subprocess.TimeoutExpired):
        pass
    return None


def create_snapshot(docker, folder, media, kind, image):
    name = docker.settings.identity
    docker.app_target()
    stable(docker, name)
    no_clients(docker, name)
    size = int(docker.sql(f"SELECT pg_database_size('{name}');", admin=True))
    require_space(folder, size + media.usage() + MARGIN)
    snapshot_id = new_id()
    temporary = Path(tempfile.mkdtemp(prefix=".incomplete-", dir=folder))
    try:
        # The final name is published by renaming the outer private work directory on the same disk.
        path = temporary / snapshot_id
        path.mkdir(mode=0o700)
        started = timestamp()
        with freeze(docker, name):
            with (path / "database.dump").open("wb") as output:
                pg(docker, "pg_dump", "--format=custom", "--compress=6", "--no-owner",
                   "--no-acl", "--dbname", name, admin=True, output=output)
            media.archive(path / "media.tar.gz")
            archived = inspect_media(path / "media.tar.gz")
            check_media(docker, name, archived)
            migration_history = history(docker, name)
            major = version(docker)
        dump_verified(docker, path)
        manifest = {"format": 1, "state": "complete", "id": snapshot_id,
                    "environment": docker.settings.env, "database": name, "role": name,
                    "created": started, "completed": timestamp(), "revision": revision(),
                    "application_version": ElementTree.parse(ROOT / "server/pom.xml").getroot().findtext("{*}version"),
                    "server_image": image, "postgres_major": major, "database_bytes": size,
                    "history": migration_history, "kind": kind,
                    "sizes": {file: (path / file).stat().st_size for file in ARTIFACTS[:2]}}
        (path / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
        (path / "checksums.sha256").write_text(
            "".join(f"{file_hash(path / file)}  {file}\n" for file in ARTIFACTS), encoding="ascii")
        verify_snapshot(path, docker.settings, full=False)
        for artifact in path.iterdir():
            with artifact.open("r+b") as stream:
                os.fsync(stream.fileno())
        published = artifact_path(folder, snapshot_id)
        if published.exists():
            raise Error("A snapshot with the generated ID already exists.")
        path.rename(published)
    finally:
        if temporary.is_dir():
            shutil.rmtree(temporary)
    print(f"INFO: Completed {kind} snapshot {snapshot_id}.")
    return snapshot_id


def snapshots(folder, settings, *, full=False):
    if not folder.exists():
        return
    for entry in sorted(folder.iterdir(), key=lambda item: item.name, reverse=True):
        if not SNAPSHOT_ID.fullmatch(entry.name):
            continue
        try:
            path = artifact_path(folder, entry.name)
            yield path, verify_snapshot(path, settings, full=full)
        except Error as error:
            print(f"WARN: Snapshot {entry.name} ignored. {error}")


def prune(folder, docker, keep):
    if not folder.exists():
        return
    valid = []
    for path, manifest in snapshots(folder, docker.settings, full=True):
        try:
            inspect_media(path / "media.tar.gz")
            dump_verified(docker, path)
            valid.append((path, manifest))
        except Error as error:
            print(f"WARN: Snapshot {path.name} left untouched. {error}")
    automatic = sorted((item for item in valid if item[1]["kind"] == "automatic"),
                       key=lambda item: (item[1]["completed"], item[0].name), reverse=True)
    for path, _ in automatic[keep:]:
        verify_snapshot(path, docker.settings)
        # Move first so interruption during deletion cannot expose a half-pruned snapshot.
        with tempfile.TemporaryDirectory(dir=folder, prefix=".oas-prune-") as trash:
            try:
                path.rename(Path(trash) / path.name)
            except PermissionError:
                raise Error("Snapshot pruning requires rename and delete access to the backup directory.") from None
        print(f"INFO: Pruned automatic snapshot {path.name}.")


def start_original(docker, container):
    identifier = container["Id"]
    docker.docker("start", identifier)
    if not container["Config"].get("Healthcheck"):
        return
    deadline = time.monotonic() + (420 if docker.settings.scanner else 100)
    while time.monotonic() < deadline:
        state = json.loads(docker.docker("inspect", identifier, "--format", "{{json .State}}"))
        if state.get("Health", {}).get("Status") == "healthy":
            return
        if not state.get("Running"):
            break
        time.sleep(2)
    raise Error("The original backend container did not become ready. Inspect its private logs.")


@contextmanager
def stopped(docker, *, restart):
    """Reconcile only the services this command actually stopped."""
    original = docker.containers()
    affected = [] if restart == "backend" else ["frontend"]
    affected += ["server"]
    stopped_services = []
    try:
        for service in affected:
            if original.get(service, {}).get("State", {}).get("Running"):
                stopped_services.append(service)
                docker.stop([service])
        yield
    finally:
        if restart and not journal_path(docker).exists():
            for service in reversed(stopped_services):
                try:
                    start_original(docker, original[service])
                except Error as error:
                    raise Error(f"Maintenance finished or rolled back but {service} could not restart. {error}") from None


def db_space(docker, required):
    identifier = docker.containers()["postgres"]["Id"]
    free = docker.docker("exec", identifier, "df", "-Pk", "/var/lib/postgresql").splitlines()[-1].split()[3]
    if int(free) * 1024 < required:
        raise Error("Insufficient free space in PostgreSQL storage for a staging database.")


def run_staging_validation(docker, stage, image):
    settings = docker.settings
    host = f"127.0.0.1:{settings['OAS_DB_PORT']}" if settings.env == "dev" else "postgres:5432"
    extra = {"OAS_ONESHOT": "restore-validate", "OAS_BOOTSTRAP_ENABLED": "false",
             "OAS_MAINTENANCE_DB": stage,
             "SPRING_DATASOURCE_URL": f"jdbc:postgresql://{host}/{stage}",
             "SPRING_FLYWAY_IGNORE_MIGRATION_PATTERNS": "versioned:pending",
             "OAS_MEDIA_ROOT": str(ROOT / "runtime" / settings.env / "restore-validation-media")
             if settings.env == "dev" else "/tmp/oas-restore-validation"}
    if settings.env == "dev":
        native_tools(frontend=False)
    run_oneshot(docker, extra, image=image)


def invalidate_sessions(docker, stage, current_database: str | None):
    prior = 0
    if current_database is not None and table(docker, current_database, "users"):
        prior = int(docker.sql("SELECT coalesce(max(credential_version),0) FROM users;",
                               admin=True, database=current_database))
    docker.sql(f"""
        BEGIN;
        UPDATE users SET credential_version=greatest(credential_version,{prior})+1;
        DELETE FROM refresh_tokens;
        DELETE FROM refresh_sessions;
        DELETE FROM system_reset_authorizations;
        COMMIT;
        """, database=stage)


def swap(docker, media, token, stage, previous, has_current: bool, *, empty=False, server=None):
    name = docker.settings.identity
    if has_current:
        no_clients(docker, name)
    no_clients(docker, stage)
    stage_oid = docker.sql(f"SELECT oid FROM pg_database WHERE datname='{stage}';", admin=True)
    original_oid = docker.sql(f"SELECT oid FROM pg_database WHERE datname='{name}';", admin=True) if has_current else ""
    path = write_journal(docker, operation="replace", token=token, database=name, staging=stage,
                         previous=previous if has_current else None, staged_oid=stage_oid,
                         original_oid=original_oid, media_mount=media.mount)
    try:
        media.install(token)
        renames = f"ALTER DATABASE {name} RENAME TO {previous};" if has_current else ""
        docker.sql(f"BEGIN; {renames} ALTER DATABASE {stage} RENAME TO {name}; COMMIT;", admin=True)
        docker.app_target()
        if not empty and not table(docker, name, "flyway_schema_history"):
            raise Error("Restored database did not retain migration history.")
        if server:
            start_original(docker, server)
    except BaseException:
        # Query OIDs after failures because a Docker client timeout can obscure a committed rename.
        active_oid = docker.sql(f"SELECT oid FROM pg_database WHERE datname='{name}';", admin=True)
        if active_oid == stage_oid:
            if server and docker.running("server"):
                docker.stop(["server"])
            reverse = f"ALTER DATABASE {previous} RENAME TO {name};" if has_current else ""
            docker.sql(f"BEGIN; ALTER DATABASE {name} RENAME TO {stage}; {reverse} COMMIT;", admin=True)
        media.rollback(token)
        path.unlink()
        raise
    else:
        # The live pair has passed checks. Retained rollback resources can now be removed.
        path.unlink()
        if has_current:
            docker.sql(f"DROP DATABASE {previous};", admin=True)


def replace(docker, source, manifest, *, empty=False, server=None):
    name = docker.settings.identity
    has_current = docker.provision_role()
    media = None
    token, stage, previous = identifiers(docker)
    docker.sql(f"CREATE DATABASE {stage} OWNER {name} TEMPLATE template0;", admin=True)
    try:
        with tempfile.TemporaryDirectory(dir=RUNTIME / docker.settings.env) as work:
            archive = Path(work) / "media.tar.gz"
            if empty:
                empty_media(archive)
                archived = {}
            else:
                require_space(Path(work), (source / "media.tar.gz").stat().st_size * 2 + MARGIN)
                with tarfile.open(archive, "w:gz", format=tarfile.USTAR_FORMAT, compresslevel=6) as canonical:
                    archived = inspect_media(source / "media.tar.gz", canonical=canonical)
                with (source / "database.dump").open("rb") as dump:
                    pg(docker, "pg_restore", "--exit-on-error", "--single-transaction",
                       "--no-owner", "--no-acl", "--dbname", stage, source=dump)
                if history(docker, stage) != manifest["history"]:
                    raise Error("Staging Flyway history differs from the snapshot manifest.")
                stable(docker, stage)
                check_media(docker, stage, archived)
                run_staging_validation(docker, stage, server["Image"] if server else None)
                check_media(docker, stage, archived)
                invalidate_sessions(docker, stage, name if has_current else None)
            media = Media(docker, create=True)
            media.stage(archive, token, sum(size for size, _ in archived.values()))
            swap(docker, media, token, stage, previous, has_current,
                 empty=empty, server=server)
    finally:
        if not journal_path(docker).exists():
            if database_owner(docker, stage):
                docker.sql(f"DROP DATABASE {stage};", admin=True)
            if media is not None:
                media.discard(token)


def validate_removal_targets(docker):
    owned = [item["Id"] for item in docker.containers().values()]
    for volume in docker.volumes:
        attached = docker.docker("ps", "-aq", "--filter", f"volume={volume}").splitlines()
        if any(not any(owner.startswith(item) for owner in owned) for item in attached):
            raise Error(f"Volume {volume} is used by a foreign container.")


def reset_environment(docker, *, recovering=False):
    # Docker refuses mounted volumes and attached networks. Never pass force or prune flags.
    validate_removal_targets(docker)
    native_media = Media(docker) if docker.settings.env == "dev" else None
    mount = native_media.mount if native_media else None
    if recovering:
        path = journal_path(docker)
        if read_journal(path, docker.settings)["media_mount"] != mount:
            raise Error("The Dev media path changed. Restore its original configuration before recovery.")
    else:
        path = write_journal(docker, operation="environment-reset", database=docker.settings.identity,
                             media_mount=mount)
    if docker.running("postgres"):
        no_clients(docker, docker.settings.identity)
    if native_media:
        native_media.clear_native()
    containers = docker.containers()
    if containers:
        ids = [item["Id"] for item in containers.values()]
        docker.docker("stop", *ids)
        docker.docker("rm", *ids)
    if docker.networks:
        docker.docker("network", "rm", *docker.networks)
    if docker.volumes:
        docker.docker("volume", "rm", *sorted(docker.volumes))
    path.unlink()


def read_journal(path, settings):
    if not path.is_file() or path.stat().st_size > 8192:
        raise Error("No readable interrupted-maintenance journal is present.")
    try:
        entry = json.loads(path.read_text(encoding="utf-8"))
        if (entry["environment"], entry["database"]) != (settings.env, settings.identity):
            raise ValueError
        return entry
    except (OSError, KeyError, TypeError, ValueError):
        raise Error("Maintenance journal has an invalid environment identity.") from None


def recover(docker, path, entry):
    """Roll back only the explicit environment's bounded interrupted operations."""
    try:
        name = docker.settings.identity
        if (entry["project"], entry["environment"], entry["database"]) != (
            docker.project, docker.settings.env, name
        ):
            raise ValueError
        if entry["operation"] == "backup":
            limit = entry["previous_connection_limit"]
            if type(limit) is not int or not -1 <= limit <= 2147483647 or database_owner(docker, name) != name:
                raise ValueError
            if docker.sql(f"SELECT oid FROM pg_database WHERE datname='{name}';", admin=True) != entry["oid"]:
                raise Error("The application database changed since the backup was interrupted.")
            no_clients(docker, name)
            docker.sql(f"ALTER DATABASE {name} CONNECTION LIMIT {limit};", admin=True)
        elif entry["operation"] == "replace":
            token, stage, previous = entry["token"], entry["staging"], entry["previous"]
            if (not re.fullmatch(r"[a-f0-9]{12}", token) or stage != f"{name}_stage_{token}"
                or previous not in (None, f"{name}_previous_{token}")
                or not re.fullmatch(r"[0-9]+", entry["staged_oid"])):
                raise ValueError
            media = Media(docker)
            if not media.exists or media.mount != entry["media_mount"]:
                raise Error("The media mount changed since the cutover was interrupted.")
            for db in (name, stage, previous):
                if db and database_owner(docker, db) not in ("", name):
                    raise ValueError
            active_oid = docker.sql(f"SELECT oid FROM pg_database WHERE datname='{name}';", admin=True)
            if active_oid == entry["staged_oid"]:
                no_clients(docker, name)
                reverse = f"ALTER DATABASE {previous} RENAME TO {name};" if previous else ""
                docker.sql(f"BEGIN; ALTER DATABASE {name} RENAME TO {stage}; {reverse} COMMIT;", admin=True)
            elif active_oid != entry["original_oid"] or (previous and database_owner(docker, previous)):
                raise Error("Database identities are ambiguous. Keep the journal and investigate.")
            media.rollback(token)
            media.discard(token)
            if database_owner(docker, stage):
                no_clients(docker, stage)
                docker.sql(f"DROP DATABASE {stage};", admin=True)
        else:
            raise ValueError
    except (OSError, KeyError, TypeError, ValueError):
        raise Error("Maintenance journal or owned resource identity is invalid. Keep it for investigation.") from None
    path.unlink()
    print("INFO: Interrupted maintenance rolled back. Start application services after inspection.")


def _execute_maintenance(args):
    settings = Settings(args.env)
    settings.check_identity()
    if args.command == "backup" and args.list_snapshots:
        folder = destination(settings)
        for path, manifest in snapshots(folder, settings):
            print(f"{path.name}  {manifest['kind']}  {manifest['completed']}")
        return
    with ExitStack() as locks:
        locks.enter_context(lock(args.env))
        pending = safe_path(RUNTIME / args.env / "maintenance.json")
        is_recovery = args.command == "restore" and args.recover
        if pending.exists() and not is_recovery:
            raise Error("Interrupted maintenance. Follow the recovery guide using runtime/<env>/maintenance.json.")
        entry = read_journal(pending, settings) if is_recovery else None
        docker = Docker(settings, project_override=entry.get("project") if entry else None)
        if is_recovery:
            if args.env == "dev":
                locks.enter_context(lock("dev", "backend"))
                docker.ports(["server"])
            if entry["operation"] == "environment-reset":
                if args.env == "dev":
                    locks.enter_context(lock("dev", "frontend"))
                    docker.ports(["frontend"])
                reset_environment(docker, recovering=True)
                print("INFO: Interrupted environment reset completed. Application services remain stopped.")
                return
            docker.require_db()
            if docker.running("server"):
                docker.stop(["server"])
            recover(docker, pending, entry)
            return
        if args.command == "backup" and (args.verify or args.prune):
            folder = destination(settings, write=args.prune)
            if args.verify:
                path = artifact_path(folder, args.snapshot)
                verify_snapshot(path, settings)
                inspect_media(path / "media.tar.gz")
                dump_verified(docker, path)
                print(f"INFO: Snapshot {path.name} passed artifact verification.")
            else:
                prune(folder, docker, retention(settings))
            return
        if args.env == "dev":
            locks.enter_context(lock(args.env, "backend"))
            docker.ports(["server"])
            if args.command == "reset" and args.scope == "environment":
                locks.enter_context(lock(args.env, "frontend"))
                docker.ports(["frontend"])
        if args.command == "restore" or (args.command == "reset" and args.scope == "application-data"):
            settings.check()
        else:
            settings.check_database_credentials()
        no_backup = getattr(args, "skip_backup", False)
        folder = None if no_backup else destination(settings, write=True, create=True)
        if args.command == "backup" and args.automatic:
            retention(settings)
        if args.command == "restore":
            source = artifact_path(folder, args.snapshot)
            manifest = verify_snapshot(source, settings)
            inspect_media(source / "media.tar.gz")
        if (args.command == "reset" and args.scope == "environment"
            and no_backup and not docker.running("postgres")):
            print(f"INFO: Resetting stopped disposable environment {docker.project}.")
            reset_environment(docker)
            return
        docker.require_db()
        name = settings.identity
        current = database_owner(docker, name)
        if current:
            docker.app_target()
        if args.command == "restore":
            if manifest["postgres_major"] != version(docker):
                raise Error("Snapshot PostgreSQL major version differs from this environment.")
            dump_verified(docker, source)
            # Compressed dumps do not expose a reliable expanded disk requirement.
            db_space(docker, max(manifest["database_bytes"], (source / "database.dump").stat().st_size * 4) + MARGIN)
        server = docker.containers().get("server", {})
        image = server.get("Image")
        server_running = server.get("State", {}).get("Running", False)
        if args.command == "reset" and args.scope == "environment":
            validate_removal_targets(docker)
        restart = "backend" if args.command == "backup" else ("stack" if args.command == "restore" else False)
        with stopped(docker, restart=restart):
            if current:
                no_clients(docker, name)
                stable(docker, name)
            media = Media(docker)
            if args.command == "backup":
                create_snapshot(docker, folder, media, "automatic" if args.automatic else "manual", image)
            else:
                if current and not no_backup:
                    create_snapshot(docker, folder, media, "recovery", image)
                elif not current and media.usage() and not no_backup:
                    raise Error("Media exists without its database. Resolve the orphaned storage before replacement.")
                if args.command == "restore":
                    replace(docker, source, manifest, server=server if server_running else None)
                    print(f"INFO: Restored {source.name}. Existing sessions must sign in again.")
                else:
                    print(f"INFO: Resetting {args.scope} for {args.env} ({docker.project}, {name}).")
                    if args.scope == "application-data":
                        docker.require_core()
                        no_clients(docker, name)
                        if args.env == "dev":
                            native_tools(frontend=False)
                        run_oneshot(docker, {"OAS_ONESHOT": "reset-application-data",
                                             "OAS_BOOTSTRAP_ENABLED": "false"})
                    elif args.scope == "database":
                        replace(docker, None, None, empty=True)
                    else:
                        reset_environment(docker)
                    print("INFO: Reset complete. Application services remain stopped.")
        if args.command == "backup" and args.automatic:
            prune(folder, docker, retention(settings))


def retention(settings):
    raw = settings["OAS_BACKUP_RETENTION"]
    if not re.fullmatch(r"[1-9][0-9]{0,3}", raw):
        raise Error("OAS_BACKUP_RETENTION must be an integer between 1 and 9999.")
    return int(raw)


def execute_maintenance(args):
    if args.command != "backup" or args.list_snapshots or args.verify or args.prune:
        return _execute_maintenance(args)
    with lock(args.env, "backup-status"):
        return _backup_with_status(args)


def _backup_with_status(args):
    try:
        status_dir = safe_path(RUNTIME / args.env / "status")
        status_dir.mkdir(mode=0o755, parents=True, exist_ok=True)
        status_dir.chmod(0o755)
    except (Error, OSError):
        print("WARN: Backup status reporting is unavailable. The backup will continue.")
        return _execute_maintenance(args)
    status_file = status_dir / "backup.json"
    previous = {}
    try:
        if not status_file.is_symlink() and status_file.is_file() and status_file.stat().st_size <= 4096:
            previous = json.loads(status_file.read_text(encoding="utf-8"))
            if not isinstance(previous, dict) or previous.get("environment") != args.env:
                previous = {}
    except (OSError, ValueError, TypeError):
        previous = {}
    status = {"environment": args.env, "lastSuccess": previous.get("lastSuccess"),
              "lastAutomatic": previous.get("lastAutomatic"), "state": "RUNNING",
              "updatedAt": timestamp()}
    def publish():
        name = None
        try:
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=status_dir,
                                             prefix=".backup-status-", delete=False) as stream:
                name = stream.name
                json.dump(status, stream)
                stream.flush()
                os.fsync(stream.fileno())
            os.chmod(name, 0o644)
            os.replace(name, status_file)
        except OSError:
            print("WARN: Could not update backup status. Check the runtime status directory.")
        finally:
            if name and os.path.exists(name):
                try:
                    os.unlink(name)
                except OSError:
                    pass
    publish()
    try:
        result = _execute_maintenance(args)
        status["lastSuccess"] = timestamp()
        if args.automatic:
            status["lastAutomatic"] = status["lastSuccess"]
        status["state"] = "SUCCESS"
        return result
    except BaseException:
        status["state"] = "FAILED"
        raise
    finally:
        status["updatedAt"] = timestamp()
        publish()
