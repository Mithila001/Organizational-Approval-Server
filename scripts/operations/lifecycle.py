"""Implement the OAS lifecycle using the existing backend and Compose services."""
from contextlib import ExitStack
from getpass import getpass
from pathlib import Path
import json
import os
import re
import sys
from urllib.request import build_opener, ProxyHandler

from .config import Error, ROOT, Settings, lock, port_free, run, tool
from .docker import Docker, SERVICES
from .snapshots import safe_path

FIXTURES = ROOT / "server/config"


def native_tools(backend=True, frontend=True):
    if backend:
        java_home = os.environ.get("JAVA_HOME")
        java = str(Path(java_home) / "bin" / ("java.exe" if os.name == "nt" else "java")) if java_home else tool("java")
        if not re.match(r"(?:openjdk|java) 25(?:\.|\s)", run([java, "--version"], capture=True)):
            raise Error("Set JAVA_HOME to a Java 25 JDK.")
    if frontend:
        node = run([tool("node"), "--version"], capture=True)
        version = re.match(r"v(\d+)\.(\d+)", node)
        if not version or tuple(map(int, version.groups())) < (22, 12):
            raise Error("Install Node.js 22.12 or newer.")
        tool("npm.cmd" if os.name == "nt" else "npm")


def native_backend(settings, extra=None):
    private, public = settings.paths()
    env = settings.compose_env() | {
        "SPRING_PROFILES_ACTIVE": "dev",
        "SPRING_DATASOURCE_URL": f"jdbc:postgresql://127.0.0.1:{settings['OAS_DB_PORT']}/oas_dev",
        "SPRING_DATASOURCE_USERNAME": settings.identity,
        "SPRING_DATASOURCE_PASSWORD": settings["OAS_DB_PASSWORD"],
        "SERVER_ADDRESS": "127.0.0.1",
        "SERVER_PORT": settings["OAS_API_PORT"],
        "OAS_JWT_ENABLED": "true",
        "OAS_JWT_PRIVATE_KEY": str(private),
        "OAS_JWT_PUBLIC_KEY": str(public),
        "OAS_SCANNER_HOST": "127.0.0.1",
        "OAS_BOOTSTRAP_ENABLED": "false",
        "OAS_BACKUP_ROOT": str((ROOT / (settings["OAS_BACKUP_ROOT"] or "backups")).resolve()),
        "OAS_BACKUP_STATUS_FILE": str(ROOT / "runtime" / settings.env / "status" / "backup.json"),
    } | (extra or {})
    env.pop("POSTGRES_ADMIN_PASSWORD", None)
    wrapper = ["cmd.exe", "/d", "/c", "mvnw.cmd"] if os.name == "nt" else ["sh", "./mvnw"]
    if extra:
        # Run the bounded initializer directly so a timeout cannot strand Maven's JVM child.
        build_env = {k: v for k, v in env.items() if not k.startswith(("OAS_", "SPRING_"))}
        run([*wrapper, "-DskipTests", "package"], cwd=ROOT / "server", env=build_env, timeout=900)
        jars = [path for path in (ROOT / "server/target").glob("*.jar") if not path.name.endswith("-sources.jar")]
        if len(jars) != 1:
            raise Error("Expected one runnable server JAR in server/target. Remove stale build artifacts and retry.")
        java_home = os.environ.get("JAVA_HOME")
        java = os.path.join(java_home, "bin", "java.exe" if os.name == "nt" else "java") if java_home else tool("java")
        run([java, "-jar", str(jars[0])], cwd=ROOT / "server", env=env, timeout=480)
    else:
        run([*wrapper, "spring-boot:run"], cwd=ROOT / "server", env=env, timeout=None)


def npm(settings, *args, timeout=None):
    command = ["cmd.exe", "/d", "/c", "npm.cmd"] if os.name == "nt" else ["npm"]
    env = {k: v for k, v in os.environ.items()
           if not k.startswith(("OAS_", "SPRING_", "VITE_", "POSTGRES_", "PGPASSWORD"))}
    env.update({key: settings[key] for key in ("OAS_PROFILE", "OAS_API_PORT", "OAS_FRONTEND_PORT",
                                               "OAS_API_PROXY_TARGET", "VITE_API_BASE_URL")})
    if (ROOT / "server/config/dev-organization.seed.json").is_file():
        env["OAS_BOOTSTRAP_USERNAME"] = settings["OAS_BOOTSTRAP_USERNAME"]
        env["OAS_BOOTSTRAP_DISPLAY_NAME"] = settings["OAS_BOOTSTRAP_DISPLAY_NAME"]
        env["OAS_DEV_SEED_PASSWORD"] = settings["OAS_DEV_SEED_PASSWORD"]
    run([*command, *args], cwd=ROOT / "client", env=env, timeout=timeout)


