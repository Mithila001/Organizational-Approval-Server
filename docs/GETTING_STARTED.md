# OAS lifecycle and Phase 1 verification

Run commands from the repository root, where [oas.py](../oas.py) and [compose.yaml](../compose.yaml) are located. Open a terminal in that folder. The examples use Windows PowerShell. On Ubuntu, use `python3` wherever the examples say `python`.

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

## Transition from the previous Dev launcher

1. Stop the old native Spring Boot and Vite sessions with Ctrl+C in their respective terminals. Keep your current `.env.dev` and JWT files. The new CLI ignores a plain `.env`.
2. Run `docker volume ls --filter label=com.docker.compose.volume=postgres_data`. If `oas_postgres_data` exists, the CLI validates the legacy `oas` project and keeps using that volume. If both `oas_postgres_data` and `oas-dev_postgres_data` exist, it stops and reports ambiguity. Inspect which belongs to your intended data before making a migration decision. The CLI never copies, drops or silently switches these volumes. For a new installation it uses `oas-dev`.
3. Run the Dev commands below. The PostgreSQL container can be recreated to match the current Compose definition while its data volume stays attached. On existing Dev installations setup requires the original PostgreSQL administrator and application role passwords. It also recognizes the legacy `runtime/jwt-private.pem` and `runtime/jwt-public.pem` pair. Restore missing original values or paths before retrying. An existing custom password is preserved.

The steps on this page preserve databases, volumes, signing keys and existing account passwords. Initialization and population add state, and routine starts may apply pending compatible migrations. No lifecycle command drops a database or erases a volume. Run first-time UI and fixture steps on a disposable installation. If your Dev organization is already populated, use a clean Demo for first-run UI checks, or use a separate local Docker installation on a test host to exercise fresh Dev.

## Dev database and core initialization

In terminal A, run:

```text
python oas.py setup --env dev
python oas.py validate --env dev
python oas.py start --env dev --service database
python oas.py status --env dev
python oas.py initialize --env dev
python oas.py initialize --env dev
python oas.py status --env dev
```

Setup creates missing private settings and keys for a new environment and installs client dependencies if absent. This does not populate the organization. Validate is read-only. After database startup, PostgreSQL should report healthy with both application services stopped. Core state should be incomplete before the application database exists. After initialization, the CLI reports core complete. The second initialization exercises repeatability. Both application services should still be stopped.

In terminal B, run `python oas.py start --env dev --service backend`. In terminal C, run `python oas.py start --env dev --service frontend`. Leave both terminals open. In A, run:

```text
python oas.py status --env dev
curl.exe --fail http://127.0.0.1:5173/api/v1/health
```

On Ubuntu use `curl` instead of `curl.exe`. Look for an UP health response. Open **http://127.0.0.1:5173**. On a fresh core-only environment, enter the protected username (default `system`) and temporary password from `.env.dev` or the provisioned secret source. Complete the mandatory password change, sign in with the new password and confirm the organization setup screen is open. Leave setup untouched if you plan to populate next. The pending setup screen is expected after core initialization.

## Basic and Full population

Stop the backend with Ctrl+C in terminal B. Keep the database running. In A:

```text
python oas.py populate --env dev --scenario Demo-CeylonAxisEngineering-Basic
```

Enter the protected account's **current** password at the prompt. For automation, inject `OAS_POPULATION_ADMIN_PASSWORD` through the private runtime environment or a mounted file. If the protected account still has its temporary bootstrap password, population changes it to the fixture password through the authenticated password change service. If you already completed the password change in the previous step, keep using the new protected password.

Start the backend again in B. Reload the frontend and sign in. Confirm there are 31 ordinary employees and one protected identity, eight units, six ordinary roles, and no workflows or Letters. Sign in as `dilinif` using the Dev fixture password at `OAS_DEV_SEED_PASSWORD` (default `CaeDemo2026A`). Keep these fixture accounts on local, disposable installations.

Stop B again, then run from A:

```text
python oas.py populate --env dev --scenario Demo-CeylonAxisEngineering-Full
python oas.py populate --env dev --scenario Demo-CeylonAxisEngineering-Full
```

Both should complete. Repeat Full with the current protected password. Start the backend again in B. With `dilinif`, inspect published workflows and staffing. Expect six workflows and seven published versions, including Orion V2. Sign in as `maliths` and view the work queue and Letters. The full baseline includes 68 Letters across all accounts, including two resubmissions and six derived Letters. Ordinary accounts see only their authorized records. The [user guide](USER_GUIDE.md) provides example workflows to inspect.

With a matching Basic fixture, Full can continue while the workflow and Letter tables are still empty. A real or unrelated organization, changed input or incompatible existing workflow data should cause a refusal. Do not finalize the organization by hand before testing population. For a refused run, inspect the one-shot error, restore the verified fixture/configuration if necessary, and rerun the same explicit command. Existing records are retained.

## Stop and restart Dev

To check persistence, make a recognizable authorized change in the populated environment, such as changing an ordinary user's own password. Stop terminals B and C with Ctrl+C. In A:

```text
python oas.py stop --env dev --service database
python oas.py status --env dev
python oas.py start --env dev --service database
```

With the database stopped, status should report core state unknown. Start the backend again in B and frontend in C using the prior commands. Sign in with the changed password to confirm it persisted. Stop the native services in their own terminals again when finished. The CLI refuses to kill an occupied port or take over a manually started native service.

## Demo and Prod

On a clean Demo, run these commands in A:

```text
python oas.py setup --env demo
python oas.py validate --env demo
python oas.py start --env demo --service database
python oas.py initialize --env demo
python oas.py start --env demo
python oas.py status --env demo
```

