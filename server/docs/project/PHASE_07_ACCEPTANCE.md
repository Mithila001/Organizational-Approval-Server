# Phase 07 acceptance

**Accepted for frontend integration on 29 November 2026. Production verification remains open.** No critical backend or API contract blocker was identified in the closeout review. No frontend implementation was started.

## Completed

| Requirement | Evidence |
|---|---|
| Backend inventory and migrations | 82 baseline operations, 32 application tables and Flyway V1–V3. Isolated PostgreSQL 18.4 verification covered fresh migration, V1-to-V3 upgrade, JPA schema validation and the single-HR-unit constraint. |
| Build and CI | The owner confirmed the latest GitHub Actions run passed. The workflow verifies formatting, Maven unit and PostgreSQL integration tests, and the authenticated runtime OpenAPI export. The recorded local Java 25 run of `mvnw.cmd -o -Dmaven.repo.local=target/phase06-maven spotless:check verify` passed 13 Surefire and 13 Failsafe tests with zero failures or skips. Earlier [run 46275020278](https://github.com/Mithila001/Organizational-Approval-Server/actions/runs/46275020278) covered `df5d28d`. |
| Business integrity | PostgreSQL integration tests exercised Letter submission and decisions, immutable revisions and media, correction and acknowledgement handovers, workflow retirement and termination, work queues, notification failures and audit rollback. Coordinated races exercised competing submission/decision, staffing, pause, credential change, activation, termination and acknowledgement retirement. The scanner callback test confirmed that scanning runs outside a database transaction and a competing draft save can invalidate promotion. |
| Security and native runtime | Tests exercised one-time bootstrap, scoped HR administration, last Super User protection and committed refresh replay revocation. Isolated native HTTP checks exercised forced password change, stale credentials, JWT signature and expiration, denied CORS and CSRF, protected API docs and private staged-file access. Native dev and demo served aggregate readiness. An enabled but unavailable scanner returned readiness 503 and rejected uploads. Profile tests covered production scanner enforcement and mixed-profile refusal. |
| Consumer contract | The runtime export matched all 82 method/path pairs. The contract documents distinct request and paging schemas, projected workflow/identity responses, bearer and cookie/CSRF requirements, binary media types and Problem Details. The narrative API docs give operation-specific behavior. |
| Closeout correction | User profile edits, role changes, unit transfers, disable and enable now reject missing or null `expectedVersion` with `400 INVALID_REQUEST`. A primitive value previously defaulted to zero, which matched newly created users. The focused controller regression passed for all five routes before any mutation service call. The checked-in OpenAPI marks the four affected request schemas as required for this field. The individual grants docs now show the GET response as a UUID array and PUT as 204. |

Earlier Phase 07 corrections fixed the workflow reactivation SQL alias, installed the principal resolver in the work-queue test, and corrected an acknowledgement race expectation to match the retired resource outcome.

## Deferred to deployment readiness

- Build and deploy the actual server image in an isolated Compose environment. The earlier image build stopped during base-image downloads. Compose configuration validation and native smoke checks passed previously.
- Verify database, media and log persistence across container restarts, and confirm deployed dependency isolation and secret injection.
- Verify real ClamAV definitions, scanning and scanner-backed upload/retrieval on a suitably resourced host. No real ClamAV ran during Phase 07. The approved dev and demo policy permits format-validated uploads for trusted files with scanning disabled. Production requires a real scanner. An enabled scanner failure keeps readiness down and rejects uploads.

## Blocked and remaining verification

- Frontend integration has no identified critical blocker. Production verification is blocked on the deferred deployment evidence above.
- The passing full suite and runtime drift results predate the closeout DTO change. The focused HTTP regression and checked-in route/schema checks cover that change. The isolated live export is pending on the next CI run because this workspace could not access the Docker daemon.
- Coverage is representative. Exhaustive status/error permutations, all concurrent interleavings and load capacity were outside the verification performed. Use the narrative API docs for operation-specific error codes and optional projected fields.

See the [frontend handover](FRONTEND_HANDOVER.md), [API reference](../api/README.md) and [deployment instructions](DEPLOYMENT.md).
