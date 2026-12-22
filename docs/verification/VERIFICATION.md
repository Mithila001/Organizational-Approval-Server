# Verification

Verification establishes observed behavior on a named revision, independently of what the specifications intend. Choose checks according to the risk of the change. Use Java 25, Python 3.10+ and a running Docker engine. The Maven wrapper pins the build tool. PostgreSQL integration tests use disposable `postgres:18.4` containers; reset tests never target the normal application database. Keep local passwords and `helper.txt` private. None of these acceptance commands need that file or a working database password.

The backend gate below does not include frontend installation, browser walkthroughs, load testing or antivirus-definition downloads. Separate disposable environment procedures appear later in this guide. Inspect the first concrete failure and rerun only the affected class after a settled correction. Reuse a green CI result for identical source content instead of running the same suite again for reassurance.

## Backend verification

### Pull-request gate

For pull requests targeting `main`, backend CI runs `bash ./mvnw spotless:check verify` (unit and disposable PostgreSQL integration tests), `python3 scripts/verify_routes.py` and `python3 scripts/verify_routes.py ../docs/api/openapi.json`. Test reports are uploaded only on failure. The two static contract checks compare the source routes and committed OpenAPI against the independent inventory and validate the committed contract. They do not prove that a fresh runtime export matches the committed file.

The separate runtime OpenAPI process and Python verification-tool tests are not repeated on every pull request. Run the runtime comparison for material API/controller/DTO/security changes and once for final release acceptance; run the Python tooling tests when the verification scripts change. Keep all existing tests and helpers available. Reuse equivalent successful CI results rather than repeating the full Maven gate solely for local evidence.

## One full gate (local or release acceptance)

From `server/` in Windows PowerShell 5.1:

```powershell
$started = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
.\mvnw.cmd clean spotless:check verify
if ($LASTEXITCODE -ne 0) { throw 'Backend verification failed; inspect the failing report.' }
python scripts/verify_test_reports.py --reports-root target --since $started --all
if ($LASTEXITCODE -ne 0) { throw 'Current test evidence is incomplete.' }
python -m unittest discover -s scripts -p 'test_*.py'
if ($LASTEXITCODE -ne 0) { throw 'Verification tooling tests failed.' }
python scripts/verify_routes.py
if ($LASTEXITCODE -ne 0) { throw 'Source route contract failed.' }
python scripts/check_openapi.py
if ($LASTEXITCODE -ne 0) { throw 'Runtime API contract check failed.' }
git diff --check
```

Use `bash ./mvnw` in place of `.\mvnw.cmd` on Linux/macOS; an epoch start value can be obtained from `python -c "import time; print(int(time.time()))"`. Check every command's exit status. `verify_test_reports.py --all` requires both current Surefire and Failsafe reports, nonzero tests and zero failures/errors/skips. A package built with skipped tests is not full acceptance.

The runtime helper starts one temporary PostgreSQL container and one loopback application with temporary RSA keys, generated fixture credentials, isolated media/logs and a non-superuser application database role. It exercises authentication/CSRF/forced-password/stale-token/validation failures, protected setup and overview, then fetches `/v3/api-docs`. It checks the maintained route inventory and typed/security contracts before comparing the normalized export. It never accepts an existing database URL. Docker image downloads are explicit; a preceding Testcontainers suite normally provides the image. If absent, pull `postgres:18.4` once.

`python scripts/check_openapi.py --postgres-bin /absolute/postgresql/bin` is an optional native alternative for the **runtime contract helper only**. It initializes a new temporary cluster and stops that owned cluster afterward. It does not replace the ordinary Testcontainers/Failsafe gate. Both implementations keep local application databases untouched.

## Intentional API changes

When an intended controller/DTO change makes the committed export stale, run exactly one refresh after rebuilding the JAR:

```powershell
python scripts/check_openapi.py --refresh
python scripts/verify_routes.py
python scripts/verify_routes.py ../docs/api/openapi.json
git diff --check
```

