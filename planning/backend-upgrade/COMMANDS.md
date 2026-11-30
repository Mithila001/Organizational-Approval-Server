# Bounded verification commands

These commands are for the five phases in this directory. Start in the **repository root**. Use one operating-system block, not both. The user has already started Docker. Check it only when the assigned phase needs containers; ask the user to start/resume Docker only if it is unavailable.

## 1. Execution rules

- Phases 01, 03 and 04: normally one `test-compile` near handoff. It compiles production and test sources without executing tests. One small, directly relevant test selection is allowed when it resolves a concrete implementation risk. Do not run the full suite, repeated builds, broad experiments or performance tests.
- Phase 02: one named foundation batch below. Phase 05: one consolidated backend batch, then the required API-contract check. Rerun only failed tests after a local correction; broaden only when the fix changes shared behavior and the previous evidence no longer applies.
- Java 25 and the checked-in Maven wrapper are the repository toolchain. Do not upgrade Java, Spring Boot, Maven, PostgreSQL, plugins or dependencies as a testing workaround.
- Tests ending `Test` run through Surefire; tests ending `IT` run through Failsafe. `mvn test` alone does **not** execute the PostgreSQL integration suite. `test-compile` is **not** evidence that tests passed.
- Keep normal Maven diagnostics; do not add `-X`, dependency trees, repeated `help:effective-pom`, coverage reports or verbose framework logs without a specific failure that requires them.
- Capture full command output locally under ignored `runtime/backend-upgrade-checks/`. Read a short tail, the failed assertion and relevant exception, then expand only if needed. Put only commands, counts, result and short failure reasons in `STATUS.md`.
- Do not add `-DskipTests`, `-Dmaven.test.skip=true`, `-DskipITs`, `-DfailIfNoTests=false`, `-Dsurefire.failIfNoSpecifiedTests=false` or `-Dfailsafe.failIfNoSpecifiedTests=false` to a verification command. An absent expected test is a failed handoff, not permission to skip it.
- Do not enable parallel Maven/test execution. Testcontainers needs temporary PostgreSQL containers; ClamAV is unnecessary for the foundation batch. Preserve the developer's low-memory configuration and scanner disabled by default in dev.
- Never run `docker compose down -v`, prune unrelated containers/volumes, reset the user's database or modify the user's development credentials to get a test green.

## 2. One-time environment check — C0

PowerShell 5.1:

```powershell
git status --short
java -version
& .\server\mvnw.cmd -v
if ($LASTEXITCODE -ne 0) { throw 'Maven wrapper/toolchain unavailable.' }
docker info --format '{{.ServerVersion}}'
if ($LASTEXITCODE -ne 0) { throw 'Docker unavailable: ask the user to start/resume Docker.' }
New-Item -ItemType Directory -Force .\runtime\backend-upgrade-checks | Out-Null
```

Bash:

```bash
git status --short
java -version || exit 1
bash server/mvnw -v || exit 1
docker info --format '{{.ServerVersion}}' || exit 1
mkdir -p runtime/backend-upgrade-checks
```

Stop on a failed command. Maven's `-v` output must show Java 25; a different `java -version` and Maven Java home is a toolchain mismatch. Use the already installed JDK, setting `JAVA_HOME`/PATH only for this process if needed. No fixed installation path is assumed.

`docker info` verifies the Docker engine, not application database readiness. Integration tests use their **own disposable PostgreSQL containers**, whose credentials are supplied by Testcontainers. They do not need the user's `helper.txt`, application database, frontend or an already running backend. A first run may download the wrapper/dependencies or the existing `postgres:18.4` test image. One download is normal; repeated image pulls or rebuilding unrelated containers are not.

The root `helper.txt` is ignored and is available only on the user's machine. Reading it for necessary local development connection settings is authorized. Read it as data: do not execute/source it, print it into tool output, copy it into `STATUS.md`, commit it, or include its contents in prompts or logs. Use supplied values only in process-local configuration for a native development check. Do not guess the password or silently substitute a different database.

## 3. Implementation handoff compilation — C1

Run once near completion of the assigned implementation phase. Replace `01` in the log name with `03` or `04` as appropriate.