The first initialization may build the backend image, and the first start may build the frontend image. Open **http://127.0.0.1:5174**. Sign in as the protected user with its temporary password. It should require a password change and then show initial organization setup, even without population. Dev records should be absent. Refresh an internal page and check that the browser serves the React app through Nginx. For a Full Demo, leave organization setup untouched, stop the backend, explicitly populate and start normally:

```text
python oas.py stop --env demo --service backend
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Full
python oas.py start --env demo
python oas.py restart --env demo
python oas.py status --env demo
python oas.py stop --env demo
```

Confirm the workflows and authorized work queue are preserved after the deployment restart. Browser sign-in uses the current protected password or the disposable fixture password for an employee. Use `OAS_DEMO_SEED_PASSWORD` (default `CaeDemo2026A`). The deployed frontend should show the standard login screen and no fixture picker.

For Prod, configure HTTPS and distinct private settings, then follow [Production setup and update](../server/docs/project/DEPLOYMENT.md#production-setup-and-update). That section includes exact build and start commands, and a scanner-disabled test option for a disposable verification deployment.

## Verify explicitly disabled scanning

In a disposable **populated** Dev or Demo, leave scanning disabled and confirm `python oas.py status --env demo --service scanner` reports disabled (use `--env dev` for Dev). Sign in as an ordinary account. In the profile UI, upload a small, known-good JPEG or PNG. The photo should appear and persist after reload. Try a text file renamed to `invalid.png`. The upload should be rejected and the prior photo should remain. In a workflow where the account can create a draft, attach a small valid PNG and verify the attachment is visible to the draft editor. An unauthenticated session should be unable to open the private attachment. Check the backend logs for the startup warning about unscanned uploads.

This checks the intentional disabled state. For the separate enabled-state check, follow [scanner configuration](../server/docs/project/DEPLOYMENT.md#scanner) when ready to run ClamAV acceptance.

## Configuration resolution

For operational settings, explicit process environment variables override files named for the setting in `OAS_CONFIG_DIR`. These mounted files override the selected private `.env.dev`, `.env.demo` or `.env.prod`, followed by the CLI defaults. Blank explicit values override lower sources. Use literal `KEY=value` lines, without quoting or interpolation, in local files. Use one value per mounted file, with an optional final newline. The CLI ignores the plain root `.env`. A complete external configuration needs no local environment file. [Environment template](../.env.example)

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

The [operational maintenance guide](../server/docs/project/MAINTENANCE.md) covers snapshots, restores, the three explicit reset scopes, and the Phase 2 acceptance procedure. All destructive operations require explicit environment confirmation.

## Command reference and troubleshooting

Every command requires `--env dev|demo|prod`. Run `python oas.py <command> --help` for argument details.

| Command | Expected result and dependencies |
| --- | --- |
| `setup` | Prepares credentials, keys and Dev npm prerequisites. Needs Docker and OpenSSL. Leaves the database and services untouched. |
| `validate` | Checks configuration, ownership, ports and available dependencies. Starts nothing and generates no credentials. |
| `initialize` | Requires healthy PostgreSQL and a stopped backend. Provisions a missing DB/login, runs Flyway and mandatory bootstrap as a bounded one-shot, then exits. |
| `populate --scenario <name>` | Requires core state, stopped backend and current protected credentials. Accepts the exact Basic and Full Ceylon Axis scenario names above, in Dev/Demo only. |
| `build` | Builds deployment images in Demo/Prod. Use `--service backend` or `--service frontend` for one image and `--refresh` for an intentional base-image and dependency refresh. [Build commands](../server/docs/project/DEPLOYMENT.md#build-one-or-both-images) |
| `start`, `stop`, `restart` | Start/stop persistent services. Demo/Prod accept an optional `--service database\|backend\|frontend\|scanner`. Dev requires a service selection. Native Dev services run in the foreground, so use Ctrl+C before starting or restarting them in their terminals. |
| `status` | Reports environment configuration, core state and service readiness. With an unavailable database, core status is unknown. `--service` narrows the service list. |

- **Port occupied**. Identify what uses the port. Windows example `Get-NetTCPConnection -LocalPort 5173 -State Listen`. Ubuntu example `ss -ltnp 'sport = :5173'`. Stop your own conflicting service or set a different port and restart OAS. Update the browser URL and exact allowed origin if it was explicitly set.
- **Database unavailable or authentication rejected**. Check Docker access and `python oas.py status --env dev --service database` for the intended environment. Start the database separately. Restore the original passwords for retained storage. For an interrupted first initialization, retry after closing SQL clients. Inspect PostgreSQL logs with `docker logs <container-name>` after identifying the container in `docker ps -a`. Keep logs and credentials private.
- **JWT key error**. Verify both paths and access from the host, and from the backend container for deployments. Restore the original matching key pair before using a replacement. [Deployment keys and rotation](../server/docs/project/DEPLOYMENT.md#configuration-and-keys)
- **Proxy responds 502 or API not ready**. Check the CLI status and backend logs. In Dev, check the Vite proxy target and backend terminal. For Demo/Prod, use the frontend origin. If a backend image has changed, use `restart` to recreate its container.
- **Production rejects configuration**. Set the exact HTTPS frontend origin before setup. See the deployment guide for reverse proxy and secure cookies. Keep logs private and avoid sharing output from commands that render complete environment variables.

The focused Java checks can be run from `server/` using `.mvnw.cmd -Dtest=InitializationRequestGuardTest,FoundationTest,WorkflowGraphTest test` on Windows or `sh ./mvnw -Dtest=InitializationRequestGuardTest,FoundationTest,WorkflowGraphTest test` on Ubuntu. For deferred integration tests and full builds, see [backend verification](../server/docs/project/VERIFICATION.md) and [client verification](../client/README.md#verification).
