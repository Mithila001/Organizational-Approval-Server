# Local development on Windows

Local development uses Spring Boot and Vite directly on Windows, with Docker running PostgreSQL. There is exactly one application database, **oas_dev**, shared by all seed modes. All local configuration is in the ignored root .env.dev.

## Prerequisites

- Windows PowerShell 5.1 or PowerShell 7, Git for Windows (includes OpenSSL).
- Java 25 JDK, Node.js 22.12+ and npm.
- Docker Desktop in Linux containers mode, Compose v2 supporting up --wait.

Start Docker Desktop and run from the repository root:

```powershell
.\scripts\setup.ps1
```

Setup prepares JWT keys, installs frontend dependencies, generates missing database secrets, and creates or configures the local unprivileged database role. It preserves existing database records. Review root .env.dev and keep it private. Existing runtime database credentials are migrated to root .env.dev; setup reconciles the local database role password with that file.

To skip installing frontend dependencies, run `.\scripts\setup.ps1 -SkipFrontend`. Node.js and npm are not required for this option. Run setup again without the switch before starting the frontend.

## Choose a seed

Stop the backend and disconnect database clients first. All seed modes permanently replace the same development database and then start the backend. Choose exactly one:

```powershell
.\scripts\seed-dev.ps1 -Mode Initialization
# OR (not both):
.\scripts\seed-dev.ps1 -Mode Full
```

| Seed | Result | Login |
| --- | --- | --- |
| Initialization | Super User only; organization INITIALIZING | OAS_BOOTSTRAP_USERNAME and OAS_BOOTSTRAP_PASSWORD |
| Organization | ACTIVE organization with 31 employees, eight units and six roles, plus Super User | OAS_DEV_SEED_PASSWORD |
| Configured | Organization plus six staffed workflows and seven published versions, without Letters | OAS_DEV_SEED_PASSWORD |
| Full | 60 initial Letters, two linked resubmissions, six derived Letters and operational history (68 records) | OAS_DEV_SEED_PASSWORD |
| Extended | Full plus a 100-checkpoint draft and suspension of shared Orion reviewer 026 | OAS_DEV_SEED_PASSWORD |

In Initialization mode, complete the mandatory password change and sign in again to configure and finalize the organization through the frontend. In Organization, Configured, Full and Extended modes, active fixture accounts can log in directly. Set OAS_DEV_SEED_PASSWORD=CaeDemo2026A in root .env.dev for the disposable shared fixture credential. The local development login page groups the accounts by role and offers click-to-login. See [Development](../server/docs/project/DEVELOPMENT.md) for details.

The first explicit reseed also removes the obsolete oas_dev_seed database if it exists, is owned by oas_dev, and has no connected sessions. No seed mode drops a Docker volume or touches demo/production. Existing uploaded files on disk are not deleted by database reseeding.

## Everyday startup

```powershell
.\scripts\start-backend.ps1
# In a second terminal:
.\scripts\start-frontend.ps1
```

Open http://127.0.0.1:5173, or the frontend port configured in root .env.dev. Normal startup applies pending Flyway migrations, never seeds, and preserves all existing data and passwords. Stop the native servers with Ctrl+C. The Docker volume persists when PostgreSQL stops.

If the backend reports that its port is in use, check the reported PID and confirm whether OAS is already running before stopping anything. To use a different port, change `OAS_API_PORT` in root .env.dev and restart both servers; update `OAS_API_PROXY_TARGET` too if explicitly configured. The port check is advisory: another process can claim the port during startup, in which case Spring Boot reports the conflict.

```powershell
.\scripts\check.ps1 -Frontend
# Optional: verify the full-seed Super User and ACTIVE organization
.\scripts\check.ps1 -Frontend -SeedAccounts
```

## Configuration

Use simple KEY=value lines with literal single-line values; avoid variable interpolation and escape sequences. Deployment builds expose only VITE_API_BASE_URL. The loopback Vite development server additionally embeds the disposable shared fixture credential and account roster for quick login; never put real credentials in those settings. The launchers automatically inject the appropriate Spring Boot settings; Vite reads the root .env.dev directly, and Docker Compose uses it for local PostgreSQL. There is no need to export variables from PowerShell.

The dev database name and role are fixed to oas_dev. The single committed template is .env.example. Copy it to .env.dev, .env.demo or .env.prod, and set OAS_PROFILE to match. All three use the same common names, with environment-only sections at the bottom. Setup creates .env.dev if absent and migrates known legacy development values from old root/client environment files; remove the obsolete files after reviewing them. No launcher reads the plain .env as its normal configuration. Demo and production have separate operator-managed deployment configuration.

See [Development](../server/docs/project/DEVELOPMENT.md), [Deployment](../server/docs/project/DEPLOYMENT.md) and [Troubleshooting](TROUBLESHOOTING.md).

For the expanded Ceylon Axis fixture and optional seed modes, see [Ceylon Axis local fixture](../server/docs/project/DEVELOPMENT.md#ceylon-axis-local-fixture).

### Personal default workflows in local fixtures

Full, Configured and Extended Ceylon Axis seeds explicitly assign default workflow preferences to participating fixture employees. New ordinary accounts have no default. To replace the disposable development database and recreate Full fixtures, stop the backend and run `./scripts/seed-dev.ps1 -Mode Full` from the repository root. This destroys existing `oas_dev` data; it also starts the backend after Flyway migration.
