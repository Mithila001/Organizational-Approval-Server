"""Validate the authenticated runtime contract in an owned, disposable environment.

Requires Java 25, Python 3.10+ and Docker with postgres:18.4 already available.
Run after Maven package/verify. The default compares; --refresh validates then replaces
the generated export. --postgres-bin is an optional installed PostgreSQL binary directory
for environments without Docker; it always initializes a NEW temporary database.
No connection to an existing database or the project's local credentials is accepted.
"""

import argparse
from contextlib import contextmanager
import difflib
import http.cookiejar
import json
import os
import re
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

SERVER = Path(__file__).resolve().parents[1]
EXPORT = SERVER.parent / "docs/api/openapi.json"
IMAGE = "postgres:18.4"


class CheckFailure(RuntimeError):
    pass


def command(args, *, env=None, stdin=None, timeout=45):
    result = subprocess.run(
        [str(arg) for arg in args], input=stdin, text=True, capture_output=True,
        env=env, timeout=timeout, check=False,
    )
    if result.returncode:
        # Commands can carry fixture secrets in stdin; never echo arguments or output.
        raise CheckFailure(f"{Path(str(args[0])).name} failed (exit {result.returncode}).")
    return result.stdout.strip()


def private_environment():
    allowed = {
        "PATH", "JAVA_HOME", "HOME", "USERPROFILE", "SYSTEMROOT", "WINDIR", "TEMP", "TMP",
        "LANG", "LC_ALL", "LOCALAPPDATA", "APPDATA", "DOCKER_HOST", "DOCKER_CONTEXT",
        "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH", "DOCKER_CONFIG",
    }
    return {key: value for key, value in os.environ.items() if key.upper() in allowed}


def free_port():
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        return listener.getsockname()[1]


def published_port(container, env):
    deadline = time.monotonic() + 15
    while True:
        address = command(["docker", "port", container, "5432/tcp"], env=env, timeout=5)
        if address:
            match = re.fullmatch(r"127\.0\.0\.1:(\d{1,5})", address)
            if not match or not 1 <= int(match.group(1)) <= 65535:
                raise CheckFailure("Disposable PostgreSQL has an invalid loopback port binding.")
            return int(match.group(1))
        if time.monotonic() >= deadline:
            raise CheckFailure("Disposable PostgreSQL did not receive a loopback port within 15 seconds.")
        time.sleep(0.25)