def image_build(docker, services, *, missing_only=False, refresh=False):
    if missing_only:
        images = docker.docker("image", "ls", "--format", "{{.Repository}}:{{.Tag}}").splitlines()
        refs = {"server": docker.settings["OAS_SERVER_IMAGE"] or "oas-server:local",
                "frontend": docker.settings["OAS_FRONTEND_IMAGE"] or "oas-frontend:local"}
        services = [service for service in services if refs[service] not in images]
    if services:
        flags = ("--pull", "--no-cache", "--build-arg", "OAS_REFRESH_DEPENDENCIES=true") if refresh else ()
        docker.compose("build", *flags, *services, timeout=1800)


def oneshot(docker, mode, scenario=None):
    settings = docker.settings
    extra = {"OAS_ONESHOT": mode, "OAS_BOOTSTRAP_ENABLED": "false"}
    mounts = []
    if mode == "initialize":
        docker.provision()
        if not docker.core():
            secret = settings["OAS_BOOTSTRAP_PASSWORD"]
            if not secret and sys.stdin.isatty():
                secret = getpass("Temporary protected administrator password (12-128 characters): ")
            if not 12 <= len(secret) <= 128:
                raise Error("Set OAS_BOOTSTRAP_PASSWORD to a temporary password of 12 to 128 characters.")
            extra.update(OAS_BOOTSTRAP_ENABLED="true",
                         OAS_BOOTSTRAP_USERNAME=settings["OAS_BOOTSTRAP_USERNAME"],
                         OAS_BOOTSTRAP_DISPLAY_NAME=settings["OAS_BOOTSTRAP_DISPLAY_NAME"],
                         OAS_BOOTSTRAP_PASSWORD=secret)
    else:
        docker.require_core()
        seed = settings["OAS_DEV_SEED_PASSWORD" if settings.env == "dev" else "OAS_DEMO_SEED_PASSWORD"]
        if not 12 <= len(seed) <= 128:
            raise Error("Set a fixture password with 12 to 128 characters before population.")
        # The fixture's protected identity is selected from live state, not inferred from a template.
        username = docker.sql("SELECT username FROM users WHERE principal_kind='SUPER_USER';")
        current = settings["OAS_POPULATION_ADMIN_PASSWORD"]
        if not current and sys.stdin.isatty():
            current = getpass(f"Current password for protected account {username}: ")
        if not current:
            raise Error("Supply the current protected password through OAS_POPULATION_ADMIN_PASSWORD.")
        path = str(FIXTURES / "dev-organization.seed.json")
        if settings.env != "dev":
            mounts = ["--volume", f"{FIXTURES}:/fixtures:ro"]
            path = "/fixtures/dev-organization.seed.json"
        extra.update(OAS_POPULATION_SCENARIO=scenario, OAS_DEV_INIT_CONFIG=path,
                     OAS_DEV_SUPER_USER_USERNAME=username, OAS_DEV_SUPER_USER_PASSWORD=current,
                     OAS_DEV_SUPER_USER_NEW_PASSWORD=seed, OAS_DEV_EMPLOYEE_PASSWORD=seed)
    if docker.sql(
        "SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid();"
    ) != "0":
        raise Error("Application database has other sessions. Stop app instances and disconnect database clients.")
    run_oneshot(docker, extra, mounts)
    docker.require_core()
    print(f"INFO: {scenario or 'Core initialization'} complete.")


def run_oneshot(docker, extra, mounts=(), *, image=None):
    settings = docker.settings
    status_dir = safe_path(ROOT / "runtime" / settings.env / "status")
    status_dir.mkdir(mode=0o755, parents=True, exist_ok=True)
    status_dir.chmod(0o755)
    if settings.env == "dev":
        native_backend(settings, extra)
    else:
        if not image:
            image_build(docker, ["server"], missing_only=True)
        name = f"{docker.project}-oneshot"
        existing = docker.docker("ps", "-a", "--format", "{{.Names}}").splitlines()
        if name in existing:
            raise Error(f"Container name {name} is already taken.")
        try:
            args = [flag for key in extra for flag in ("-e", key)]
            docker.compose("run", "--rm", "--no-deps", "-T", "--name", name, *mounts, *args,
                           "server", extra=extra | ({"OAS_SERVER_IMAGE": image} if image else {}), timeout=480)
        finally:
            ids = docker.docker("ps", "-aq", "--filter", f"name=^/{name}$",
                                "--filter", f"label=com.docker.compose.project={docker.project}",
                                "--filter", "label=com.docker.compose.service=server",
                                "--filter", "label=com.docker.compose.oneoff=True")
            if ids:
                docker.docker("rm", "-f", ids)

