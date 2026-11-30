# Temporary backend-upgrade handoff

## Current scope

The owner explicitly authorized completing the remaining Phase 04 implementation and Phase 05 verification together. This supersedes the earlier one-phase stop and the previous partial Phase 04 entry. Continue on `feature-a`; do not overwrite `main` or rebuild the already completed Phase 01–03 work.

Implementation continued from remote commit `d13bb766c178582dca09b7c4967396b1db205b2e`. V1–V5 are unchanged. V6 adds profiles/photos, V7 adds protected organization operations and development initialization, and V8 adds query indexes.

## Phase 04 — implemented

- Personal workspaces and the administrative workflow catalogue; unified workflow-scoped queues/counts; safe paged Letter collections/history and exact delivery receipts.
- Shared revision-grant projections for fixed/live delivery, notification-only acknowledgement and notifications; scoped, typed audit output.
- Profile definitions/lifecycle, exact scalar values, atomic account-creation values, authorized completeness filters and private JPEG/PNG photographs.
- Complete setup readiness/finalization, reason-policy integration, bounded protected overview, explicit JSON development initialization, protected factory reset and durable authenticated recovery.
- Replaced temporary upgrade route gates with live maintenance protection. Delivery, coverage reconciliation, optional notification delivery, media cleanup and refresh cleanup coordinate with maintenance. Read transactions use fresh READ_COMMITTED authority after advisory-lock waits.
- Updated permanent API, architecture, development, deployment, media and frontend handover docs. PowerShell helpers now support explicit initialization and backend-only smoke checks. No frontend implementation was performed.
- Added isolated cross-platform runtime OpenAPI comparison/refresh and repaired source-route/report verification. The independent inventory contains **111 method/path pairs**. The committed OpenAPI export was generated from the running application, validated, and refreshed without hand-editing.

## Phase 05 — automated acceptance and Windows verification passed

