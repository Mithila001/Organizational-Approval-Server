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

## Phase 05 — verification evidence and remaining local check

Completed in the implementation environment:

- Java 25 compilation of application and test sources.
- Maven unit/package run: **31 tests in 16 Surefire classes; 0 failures, 0 errors, 0 skips**. The sandbox needed an explicit Mockito startup agent; that environment workaround is not a production dependency.
- Python verifier tests: **7 passed**. Source-route inventory matched 111 operations.
- Real isolated Java/PostgreSQL runtime contract helper: authentication/CSRF/forced-password/stale-token/setup/validation/overview checks passed; runtime OpenAPI matched the inventory and typed/security assertions and was used to refresh `server/docs/api/openapi.json`.
- Supplemental native PostgreSQL 18.4 execution passed the actual test methods in `WorkspaceVisibilityIT`, `ScopedAuditIT`, `ProfileSetupPolicyIT`, `ProfilePhotoIT`, four `FactoryResetIT` scenarios and both `DevelopmentInitializationIT` scenarios. The reset tests subsequently gained explicit crash-lease assertions for the canonical run. Only the container connection discovery was adapted in scratch tooling; tracked tests retain normal Testcontainers behavior.
- `BackendAcceptanceIT` passed against a real Spring/Tomcat/JWT/PostgreSQL runtime: exact profile decimals/privacy/target scopes, workflow submit/edit/approve and metadata-only acknowledgement, denied content/media, refresh rotation/replay, an HTTP reader waiting behind credential revocation, and real reset failure → old-token rejection → fresh protected login → successful same-operation recovery.

The canonical Docker/Testcontainers CI run for the implementation commit is being checked before the final handoff. Native probes are supplemental evidence, not a substitute for the standard Failsafe gate. The final entry will record its actual run/result/counts.

### Local-only verification that remains

Windows PowerShell 5.1 launcher and smoke-helper execution could not be performed here. Once identical-content CI is green, reuse that evidence and run the bounded Windows checks in `server/docs/project/VERIFICATION.md` and `DEVELOPMENT.md`; do not repeat the full suite merely for reassurance. Verify Docker once (the owner already started it), Java 25, local process configuration, backend health and authorized setup/overview. Run the cross-platform isolated API helper once on Windows if verifying its Docker/path handling. Do not install/start the frontend or launch ClamAV for this final credit-limited pass.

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