def running_service(docker, service):
    settings = docker.settings
    if service == "postgres":
        docker.start_database()
    elif service == "clamav":
        if not settings.scanner:
            raise Error("Scanning is disabled. Set OAS_SCANNER_ENABLED=true to start ClamAV.")
        docker.ports([service])
        docker.compose("up", "-d", "clamav", timeout=600)
    else:
        docker.ports([service])
        if service == "server":
            status_dir = safe_path(ROOT / "runtime" / settings.env / "status")
            status_dir.mkdir(mode=0o755, parents=True, exist_ok=True)
            status_dir.chmod(0o755)
            docker.require_core()
            if settings.scanner:
                running_service(docker, "clamav")
        image_build(docker, [service], missing_only=True)
        wait = 420 if service == "server" and settings.scanner else 100
        wait_flags = ["--wait", "--wait-timeout", str(wait)] if service == "server" else []
        docker.compose("up", "-d", "--no-build", "--no-deps", *wait_flags, service, timeout=wait + 20)
        if service == "frontend":
            print(f"INFO: Frontend listener is http://127.0.0.1:{settings['OAS_FRONTEND_PORT']}. Follow the deployment HTTPS instructions for Prod.")


def health(port):
    try:
        with build_opener(ProxyHandler({})).open(f"http://127.0.0.1:{port}/api/v1/health", timeout=3) as response:
            return json.load(response).get("status") == "UP"
    except (OSError, ValueError):
        return False


def native_running(environment, service):
    try:
        with lock(environment, service, create=False):
            return False
    except Error:
        return True


def status(docker, selected):
    settings = docker.settings
    containers = docker.containers()
    try:
        core = "complete" if docker.core() else "incomplete"
    except Error as error:
        core = "unknown"
        if containers.get("postgres", {}).get("State", {}).get("Health", {}).get("Status") == "healthy":
            try:
                if not docker.sql(f"SELECT 1 FROM pg_database WHERE datname='{settings.identity}';", admin=True):
                    core = "incomplete"
            except Error:
                pass
        if core == "unknown":
            print(f"WARN: {error}")
    print(f"INFO: Core initialization {core}.")
    backup_status = ROOT / "runtime" / settings.env / "status" / "backup.json"
    try:
        if backup_status.is_symlink() or backup_status.stat().st_size > 4096:
            raise ValueError("Invalid status file")
        data = json.loads(backup_status.read_text(encoding="utf-8"))
        if (not isinstance(data, dict) or data.get("environment") != settings.env
                or data.get("state") not in {"RUNNING", "FAILED", "SUCCESS"}):
            raise ValueError("Invalid status")
        print(f"INFO: Last backup operation {data['state']}.")
    except (OSError, ValueError, TypeError):
        print("INFO: Backup operation status unavailable.")
    for public, name in SERVICES.items():
        if selected and public != selected:
            continue
        state = containers.get(name, {}).get("State", {})
        detail = state.get("Health", {}).get("Status", "")
        if settings.env == "dev" and name in {"server", "frontend"}:
            state = {"Running": native_running(settings.env, public)}
            port = settings["OAS_API_PORT" if name == "server" else "OAS_FRONTEND_PORT"]
            if state.get("Running"):
                detail = "ready" if health(port) else "API readiness unavailable"
        result = "running" if state.get("Running") else "stopped"
        if name == "clamav" and not settings.scanner:
            detail = "disabled by configuration"
        if name == "frontend" and settings.env != "dev" and state.get("Running"):
            detail = "API ready through proxy" if health(settings["OAS_FRONTEND_PORT"]) else "API unavailable through proxy"
        print(f"INFO: {public} {result}" + (f" ({detail})." if detail else "."))