@contextmanager
def isolated_postgres(root, binaries):
    password = secrets.token_hex(24)
    env = private_environment()
    started = False
    container = "oas-openapi-" + secrets.token_hex(8)
    try:
        if binaries:
            binaries = binaries.resolve()
            suffix = ".exe" if os.name == "nt" else ""
            binary = lambda name: binaries / (name + suffix)
            for name in ("initdb", "pg_ctl", "psql"):
                if not binary(name).is_file():
                    raise CheckFailure(f"Missing PostgreSQL executable: {name}")
            data = root / "database"
            port = free_port()
            command([binary("initdb"), "-D", data, "-A", "trust", "-U", "postgres", "--no-locale", "-E", "UTF8"], env=env)
            # Unix socket paths are disabled; only an ephemeral loopback port is opened.
            options = f"-h 127.0.0.1 -p {port}"
            if os.name != "nt":
                options += " -c unix_socket_directories=''"
            command([binary("pg_ctl"), "-D", data, "-l", root / "postgres.log", "-w", "-t", "30",
                     "-o", options, "start"], env=env)
            started = True
            sql_command = [binary("psql"), "-X", "-h", "127.0.0.1", "-p", str(port),
                           "-U", "postgres", "-d", "postgres", "-v", "ON_ERROR_STOP=1"]
        else:
            command(["docker", "info", "--format", "{{.ServerVersion}}"], env=env, timeout=15)
            try:
                command(["docker", "image", "inspect", IMAGE], env=env, timeout=15)
            except CheckFailure as error:
                raise CheckFailure(f"Docker image {IMAGE} is missing. Pull it explicitly once; this helper does not download images.") from error
            secret_file = root / "postgres.env"
            secret_file.write_text(f"POSTGRES_PASSWORD={password}\n", encoding="utf-8")
            secret_file.chmod(0o600)
            command(["docker", "run", "--detach", "--rm", "--pull", "never", "--name", container,
                     "--memory", "384m", "--publish", "127.0.0.1::5432", "--env-file", secret_file, IMAGE], env=env)
            started = True
            port = published_port(container, env)
            sql_command = ["docker", "exec", "-i", container, "psql", "-X", "-U", "postgres",
                           "-d", "postgres", "-v", "ON_ERROR_STOP=1"]
        deadline = time.monotonic() + 45
        while True:
            try:
                command(sql_command, env=env, stdin="SELECT 1;\n", timeout=5)
                break
            except (CheckFailure, subprocess.TimeoutExpired):
                if time.monotonic() >= deadline:
                    raise CheckFailure("Disposable PostgreSQL did not become ready.")
                time.sleep(0.5)
        command(sql_command, env=env, stdin=(
            f"CREATE ROLE oas_export LOGIN PASSWORD '{password}';\n"
            "CREATE DATABASE oas_export OWNER oas_export;\n"
        ))
        yield port, password
    finally:
        if started:
            try:
                if binaries:
                    command([binary("pg_ctl"), "-D", data, "-m", "fast", "-w", "-t", "15", "stop"], env=env, timeout=20)
                else:
                    command(["docker", "rm", "--force", container], env=env, timeout=20)
            except (CheckFailure, subprocess.TimeoutExpired):
                raise CheckFailure("Disposable database cleanup failed; inspect only the oas-openapi fixture named by docker ps.")


def java_executable():
    suffix = ".exe" if os.name == "nt" else ""
    configured = os.environ.get("JAVA_HOME")
    candidate = Path(configured) / "bin" / ("java" + suffix) if configured else None
    found = str(candidate) if candidate and candidate.is_file() else shutil.which("java")
    if not found:
        raise CheckFailure("Java 25 is required; set JAVA_HOME or PATH.")
    return found


def generate_keys(java, root, env):
    source = root / "GenerateKeys.java"
    source.write_text('''
import java.nio.file.*;
import java.security.*;
import java.util.Base64;
class GenerateKeys {
  static void write(Path root, String file, String type, byte[] bytes) throws Exception {
    Files.writeString(root.resolve(file), "-----BEGIN " + type + "-----\\n"
      + Base64.getMimeEncoder(64, new byte[] {10}).encodeToString(bytes)
      + "\\n-----END " + type + "-----\\n");
  }
  public static void main(String[] args) throws Exception {
    var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
    var pair = generator.generateKeyPair(); var root = Path.of(args[0]);
    write(root, "private.pem", "PRIVATE KEY", pair.getPrivate().getEncoded());
    write(root, "public.pem", "PUBLIC KEY", pair.getPublic().getEncoded());
  }
}
''', encoding="utf-8")
    command([java, source, root], env=env)
    (root / "private.pem").chmod(0o600)


