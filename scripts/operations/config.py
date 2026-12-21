"""Resolve operator settings and handle local credentials."""
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
from contextlib import contextmanager
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[2]
RUNTIME = ROOT / "runtime"


class Error(Exception):
    pass


def run(args, *, env=None, cwd=ROOT, timeout=60, capture=False, data=None, error=None):
    try:
        result = subprocess.run(
            args, cwd=cwd, env=env, timeout=timeout, input=data, text=True,
            capture_output=capture, encoding="utf-8", errors="replace", check=False,
        )
    except subprocess.TimeoutExpired:
        raise Error(f"{args[0]} timed out. Check the dependency and retry.") from None
    if result.returncode:
        if capture and not error:
            error = f"{args[0]} failed (exit {result.returncode}). Check the tool installation and permissions."
        raise Error(error or f"{args[0]} failed (exit {result.returncode}). Check the output above.")
    return result.stdout.strip() if capture else None


def read_env(path):
    if not path.is_file():
        return {}
    result = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        key, sep, value = line.partition("=")
        if not sep or not re.fullmatch(r"[A-Z][A-Z0-9_]*", key) or key in result:
            raise Error(f"Invalid or duplicate setting in {path.name}; use one literal KEY=value per line.")
        result[key] = value
    return result


def tool(name):
    found = shutil.which(name)
    if not found:
        raise Error(f"Install {name} and make it available on PATH.")
    return found


def openssl():
    found = shutil.which("openssl")
    if found:
        return found
    if os.name == "nt":
        git = shutil.which("git")
        if git:
            for parent in Path(git).parents:
                candidate = parent / "usr/bin/openssl.exe"
                if candidate.is_file():
                    return str(candidate)
    raise Error("Install OpenSSL or Git for Windows with its bundled OpenSSL.")


def port_free(port):
    with socket.socket() as sock:
        if os.name == "nt":
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
        else:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            sock.bind(("127.0.0.1", port))
        except OSError:
            return False
    return True


@contextmanager
def lock(env, scope="operations", *, create=True):
    directory = RUNTIME / env
    path = directory / f"{scope}.lock"
    if create:
        directory.mkdir(mode=0o700, parents=True, exist_ok=True)
    elif not path.is_file():
        yield
        return
    with path.open("a+b" if create else "r+b") as handle:
        handle.seek(0)
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            raise Error(f"{env} {scope} is already running. Finish it before retrying.") from None
        yield


