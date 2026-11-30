# Repository map and implementation boundaries

Inspected source reference: `5cce6148e3a71e7229228b8cb1add57196dfe4e2` on `main`. Paths below are relative to the repository root. Check only relevant local diffs if the owner's checkout has advanced; do not discard them or redo the full audit.

## 1. What is actually present

The application already works under the earlier design. This is an upgrade, not a new Spring skeleton. `server/pom.xml` pins Spring Boot 4.2.0, Java 25, Maven, Flyway/PostgreSQL, Spring Security/JWT, validation, Springdoc, Testcontainers, Failsafe, ArchUnit and Spotless. These are observed repository versions, not a recommendation to chase a newer release. A JPA starter is present but current business persistence uses `JdbcTemplate` and explicit SQL.

Root `compose.yaml` has the development PostgreSQL/scanner arrangement; `compose.deploy.yaml` handles deployment. The Maven wrappers are already tracked. `helper.txt` is ignored and local-only; root `AGENTS.md` directs the local agent to read it. No need to regenerate the project or reinstall the toolchain.

## 2. Exact starting points

| Concern | Current source to inspect | Required treatment / phase |
|---|---|---|
| Request security | `server/src/main/java/com/oas/server/common/SecurityConfiguration.java`; `security/LiveAccountFilter.java`, `LiveClaimsValidator.java`, `AuthenticationService.java`, `AuthController.java` | Reuse JWT/refresh/CSRF/session safeguards; replace role/unit-dependent principal resolution and setup gating, 01 |
| Consistent authority | `common/AuthorizationGuard.java` | Existing transaction-scoped advisory guard is useful. Revalidate live principal after acquisition; explicit lock order for security/coverage/runtime writes, 01/03 |
| Identity administration | `user/IdentityAdminService.java`, `IdentityAdminController.java`, `IdentityBootstrap.java`, `DevelopmentSeed.java` | Replace HR-only authority/additive grants; split focused readers/policies/mutations as needed; protect principal; update bootstrap/seed order, 01/04 |
| Schema | `server/src/main/resources/db/migration/V1__baseline.sql`, `V2__permission_catalogue.sql`, `V3__media_reservations.sql` | Existing tree/HR/ack model is old. Forward migrations and constraints; no editing applied V1–V3, 01/03/04 |
| Workflow definitions | `workflow/WorkflowTree.java`, `WorkflowConfigurationService.java`, `WorkflowController.java` | Replace tree validation/leaf mutation with bounded versioned DAG; explicit draft/publish/entries/action signals, 03 |
| Staffing and management | `workflow/WorkflowStaffingService.java`, `WorkflowMembershipReader.java`, `WorkflowQueries.java` | Replace single/current/tree assumptions and HR-derived scope; operational-version coverage and explicit workflow scope, 03/04 |
| Execution | `workflow/execution/WorkflowExecution.java`, `WorkflowExecutionReader.java`, `AcknowledgementController.java` | Replace linear steps/outcome acknowledgement with typed tasks/dispatch/independent personal receipts, 03 |
| Atomic orchestration | `orchestration/LetterLifecycle.java`, `LetterUploads.java` | Coordinate action + revision + trusted signal + dispatch + audit under one transaction; engine cannot own Letter content, 03 |
| Letter content/read access | `letter/LetterService.java`, `LetterController.java` | Split mutation and visible-revision query responsibilities; immutable workflow-bound drafts, provenance/finality and scoped revisions/media, 03/04 |
| Queue | `letter/WorkQueueController.java`; `LetterService.WorkKind`, `WorkItem`, `QUEUE`, `VISIBLE`, `work`, `workCounts` | Currently requires kind and returns no title/workflow; replace query projection with optional kind + workflow scope + availability + stable responsibility IDs, 04 |
| Notifications | `notification/NotificationService.java`, `NotificationController.java` | Existing optional asynchronous `afterCommit` swallows failures. Required workflow delivery must use durable Phase03 dispatch; Phase04 safe global reads, 03/04 |
| Audit | `audit/AuditWriter.java`, `AuditReader.java`, `AuditController.java` | Existing reader is HR/all-affected-unit based; protected principal snapshots and contextual read projections/scopes, 01/04 |
| Media | `media/MediaFiles.java`, `MediaStaging.java`, `MediaValidation.java`, `MediaProblem.java`; `orchestration/LetterUploads.java` | Reuse image/PDF validation/private storage/scanning; revision-aware Letter access and distinct profile-photo ownership, 03/04 |
| Common errors/lists | `common/ApiErrors.java`, `PageParameters.java`, `RequestIdFilter.java` | Typed diagnostics and shared page/search/sort helpers without generic query DSL, 01/04 |
| Configuration/health | `common/FoundationProperties.java`, `FoundationHealth.java`, `HealthController.java`, `ScannerConnection.java`; `application*.yaml` | Preserve public aggregate health; build protected bounded overview, actual environment, no scanner-heavy dev changes, 04 |
| OpenAPI generation | `ServerApplication.java` OpenAPI customizer; `server/docs/api/openapi.json` | Update typed DTOs/security/error schemas; remove obsolete HrScopeView/Membership assumptions, 01/03/04 |
| Test execution | `server/pom.xml`; `server/src/test/java/com/oas/server/`; `.github/workflows/backend.yml` | Surefire `*Test`, Failsafe `*IT`, real PostgreSQL; execute in 02/05, author in implementations |
| API verification | `server/scripts/verify_routes.py`, `check-openapi-ci.sh` | Currently tied to old plan route lists/exact 82 operations and one-use CI DB. Move to durable manifest; safe repeatable disposable export command, 04 |
| Developer start/setup | `scripts/setup.ps1`, `start-backend.ps1`, `server/scripts/dev.ps1`, `check-dev-seed.ps1` | Reuse local conventions; complete repeatable protected setup/fixtures and truthful docs, 04 |
| Existing docs | `docs/ARCHITECTURE.md`, `GETTING_STARTED.md`, `USER_GUIDE.md`; `server/docs/api/`; `server/docs/project/` | Update product facts/contracts, not permanent progress diaries, 01/03/04 |