The refresh uses the same runtime export for validation and replacement; a second server startup is unnecessary. Review the changed API operations/schemas and commit the generated JSON with the implementation. Do not hand-edit OpenAPI to hide missing routes or incorrect DTOs. `target/openapi-runtime.json` retains the validated export; failures retain a private startup log under `target/openapi-private/`. Do not commit logs, credentials or key material.

The source verifier handles literal positional, `path=`, `value=` and array mapping annotations and checks each method/path against `docs/api/route-manifest.json`. The manifest is maintained independently of generated OpenAPI. Update it when intentionally adding/removing routes; do not generate a new inventory merely to make an unexpected mismatch disappear.

## Targeted correction commands

Choose focused checks for the affected behavior before a full acceptance gate. Runtime OpenAPI refresh requires the documented disposable PostgreSQL 18.4 environment.

Unit class:

```powershell
$started = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
.\mvnw.cmd '-Dtest=ProfileValueValidationTest' test
python scripts/verify_test_reports.py --reports-root target --since $started --expect-unit ProfileValueValidationTest
```

Integration class, without rerunning unrelated unit tests:

```powershell
$started = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
.\mvnw.cmd '-Dit.test=BackendAcceptanceIT' test-compile failsafe:integration-test failsafe:verify
python scripts/verify_test_reports.py --reports-root target --since $started --expect-it BackendAcceptanceIT
```

A method selector such as `'-Dit.test=FactoryResetIT#requiresProtectedFreshCredentialsCorrectSessionConfirmationAndNonexpiredAuthorization'` is also supported; the report checker still selects `FactoryResetIT`. Keep the start time immediately before the rerun so stale reports cannot supply false evidence. Rebuild the JAR before a runtime export if a code correction changed application classes. Escalate a semantic privacy, migration, concurrency or data-loss defect with its smallest reproducible failure; do not remove constraints, disable tests or relax authorization to obtain green output.

## Coverage map

The classes below combine connected assertions. Separate classes named for every feature are unnecessary when a joined scenario already exercises it.

| Area | Relevant tests |
|---|---|
| Effective authority, target protection, independent scopes and account lifecycle | `AuthorizationPolicyTest`, `IdentityAuthorizationIT`, `IdentityAdministrationIT`, `IdentityAdminControllerTest` |
| Populated V3 upgrade, clean current schema and constraints | `SchemaIT`; every disposable integration fixture applies current migrations |
| Graph topology/resource bounds and occupant eligibility | `WorkflowGraphTest`, `WorkflowEligibilityTest` |
| Draft publication, immutable versions, coverage rollback and staffing replacement | `WorkflowDefinitionIT` |
| Competing reviews, atomic revised rejection, independent derivation, durable dispatch retry, fixed/live visibility, notification-only acknowledgement, resubmission, suspension and termination | `WorkflowRuntimeIT` |
| Actual Spring HTTP/filter-chain journey: forced password, CSRF, exact profile decimals/privacy, ordinary setup gate, draft/review/approval/acknowledgement, scoped content/media, credential revocation while a reader waits, refresh replay, failed reset and freshly authenticated recovery | `BackendAcceptanceIT` |
| Personal/administrative workflow separation, mixed queues/counts, fixed revision search privacy, draining/history-only membership, exact delivery context | `WorkspaceVisibilityIT`, `WorkQueueControllerTest`, `GraphLetterRoutesTest` |
| Full unit/workflow/target-role audit scopes and typed context redaction | `ScopedAuditIT` |
| Profile field types/lifecycle/requiredness, atomic provisioning and self/admin privacy | `ProfileValueValidationTest`, `ProfileSetupPolicyIT` |
| Photo validation, private ownership, atomic replacement, retention and reset fence | `ProfilePhotoIT`, `MediaValidationTest`, `ScannerConnectionTest` |
| Setup validation, policy governance and strict/idempotent development initialization | `OrganizationSetupIT`, `DevelopmentInitializationTest`, `DevelopmentInitializationIT` |
| Protected reset credentials/token/session/confirmation, exclusive coordination, failure/crash lease/resume and private filesystem boundaries | `FactoryResetIT`, `ManagedMediaResetTest` |
| Safe, bounded overview diagnostics and current authority on cache hits | `SystemOverviewTest` |
| Media reservations, scanner failure/rollback, historical bytes, streaming and legacy retention protections | `LetterMediaIT` |
| Refresh rotation/replay, throttling, minimal health/configuration and domain boundaries | `RefreshReplayIT`, `LoginThrottleTest`, `FoundationTest`, `ArchitectureTest` |
| Route/security/schema checks and fresh targeted report evidence | Python `test_verify_routes.py`, `test_verify_test_reports.py`, `verify_routes.py`, `check_openapi.py` |

