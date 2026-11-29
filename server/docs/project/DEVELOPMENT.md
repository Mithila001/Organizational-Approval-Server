# Native development on Windows

Use Java 25 and Node 22.12 or later. From the repository root, start the existing PostgreSQL image with `docker compose up -d --pull never postgres`. The application uses the local database and non-superuser role `oas_dev` at `127.0.0.1:5433`. Provision that database and role once through PostgreSQL administration if needed, and set the role password privately. The server uses format-validated uploads for trusted sample files with ClamAV disabled.

In the backend PowerShell terminal, set `JAVA_HOME` to your Java 25 JDK if needed. Prompt privately for the database password, then start Spring Boot.

```powershell
$dbSecret = Read-Host 'Local oas_dev database password' -AsSecureString
$env:SPRING_DATASOURCE_PASSWORD = [Net.NetworkCredential]::new('', $dbSecret).Password
Remove-Variable dbSecret
.\server\scripts\dev.ps1
```

The script binds to loopback and creates an RSA key pair under the ignored `runtime/` directory on first use. It can use OpenSSL on PATH or the one bundled with a standard Git for Windows installation. To reuse a pair elsewhere, set both `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY` to absolute PEM paths. Existing pairs are reused.

In a separate terminal, run `cd client`, `npm ci` and `npm run dev`. Open http://127.0.0.1:5173. Vite forwards `/api/v1` to the native server at `127.0.0.1:8080`. To start the offline preview instead, set `$env:VITE_DEV_PREVIEW = 'true'` before running Vite.

## Seed the development database

Use the backend terminal setup above and run `.\server\scripts\dev.ps1 -Seed` in place of the normal startup command. After the seed is applied, the server stays running for integration work. A later invocation uses the audit record to detect a completed seed. The first run requires a local development database without identity, workflow or Letter records. A conflict aborts startup and preserves existing records.

All ten sample accounts use the development-only password `DevPassword123`.

| Username | Responsibility | Unit |
| --- | --- | --- |
| admin | Super User | Executive |
| hr | Organization-wide HR administrator | HR |
| hr1 | HR administrator scoped to ICT | HR |
| director | Final approver | Executive |
| manager1 | Intermediate reviewer with edit and historical-reading grants | ICT |
| manager2 | Intermediate reviewer | Finance |
| staff1, staff2 | Employees under manager1 | ICT |
| staff3, staff4 | Employees under manager2 | Finance |

The seed opens the Development Approval Workflow. Example Letters cover draft, review, approval, rejection and outstanding acknowledgements. Once both servers are running, run `.\server\scripts\check-dev-seed.ps1` to assert that each account can sign in without a forced change and sign out through the Vite proxy.
