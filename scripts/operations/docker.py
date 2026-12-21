"""Manage OAS-owned Compose resources and provision PostgreSQL through psql."""
import json
import os
from pathlib import Path

from .config import Error, ROOT, port_free, run, tool

SERVICES = {"database": "postgres", "backend": "server", "frontend": "frontend", "scanner": "clamav"}
CORE = """SELECT EXISTS (SELECT 1 FROM users WHERE principal_kind='SUPER_USER' AND account_status='ACTIVE')
 AND EXISTS (SELECT 1 FROM permissions)
 AND EXISTS (SELECT 1 FROM organization_settings WHERE id=1)
 AND EXISTS (SELECT 1 FROM acknowledgement_policy WHERE id=1)"""


class Docker:
    def __init__(self, settings, *, project_override=None):
        self.settings = settings
        env = settings.env
        tool("docker")
        version = self.docker("compose", "version", "--short",
                              error="Docker Compose v2.24.4 or newer is required.")
        numbers = version.lstrip("v").split("-")[0].split(".")
        if tuple(map(int, numbers[:3])) < (2, 24, 4):
            raise Error("Update Docker Compose to v2.24.4 or newer.")
        endpoint = os.environ.get("DOCKER_HOST") if not os.environ.get("DOCKER_CONTEXT") else None
        if not endpoint:
            endpoint = self.docker("context", "inspect", "--format", "{{.Endpoints.docker.Host}}")
        if not endpoint.startswith(("npipe://", "unix://")):
            raise Error("Select a local Docker context. OAS port and storage checks require the local daemon.")
        self.docker("info", "--format", "{{.ServerVersion}}",
                    error="Cannot reach Docker. Start Docker Desktop/Engine and check daemon permissions.")
        self.project = f"oas-{env}"
        names = self.docker("volume", "ls", "--format", "{{.Name}}").splitlines()
        if env == "dev" and "oas_postgres_data" in names:
            if "oas-dev_postgres_data" in names:
                raise Error("Both old and new development volumes exist. Verify which holds your data before operating either.")
            self.project = "oas"
            print("INFO: Using legacy Dev project oas to preserve its PostgreSQL volume.")
        if project_override:
            if project_override not in ({f"oas-{env}", "oas"} if env == "dev" else {f"oas-{env}"}):
                raise Error("The journal does not name a supported project for this environment.")
            self.project = project_override
        self.volume = f"{self.project}_postgres_data"
        self.persistent = self.volume in names
        self.volumes = set()
        for suffix in ("postgres_data", "clamav_data", "media_data", "log_data"):
            name = f"{self.project}_{suffix}"
            if name not in names:
                continue
            labels = json.loads(self.docker("volume", "inspect", name, "--format", "{{json .Labels}}")) or {}
            if labels.get("com.docker.compose.project") != self.project or labels.get("com.docker.compose.volume") != suffix:
                raise Error(f"Volume {name} lacks the expected OAS Compose ownership labels.")
            self.volumes.add(name)
        networks = self.docker("network", "ls", "--format", "{{.Name}}").splitlines()
        expected = ("default",) if env == "dev" else ("backend", "edge", "definitions")
        present = [f"{self.project}_{network}" for network in expected
                   if f"{self.project}_{network}" in networks]
        self.networks = present
        if present:
            for network in json.loads(self.docker("network", "inspect", *present)):
                key = network["Name"].removeprefix(f"{self.project}_")
                labels = network.get("Labels") or {}
                if (labels.get("com.docker.compose.project") != self.project
                    or labels.get("com.docker.compose.network") != key
                    or network["Internal"] != (key == "backend")):
                    raise Error(f"Network {network['Name']} does not have the expected OAS ownership or isolation.")
                endpoints = network.get("Containers") or {}
                for container_id in endpoints:
                    owner = self.docker("inspect", container_id, "--format",
                                        '{{index .Config.Labels "com.docker.compose.project"}}')
                    if owner != self.project:
                        raise Error(f"A foreign container uses network {network['Name']}.")
        self.containers()

    @staticmethod
    def docker(*args, **kwargs):
        return run(["docker", *args], capture=True, **kwargs)

    def compose(self, *args, extra=None, capture=False, timeout=60, data=None, error=None):
        options = ["--project-directory", str(ROOT), "--env-file", str(ROOT / ".env.example"),
                   "-p", self.project, "-f", "compose.yaml"]
        if self.settings.env != "dev":
            options.extend(("-f", "compose.deploy.yaml", "--profile", self.settings.env))
        return run(["docker", "compose", *options, *args],
                   env=self.settings.compose_env() | (extra or {}), capture=capture,
                   timeout=timeout, data=data, error=error)

    def containers(self):
        ids = self.docker("ps", "-aq", "--filter", f"label=com.docker.compose.project={self.project}").splitlines()
        attached = self.docker("ps", "-aq", "--filter", f"volume={self.volume}").splitlines()
        if set(attached) - set(ids):
            raise Error("A foreign container uses the selected PostgreSQL volume.")
        result = {}
        if not ids:
            return result
        for container in json.loads(self.docker("inspect", *ids)):
            labels = container["Config"]["Labels"]
            name = labels.get("com.docker.compose.service")
            folder = labels.get("com.docker.compose.project.working_dir", "")
            if not folder or Path(folder).resolve() != ROOT or name not in SERVICES.values():
                raise Error("A container in the selected Compose project belongs to another checkout or service.")
            if labels.get("com.docker.compose.oneoff", "").lower() == "true":
                raise Error("An OAS one-shot container still exists. Let it finish or inspect and remove the named container before retrying.")
            if name in result:
                raise Error(f"Multiple containers claim OAS service {name}.")
            if name == "postgres" and (
                labels.get("com.oas.profile") != self.settings.env
                or not any(mount.get("Name") == self.volume and mount["Destination"] == "/var/lib/postgresql"
                           for mount in container["Mounts"])
            ):
                raise Error("The PostgreSQL container has the wrong profile or data volume.")
            result[name] = container
        return result

    def ports(self, services):
        containers = self.containers()
        for service, setting in (("postgres", "DB"), ("clamav", "SCANNER"),
                                 ("server", "API"), ("frontend", "FRONTEND")):
            if service not in services:
                continue
            if self.settings.env != "dev" and service != "frontend":
                continue
            port = int(self.settings[f"OAS_{setting}_PORT"])
            container = containers.get(service)
            if container and container["State"]["Running"] and any(
                binding["HostPort"] == str(port) and binding["HostIp"] == "127.0.0.1"
                for bindings in (container["HostConfig"].get("PortBindings") or {}).values()
                for binding in bindings or []
            ):
                continue
            if not port_free(port):
                raise Error(f"Loopback port {port} is occupied. Stop its owner or change OAS_{setting}_PORT.")

    def running(self, service):
        return self.containers().get(service, {}).get("State", {}).get("Running", False)

    def stop(self, services):
        self.containers()
        keys = ("POSTGRES_ADMIN_PASSWORD", "OAS_DB_PASSWORD", "OAS_JWT_ISSUER", "OAS_JWT_AUDIENCE")
        extras = {key: "unused-during-stop" for key in keys if not self.settings[key]}
        self.compose("stop", *services, extra=extras)

    def start_database(self):
        self.ports(["postgres"])
        self.compose("up", "-d", "--wait", "--wait-timeout", "75", "postgres", timeout=90)
        self.require_db()
        self.sql("SELECT 1;", admin=True)
        print("INFO: PostgreSQL is ready.")

    def require_db(self):
        container = self.containers().get("postgres", {})
        postgres = container.get("State", {})
        if not postgres.get("Running") or postgres.get("Health", {}).get("Status") != "healthy":
            raise Error(f"PostgreSQL is unavailable. Run: python oas.py start --env {self.settings.env} --service database")

        bindings = container["HostConfig"].get("PortBindings") or {}
        expected = [{"HostIp": "127.0.0.1", "HostPort": str(int(self.settings["OAS_DB_PORT"]))}]
        if self.settings.env == "dev" and bindings.get("5432/tcp") != expected:
            raise Error("Dev PostgreSQL has a different host port. Restart the database with the current configuration.")
        if self.settings.env != "dev" and any(bindings.values()):
            raise Error("Deployment PostgreSQL must have no published host port.")

    def sql(self, query, *, admin=False, credential=None, database: str | None = None):
        name = self.settings.identity
        if database is None:
            database = "postgres" if admin else name
        elif not isinstance(database, str) or not database:
            raise Error("The PostgreSQL database argument must be a nonempty name.")
        password = self.settings["POSTGRES_ADMIN_PASSWORD" if admin else "OAS_DB_PASSWORD"]
        extra = {"PGPASSWORD": password, "PGCONNECT_TIMEOUT": "5"}
        flags = ["-e", "PGPASSWORD", "-e", "PGCONNECT_TIMEOUT"]
        if credential is not None:
            extra["OAS_NEW_ROLE_PASSWORD"] = credential
            flags.extend(("-e", "OAS_NEW_ROLE_PASSWORD"))
        return self.compose(
            "exec", "-T", *flags, "postgres", "psql", "-XwAtq", "-v", "ON_ERROR_STOP=1",
            "-h", "127.0.0.1", "-U", "postgres" if admin else name,
            "-d", database, extra=extra, data=query, capture=True, timeout=20,
            error=("PostgreSQL rejected the administrative connection or provisioning command. Check the original "
                   "POSTGRES_ADMIN_PASSWORD and role/database ownership." if admin else
                   "Cannot read the configured application database. Check initialization and the original OAS_DB_PASSWORD."),
        )

    def provision_role(self) -> bool:
        self.require_db()
        name = self.settings.identity
        owner = self.sql(f"SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname='{name}';", admin=True)
        if owner and owner != name:
            raise Error("The application database has an unexpected owner.")
        role = self.sql(f"""
            SELECT CASE WHEN rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole
                OR rolreplication OR rolbypassrls)
              AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=oid)
              THEN 'safe' ELSE 'unsafe' END FROM pg_roles WHERE rolname='{name}';
            """, admin=True)
        if role == "unsafe" or (owner and not role):
            raise Error("The application role is not a least-privilege login.")
        if not role:
            self.sql(f"\\getenv app_password OAS_NEW_ROLE_PASSWORD\nCREATE ROLE {name} LOGIN PASSWORD :'app_password';\n",
                     admin=True, credential=self.settings["OAS_DB_PASSWORD"])
        if not owner:
            self.sql("SELECT 1;", database="postgres")
        return bool(owner)

    def provision(self):
        if not self.provision_role():
            name = self.settings.identity
            self.sql(f"CREATE DATABASE {name} OWNER {name};", admin=True)
        self.app_target()

    def app_target(self):
        self.require_db()
        name = self.settings.identity
        actual = self.sql("""
            SELECT current_database(),current_user,pg_get_userbyid(datdba),
              rolcanlogin AND NOT (rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls)
              AND NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member=pg_roles.oid)
            FROM pg_database CROSS JOIN pg_roles
            WHERE datname=current_database() AND rolname=current_user;
            """)
        if actual != f"{name}|{name}|{name}|t":
            raise Error("Unexpected database, owner or login privileges.")

    def core(self):
        self.app_target()
        tables = self.sql("""SELECT to_regclass('public.flyway_schema_history') IS NOT NULL
          AND to_regclass('public.users') IS NOT NULL AND to_regclass('public.permissions') IS NOT NULL
          AND to_regclass('public.organization_settings') IS NOT NULL
          AND to_regclass('public.acknowledgement_policy') IS NOT NULL;""")
        return tables == "t" and self.sql(CORE + ";") == "t"

    def require_core(self):
        if not self.core():
            raise Error(f"Core initialization is incomplete. Run: python oas.py initialize --env {self.settings.env}")