class Client:
    def __init__(self, port):
        self.base = f"http://127.0.0.1:{port}"
        self.cookies = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({}), urllib.request.HTTPCookieProcessor(self.cookies))

    def request(self, method, path, body=None, token=None, csrf=None):
        headers = {"Accept": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        if csrf:
            headers["X-XSRF-TOKEN"] = csrf
        data = None
        if body is not None:
            data = json.dumps(body).encode("utf-8")
            headers["Content-Type"] = "application/json"
        request = urllib.request.Request(self.base + path, data=data, method=method, headers=headers)
        try:
            response = self.opener.open(request, timeout=20)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            raw = response.read(8 * 1024 * 1024 + 1)
            if len(raw) > 8 * 1024 * 1024:
                raise CheckFailure("HTTP response exceeded the fixture's bounded response size.")
            return response.status, response.headers, json.loads(raw) if raw else None

    def expect(self, status, method, path, body=None, token=None, csrf=None, code=None):
        actual, headers, result = self.request(method, path, body, token, csrf)
        if actual != status:
            code = result.get("code") if isinstance(result, dict) else None
            raise CheckFailure(
                f"{method} {path.split('?')[0]}: expected HTTP {status}, received {actual} (code={code}).")
        if code and (not isinstance(result, dict)
                     or not headers.get("Content-Type", "").startswith("application/problem+json")
                     or result.get("status") != status or result.get("code") != code
                     or not result.get("requestId")
                     or result.get("requestId") != headers.get("X-Request-Id")
                     or result.get("instance") != "urn:uuid:" + result.get("requestId", "")):
            raise CheckFailure(f"Invalid Problem Details for {method} {path.split('?')[0]}.")
        if status == 401 and not headers.get("WWW-Authenticate", "").startswith("Bearer"):
            raise CheckFailure(f"Missing bearer challenge for {method} {path.split('?')[0]}.")
        return result

    def login(self, password):
        csrf = self.expect(200, "GET", "/api/v1/auth/csrf")["token"]
        result = self.expect(200, "POST", "/api/v1/auth/login",
                             {"username": "openapioperator", "password": password}, csrf=csrf)
        if "refreshToken" in result or not any(cookie.name == "oas_refresh" for cookie in self.cookies):
            raise CheckFailure("Login did not use the documented refresh-cookie contract.")
        return result["accessToken"]


@contextmanager
def application(root, db_port, db_password):
    jars = [path for path in (SERVER / "target").glob("server-*.jar") if not path.name.endswith(".original")]
    if len(jars) != 1:
        raise CheckFailure("Build exactly one server JAR with Maven package/verify before this check.")
    java = java_executable()
    env = private_environment()
    generate_keys(java, root, env)
    port = free_port()
    bootstrap, changed = secrets.token_hex(24), secrets.token_hex(24)
    env.update({
        "SPRING_PROFILES_ACTIVE": "dev",
        "SPRING_DATASOURCE_URL": f"jdbc:postgresql://127.0.0.1:{db_port}/oas_export",
        "SPRING_DATASOURCE_USERNAME": "oas_export", "SPRING_DATASOURCE_PASSWORD": db_password,
        "OAS_SCANNER_ENABLED": "false", "OAS_MEDIA_ROOT": str(root / "media"),
        "OAS_LOG_ROOT": str(root / "logs"), "OAS_JWT_ENABLED": "true",
        "OAS_JWT_ISSUER": "oas-openapi-fixture", "OAS_JWT_AUDIENCE": "oas-openapi-fixture",
        "OAS_JWT_PRIVATE_KEY": str(root / "private.pem"), "OAS_JWT_PUBLIC_KEY": str(root / "public.pem"),
        "OAS_BOOTSTRAP_ENABLED": "true", "OAS_BOOTSTRAP_USERNAME": "openapioperator",
        "OAS_BOOTSTRAP_DISPLAY_NAME": "Isolated OpenAPI operator", "OAS_BOOTSTRAP_PASSWORD": bootstrap,
    })
    with (root / "server.log").open("wb") as log:
        process = subprocess.Popen([java, "-jar", str(jars[0]), "--server.address=127.0.0.1",
                                    f"--server.port={port}"], env=env, stdout=log, stderr=subprocess.STDOUT)
        try:
            client = Client(port)
            deadline = time.monotonic() + 90
            while True:
                if process.poll() is not None:
                    raise CheckFailure("Isolated application exited before readiness.")
                try:
                    if client.request("GET", "/api/v1/health")[0] == 200:
                        break
                except (OSError, ValueError):
                    pass
                if time.monotonic() >= deadline:
                    raise CheckFailure("Isolated application did not become ready within 90 seconds.")
                time.sleep(0.5)
            yield client, bootstrap, changed
        finally:
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)