PowerShell:

```powershell
New-Item -ItemType Directory -Force .\runtime\backend-upgrade-checks | Out-Null
& .\server\mvnw.cmd -f .\server\pom.xml -B -ntp test-compile > .\runtime\backend-upgrade-checks\phase-01-compile.log 2>&1
$oasExit = $LASTEXITCODE
Get-Content .\runtime\backend-upgrade-checks\phase-01-compile.log -Tail 25
if ($oasExit -ne 0) { throw 'Compilation failed. Inspect the first relevant compiler error.' }
```

Bash:

```bash
mkdir -p runtime/backend-upgrade-checks
bash server/mvnw -f server/pom.xml -B -ntp test-compile > runtime/backend-upgrade-checks/phase-01-compile.log 2>&1
oas_exit=$?
tail -n 25 runtime/backend-upgrade-checks/phase-01-compile.log
if [ "$oas_exit" -ne 0 ]; then
  exit "$oas_exit"
fi
```

Do not run a separate `compile`, `package` or `verify` after this succeeds. If a source change follows, repeat only the necessary compile or targeted test, recording why. Old tests referencing removed constructors/types must be adapted during implementation so all test sources compile; expensive execution remains deferred.

## 4. Foundation evaluation — C2

Phase 01 must deliver these exact classes: existing `ArchitectureTest`, `FoundationTest`, `IdentityAdminControllerTest`, `LoginThrottleTest`, `SchemaIT`, `IdentityAdministrationIT`, `RefreshReplayIT`; new `AuthorizationPolicyTest` and `IdentityAuthorizationIT`. Existing classes may gain methods; do not duplicate them solely to satisfy this list. If a justified rename is recorded in `STATUS.md`, substitute that explicit name before running.

PowerShell:

```powershell
New-Item -ItemType Directory -Force .\runtime\backend-upgrade-checks | Out-Null
$oasBatchStarted = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
& .\server\mvnw.cmd -f .\server\pom.xml -B -ntp spotless:check verify '-Dtest=ArchitectureTest,FoundationTest,IdentityAdminControllerTest,LoginThrottleTest,AuthorizationPolicyTest' '-Dit.test=SchemaIT,IdentityAdministrationIT,IdentityAuthorizationIT,RefreshReplayIT' > .\runtime\backend-upgrade-checks\phase-02.log 2>&1
$oasExit = $LASTEXITCODE
Get-Content .\runtime\backend-upgrade-checks\phase-02.log -Tail 45
if ($oasExit -ne 0) { throw 'Foundation verification failed. Read the selected test reports.' }
python .\server\scripts\verify_test_reports.py --reports-root .\server\target --since $oasBatchStarted --expect-unit 'ArchitectureTest,FoundationTest,IdentityAdminControllerTest,LoginThrottleTest,AuthorizationPolicyTest' --expect-it 'SchemaIT,IdentityAdministrationIT,IdentityAuthorizationIT,RefreshReplayIT'
if ($LASTEXITCODE -ne 0) { throw 'One or more required current test reports are missing or not passing.' }
```

Bash:

```bash
mkdir -p runtime/backend-upgrade-checks
oas_batch_started=$(date +%s)
bash server/mvnw -f server/pom.xml -B -ntp spotless:check verify '-Dtest=ArchitectureTest,FoundationTest,IdentityAdminControllerTest,LoginThrottleTest,AuthorizationPolicyTest' '-Dit.test=SchemaIT,IdentityAdministrationIT,IdentityAuthorizationIT,RefreshReplayIT' > runtime/backend-upgrade-checks/phase-02.log 2>&1
oas_exit=$?
tail -n 45 runtime/backend-upgrade-checks/phase-02.log
if [ "$oas_exit" -ne 0 ]; then
  exit "$oas_exit"
fi
python3 server/scripts/verify_test_reports.py --reports-root server/target --since "$oas_batch_started" --expect-unit 'ArchitectureTest,FoundationTest,IdentityAdminControllerTest,LoginThrottleTest,AuthorizationPolicyTest' --expect-it 'SchemaIT,IdentityAdministrationIT,IdentityAuthorizationIT,RefreshReplayIT'
```

