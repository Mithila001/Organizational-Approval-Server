# Local development on Windows

Local development uses Spring Boot and Vite directly on Windows, with Docker running PostgreSQL. There is exactly one application database, **oas_dev**, shared by both initialization levels. All local configuration is in the ignored root .env.

## Prerequisites

- Windows PowerShell 5.1 or PowerShell 7, Git for Windows (includes OpenSSL).
- Java 25 JDK, Node.js 22.12+ and npm.
- Docker Desktop in Linux containers mode, Compose v2 supporting up --wait.

Start Docker Desktop and run from the repository root:

```powershell
.\scripts\setup.ps1
```

Setup prepares JWT keys, installs frontend dependencies, generates missing database secrets, and creates or configures the local unprivileged database role. It preserves existing database records. Review root .env and keep it private. Existing runtime database credentials are migrated to root .env; setup reconciles the local database role password with that file.

## Choose a seed

Stop the backend and disconnect database clients first. Both commands permanently replace the same development database and then start the backend. Choose exactly one:

```powershell
.\scripts\seed-dev.ps1 -Mode Initialization
# OR (not both):
.\scripts\seed-dev.ps1 -Mode Full
```

| Seed | Result | Login |
| --- | --- | --- |
| Initialization | Super User only; organization INITIALIZING | OAS_DEV_SUPER_USER_USERNAME and OAS_DEV_INITIAL_PASSWORD |
| Full | ACTIVE organization, units, roles, eight accounts | OAS_DEV_SEED_PASSWORD for every fixture account |

In Initialization mode, complete the mandatory password change and sign in again to configure and finalize the organization through the frontend. In Full mode the accounts can log in directly. See [Development](../server/docs/project/DEVELOPMENT.md) for the roster.

The first explicit reseed also removes the obsolete oas_dev_seed database if it exists, is owned by oas_dev, and has no connected sessions. Neither seed drops a Docker volume or touches demo/production. Existing uploaded files on disk are not deleted by database reseeding.

## Everyday startup

```powershell
.\scripts\start-backend.ps1
# In a second terminal:
.\scripts\start-frontend.ps1
```

Open http://127.0.0.1:5173, or the frontend port configured in root .env. Normal startup applies pending Flyway migrations, never seeds, and preserves all existing data and passwords. Stop the native servers with Ctrl+C. The Docker volume persists when PostgreSQL stops.

```powershell
.\scripts\check.ps1 -Frontend
# Optional: verify the full-seed Super User and ACTIVE organization
.\scripts\check.ps1 -Frontend -SeedAccounts
```

## Configuration

Use simple KEY=value lines with literal single-line values; avoid variable interpolation and escape sequences. Do not expose secrets through VITE_ variables. The launchers automatically inject the appropriate Spring Boot settings; Vite reads the root .env directly, and Docker Compose uses it for local PostgreSQL. There is no need to export variables from PowerShell.

The dev database name and role are fixed to oas_dev. The old client/.env is ignored by Vite; setup migrates recognized settings when missing from root, and you can delete the old file after reviewing it. Demo and production retain their separate operator-managed deployment configuration.

See [Development](../server/docs/project/DEVELOPMENT.md), [Deployment](../server/docs/project/DEPLOYMENT.md) and [Troubleshooting](TROUBLESHOOTING.md).
