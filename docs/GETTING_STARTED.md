# Getting started

OAS provides a lifecycle CLI for preparing and running isolated environments. Run commands from the repository root, where [oas.py](../oas.py) and [compose.yaml](../compose.yaml) live. Examples use `python` on Windows; use `python3` on Ubuntu.

## Choose an environment

| Environment | Use | Runtime |
| --- | --- | --- |
| Dev | Local application development | PostgreSQL in Docker; backend and frontend run on the host. |
| Demo | A disposable showcase or evaluation | Database, backend and frontend in containers; optional sample organization. |
| Prod | An operator-managed deployment | Containerized services, HTTPS and private configuration; no demo population. |

Setup prepares configuration and keys. Start the database and initialize the core before starting the application. Core initialization applies migrations and establishes the protected administrator; it does not create a sample organization. The administrator can complete organization setup in the application, or an operator can explicitly populate Basic or Full Ceylon Axis data in a disposable Dev or Demo environment. Population is unavailable in Prod.

## Prerequisites

- **Windows**. Install Python 3.10+, Docker Desktop in Linux-container mode, and Git for Windows with OpenSSL. Start Docker Desktop. For Dev, install a Java 25 JDK and Node.js 22.12+ with npm, and set `JAVA_HOME` to the JDK directory if Java 25 is not already first on PATH.
- **Ubuntu**. Install Python 3.10+, OpenSSL, Docker Engine with the Compose v2 plugin, and Git. Use a terminal account authorized to access the local Docker daemon. For Dev, install a Java 25 JDK and Node.js 22.12+ with npm. The CLI runs the repository's Maven Wrapper through `sh`.
- Compose 2.24.4+ and BuildKit are required for deployment builds. Demo and Prod use Java and Node inside the image builds. First-time setup and builds may need network access to npm, Maven Central and Docker registries.

```text
python --version
docker compose version
docker info --format '{{.ServerVersion}}'
python oas.py --help
```

