# Installation and configuration

OAS has a local development runtime and a separate container-oriented deployment configuration. Start with local development to explore the showcase or change source code. The backend and frontend run directly on Windows while Docker hosts PostgreSQL. Container deployment requires additional operator configuration; it is not a one-command frontend/backend installation.

## Local development on Windows

### Prerequisites

- Java 25 JDK and Node.js 22.12+ with npm.
- Git for Windows (including OpenSSL).
- PowerShell 5.1 or 7.
- Docker Desktop in Linux-container mode, Compose v2 supporting `up --wait`.

Start Docker Desktop. Clone the repository and check out the intended revision (currently `feature-a` before the first release; use the published tag once available). Run commands from the repository root.

```powershell
.\scripts\setup.ps1
```

Setup creates the ignored root `.env.dev` when absent, generates missing database secrets and local JWT keys, prepares the non-superuser database role and database, and installs frontend dependencies. It preserves existing records and reconciles the role password with the environment file.

Use `-SkipFrontend` for backend-only setup. Run setup again without it before starting the frontend. Known legacy development configuration is migrated into root `.env.dev`; review and remove obsolete files yourself.

### Choose a seed

All five modes replace the same local database, `oas_dev`, and start the backend. Stop the backend and disconnect database clients first. Choose one:

```powershell
.\scripts\seed-dev.ps1 -Mode Full
# OR choose a different mode, e.g. Initialization.
```

| Mode | Result |
| --- | --- |
| Initialization | Protected account only; organization INITIALIZING |
| Organization | Active Ceylon Axis organization with 31 ordinary employees, eight units and six roles, plus Super User |
| Configured | Organization plus six staffed workflows and seven published versions, no Letters |
| Full | 60 initial Letters, two linked resubmissions, six derived Letters and operational history (68 records) |
| Extended | Full plus a 100-checkpoint draft and controlled shared-reviewer suspension |

Full is recommended for exploration. In Initialization, sign in using OAS_BOOTSTRAP_USERNAME and OAS_BOOTSTRAP_PASSWORD, change the temporary password, sign in again and finish setup. In other modes, active fixture accounts use OAS_DEV_SEED_PASSWORD (disposable default CaeDemo2026A) with no forced first-login password change. The local-only picker currently supports quick login.

A seed permanently replaces development data. It checks database ownership and refuses connected sessions; it may also remove the obsolete oas_dev_seed database if owned by the dev role and disconnected. No seed drops a Docker volume or resets demo/prod. Existing files on disk are not deleted.

### Start and check

The seed starts the backend. In another terminal:

```powershell
.\scripts\start-frontend.ps1
```

Open http://127.0.0.1:5173 (or your configured port). On subsequent starts, run the following instead of seeding:

```powershell
.\scripts\start-backend.ps1
# In a second terminal:
.\scripts\start-frontend.ps1
```

Normal startup applies pending Flyway migrations and preserves data and passwords. Stop native services with Ctrl+C in their own terminals. PostgreSQL data persists in its Docker volume.

```powershell
.\scripts\check.ps1 -Frontend
# Optional: check Full-seed protected login and active setup
.\scripts\check.ps1 -Frontend -SeedAccounts
```

Explore the [user guide](USER_GUIDE.md); see [backend development](../server/docs/project/DEVELOPMENT.md) for fixture internals.

## Environment configuration

The committed [.env.example](../.env.example) is the common template. Use literal single-line KEY=value entries. Setup creates .env.dev if absent. For explicitly managed deployments, copy the template to .env.demo or .env.prod and match OAS_PROFILE. The normal launchers do not use plain .env or a per-client environment file.

| Setting | Meaning |
| --- | --- |
| OAS_PROFILE | dev, demo or prod |
| OAS_DB_NAME / OAS_DB_USER | Database and least-privilege role; fixed to oas_dev locally |
| OAS_DB_PASSWORD / POSTGRES_ADMIN_PASSWORD | Private database credentials |
| OAS_DB_PORT | Local PostgreSQL host port (5433) |
| OAS_API_PORT / OAS_FRONTEND_PORT | Local HTTP ports (8080 / 5173) |
| OAS_BOOTSTRAP_USERNAME / OAS_BOOTSTRAP_PASSWORD | Initial protected credentials |
| OAS_DEV_SEED_PASSWORD | Disposable local fixture credential |
| OAS_SCANNER_ENABLED | Enable malware scanning |
| VITE_API_BASE_URL | Public API base embedded in the frontend |
| OAS_API_PROXY_TARGET | Optional local Vite proxy override |

