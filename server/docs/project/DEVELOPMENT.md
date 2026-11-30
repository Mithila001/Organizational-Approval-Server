# Backend development and explicit initialization

Use Java 25 and PostgreSQL 18. Frontend development additionally uses Node 22.12 or later; backend initialization and verification call `http://localhost:8080/api/v1` directly and do not require the frontend proxy.

## Start the native backend

From the repository root, start the existing database service with `docker compose up -d --pull never postgres`. The native helper uses the application database and non-superuser role `oas_dev` at `127.0.0.1:5433`. Provision that database and role once through PostgreSQL administration if needed. Preserve an existing development database and its credentials; do not replace them with sample values.

On Windows, set `JAVA_HOME` to the Java 25 JDK. Prompt privately for the database password, then run the helper:

```powershell
$dbSecret = Read-Host 'Local oas_dev database password' -AsSecureString
$env:SPRING_DATASOURCE_PASSWORD = [Net.NetworkCredential]::new('', $dbSecret).Password
Remove-Variable dbSecret
.\server\scripts\dev.ps1
```

The helper binds to loopback, creates an RSA key pair under ignored `runtime/` on first use, and reuses an existing pair. OpenSSL on PATH or Git for Windows supplies key generation. To use an existing pair elsewhere, provide both absolute `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY` paths. Supplied bootstrap and scanner flags are preserved. Scanning defaults off in development; **uploads, including profile photos, fail with `SCANNER_UNAVAILABLE` while scanning is disabled**. Format validation does not replace malware scanning. Start the optional ClamAV service and set `OAS_SCANNER_ENABLED=true` and `OAS_SCANNER_HOST=127.0.0.1` when upload testing is required.

On Linux, set the same database and JWT environment variables, `SPRING_PROFILES_ACTIVE=dev`, `SERVER_ADDRESS=127.0.0.1`, and a private media/log root. From `server/`, run:

```bash
./mvnw -B -ntp spring-boot:run
```

The JVM does not implicitly load Compose's `.env` or the local ignored `helper.txt`. Use those authorized local development values privately when setting the environment; never copy them into committed configuration, logs, OpenAPI exports, or screenshots.

## First protected identity and setup

For an empty protected-identity configuration, explicitly set `OAS_BOOTSTRAP_ENABLED=true`, `OAS_BOOTSTRAP_USERNAME`, `OAS_BOOTSTRAP_DISPLAY_NAME` and a private `OAS_BOOTSTRAP_PASSWORD` with 12–128 characters before starting the server. The bootstrap creates exactly one protected Super User, with no ordinary role or unit, and requires a first-password change. An existing protected identity is retained on restart. Disable bootstrap and remove its password from the process environment once it is no longer needed.

Sign in using the authentication/CSRF flow documented in [Authentication](../api/AUTHENTICATION.md). Complete `POST /api/v1/auth/change-password`, then sign in again. Setup is available only to the protected identity while the organization is `INITIALIZING`; ordinary provisioning, login, refresh and workflow operations require `ACTIVE`.

The normal setup sequence is:

1. Read `GET /system/setup` for the current version. Save the organization name/demo designation through `PATCH /system/setup/organization` with `expectedVersion`.
2. Create organizational units, ordinary roles/capabilities, delegation restrictions and any custom profile definitions through their ordinary administration/configuration services.
3. Publish or retire every draft profile field. Empty custom-field configuration and an empty ordinary role are valid. Effective reason-policy defaults are usable without explicit overrides.
4. Read `GET /system/setup/readiness`, resolve its typed issues, then call `POST /system/setup/finalize` with the current setup version and the reason required by the current policy. Finalization rechecks readiness under the exclusive authorization guard.

All paths in this sequence use the `/api/v1` prefix. Employees and workflows are not required to finalize. After activation, use normal administration for additions and changes; normal setup endpoints never reopen the organization.

## Seed a disposable development database

From the repository root, run the backend seed script after setting up the local PostgreSQL role with `scripts/setup.ps1`. The script reads the existing database password from `SPRING_DATASOURCE_PASSWORD` or `runtime/oas-dev-db-password`.

```powershell
.\server\scripts\seed-dev.ps1
```

The script starts the backend at `http://127.0.0.1:8080` using the dedicated `oas_dev_seed` database and `runtime/seed-media`. Use the same command on later starts to keep your database changes. Run the frontend as usual to sign in.

| Username | Role |
| --- | --- |
| `system` | Protected Super User |
| `creator` | Correspondence Officer |
| `reviewer1`, `reviewer2` | Section Reviewer |
| `approver` | Department Approver |
| `recipient` | Records Officer |
| `hr.admin` | HR Administrator |
| `manager` | Workflow Manager |

Every mock account uses `LocalDev1234!` and can sign in directly. Workflow definitions and letters can be created through the app.

To wipe and rebuild the seeded database, stop the backend with Ctrl+C and run:

```powershell
.\server\scripts\seed-dev.ps1 -Reset
```

`-Reset` permanently deletes all records in `oas_dev_seed`, including changes made while testing. It targets the database only. Uploaded files remain in the separate seed media directory.

## Bounded JSON development initialization

`server/config/dev-organization.example.json` is a non-secret schema-version-1 example. It describes organization metadata, stable unit/role keys, role capabilities/delegation, profile fields, optional reason-policy overrides and optional employee fixtures. It contains environment variable *names* for fixture passwords, never passwords. Unknown JSON properties, unsupported schema versions, unknown references and oversize input are refused. The file is limited to 256 KiB and its collections have explicit limits.