**Tested implementation commit:** [`90cb6e73d395a43811b648fa3127a42ba141e89a`](https://github.com/Mithila001/Organizational-Approval-Server/commit/90cb6e73d395a43811b648fa3127a42ba141e89a).
**Canonical evidence:** [GitHub Actions run 46485396472](https://github.com/Mithila001/Organizational-Approval-Server/actions/runs/46485396472), job `142083469303`, **SUCCESS**. The run used Java 25 and real disposable PostgreSQL 18.4 Testcontainers. A later change only to this handoff file does not change the tested backend content.

| Check | Actual result |
|---|---|
| Fresh-checkout `bash ./mvnw spotless:check verify` | BUILD SUCCESS; formatting, compilation, packaging and both test suites passed |
| Surefire | **31 tests in 16 classes; 0 failures, 0 errors, 0 skips** |
| Failsafe | **28 tests in 15 classes; 0 failures, 0 errors, 0 skips** |
| `python3 -m unittest discover -s scripts -p 'test_*.py'` | **7 passed** |
| Source route inventory | **111 method/path pairs matched** |
| `python3 scripts/check_openapi.py` | Runtime authentication/security/typed-contract checks passed; **111 operations matched** and committed OpenAPI matched the running application |
| Final local `git diff --check` and uploaded-content comparison | Passed; all 89 uploaded files matched the prepared content |

The CI artifact `backend-verification` contains Surefire/Failsafe XML reports and the validated runtime OpenAPI export. The generated contract was refreshed once from the actual application during implementation; CI then independently compared it without rewriting it. The canonical run covers the final crash-lease assertions, legacy-media fixture correction, and the actual HTTP acceptance journey. That journey includes profile precision/privacy, review through personal acknowledgement, content/media denials, refresh replay, credential revocation while a reader waits, and failed reset followed by freshly authenticated recovery. Supplemental native PostgreSQL probes also passed before upload; the canonical CI result is the acceptance evidence to reuse.

Phase 05 fixes included the stale legacy-media test setup, current route/DTO schemas, mapping/report verifier behavior and the bounded runtime contract helper. The scope and permanent test coverage map are recorded in `server/docs/project/VERIFICATION.md`. There is no known failing backend acceptance check.

### Windows verification results — 2026-12-01

- Checkout was clean at `3aee620`, with no `server/` content changes relative to tested commit `90cb6e73d395a43811b648fa3127a42ba141e89a`; the CI evidence above remains applicable. PowerShell 5.1, Java 25.0.5.1 and Python 3.13.2 were available. Docker engine 28.1.1 was accessible with elevated permissions, and `postgres:18.4` was already present.
- The existing PostgreSQL container published `127.0.0.1:5433`; read-only inspection confirmed database and role `oas_dev` and existing application tables. The launch used the existing private database password and explicitly disabled bootstrap, development initialization and scanning.
- `dev.ps1` initially exited 1 because an existing process occupied port 8080. Without stopping it, a separate launch on loopback port 18080 started successfully and `/api/v1/health` returned `UP`. The owned launcher was stopped afterward; the existing listener was preserved. The launcher was intentionally terminated after the check, so its final process exit was 1 rather than a normal shutdown exit.
- The authenticated helper initially exited 1 because the legacy seeded organization was still INITIALIZING and not ready. With the owner's subsequent authorization to modify the development database, the normal APIs set its organization name to `Development Organization`, added the missing `letter.read` prerequisite to the existing `DEV_STAFF` role, and finalized setup after readiness passed. The affected helper was rerun against an owned launcher on port 18080 and exited 0: protected login, ACTIVE setup, readiness, runtime policy metadata and deployment overview passed. The owned launcher was stopped afterward.
- `mvnw.cmd '-DskipTests' package` exited 0 to prepare the current JAR; this is not additional test evidence. `python scripts/check_openapi.py` exited 0 on Windows: 111 method/path pairs matched and the runtime security/contracts and committed OpenAPI matched. An older JAR was temporarily held aside and restored because the helper requires exactly one JAR; its disposable container was removed.
- No full suite, frontend, load test or live ClamAV verification was repeated. Existing scanner and deployment limitations below still apply. Local launcher logs are under ignored `runtime/backend-upgrade-checks/`.

### Local-only verification instructions

The Windows launcher, health, authenticated smoke and isolated contract checks have now passed as recorded above. Reuse the green CI evidence above while application/test/tool content remains identical. Read `server/docs/project/VERIFICATION.md` and `server/docs/project/DEVELOPMENT.md`; do not repeat the full suite merely for reassurance.

1. Verify the local branch/content, Java 25 and Docker connectivity once. The owner already started Docker; ask for startup only if it is unavailable.
2. Confirm the intended local PostgreSQL target before launch. `server/scripts/dev.ps1` fixes the URL to `jdbc:postgresql://127.0.0.1:5433/oas_dev` and the role to `oas_dev`; it does not honor datasource URL/username overrides. If the local configuration differs, report that mismatch instead of silently using another database.
3. Privately supply the authorized database password. In the launch process explicitly set `OAS_BOOTSTRAP_ENABLED=false`, `OAS_DEV_INIT_ENABLED=false`, and `OAS_SCANNER_ENABLED=false`, then invoke `server/scripts/dev.ps1` without initialization switches. The helper preserves inherited enablement flags, so omission of `-Initialize` alone is insufficient. Use a separate owned process/session for the long-lived launcher; preserve existing processes and key material.
4. Check backend health and run `server/scripts/check-dev-seed.ps1 -BaseUrl 'http://localhost:8080/api/v1' -Username $protectedUsername -Password $protectedSecurePassword` with the existing protected identity. It checks login/setup/readiness/runtime metadata/overview directly. It requires ACTIVE/readied setup and an already changed protected password; report an unmet prerequisite instead of changing setup or resetting working data to make a smoke test pass.
5. Run `python scripts/check_openapi.py` once from `server/` for Windows Docker/path portability. Use the current packaged JAR, or build it once with `.\mvnw.cmd '-DskipTests' package` if missing/stale; that preparation is not new test evidence. Reuse CI for the suite. The helper is compare-only by default and owns disposable resources; do not pass `--refresh` for unchanged contracts. Python 3.10+ is required; pull only `postgres:18.4` once if the image is absent.

Do not install/start the frontend, repeat broad suites, run load tests or launch ClamAV for this final credit-limited pass. Fix only a concrete failure and rerun its affected check. Keep full logs local and report actual command exits and remaining environment limitations.

The ignored repository-root `helper.txt` may be read locally for authorized development connection details. Never print/copy its values into chat, tracked files or logs. No working database, real credentials or owner media were accessed in the implementation environment. Factory reset tests use isolated fixtures only; never invoke reset against the owner's development database.

### Known boundaries

- Production scanner behavior remains enforced; disabled development scanning deliberately rejects new uploads with `SCANNER_UNAVAILABLE`. Existing authorized downloads and non-upload work remain available. No live ClamAV/definitions verification was performed.
- Legacy workflow/Letter data remains retained and non-admitting; there is no automatic conversion of in-flight legacy execution into DAG instances.
- Reset/media coordination supports one application process and its own media root. Multi-JVM shared-media deployment is outside this implementation.
- The explicit example initializer creates organization configuration and five ordinary account fixtures with forced password changes. It does not manufacture current/draining workflow history or completed Letters. The workflow examples are exercised in the acceptance tests and described in development docs.
- The old frontend must integrate the current contracts separately. See `server/docs/project/FRONTEND_HANDOVER.md`; no old HR/tree API compatibility was reintroduced.

## Next agent instructions

Read this file and `server/docs/project/VERIFICATION.md`, then perform only the remaining final verification. The coverage map identifies the combined tests that replace separate suggested names such as WorkflowDispatchTest/HistoricalAccessPolicyTest; do not duplicate tests just to create a preferred class name. Keep full logs local and report command exits, actual report counts and concise redacted failures. Fix only a concrete, settled issue and rerun the affected class/method. Do not replan, broaden experiments, suppress tests, modify Flyway history, seed/reset existing data or start frontend development.

This handoff is temporary. Permanent build, tests, migration and runtime tooling do not reference `planning/backend-upgrade/`; the owner can delete the planning records after local acceptance. Permanent documentation lives in `server/docs/`.