Java paths abbreviated after the first row share `server/src/main/java/com/oas/server/`. Keep implementation classes within the existing domain packages unless a new bounded responsibility (for example `profile`, `policy`, `setup`) warrants a package.

## 3. Boundaries to keep

- HTTP controllers validate DTO shape and delegate; no duplicated business SQL/authorization decisions in controllers.
- Identity/authorization resolves live principal, effective capabilities, target restrictions and scope. It calls a prospective workflow coverage boundary for relevant ordinary mutations.
- Workflow owns executable definitions, staffing eligibility, deterministic routing/validation, instance/task state and structural diagnostics. It does not parse Letter body, own attachments or trust raw client signals.
- Letter owns content, immutable revisions, provenance and business actions. Orchestration coordinates Letter/workflow/media/audit changes atomically and supplies trusted typed signals.
- Read models reuse the same eligibility and visibility policies; queries do not invent broader grants for convenience. Ordinary Letter access and administrative execution inspection have different projections.
- Required DB-side effects commit transactionally. Cross-resource media work and asynchronous delivery use only the bounded durable intent/retry state they need. Do not introduce a message broker or general event platform.
- Audit, notification/media infrastructure and workflow rule components must not depend back on orchestration. Extend `common/ArchitectureTest.java` for meaningful package boundaries once the new components exist.

Use clear method names and moderate-sized classes. Extract repeated policy/query concerns when it reduces duplicated rules; do not create a separate abstraction for every SQL statement or rewrite unrelated infrastructure.

## 4. Dependency handoff between phases

| Producer | Required consumers | Handoff contract |
|---|---|---|
| 01 | 03/04 | Protected/ordinary principal, effective capability evaluator, unit/workflow scope and operation restrictions, consistent transaction guard, shared error/list contracts, `ReasonPolicyService` |
| 01 | 03 | Explicit prospective coverage interface. Initially preserve valid existing checks or fail closed for unsupported operational changes; never a production `return true` placeholder. |
| 03 | 01 integration / 04 | One graph validator/coverage service bound into identity/staffing/publication; atomic task command service, Letter visible-revision resolver, durable delivery/ack records and safe operational diagnostics |
| 03 | 04 | Queryable pinned version/workflow identity, task ID/kind/availability, authorized receipt/revision metadata, delivery intent/retry state; no need to rebuild engine in Phase04 |
| 04 | 05 | Final route manifest/OpenAPI-generation command, authored test classes/selectors, disposable reset fixture, actual setup/dev initialization command, durable architecture/API/consumer docs |

Do not permanently keep old and new engines, old and new permission catalogues, or two independent visibility evaluators. Intermediate gated paths are acceptable only with a named replacement owner and removal before acceptance.

## 5. Existing tests worth retaining

- `common/FoundationTest`, `ScannerConnectionTest`, `SchemaIT`, `ArchitectureTest`: preserve real configuration/scanner/schema/architecture protections; update old-schema assumptions deliberately.
- `security/LoginThrottleTest`, `RefreshReplayIT`: retain abuse/session behavior while updating fixture setup for the protected principal and initialization gate.
- `user/IdentityAdminControllerTest`, `IdentityAdministrationIT`: retain API and negative authorization tests, replace HR-role assumptions with explicit capability/scope/target cases.
- `letter/LetterMediaIT`, `media/MediaValidationTest`: retain file ownership/type/limits/concurrency/privacy protection; migrate workflow fixtures and access rules. A changed workflow design is not a reason to delete media tests.
- `letter/WorkQueueControllerTest`: update optional-kind/scoped typed contract and test omission of kind.
- `workflow/WorkflowTreeTest`: replace with meaningful DAG/routing tests; do not keep obsolete root/one-parent assertions merely to preserve count.

Exact commands and test selection are in `COMMANDS.md` and the evaluation phases. The plan review did not execute these tests and makes no baseline pass claim.