class Settings:
    def __init__(self, env):
        self.env = env
        self.identity = f"oas_{env}"
        self.path = ROOT / f".env.{env}"
        self.local = read_env(self.path)
        template = read_env(ROOT / ".env.example")
        ports = {"dev": ("5433", "8080", "5173", "3310"),
                 "demo": ("5434", "8081", "5174", "3311"),
                 "prod": ("5435", "8082", "5175", "3312")}
        defaults = dict(template)
        defaults.update(zip(("OAS_DB_PORT", "OAS_API_PORT", "OAS_FRONTEND_PORT", "OAS_SCANNER_PORT"), ports[env]))
        defaults.update(OAS_PROFILE=env, OAS_DB_NAME=self.identity, OAS_DB_USER=self.identity,
                        OAS_JWT_ISSUER=f"oas-{env}", OAS_JWT_AUDIENCE=f"oas-{env}-client",
                        OAS_SCANNER_ENABLED=str(env == "prod").lower(),
                        OAS_DEMO_LOCAL_HTTP=str(env == "demo").lower(),
                        OAS_SERVER_IMAGE=f"oas-server:{env}-local",
                        OAS_FRONTEND_IMAGE=f"oas-frontend:{env}-local")
        directory = os.environ.get("OAS_CONFIG_DIR")
        keys = defaults.keys() | {"OAS_PROFILE", "OAS_DB_NAME", "OAS_DB_USER",
                                  "OAS_DB_PORT", "OAS_API_PORT", "OAS_FRONTEND_PORT", "OAS_SCANNER_PORT",
                                  "OAS_JWT_ISSUER", "OAS_JWT_AUDIENCE", "OAS_SCANNER_ENABLED", "OAS_DEMO_LOCAL_HTTP",
                                  "OAS_SERVER_IMAGE", "OAS_FRONTEND_IMAGE", "OAS_JDK_IMAGE",
                                  "OAS_JRE_IMAGE", "OAS_CLAMAV_IMAGE", "OAS_POPULATION_ADMIN_PASSWORD",
                                  "OAS_MEDIA_ROOT", "OAS_LOG_ROOT"}
        mounted = {}
        if directory:
            path = Path(directory).expanduser()
            if not path.is_dir():
                raise Error("OAS_CONFIG_DIR must name a readable configuration directory.")
            for key in keys:
                item = path / key
                if item.exists():
                    if not item.is_file() or item.stat().st_size > 16384:
                        raise Error(f"{key} must be a small, readable configuration file.")
                    mounted[key] = item.read_text(encoding="utf-8").rstrip("\r\n")
        self.external = mounted | {key: os.environ[key] for key in keys if key in os.environ}
        local = {key: value for key, value in self.local.items() if key in keys}
        self.values = defaults | local | self.external
        for key in keys:
            value = self.values.get(key, "")
            if any(c in value for c in "\r\n\0"):
                raise Error(f"{key} must contain a single line.")
        self.values["OAS_ALLOWED_ORIGINS"] = self["OAS_ALLOWED_ORIGINS"] or (
            f"http://127.0.0.1:{self['OAS_FRONTEND_PORT']}" if env != "prod" else ""
        )

    def __getitem__(self, key):
        return self.values.get(key, "")

    @property
    def scanner(self):
        return self["OAS_SCANNER_ENABLED"] == "true"

    def check_identity(self):
        if self["OAS_PROFILE"] != self.env:
            raise Error("OAS_PROFILE must match --env.")
        for key in ("OAS_DB_NAME", "OAS_DB_USER"):
            if self[key] != self.identity:
                raise Error(f"{key} must be {self.identity} for --env {self.env}.")
        for key in ("OAS_SCANNER_ENABLED", "OAS_DEMO_LOCAL_HTTP"):
            if self[key] not in {"true", "false"}:
                raise Error(f"{key} must be true or false.")
        if self.env != "demo" and self["OAS_DEMO_LOCAL_HTTP"] == "true":
            raise Error("OAS_DEMO_LOCAL_HTTP is only supported in Demo.")
        ports = [self[f"OAS_{name}_PORT"] for name in ("DB", "API", "FRONTEND", "SCANNER")]
        if any(not re.fullmatch(r"[0-9]{1,5}", p) or not 1 <= int(p) <= 65535 for p in ports):
            raise Error("OAS port settings must be integers between 1 and 65535.")
        if len(set(map(int, ports))) != len(ports):
            raise Error("Database, API, frontend and scanner ports must be distinct.")
        origins = self["OAS_ALLOWED_ORIGINS"].split(",") if self["OAS_ALLOWED_ORIGINS"] else []
        for origin in origins:
            try:
                url = urlsplit(origin)
                valid = (url.scheme in ({"https"} if self.env == "prod" else {"http", "https"})
                         and url.hostname and not url.username and not url.password
                         and not url.path and not url.query and not url.fragment
                         and "*" not in origin and not any(c.isspace() for c in origin))
                if url.port is not None:
                    valid = valid and url.port > 0
            except ValueError:
                valid = False
            if not valid:
                raise Error("OAS_ALLOWED_ORIGINS must list exact origins without paths (HTTPS in Prod).")

    def paths(self):
        private, public = self["OAS_JWT_PRIVATE_KEY_FILE"], self["OAS_JWT_PUBLIC_KEY_FILE"]
        if bool(private) != bool(public):
            raise Error("Supply both OAS_JWT_PRIVATE_KEY_FILE and OAS_JWT_PUBLIC_KEY_FILE.")
        if not private:
            legacy = (RUNTIME / "jwt-private.pem", RUNTIME / "jwt-public.pem")
            if self.env == "dev" and any(path.exists() for path in legacy):
                return legacy
            directory = RUNTIME / self.env / "keys"
            return directory / "jwt-private.pem", directory / "jwt-public.pem"
        return tuple((ROOT / Path(name).expanduser()).resolve() for name in (private, public))

    def check(self):
        self.check_identity()
        if self.env == "prod" and not self["OAS_ALLOWED_ORIGINS"]:
            raise Error("Set OAS_ALLOWED_ORIGINS to the public HTTPS frontend origin for Prod.")
        self.check_database_credentials()
        for key in ("OAS_JWT_ISSUER", "OAS_JWT_AUDIENCE"):
            if not self[key].strip():
                raise Error(f"{key} is required. Restore its original value or run setup for a new environment.")
        for key in ("OAS_BOOTSTRAP_PASSWORD", "OAS_DEV_SEED_PASSWORD", "OAS_DEMO_SEED_PASSWORD"):
            if self[key] and not 12 <= len(self[key]) <= 128:
                raise Error(f"{key} must have 12 to 128 characters.")
        self.check_keys()
        if self.env == "dev":
            for key, default in (("OAS_MEDIA_ROOT", "storage/media"), ("OAS_LOG_ROOT", "storage/logs")):
                path = ROOT / "server" / (self[key] or default)
                parent = next(candidate for candidate in (path, *path.parents) if candidate.exists())
                if path.resolve() != path.absolute() or not parent.is_dir() or not os.access(parent, os.W_OK):
                    raise Error(f"{key} needs a writable directory without symbolic links.")
                if shutil.disk_usage(parent).free < 104857600:
                    raise Error(f"{key} needs at least 100 MiB of available storage.")
        if not self.scanner:
            print("WARN: Malware scanning is disabled. Valid uploads will be stored unscanned.")

    def check_database_credentials(self):
        for key in ("OAS_DB_PASSWORD", "POSTGRES_ADMIN_PASSWORD"):
            if not self[key].strip():
                raise Error(f"{key} is required. Restore its original value or run setup for a new environment.")
        if self["OAS_DB_PASSWORD"] == self["POSTGRES_ADMIN_PASSWORD"]:
            raise Error("OAS_DB_PASSWORD must differ from POSTGRES_ADMIN_PASSWORD.")

    def check_keys(self):
        private, public = self.paths()
        if not private.is_file() or not public.is_file():
            raise Error("Both JWT PEM files must exist. Restore the existing key pair or run setup for a new environment.")
        for path in (private, public):
            if any(path.is_relative_to(ROOT / folder) for folder in ("client", "server")):
                raise Error("Place JWT keys outside application build contexts.")
        if os.name != "nt" and private.stat().st_mode & 0o044 and private.parent.stat().st_mode & 0o011:
            raise Error("Restrict access to the private JWT key or its containing directory.")
        exe = openssl()
        message = "JWT keys must be a readable, matching RSA PKCS#8 private/public PEM pair of at least 2048 bits."
        if private.read_bytes().splitlines()[:1] != [b"-----BEGIN PRIVATE KEY-----"]:
            raise Error(message)
        derived = run([exe, "pkey", "-in", str(private), "-passin", "pass:", "-pubout"],
                      capture=True, error=message)
        actual = run([exe, "rsa", "-pubin", "-in", str(public), "-pubout"], capture=True, error=message)
        details = run([exe, "rsa", "-pubin", "-in", str(public), "-text", "-noout"], capture=True, error=message)
        bits = re.search(r"\((\d+) bit", details)
        if derived != actual or not bits or int(bits.group(1)) < 2048:
            raise Error(message)

    def prepare(self, persistent):
        self.check_identity()
        if self.env == "prod" and not self["OAS_ALLOWED_ORIGINS"]:
            raise Error("Set OAS_ALLOWED_ORIGINS to the public HTTPS frontend origin for Prod.")
        local = self.local.copy()
        for key in ("OAS_DB_PASSWORD", "POSTGRES_ADMIN_PASSWORD"):
            if not self[key]:
                if persistent or key in self.external:
                    raise Error(f"Restore {key}; setup cannot replace credentials for retained storage or external settings.")
                local[key] = self.values[key] = secrets.token_urlsafe(32)
        if not persistent and not self["OAS_BOOTSTRAP_PASSWORD"] and "OAS_BOOTSTRAP_PASSWORD" not in self.external:
            local["OAS_BOOTSTRAP_PASSWORD"] = self.values["OAS_BOOTSTRAP_PASSWORD"] = secrets.token_urlsafe(24)
        private, public = self.paths()
        if not private.exists() or not public.exists():
            if persistent or private.exists() or public.exists() or self["OAS_JWT_PRIVATE_KEY_FILE"]:
                raise Error("Restore the complete JWT key pair. Setup will not replace an existing or external key.")
            exe = openssl()
            private.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            with private.open("xb"):
                pass
            private.chmod(0o600)
            run([exe, "genpkey", "-quiet", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:3072",
                 "-out", str(private)], capture=True, error="RSA key generation failed.")
            with public.open("xb"):
                pass
            run([exe, "pkey", "-in", str(private), "-pubout", "-out", str(public)], capture=True)
            # Docker can read the explicit mount as UID 10001; the host directory is private.
            if self.env != "dev":
                private.chmod(0o444)
        self.check()
        if local != self.local:
            local = {"OAS_PROFILE": self.env} | local
            temporary = self.path.with_suffix(self.path.suffix + ".tmp")
            descriptor = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            with os.fdopen(descriptor, "w", encoding="utf-8") as stream:
                for key, value in local.items():
                    stream.write(f"{key}={value}\n")
            temporary.replace(self.path)

    def compose_env(self):
        # Compose gets one resolved configuration and never reads the plain root .env.
        inherited = {k: v for k, v in os.environ.items()
                     if not k.startswith(("COMPOSE_", "OAS_", "SPRING_"))}
        private, public = self.paths()
        return inherited | {k: v for k, v in self.values.items() if not (
            "BOOTSTRAP" in k or "SEED" in k or "POPULATION" in k or k.startswith(("SPRING_", "OAS_BACKUP_"))
        )} | {"OAS_JWT_PRIVATE_KEY_FILE": str(private), "OAS_JWT_PUBLIC_KEY_FILE": str(public)}