Keep actual environment files, signing keys and passwords private. Deployment builds expose only the public API base; the loopback development server also includes the fixture helper. Never put secrets in VITE_ variables. For signing keys, TLS, browser origins and image settings see [deployment](../server/docs/project/DEPLOYMENT.md).

### File scanning

Local development defaults to scanning disabled. New uploads fail closed, not accepted unscanned. To test uploads:

```powershell
docker compose --env-file .env.dev --profile scanning up -d clamav
```

Set OAS_SCANNER_ENABLED=true in .env.dev, restart the intended backend and wait for readiness. Allow enough memory for ClamAV and its definitions. See [private media](../server/docs/project/MEDIA.md).

## Containerized deployment

For the loopback seeded showcase, use the root PowerShell launcher:

```powershell
.\scripts\start-demo.ps1 -Seed Full
.\scripts\start-demo.ps1
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml -f compose.demo.yaml --profile demo down
.\scripts\start-demo.ps1 -Seed Full -Reset
```

The first command initializes the demo. The second preserves records and credentials. `down` stops the project while retaining named volumes. The final command explicitly replaces the demo database. The UI defaults to `http://127.0.0.1:5174`; `.env.demo` contains the fixture password. Use the demo only on loopback. Uploads fail closed while scanning is disabled.

Use both root Compose files, a separate project name, matching environment file, distinct database/role and unique credentials and signing keys. The overlay runs the backend, PostgreSQL and production scanning; build and serve the frontend separately. Follow the [deployment guide](../server/docs/project/DEPLOYMENT.md) for provisioning, TLS and persistence. Do not run local Full seeding against deployed data. Complete deployment and scanner-backed operations still require acceptance.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| Java is missing or Maven selects another version | Set `JAVA_HOME` to the Java 25 JDK and prepend its `bin` directory to PATH for that terminal. Run `java -version` and `javac -version`. Both should report 25. |
| Docker connection fails | Start Docker Desktop in Linux containers mode. Run `docker info --format '{{.ServerVersion}}'` and expect a server version. |
| PostgreSQL connection fails | Use `docker compose --env-file .env.dev ps postgres` and expect a healthy service. Check `docker compose --env-file .env.dev logs postgres` for startup errors. The API uses port 5433 and the `oas_dev` login. Check OAS_DB_PASSWORD in root .env.dev and rerun setup. |
| A port is already in use | Run `Get-NetTCPConnection -LocalPort 5433,8080,5173 -State Listen -ErrorAction SilentlyContinue` to identify listeners. Stop the intended conflicting service through its normal controls before restarting. |
| Missing role or database | Rerun the root setup script. Keep the existing database and role if present. |
| JWT key configuration fails | Confirm OpenSSL is installed for initial generation. For overrides, supply both absolute PEM paths to a matching RSA pair. Restore a missing private key from its backup if the public key already exists. |
| Seed refuses reset | Stop the running backend and disconnect database clients from oas_dev and any obsolete oas_dev_seed. Check the reported owner. |
| Script execution is restricted | Inspect `Get-ExecutionPolicy -List`. If organizational policy permits it, unblock the reviewed script file with `Unblock-File -LiteralPath <script-path>`, or use the manual setup. |
| Frontend cannot reach the backend | Run scripts/check.ps1 -Frontend; verify root .env.dev ports and optional OAS_API_PROXY_TARGET. Restart Vite. |
| Sign-in fails | Confirm the database was seeded if using sample accounts and that both health checks pass. Use `127.0.0.1:5173` consistently to keep session cookies on the expected origin. |

For deployment-specific failures, see the [deployment guide](../server/docs/project/DEPLOYMENT.md).