`WorkflowTreeTest` and retained legacy service fixtures protect historical code used by migration/media regression cases. They do not make old tree/HR routes public or replace the current DAG tests. The listed scenarios are a finite regression gate, not a claim of exhaustive state-space, performance or production deployment certification.

## Local environment checks

After identical-content CI is green, verify the platform-specific PowerShell startup/configuration path once if it has changed. Use the documented development setup and its explicitly selected local database. Confirm the application reaches minimal health and the existing protected account can read setup/overview after authenticating. New sample initialization is opt-in and must not be pointed at an occupied working database to overwrite it. Never exercise factory reset against the developer's working database as a smoke test.

Report actual command exits and current test counts, failures/errors/skips, the runtime contract result and remaining environment limitations. Keep temporary implementation progress only in the active handoff record; these permanent instructions do not depend on planning directories.

## Frontend verification

Use Node 22.12 or later. From `client/`, install locked dependencies with `npm ci` if needed, then run `npm run lint` and `npm run build`. The build includes `tsc -b`; `npm run typecheck` is useful as a focused type-only check. Pull-request CI runs lint, build, graph-route and canvas-model checks. Run other checks when their behavior changes or for focused release acceptance.

From the repository root:

```text
node --experimental-strip-types client/scripts/check-graph-routes.mjs
node --experimental-strip-types client/scripts/check-workflow-recovery.mjs
node --experimental-strip-types client/scripts/check-workflow-revision.mjs
node --experimental-strip-types client/scripts/check-diagnostic-targets.mjs
node --experimental-strip-types client/scripts/check-canvas-model.mjs
node --experimental-strip-types client/scripts/check-role-key.mjs
node --experimental-strip-types client/scripts/check-profile-field-key.mjs
node --experimental-strip-types client/scripts/check-staffing-model.mjs
```

The staffing check is a targeted local check, not part of routine CI. A build or these model checks do not establish authenticated browser acceptance. See [recorded evidence](ACCEPTANCE.md).

## Manual acceptance on disposable Demo

Use a disposable Demo. These steps intentionally replace data. If your current Demo contains work you need, use an isolated test host or Docker installation. Leave Dev and Prod untouched. Use a known-good small PNG for the media checks.

### Prepare and take a complete backup

From the repository root:

```powershell
New-Item -ItemType Directory -Force backups/phase2-acceptance
$env:OAS_BACKUP_ROOT = (Resolve-Path backups/phase2-acceptance).Path
python oas.py setup --env demo
python oas.py build --env demo
python oas.py start --env demo --service database
python oas.py initialize --env demo
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Full
python oas.py start --env demo
```

On Ubuntu, use `mkdir -p backups/phase2-acceptance` and `export OAS_BACKUP_ROOT="$(pwd)/backups/phase2-acceptance"`. Enter the protected bootstrap password when population asks for the current password. Open **http://127.0.0.1:5174**. Sign in as an ordinary user such as `maliths`, upload the PNG as a profile photo and download it once. Create a recognizable Letter draft if that user has creation authority.

```powershell
python oas.py backup --env demo
python oas.py backup --env demo --list
$original = Read-Host 'Enter the manual snapshot ID printed above'
python oas.py backup --env demo --verify --snapshot $original
python oas.py status --env demo
```