For Dev, also run `java --version`, `node --version` and `npm --version` (use `npm.cmd --version` if PowerShell blocks npm's script shim). All commands should print versions or help. A daemon permission error means the terminal cannot access the selected local Docker daemon.

## Run Dev

In a terminal at the repository root:

```text
python oas.py setup --env dev
python oas.py validate --env dev
python oas.py start --env dev --service database
python oas.py initialize --env dev
```

Setup creates missing private settings and keys and installs client dependencies if absent. Validate starts nothing. Initialization needs healthy PostgreSQL and a stopped backend; it preserves an existing protected account. Before starting the backend or completing manual organization setup, choose either manual setup or [Basic or Full sample population](#optional-sample-data). For sample data, run the chosen population command now while the database is running and the backend is stopped.

Start the backend and frontend in separate terminals, leaving both open:

```text
python oas.py start --env dev --service backend
python oas.py start --env dev --service frontend
```

Open **http://127.0.0.1:5173**. For manual setup, sign in with the protected username (default `system`) and temporary password from `.env.dev` or your provisioned secret source, change it when prompted, and complete organization setup. After sample population, sign in with the current protected password or a disposable fixture employee credential; population may have changed the temporary protected password. Stop each native service with Ctrl+C in its own terminal. The CLI does not take over an occupied port or a manually started service.

## Demo and Prod

For a fresh Demo:

```text
python oas.py setup --env demo
python oas.py validate --env demo
python oas.py start --env demo --service database
python oas.py initialize --env demo
# Optional: populate Basic or Full here, before starting the backend.
python oas.py start --env demo
python oas.py status --env demo
```

After initialization choose manual setup or [sample population](#optional-sample-data); run the chosen population command before starting the backend. The first initialization or start may build images. Open **http://127.0.0.1:5174**. For manual setup, sign in with the protected bootstrap credentials and change the password. After sample population, use the current protected password or a disposable fixture employee credential. Stop or restart the deployment with `python oas.py stop --env demo` or `python oas.py restart --env demo`. For production HTTPS, configuration and image management, follow [deployment](operations/DEPLOYMENT.md#production-setup-and-update).

## Optional sample data

Basic creates the Ceylon Axis organization and employees; Full adds staffed workflows and Letter activity. Use only disposable Dev or Demo data. Leave the organization unconfigured, stop the backend and keep the database running, then choose one scenario:

```text
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Basic
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Full
```

Use `--env dev` for Dev. The commands above are alternatives: Full may also extend a matching Basic fixture while workflows and Letters are empty. The CLI requests the protected account's current password; for unattended runs, supply `OAS_POPULATION_ADMIN_PASSWORD` privately. Existing protected passwords are retained unless population consumes the temporary bootstrap password through the authenticated password change service. Fixture employee credentials are disposable; see `OAS_DEV_SEED_PASSWORD` or `OAS_DEMO_SEED_PASSWORD` in your private configuration. Restart the backend afterwards. The [backend guide](development/BACKEND.md#core-initialization-and-ceylon-axis) describes fixture constraints and the [user guide](USER_GUIDE.md) describes the sample workflows.

## Configuration resolution

For operational settings, explicit process environment variables override files named for the setting in `OAS_CONFIG_DIR`. These mounted files override the selected private `.env.dev`, `.env.demo` or `.env.prod`, followed by the CLI defaults. Blank explicit values override lower sources. Use literal `KEY=value` lines, without quoting or interpolation, in local files. Use one value per mounted file, with an optional final newline. The CLI ignores the plain root `.env`. A complete external configuration needs no local environment file. Vite uses the selected root mode file, defaults to `/api/v1`, and ignores client environment files; never expose credentials in `VITE_` variables. [Environment template](../.env.example)

| Setting | Contract |
| --- | --- |
| `OAS_PROFILE`, `OAS_DB_NAME`, `OAS_DB_USER` | Must agree with `--env`. Database and application login are `oas_dev`, `oas_demo` or `oas_prod`. |
| `OAS_DB_PASSWORD`, `POSTGRES_ADMIN_PASSWORD` | Distinct private values. Setup generates missing values only for new local storage. Reuse original credentials with existing data. |
| `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE` | Defaults are `oas-<env>` and `oas-<env>-client`. Keep each environment distinct. |
| `OAS_JWT_PRIVATE_KEY_FILE`, `OAS_JWT_PUBLIC_KEY_FILE` | Both paths are required when using external keys. Local setup defaults to `runtime/<env>/keys`. RSA PKCS#8 private and X.509 public PEM files must match and be at least 2048 bits. |
| `OAS_DB_PORT`, `OAS_API_PORT`, `OAS_FRONTEND_PORT`, `OAS_SCANNER_PORT` | Dev loopback defaults are 5433, 8080, 5173 and 3310. Demo and Prod publish only the frontend, on 5174 and 5175 respectively. |
| `OAS_ALLOWED_ORIGINS`, `OAS_DEMO_LOCAL_HTTP` | Exact comma-separated origins. The CLI defaults to the local frontend origin in Dev and Demo. Prod needs explicit HTTPS origins. Demo defaults to local HTTP for the loopback showcase. |
| `OAS_BOOTSTRAP_USERNAME`, `OAS_BOOTSTRAP_DISPLAY_NAME`, `OAS_BOOTSTRAP_PASSWORD` | Core initialization only. Defaults are `system`, `Administrator` and a generated private temporary password for a new local environment. Keep the initial password until first sign-in or population, then remove it from its private source. |
| `OAS_DEV_SEED_PASSWORD`, `OAS_DEMO_SEED_PASSWORD`, `OAS_POPULATION_ADMIN_PASSWORD` | Disposable employee password in the selected environment, and the existing protected credential for explicit unattended population. Interactive population prompts for the latter. |
| `OAS_SCANNER_ENABLED` | Boolean. Defaults off in Dev/Demo and on in Prod. |
| `OAS_MEDIA_ROOT`, `OAS_LOG_ROOT` | Optional native Dev paths, relative to `server/` or absolute. Defaults to `server/storage/media` and `server/storage/logs`. Deployments use named volumes. |
| `VITE_API_BASE_URL`, `OAS_API_PROXY_TARGET` | Optional loopback Dev overrides. Deployment bundles always use relative `/api/v1`. |
| `OAS_SERVER_IMAGE`, `OAS_FRONTEND_IMAGE`, `OAS_JDK_IMAGE`, `OAS_JRE_IMAGE`, `OAS_CLAMAV_IMAGE` | Optional deployment image or build base overrides. Defaults are in the template and Compose files. |

## Backup and recovery

Backup location, retention, scheduling, restore and reset options are described in the [maintenance configuration](operations/MAINTENANCE.md#configuration-and-ownership) and [commands](operations/MAINTENANCE.md#commands). The [operational maintenance guide](operations/MAINTENANCE.md) covers snapshots, restores, the three explicit reset scopes, and disposable recovery verification. All destructive operations require explicit environment confirmation.

## Command reference and troubleshooting

Every command requires `--env dev|demo|prod`. Run `python oas.py <command> --help` for argument details.

| Command | Expected result and dependencies |
| --- | --- |
| `setup` | Prepares credentials, keys and Dev npm prerequisites. Needs Docker and OpenSSL. Leaves the database and services untouched. |
| `validate` | Checks configuration, ownership, ports and available dependencies. Starts nothing and generates no credentials. |
| `initialize` | Requires healthy PostgreSQL and a stopped backend. Provisions a missing DB/login, runs Flyway and mandatory bootstrap as a bounded one-shot, then exits. |
| `populate --scenario <name>` | Requires core state, stopped backend and current protected credentials. Accepts the exact Basic and Full Ceylon Axis scenario names above, in Dev/Demo only. |
| `build` | Builds deployment images in Demo/Prod. Use `--service backend` or `--service frontend` for one image and `--refresh` for an intentional base-image and dependency refresh. [Build commands](operations/DEPLOYMENT.md#build-one-or-both-images) |
| `start`, `stop`, `restart` | Start/stop persistent services. Demo/Prod accept an optional `--service database\|backend\|frontend\|scanner`. Dev requires a service selection. Native Dev services run in the foreground, so use Ctrl+C before starting or restarting them in their terminals. |
| `status` | Reports environment configuration, core state and service readiness. With an unavailable database, core status is unknown. `--service` narrows the service list. |

- **Port occupied**. Identify what uses the port. Windows example `Get-NetTCPConnection -LocalPort 5173 -State Listen`. Ubuntu example `ss -ltnp 'sport = :5173'`. Stop your own conflicting service or set a different port and restart OAS. Update the browser URL and exact allowed origin if it was explicitly set.
- **Database unavailable or authentication rejected**. Check Docker access and `python oas.py status --env dev --service database` for the intended environment. Start the database separately. Restore the original passwords for retained storage. For an interrupted first initialization, retry after closing SQL clients. Inspect PostgreSQL logs with `docker logs <container-name>` after identifying the container in `docker ps -a`. Keep logs and credentials private.
- **JWT key error**. Verify both paths and access from the host, and from the backend container for deployments. Restore the original matching key pair before using a replacement. [Deployment keys and rotation](operations/DEPLOYMENT.md#configuration-and-keys)
- **Proxy responds 502 or API not ready**. Check the CLI status and backend logs. In Dev, check the Vite proxy target and backend terminal. For Demo/Prod, use the frontend origin. If a backend image has changed, use `restart` to recreate its container.
- **Production rejects configuration**. Set the exact HTTPS frontend origin before setup. See the deployment guide for reverse proxy and secure cookies. Keep logs private and avoid sharing output from commands that render complete environment variables.

For application checks and acceptance procedures, see [verification](verification/VERIFICATION.md).

## Transition from the previous Dev launcher

1. Stop the old native Spring Boot and Vite sessions with Ctrl+C in their respective terminals. Keep your current `.env.dev` and JWT files. The new CLI ignores a plain `.env`.
2. Run `docker volume ls --filter label=com.docker.compose.volume=postgres_data`. If `oas_postgres_data` exists, the CLI validates the legacy `oas` project and keeps using that volume. If both `oas_postgres_data` and `oas-dev_postgres_data` exist, it stops and reports ambiguity. Inspect which belongs to your intended data before making a migration decision. The CLI never copies, drops or silently switches these volumes. For a new installation it uses `oas-dev`.
3. Run the [Dev setup commands](#run-dev). The PostgreSQL container can be recreated to match the current Compose definition while its data volume stays attached. On existing Dev installations setup requires the original PostgreSQL administrator and application role passwords. It also recognizes the legacy `runtime/jwt-private.pem` and `runtime/jwt-public.pem` pair. Restore missing original values or paths before retrying. An existing custom password is preserved.

The steps on this page preserve databases, volumes, signing keys and existing account passwords. Initialization and population add state, and routine starts may apply pending compatible migrations. The routine setup, initialization and start commands do not drop databases or erase volumes; explicit operational resets can do so. Run first-time UI and fixture steps on a disposable installation. If your Dev organization is already populated, use a clean Demo for first-run UI checks, or use a separate local Docker installation on a test host to exercise fresh Dev.
