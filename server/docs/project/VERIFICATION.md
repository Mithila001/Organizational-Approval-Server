# Bounded backend verification

Verification establishes observed behavior on a named revision, independently of what the specifications intend. Choose checks according to the risk of the change. Use Java 25, Python 3.10+ and a running Docker engine. The Maven wrapper pins the build tool. PostgreSQL integration tests use disposable `postgres:18.4` containers; reset tests never target the normal application database. Keep local passwords and `helper.txt` private. None of these acceptance commands need that file or a working database password.

This is backend acceptance, with no frontend installation, browser walkthrough, load test, antivirus-definition download or repeated full-suite sweep. Inspect the first concrete failure and rerun only the affected class after a settled correction. Reuse a green CI result for identical source content instead of running the same suite again for reassurance.

## Pull-request gate

For pull requests targeting `main`, backend CI runs `bash ./mvnw spotless:check verify` (unit and disposable PostgreSQL integration tests), `python3 scripts/verify_routes.py` and `python3 scripts/verify_routes.py docs/api/openapi.json`. Test reports are uploaded only on failure. The two static contract checks compare the source routes and committed OpenAPI against the independent inventory and validate the committed contract. They do not prove that a fresh runtime export matches the committed file.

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
python scripts/verify_routes.py docs/api/openapi.json
git diff --check
```

The refresh uses the same runtime export for validation and replacement; a second server startup is unnecessary. Review the changed API operations/schemas and commit the generated JSON with the implementation. Do not hand-edit OpenAPI to hide missing routes or incorrect DTOs. `target/openapi-runtime.json` retains the validated export; failures retain a private startup log under `target/openapi-private/`. Do not commit logs, credentials or key material.

The source verifier handles literal positional, `path=`, `value=` and array mapping annotations and checks each method/path against `docs/api/route-manifest.json`. The manifest is maintained independently of generated OpenAPI. Update it when intentionally adding/removing routes; do not generate a new inventory merely to make an unexpected mismatch disappear.

## Targeted correction commands

Phase 1 focused checks cover changed error serialization, missing-row classification, profile issues, live-account claims, and workflow diagnostic targets. Run these before requesting the full Phase 2 acceptance gate. Runtime OpenAPI refresh requires the documented disposable PostgreSQL 18.4 environment.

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