On Ubuntu set the variable with `read -r original` and use `"$original"`. Expect one completed manual snapshot, a verified dump and media archive, and the backend running again. If it was stopped before the backup it should remain stopped.

### Restore and verify real media

In the UI, replace or remove the photograph and change the draft title. Then run:

```powershell
python oas.py restore --env demo --snapshot $original --confirm demo
python oas.py status --env demo
python oas.py backup --env demo --list
```

Expect the manual snapshot and a new recovery snapshot. Sign in again and confirm the pre-change draft title and photograph. Download the photograph and compare it with the original. On Windows use `Get-FileHash -Algorithm SHA256 <path>` for each file. Ubuntu uses `sha256sum <path>`. The two hashes should match. This step demonstrates actual recoverability beyond artifact verification.

### Reject invalid or inaccessible backups

Use a copy under a separate backup root and leave the initial snapshot alone.

```powershell
$savedRoot = $env:OAS_BACKUP_ROOT
New-Item -ItemType Directory -Force backups/phase2-corrupt/demo
Copy-Item -LiteralPath (Join-Path $savedRoot "demo/$original") -Destination backups/phase2-corrupt/demo -Recurse
$env:OAS_BACKUP_ROOT = (Resolve-Path backups/phase2-corrupt).Path
Add-Content -LiteralPath "backups/phase2-corrupt/demo/$original/database.dump" -Value 'corrupt copy'
python oas.py backup --env demo --verify --snapshot $original
python oas.py restore --env demo --snapshot $original --confirm demo
$env:OAS_BACKUP_ROOT = Join-Path $savedRoot 'missing-test-directory'
python oas.py backup --env demo
$env:OAS_BACKUP_ROOT = $savedRoot
python oas.py status --env demo
```

On Ubuntu use `saved_root=$OAS_BACKUP_ROOT`, `mkdir -p backups/phase2-corrupt/demo`, `cp -a "$saved_root/demo/$original" backups/phase2-corrupt/demo/`, and `printf 'corrupt copy\n' >> "backups/phase2-corrupt/demo/$original/database.dump"`. Set the root using `export OAS_BACKUP_ROOT=...` and restore it with `export OAS_BACKUP_ROOT="$saved_root"`. Both operations on the corrupt copy should fail before stopping the backend. A missing destination should fail before creating a snapshot. To test access denial, select an existing private test directory on which your scheduled OS account cannot create a file and repeat the backup. Expect a permissions error. Use the same account you will schedule and keep its ordinary permissions.

### Verify retention

```powershell
$env:OAS_BACKUP_RETENTION = '1'
python oas.py backup --env demo --automatic
python oas.py backup --env demo --automatic
python oas.py backup --env demo --prune
python oas.py backup --env demo --list
Remove-Item Env:OAS_BACKUP_RETENTION
```

On Ubuntu use `export OAS_BACKUP_RETENTION=1` and `unset OAS_BACKUP_RETENTION`. Expect the newest valid automatic snapshot and all valid manual and recovery snapshots. The prune operation leaves invalid and unrelated files undisturbed. It keeps at least one valid automatic snapshot when any exist.

### Verify all three reset scopes

**Each command below is destructive to the named disposable Demo.** The first default reset takes a recovery snapshot. Subsequent resets also take one whenever a recoverable database exists.

```text
python oas.py reset --env demo --scope application-data --confirm demo
python oas.py start --env demo
```

Confirm the existing protected password still works, a new sign-in is required, the organization is back in initial setup, and ordinary accounts, Letters and prior private media are gone. Stop the backend, restore the original snapshot, then check the database reset:

```text
python oas.py stop --env demo --service backend
python oas.py restore --env demo --snapshot <original-id> --confirm demo
python oas.py reset --env demo --scope database --confirm demo
python oas.py status --env demo
python oas.py initialize --env demo
python oas.py start --env demo
```

Replace `<original-id>` with the printed snapshot ID. Expect an incomplete core before initialization. Use the configured or prompted temporary bootstrap password on first login after the new database is initialized. Then check environment reset:

