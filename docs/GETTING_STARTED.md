# Getting started on Windows

Local development runs Spring Boot and Vite directly on Windows. Docker supplies PostgreSQL on port 5433. First-time setup provisions the database and JWT keys. Spring Boot applies Flyway migrations on startup, and the optional seed creates a working sample organization.

## Prerequisites

- Windows PowerShell 5.1 or PowerShell 7, and Git for Windows.
- A Java 25 JDK. Set `JAVA_HOME` to the JDK directory if another Java version appears on PATH.
- Node.js 22.12 or later with npm.
- Docker Desktop in Linux containers mode, with Compose v2 supporting `up --wait`.
- OpenSSL on PATH or from the default Git for Windows installation. The backend launcher can also reuse a matching RSA PEM pair via the absolute paths `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY`.

Allow disk space and network access for the PostgreSQL image, npm packages and first-run Maven downloads. The local Compose workflow starts PostgreSQL alone. ClamAV requires additional memory and signature storage and is left stopped. Use trusted sample files with the local format-only upload checks.

From a PowerShell terminal, verify the tools. Expect Java and javac 25, the installed Node and npm versions, the Compose version and a Docker server version.

```powershell
# If needed, point this terminal at your actual Java 25 JDK.
# $env:JAVA_HOME = 'C:\Path\To\jdk-25'
# $env:Path = "$env:JAVA_HOME\bin;$env:Path"
git --version
java -version
javac -version
node --version
npm.cmd --version
docker compose version
docker info --format '{{.ServerVersion}}'
```

## First startup

From your projects folder, run the following after starting Docker Desktop. Expect PostgreSQL readiness, a successful local database login and npm installation output. Setup keeps existing local configuration and reuses keys. It generates missing credentials or prompts privately when it needs the existing application password.

```powershell
git clone https://github.com/Mithila001/Organizational-Approval-Server.git
cd Organizational-Approval-Server
.\scripts\setup.ps1
```

Run the backend from the repository root. Use `-Seed` for the first startup on an empty application database when you want sample accounts. Expect Flyway to apply any pending migrations before readiness. For an existing database, omit `-Seed` and use its existing accounts. For unseeded initial identity setup, see [bootstrap](../server/docs/api/AUTHENTICATION.md).

```powershell
.\scripts\start-backend.ps1 -Seed
```

From the repository root in a second terminal, start Vite. Expect it to listen on port 5173 and proxy `/api/v1` to port 8080.

```powershell
.\scripts\start-frontend.ps1
```

Open http://127.0.0.1:5173. The API base is http://127.0.0.1:8080/api/v1. With both servers running, run the following from the root. Expect two `UP` lines. The optional second command signs in and out as the seeded accounts and checks the sample workflow.

```powershell
.\scripts\check.ps1
# Optional, only with sample accounts:
.\scripts\check.ps1 -SeedAccounts
```

## Normal startup and shutdown

Start Docker Desktop. From the root in separate terminals, run `.\scripts\start-backend.ps1` and `.\scripts\start-frontend.ps1`. The backend helper starts the existing PostgreSQL service and uses the saved password or a password supplied in the current shell. Stop the two native servers with Ctrl+C. From the root, `docker compose stop postgres` stops the database and retains its volume.

## Manual setup

Use this path if the root helpers are unavailable. Work from the repository root unless instructed otherwise.

1. Copy `.env.example` to `.env` if missing, and set `POSTGRES_ADMIN_PASSWORD` to a strong local password in that file. Keep existing settings. Copy `client/.env.example` to `client/.env` if missing. Keep real API mode for the connected UI.
2. With Docker running, start PostgreSQL using `docker compose up -d --wait postgres`. Expect a healthy service. Enter its administrative shell using `docker compose exec postgres psql -U postgres -d postgres`. In psql, use `\du` and `\l` to check for the local role and database. Run only the missing creation steps. For a new role, use `\password` to enter its password privately.

   ```sql
   CREATE ROLE oas_dev LOGIN;
   \password oas_dev
   CREATE DATABASE oas_dev OWNER oas_dev;
   \q
   ```

3. From the root, run `docker compose exec postgres psql -h 127.0.0.1 -U oas_dev -d oas_dev -W -c "SELECT current_user, current_database();"`. Enter the local role password and expect both names to be `oas_dev`.
4. In the backend terminal at the root, enter the verified password and call the existing launcher. It generates or reuses the local signing pair under `runtime/`, configures native development and runs the migrations. Add `-Seed` only for a first sample run on an empty development database.

   ```powershell
   $secret = Read-Host 'Local oas_dev database password' -AsSecureString
   $env:SPRING_DATASOURCE_PASSWORD = [Net.NetworkCredential]::new('', $secret).Password
   Remove-Variable secret
   .\server\scripts\dev.ps1
   ```

5. In a separate terminal, enter `client/` from the root, run `npm.cmd ci` to install locked dependencies, then `npm.cmd run dev` to start Vite. Open the same local URLs and check readiness as above. When finished, clear the manual password with `Remove-Item Env:SPRING_DATASOURCE_PASSWORD` in the backend terminal.

Local passwords in `.env` and `runtime/` and the signing keys are ignored by Git. Keep these files private. See [troubleshooting](TROUBLESHOOTING.md) for common failures.

## Development accounts

All sample accounts use `DevPassword123`. These accounts are for local development only and must never be enabled in production.

| Account | Unit | Responsibility |
| --- | --- | --- |
| admin | Executive | Super User |
| hr | HR | Organization-wide HR administrator |
| hr1 | HR | HR administrator scoped to ICT |
| director | Executive | Final approver |
| manager1 | ICT | Reviewer with editing and historical-reading grants |
| manager2 | Finance | Intermediate reviewer |
| staff1, staff2 | ICT | Employees routed through manager1 |
| staff3, staff4 | Finance | Employees routed through manager2 |

The open Development Approval Workflow has seven nodes. ICT and Finance employees route through their respective manager to the director. Sample Letters demonstrate a draft, in-progress reviews, approval, rejection and outstanding acknowledgements. See the [user guide](USER_GUIDE.md) for a walkthrough.