This deliberately excludes Letter/media/workflow execution suites. It runs formatting and the selected unit/integration tests in one Maven lifecycle; it is not a complete backend acceptance check. Success requires both Surefire and Failsafe reports for the selected classes, no selected test skipped, and `BUILD SUCCESS`/exit 0. Inspect report timestamps against this invocation: old XML files are not evidence of a current pass.

If Spotless stops the lifecycle before tests start, fix only formatting in the phase's changed files using the existing formatter and rerun C2. That is the first actual test execution, not justification for a separate broad suite.

## 5. Targeted reruns — C3

Use the actual failed class and, when useful, its method. The names below are examples from the agreed Phase 01 handoff. Quoting the whole `-D...` argument is intentional for PowerShell.

PowerShell, one unit class:

```powershell
& .\server\mvnw.cmd -f .\server\pom.xml -B -ntp '-Dtest=AuthorizationPolicyTest' test
if ($LASTEXITCODE -ne 0) { throw 'Targeted unit test failed.' }
```

PowerShell, one integration class without rerunning Surefire:

```powershell
& .\server\mvnw.cmd -f .\server\pom.xml -B -ntp '-Dit.test=IdentityAuthorizationIT' test-compile failsafe:integration-test failsafe:verify
if ($LASTEXITCODE -ne 0) { throw 'Targeted integration test failed.' }
```

Bash equivalents:

```bash
bash server/mvnw -f server/pom.xml -B -ntp '-Dtest=AuthorizationPolicyTest' test
bash server/mvnw -f server/pom.xml -B -ntp '-Dit.test=IdentityAuthorizationIT' test-compile failsafe:integration-test failsafe:verify
```

Run only the applicable command. A single-method selector uses `ClassName#methodName`. If several failures share one cause, fix that cause once and select those classes together. Stop after two failed corrective attempts at the same underlying problem and provide a concise escalation rather than guessing repeatedly. Changing shared authorization, transaction/routing behavior or the migration strategy belongs with the higher-intelligence model, within the same phase.

## 6. Report inventory — C4

Phase 01 must implement the small `server/scripts/verify_test_reports.py` helper described in its test handoff; it does not exist in the planning baseline. The C2/C5 blocks invoke it after successful Maven execution. It checks current XML timestamps, each expected class, positive test counts, failures/errors/skips and prints a short summary. A successful Maven combined selector is insufficient by itself: one requested class can be missing while other requested classes run. Missing helper or missing report is a handoff defect, not permission to omit the check.

For targeted reruns, capture a fresh start timestamp before the command and call the helper with only that class in `--expect-unit` or `--expect-it`. On a failed Maven run the helper may also summarize available reports for diagnosis; it does not override Maven's failure. On Windows, use `py -3` consistently if that is the installed Python launcher rather than `python`.

## 7. Consolidated backend acceptance — C5

Use only in Phase 05. This is the one planned full local backend run. `clean` is used here once because Phases 03/04 remove or rename tree-era types and stale compiled classes could otherwise run. Do not use `clean` in every phase or targeted rerun.

PowerShell:

```powershell
New-Item -ItemType Directory -Force .\runtime\backend-upgrade-checks | Out-Null
$oasBatchStarted = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
& .\server\mvnw.cmd -f .\server\pom.xml -B -ntp clean spotless:check verify > .\runtime\backend-upgrade-checks\phase-05.log 2>&1
$oasExit = $LASTEXITCODE
Get-Content .\runtime\backend-upgrade-checks\phase-05.log -Tail 60
if ($oasExit -ne 0) { throw 'Backend acceptance failed. Triage the failing report.' }
python .\server\scripts\verify_test_reports.py --reports-root .\server\target --since $oasBatchStarted --all
if ($LASTEXITCODE -ne 0) { throw 'Current backend reports do not establish a passing suite.' }
```

Bash:

```bash
mkdir -p runtime/backend-upgrade-checks
oas_batch_started=$(date +%s)
bash server/mvnw -f server/pom.xml -B -ntp clean spotless:check verify > runtime/backend-upgrade-checks/phase-05.log 2>&1
oas_exit=$?
tail -n 60 runtime/backend-upgrade-checks/phase-05.log
if [ "$oas_exit" -ne 0 ]; then
  exit "$oas_exit"
fi
python3 server/scripts/verify_test_reports.py --reports-root server/target --since "$oas_batch_started" --all
```