Initialization is explicit and runs only in exactly one actual `dev` or `demo` profile. Setting a demo designation does not authorize this runner in production. Required environment:

| Variable | Meaning |
| --- | --- |
| `OAS_DEV_INIT_ENABLED=true` | Opt in for this startup only |
| `OAS_DEV_INIT_CONFIG` | Absolute path to the selected JSON file |
| `OAS_DEV_SUPER_USER_USERNAME` | Existing protected identity's username |
| `OAS_DEV_SUPER_USER_PASSWORD` | Its current password, supplied privately |
| `OAS_DEV_SUPER_USER_NEW_PASSWORD` | Required only when completing the bootstrap forced change; must differ from the current password |
| `OAS_DEV_EMPLOYEE_PASSWORD` | Private 12–128 character temporary credential referenced by the example employees |

Additional fixture password variables must use the `OAS_DEV_` prefix and are read only when referenced by an employee. Remove employee entries to initialize organization configuration without fixture accounts. Required profile values can be supplied per employee using stable profile-field keys.

Windows invocation, after supplying the credentials privately:

```powershell
$env:OAS_DEV_INIT_CONFIG = (Resolve-Path '.\server\config\dev-organization.example.json').Path
.\server\scripts\dev.ps1 -Initialize
```

`-Seed` remains an alias for this explicit initialization path; it no longer installs historical HR/tree fixtures or known passwords. On Linux, with the database, signing keys and private credentials already configured:

```bash
export OAS_DEV_INIT_ENABLED=true
export OAS_DEV_INIT_CONFIG="$PWD/server/config/dev-organization.example.json"
cd server
./mvnw -B -ntp spring-boot:run
```

The bootstrap runner runs first when explicitly enabled. Initialization authenticates the protected identity, performs any required password change through the authentication service, then applies setup/configuration/finalization and optional provisioning in one transaction using the same domain services as the API. A failed organization transaction rolls back its changes. A completed bootstrap password change remains completed and can be reused on retry.

A successful initialization stores only a configuration fingerprint. Repeating identical parsed input against the completed `ACTIVE` organization is a no-op. A changed file never rewrites an active organization. Existing partially configured units/roles are not adopted or silently overwritten: finish those through the APIs, or choose a separate disposable database. The file's `expectedSetupVersion` must match the open setup version; after a deliberately completed reset it will usually be greater than zero.

After successful initialization, disable `OAS_DEV_INIT_ENABLED` and remove bootstrap/fixture secrets that are no longer required. When using this explicit initialization path, ordinary fixture accounts retain the first-login password-change requirement, and their temporary credential is usable only for the first login.

## Predictable fixture scenario

The example creates `creator`, `reviewer1`, `reviewer2`, `recipient` and `manager`, plus the separately bootstrapped protected identity. The two reviewers have the same role. The manager has explicit ordinary administration targets, Main Office plus Records Office unit scope, and workflow configuration scope. The recipient belongs to Records Office. All fixture accounts inherit the role defaults through normal provisioning.

After each employee completes their first-password change, use the workflow APIs in [Administration](../api/ADMINISTRATION.md) and [Letters](../api/LETTERS.md) to create a small published DAG: a creator ENTRY, a reviewer checkpoint staffed by both reviewers, a forward correction checkpoint, a later review checkpoint and END. Configure explicit primary routes for every supported signal. A correction goes forward to a new checkpoint, never back around a cycle. Add a passive recipient delivery branch with personal acknowledgement to demonstrate the independent notification task.

Submit one Letter on version 1, then publish a compatible version 2. Keep version 1's instance draining while admitting new Letters through version 2; both should appear in the appropriate workspace with their distinct responsibilities. Competing same-role reviewer actions use task versions and permit only one commit. The dedicated workflow/runtime/acceptance tests construct these execution cases in disposable databases; the JSON initializer intentionally does not manufacture completed Letter history or bypass forced password changes.

Check the initialized backend without consuming any employee's one-use temporary credential:

```powershell
.\server\scripts\check-dev-seed.ps1 -BaseUrl 'http://localhost:8080/api/v1'
```

This helper accepts the current protected credentials through the environment or a secure prompt, refuses remote URLs and observed production profiles, and verifies protected login, active/readied setup, runtime metadata and the overview. It does not reset, create workflow history or log tokens/passwords.

## Verification and common failures

Use [Deployment](DEPLOYMENT.md) for the durable verification command interface. Compilation and focused tests belong to implementation checkpoints; run broad acceptance once against disposable targets.

- `SETUP_NOT_READY`: inspect readiness issues for missing metadata/units/roles, invalid capability prerequisites, draft profile fields or invalid delegation.
- `STALE_VERSION` or `STALE_POLICY`: refresh current metadata and confirm the intended change before retrying. Do not invent a reason or automatically replay business actions.
- `PASSWORD_CHANGE_REQUIRED`: complete the forced change and sign in again. Do not repeatedly log in with a one-use temporary credential.
- `SCANNER_UNAVAILABLE`: configure and ready ClamAV for upload tests. Disabling scanning does not enable unscanned uploads.
- `RESETTING` / `RESET_FAILED`: use the protected recovery sequence in [Deployment](DEPLOYMENT.md); do not toggle the organization state with SQL.
- Legacy workflows retained by V5 are non-admitting until explicitly reconfigured. No automatic conversion of active tree instances into DAG instances occurs.