def execute(args):
    env, command = args.env, args.command
    selected = getattr(args, "service", None)
    scenario = getattr(args, "scenario", None)
    if command == "populate" and env == "prod":
        raise Error("Population is prohibited in Prod.")
    if command == "build" and env == "dev":
        raise Error("Build applies to Docker deployments. Dev runs Java and Vite natively.")
    if env == "dev" and command in {"start", "stop", "restart"} and not selected:
        raise Error("Dev controls services individually. Supply --service database, backend, frontend or scanner.")
    settings = Settings(env)
    settings.check_identity()
    if command == "populate" and env == "demo" and settings["OAS_DEMO_LOCAL_HTTP"] != "true":
        raise Error("Demo population requires explicit local-demo HTTP opt-in. Keep fixture deployments on loopback.")
    print(f"INFO: Active environment {env}. Configuration file {'available' if settings.path.is_file() else 'absent'}; external settings take precedence.")
    if command in {"validate", "status"}:
        docker = Docker(settings)
        try:
            settings.check()
        except Error as error:
            if command == "validate":
                raise
            print(f"WARN: Effective configuration is incomplete. {error}")
        if command == "validate":
            if env == "dev":
                native_tools()
            services = ["postgres", "frontend", "server"] + (["clamav"] if settings.scanner else [])
            if env == "dev":
                for public in ("backend", "frontend"):
                    port = int(settings["OAS_API_PORT" if public == "backend" else "OAS_FRONTEND_PORT"])
                    if not port_free(port) and not native_running(env, public):
                        raise Error(f"Port {port} is already in use outside the OAS CLI.")
                services = [name for name in services if name not in {"frontend", "server"}]
            docker.ports(services)
            docker.compose("config", "--quiet", capture=True, error="Compose configuration is invalid.")
            if docker.running("postgres"):
                docker.require_db()
                docker.sql("SELECT 1;", admin=True)
                if docker.sql(f"SELECT 1 FROM pg_database WHERE datname='{settings.identity}';", admin=True):
                    docker.app_target()
            print("INFO: Configuration is valid.")
        else:
            status(docker, selected)
        return
    if env == "dev" and selected in {"backend", "frontend"} and command == "stop":
        if native_running(env, selected):
            raise Error(f"Stop the Dev {selected} with Ctrl+C in its terminal.")
        print(f"INFO: No CLI-owned Dev {selected} is running.")
        return
    if env == "dev" and selected == "frontend":
        with lock(env, "frontend"):
            native_tools(backend=False)
            if not (ROOT / "client/node_modules/vite").is_dir():
                raise Error("Frontend dependencies are missing. Run setup --env dev.")
            port = int(settings["OAS_FRONTEND_PORT"])
            if not port_free(port):
                raise Error(f"Loopback port {port} is occupied. Stop its owner or change OAS_FRONTEND_PORT.")
            print(f"INFO: Dev frontend on http://127.0.0.1:{port}. Press Ctrl+C to stop.")
            npm(settings, "run", "dev")
        return
    with ExitStack() as native_lock:
        with lock(env):
            pending = ROOT / "runtime" / env / "maintenance.json"
            if (pending.exists() and command in {"setup", "start", "restart", "initialize", "populate"}
                and not (command == "start" and selected == "database")):
                raise Error("Interrupted maintenance. Inspect runtime/<env>/maintenance.json and follow the recovery guide.")
            # Recheck ownership after serializing lifecycle operations.
            docker = Docker(settings)
            service = SERVICES.get(selected)
            native = env == "dev" and selected == "backend"
            if native:
                try:
                    native_lock.enter_context(lock(env, selected))
                except Error:
                    raise Error(f"Stop the Dev {selected} with Ctrl+C in its terminal, then retry.") from None
            if command == "stop":
                docker.stop([service] if service else ("frontend", "server", "clamav", "postgres"))
                return
            if command == "setup":
                if env == "dev":
                    native_tools()
                services = ["postgres"] if env == "dev" else ["frontend"]
                if settings.scanner:
                    services.append("clamav")
                docker.ports(services)
                settings.prepare(docker.persistent)
                if env == "dev" and not (ROOT / "client/node_modules/vite").is_dir():
                    npm(settings, "ci", timeout=900)
                print("INFO: Setup complete. Start the database, then run initialize.")
                return
            settings.check()
            if command in {"initialize", "populate"}:
                if docker.running("server"):
                    raise Error("Stop the backend before running a one-shot operation.")
                if env == "dev":
                    native_lock.enter_context(lock(env, "backend"))
                    docker.ports(["server"])
                    native_tools(frontend=False)
                oneshot(docker, command, scenario)
                return
            if command == "build":
                image_build(docker, [service] if service else ["server", "frontend"], refresh=args.refresh)
                return
            if native:
                native_tools(frontend=False)
                docker.require_core()
                docker.ports([service])
            else:
                if command == "restart":
                    docker.stop([service] if service else ("frontend", "server", "clamav", "postgres"))
                for name in ([service] if service else ("postgres", "server", "frontend")):
                    running_service(docker, name)
                return
        print(f"INFO: Dev backend on http://127.0.0.1:{settings['OAS_API_PORT']}. Press Ctrl+C to stop.")
        native_backend(settings)