def runtime_contract(client, bootstrap, changed):
    client.expect(401, "GET", "/v3/api-docs", code="AUTH_REQUIRED")
    client.expect(401, "GET", "/api/v1/auth/me", token="invalid-jwt", code="AUTH_REQUIRED")
    client.expect(403, "POST", "/api/v1/auth/logout", code="FORBIDDEN")
    token = client.login(bootstrap)
    client.expect(403, "GET", "/v3/api-docs", token=token, code="PASSWORD_CHANGE_REQUIRED")
    client.expect(204, "POST", "/api/v1/auth/change-password",
                  {"currentPassword": bootstrap, "newPassword": changed}, token=token)
    client.expect(401, "GET", "/api/v1/auth/me", token=token, code="AUTH_REQUIRED")
    token = client.login(changed)
    invalid = client.expect(400, "GET", "/api/v1/users?search=" + "x" * 251, token=token, code="INVALID_REQUEST")
    if not any(issue.get("field") == "search" for issue in invalid.get("errors", [])):
        raise CheckFailure("The list validation response did not identify the search field.")
    client.expect(409, "GET", "/api/v1/users/00000000-0000-0000-0000-000000000001",
                  token=token, code="SETUP_INCOMPLETE")
    client.expect(200, "GET", "/api/v1/system/setup/readiness", token=token)
    client.expect(200, "GET", "/api/v1/system/overview", token=token)
    return client.expect(200, "GET", "/v3/api-docs", token=token)


def normalized(document):
    document = dict(document)
    document.pop("servers", None)
    return json.dumps(document, sort_keys=True, indent=2, ensure_ascii=False) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--refresh", action="store_true", help="validate and replace the generated export")
    parser.add_argument("--postgres-bin", type=Path, help="installed PostgreSQL bin directory; a new temporary cluster is always created")
    parser.add_argument("--runtime-output", type=Path, default=SERVER / "target/openapi-runtime.json")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="oas-openapi-", dir=SERVER / "target") as directory:
        root = Path(directory).resolve()
        root.chmod(0o700)
        try:
            with isolated_postgres(root, args.postgres_bin) as (port, password):
                with application(root, port, password) as (client, bootstrap, changed):
                    document = runtime_contract(client, bootstrap, changed)
            runtime = root / "openapi.json"
            runtime.write_text(normalized(document), encoding="utf-8", newline="\n")
            subprocess.run([sys.executable, str(SERVER / "scripts/verify_routes.py"), str(runtime)], check=True)
            args.runtime_output.parent.mkdir(parents=True, exist_ok=True)
            args.runtime_output.write_text(runtime.read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
            if args.refresh:
                replacement = EXPORT.with_suffix(".json.tmp")
                replacement.write_text(runtime.read_text(encoding="utf-8"), encoding="utf-8", newline="\n")
                replacement.replace(EXPORT)
                print("Validated runtime security/contracts and refreshed docs/api/openapi.json.")
            else:
                expected = normalized(json.loads(EXPORT.read_text(encoding="utf-8")))
                actual = runtime.read_text(encoding="utf-8")
                if expected != actual:
                    diff = list(difflib.unified_diff(expected.splitlines(), actual.splitlines(),
                                                   fromfile="committed", tofile="runtime", lineterm=""))
                    print("\n".join(diff[:100]), file=sys.stderr)
                    raise CheckFailure("Runtime OpenAPI differs; review target/openapi-runtime.json and run --refresh only for the intended contract.")
                print("Validated runtime security/contracts; committed OpenAPI matches.")
        except (CheckFailure, OSError, ValueError, subprocess.SubprocessError) as error:
            if (root / "server.log").exists():
                diagnostics = SERVER / "target/openapi-private"
                diagnostics.mkdir(parents=True, exist_ok=True, mode=0o700)
                shutil.copyfile(root / "server.log", diagnostics / "server.log")
                (diagnostics / "server.log").chmod(0o600)
                print("Private startup log: target/openapi-private/server.log (do not commit).", file=sys.stderr)
            print(f"OpenAPI check failed: {error}", file=sys.stderr)
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