```text
python oas.py reset --env demo --scope environment --confirm demo
python oas.py backup --env demo --list
python oas.py setup --env demo
python oas.py start --env demo --service database
python oas.py restore --env demo --snapshot <original-id> --confirm demo
python oas.py start --env demo
```

The reset removes Demo-owned Docker containers, networks and volumes. The backup list, environment file and deployment signing keys should remain. The final restore proves recovery into newly provisioned infrastructure. Confirm representative media access again.

For the separate business feature, perform the existing **Factory reset** action in the protected System Overview on disposable Demo. Confirm its password prompt and typed organization confirmation, then verify a fresh login with the same protected password, preserved infrastructure and an initializing organization. The operator command is not involved in this UI test. [Factory reset protocol and recovery](../operations/DEPLOYMENT.md#factory-reset-and-recovery)

When finished, stop Demo using `python oas.py stop --env demo`. Retain the acceptance snapshots under the test root until you are done with recovery testing.

## Observability and scanner checks

To verify the overview on an initialized Demo, run `python oas.py build --env demo`, `python oas.py restart --env demo` and `python oas.py status --env demo`, then open `http://127.0.0.1:5174/api/v1/health` and expect an UP response. Sign in as the protected Super User, open System Overview, and refresh it after navigating the application. API request counts should increase. A disabled scanner is displayed as DISABLED. Use `python oas.py backup --env demo`, return to the overview, and refresh to see the completed backup. A failed backup operation appears as failed while retaining the prior successful timestamp. Restart the backend with `python oas.py restart --env demo --service backend` and confirm that in-process counters begin again. Stop the backend with `python oas.py stop --env demo --service backend` and run `python oas.py status --env demo` to check independent service status. Restart it when finished.

Test controlled failures on disposable data. Run `curl.exe -i http://127.0.0.1:5174/api/v1/observability-check` in PowerShell, or `curl -i http://127.0.0.1:5174/api/v1/observability-check` on Ubuntu. Expect a 4xx response. Refresh System Overview and confirm the client-error count increased without increasing the server-error count. Review private logs for diagnosis rather than adding secrets or file contents to the overview. Check the interface in both light and dark themes. On Ubuntu use `python3` for the Python commands.

For a controlled 5xx check, use a disposable Demo with an ordinary account allowed to upload a Letter attachment. Set `$env:OAS_SCANNER_ENABLED = 'true'` in PowerShell, or `export OAS_SCANNER_ENABLED=true` in Bash, then run `python oas.py restart --env demo`. Allow ClamAV to finish starting. Confirm a valid PNG upload succeeds, then run `python oas.py stop --env demo --service scanner` and retry an upload. Expect a visible scanner-unavailable error and an increased 5xx count in the protected overview. Restore the previous scanner setting in the same terminal and run `python oas.py restart --env demo`. The enabled scanner check downloads definitions and uses significant memory.

For a controlled failed-backup check, set `$env:OAS_BACKUP_ROOT = (Join-Path (Get-Location) 'missing-observability-test')` in PowerShell, or `export OAS_BACKUP_ROOT="$PWD/missing-observability-test"` in Bash, then run `python oas.py backup --env demo`. Expect an error and a FAILED backup status while the previous successful timestamp remains visible. Restore the original environment setting with `Remove-Item Env:OAS_BACKUP_ROOT` or `unset OAS_BACKUP_ROOT` if the value came from the private profile file.

## Disabled scanner upload check

On a disposable populated Dev or Demo with scanning explicitly disabled, confirm `python oas.py status --env demo --service scanner` reports disabled (use `--env dev` for Dev). As an ordinary account, upload a small valid JPEG or PNG profile photo and confirm it persists after reload. A text file renamed to `.png` should be rejected without replacing the prior photo. Attach a valid PNG to an authorized draft and verify an unauthenticated session cannot access it. The backend should log the warning about unscanned uploads. This does not verify enabled scanner behavior; use the separate observability and scanner checks above for that.