Do not run C2 immediately before C5; its foundation tests are included. Do not rerun C5 merely for a second confidence pass. A current green CI run can replace the local full run only when it tested the exact commit/content being delivered and includes the required suite. An earlier or different commit, or a CI job that skipped integration tests, is insufficient.

Reports are in `server/target/surefire-reports/` and `server/target/failsafe-reports/`. Summarize test counts, failures, errors and skips from that invocation. Do not paste complete XML, JWTs, SQL parameter dumps, passwords, session cookies or whole application logs into the handoff.

## 8. Runtime OpenAPI refresh and route checks — C6

Run these only after Phase 04 has updated the route checker and implemented `server/scripts/check_openapi.py`. The first command validates the actual runtime contract and refreshes the generated spec using one isolated server/container invocation; the following commands check the source and freshly generated artifact. Do not hand-edit the generated JSON or start another server just to compare the same export again.

PowerShell:

```powershell
python .\server\scripts\check_openapi.py --refresh
if ($LASTEXITCODE -ne 0) { throw 'Isolated runtime OpenAPI validation/refresh failed.' }
python .\server\scripts\verify_routes.py
if ($LASTEXITCODE -ne 0) { throw 'Source route contract differs.' }
python .\server\scripts\verify_routes.py .\server\docs\api\openapi.json
if ($LASTEXITCODE -ne 0) { throw 'Committed OpenAPI contract differs.' }
```

Bash:

```bash
python3 server/scripts/check_openapi.py --refresh || exit 1
python3 server/scripts/verify_routes.py || exit 1
python3 server/scripts/verify_routes.py server/docs/api/openapi.json || exit 1
```

The two fast static checks alone do not prove runtime parity. The first helper must validate independently maintained route/DTO/security expectations before writing, then compare the written artifact with the same normalized export. Initial drift from the old generated spec is expected; a missing required route/schema/security rule is a defect. Review the concise changed-operation/schema summary. CI uses `check_openapi.py` without `--refresh`, so unexpected committed drift fails. Same-content successful runtime evidence can be reused; do not invent a different disposable environment in this evaluation phase. Phase 04 must record a justified alternative interface in STATUS and update these commands if it retained an equivalent existing helper instead.

At the planning baseline, `server/scripts/check-openapi-ci.sh` is **CI-only**: it assumes an isolated `oas_openapi` database, creates a database role, starts a temporary server and uses `psql`, OpenSSL, curl and Python. Do not point it at the developer's database, do not rerun its role creation against a reused fixture, and do not silently bypass it. Phase 04 must make the required local/CI path repeatable or leave a precise environment blocker.

The current root `scripts/check.ps1` checks both backend and frontend health, and `server/scripts/check-dev-seed.ps1` uses the frontend proxy on port 5173. Do not use them for this backend-only checkpoint unless Phase 04 adds a documented direct-backend option. Do not install/build the client just to satisfy an old helper.

## 9. Native development smoke and interpretation

A single live check is useful only when it adds evidence not already covered by the disposable integration/runtime check. Reuse an already running backend where available. Do not start a second listener or apply migrations to an unknown database.

PowerShell, readiness only:

```powershell
$oasHealth = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/v1/health' -TimeoutSec 10
if ($oasHealth.status -ne 'UP') { throw 'Backend reports unhealthy readiness.' }
```

Bash, readiness only:

```bash
curl --fail --silent --show-error --max-time 10 http://127.0.0.1:8080/api/v1/health
```

The public response must disclose only general status. Readiness is not proof of authorization or workflow correctness. If no native backend is running, the recorded isolated HTTP check is sufficient; do not make live startup an additional mandatory full environment exercise.

Use `git diff --check` once at handoff. Do not push after every phase automatically: current GitHub Actions runs the full backend suite on server changes, so unnecessary pushes create repeated CI work. Preserve required CI; do not disable checks to save cost.
