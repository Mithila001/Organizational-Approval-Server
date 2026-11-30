# Phase 05 — Consolidated backend acceptance

**Model:** cost-effective evaluation model, with narrowly scoped escalation when needed. **Predecessor:** Phases 01–04 complete. **Purpose:** obtain the necessary evidence that today's backend changes work together. This is a bounded acceptance checkpoint, not an exhaustive security audit, load test, deployment certification or frontend acceptance exercise.

## 1. Start from the delivered work

Read this directory's `README.md`, `STATUS.md`, this file and [COMMANDS.md](COMMANDS.md). Then inspect the Phase 03/04 test inventory and only the permanent API/migration instructions needed for the commands. Do not restart architecture research, replan the project, or run open-ended experiments.

Phase 04 must have delivered:

- Compiling backend and test sources, plus named tests for the requirements below.
- Updated durable API documentation, typed controller/DTO annotations and an explicit generated-export handoff. `server/docs/api/openapi.json` may still reflect the old runtime; this phase generates/refreshes it once using the supplied helper, never by hand-editing JSON.
- Updated `server/scripts/verify_routes.py`, with route truth stored outside the temporary `planning/` and `docs/architecture-discussion/` directories; no fixed 82-operation or obsolete tree/HR DTO assertions.
- A usable exact command for isolated runtime OpenAPI comparison on this machine, or a same-commit CI result covering that comparison. Any new helper was implemented in Phase 04; this phase is not a request to build test infrastructure.
- A migration/setup/seed procedure that does not wipe the user's data by default, and a clear list of any deliberately unsupported legacy data cases.
- A short inventory of intentionally deferred frontend work and any known backend limitations.

If a required deliverable is absent, report the precise missing file/command/test and return it to the implementation model within Phase 05. Do not silently accept the gap, invent a different product rule, or introduce an unplanned sixth phase.

## 2. Run this finite sequence

1. Check the tested commit/working-tree state and Docker availability once using C0 if needed. The user already started Docker. A missing Docker engine is an environment blocker, not an application failure or a reason to skip PostgreSQL tests.
2. Inspect that the required acceptance assertions exist using the table below. Use test method names and short excerpts; do not read every source file again. A missing critical assertion is a test handoff defect, not proof of correct behavior.
3. Run **C5 once**: `clean spotless:check verify`. This runs the consolidated unit and PostgreSQL integration suites and packages the backend. Reuse same-content green CI evidence when it covers the required suite; do not duplicate an already complete check for reassurance.
4. Run **C6**: first the supplied isolated runtime OpenAPI helper in explicit `--refresh` mode, which validates contracts and updates the generated file; then the two fast source/committed-export checks. Use the same runtime export for the comparison instead of a second server startup. An initially old generated spec is expected handoff work; missing operations/DTO/security assertions remain defects. Reuse exact-content runtime evidence if already available; static JSON checks alone cannot prove runtime parity.
5. Inspect the actual reports for failures, errors and skips, and perform `git diff --check`. Run an extra native readiness check only if it supplies evidence not already covered by the isolated runtime check.
6. Correct only simple, settled issues; rerun the failing class/method through C3. Record results and stop.

Do not run C2 first, because C5 includes the foundation tests. Do not execute frontend npm commands, browser walkthroughs, UI screenshots, broad dependency upgrades, load/soak tests, randomized fuzzing, performance tuning, repeated simulation sweeps or multiple complete verification passes. Graph resource-limit tests should be bounded deterministic cases already authored in Phase 03.

## 3. Expected test inventory

The exact class names are handoff contracts for this plan. A justified replacement is acceptable only when the previous implementation phase recorded the new name and equivalent coverage. Do not invent counts or claim tests already exist at the planning baseline.

| Owner | Expected tests/evidence |
|---|---|
| Phase 01 | `AuthorizationPolicyTest`, `IdentityAuthorizationIT`, adapted `IdentityAdministrationIT`, `SchemaIT`, `IdentityAdminControllerTest`; retained `RefreshReplayIT`, `LoginThrottleTest`, `FoundationTest`, `ArchitectureTest` |
| Phase 03 | `WorkflowGraphTest`, `WorkflowDispatchTest`, `WorkflowEligibilityTest`, `HistoricalAccessPolicyTest`, `WorkflowDefinitionIT`, `WorkflowRuntimeIT`, `WorkflowDeliveryIT`, `WorkflowAdministrationIT`; adapted retained `LetterMediaIT` coverage and replacement/removal of `WorkflowTreeTest` |
| Phase 04 | `WorkspaceVisibilityIT`, `ProfileSetupPolicyIT`, `FactoryResetIT`, `ScopedAuditIT`, `BackendAcceptanceIT`, `SystemOverviewTest`; reuse shared fixtures rather than copy whole scenarios into every class |
| Existing technical protections | Meaningful retained media validation, scanner protocol, upload cleanup, refresh/session, request/health/error and architecture assertions |
| Phase 04 contract tooling | Source-route and generated OpenAPI checks; isolated authenticated runtime export/refresh/compare; permanent API contracts match implemented endpoints |

`SchemaIT` must exercise both a clean database and the agreed supported upgrade path, with relevant legacy data. Do not prove migration compatibility merely by starting with an empty database. `FactoryResetIT` must use a separate disposable database/storage root; never run its reset operation against the user’s development database.

## 4. Essential acceptance matrix

This table is the finite verification target. Prefer one well-designed transaction/integration scenario that covers connected assertions over repetitive near-identical tests. Use actual database transactions for concurrency, rollback and uniqueness; mocks alone are insufficient for those behaviors.

| Area | Assertions that must be exercised |
|---|---|
| Identity and protection | Phase 02 authorization tests remain green. Current account state governs requests; explicit ALLOW/DENY and delegation rules work; privileged target protections, independent unit/workflow scopes and protected Super User identity cannot be bypassed. |
| Graph validity | Reject cycles, unsupported action/signal pairs, missing or ambiguous continuing destinations, invalid terminal behavior, cross-version edges and resource-limit violations. Validate all possible required outcomes and derived paths. Multiple entry choices use actual eligibility. |
| Shared responsibility | Each acting occupant independently has the required role and complete capabilities; privileges from multiple people are never combined. Two valid competing submissions produce exactly one committed action/revision/dispatch; the loser receives a clear conflict and leaves no partial effects. |
| Simulation | Unsaved simulation and mandatory publication/configuration checks use the shared deterministic rules. Invalid design cannot bypass validation by skipping the simulator. Simulation does not persist runtime actions, Letters, notifications or staffing changes. |
| Creator drafts | Only the creator saves server-side drafts; ordinary draft edits use concurrency/version protection. Reviewer changes become permanent only through the single atomic decision action. No reviewer save-draft endpoint survives. |
| Active correction | A configured corrective action continues the same active Letter/instance with committed revision history. It does not create a new draft, silently rewind a graph edge or permit editing a finalized Letter. |
| Finality | Final authorized approval/rejection establishes the canonical outcome immediately; personal acknowledgement does not delay it. END without a final decision produces neutral completion rather than manufacturing approval. Finalized content/revisions are immutable. |
| Branch dispatch | Exactly one configured applicable actionable/END destination retains the original Letter; other actionable destinations create independent derived Letters. Passive delivery/notification does not duplicate Letters. Mixed END plus derived continuation finalizes the appropriate branch while descendants continue. |
| Lineage and rollback | Derived Letters pin source revision/provenance and do not change when the source later changes. Required dispatch, action, revision, lineage and audit commit together; a failure rolls back or uses the explicitly designed durable recovery state. Retrying never creates duplicate children/tasks. |
| Resubmission | A new Letter/instance references the immutable prior Letter and obeys source-configured CURRENT/SOURCE policy. Unavailable destination blocks with a reason; there is no silent fallback, retired-version revival or cross-workflow resubmission. |
| Version isolation | Publishing a new version preserves existing instances and old-version required staffing. Current-only ordinary admission, explicit source-version resubmission admission, drain/suspension/retirement and termination follow their distinct rules. |
| Ordinary staffing changes | Role/permission/occupancy changes cannot invalidate required coverage. After permission/availability changes, ineligible occupants may remain assigned but cannot act if another fully eligible occupant preserves coverage. Role reassignment is stricter: all operational assignments must first be removed/replaced. Diagnostics identify the impact within the actor's visibility. |
| Emergency suspension | Authorized emergency suspension promptly invalidates the account even if coverage simulation fails. Only affected entries/required routes become unavailable; unaffected entries/work continue. Recovery restores eligible coverage without silently skipping work. |
| Delivery and notification | SNAPSHOT pins the authorized revision/media; LIVE exposes authorized current content under current eligibility. Notification-only grants no Letter access. Creator/participant/account/role selectors resolve an eligible available audience; empty/skipped audiences are handled explicitly. Notification read state is independent of acknowledgement. |
| Personal acknowledgement | Informational delivery creates no acknowledgement work. Acknowledgement is personal, non-blocking and idempotent; new LIVE revisions do not recreate it. A notification-only personal acknowledgement does not require or grant `letter.read`. Ineligible/unavailable recipients do not leave artificial required work. |
| Visibility and history | Ordinary access, current responsibility, historical access and explicit delivery are separate contexts. No blanket Letter read for Super User. Loss of eligibility/revocation is reflected in detail, revision, attachment, notification and audit reads. |
| Unified work queue | Drafts, current responsibilities and personal acknowledgements use the agreed unified queue contract and tags. Queue and counts apply the same required workflow identity scope/filters; notifications remain global. Multiple relationships do not duplicate one responsibility; distinct responsibilities for the same Letter stay distinct. |
| Lists/search/counts | Authorization is applied before pagination and counting. One bounded search value/list, allowlisted sort and deterministic tie-breaker work; counts, total pages, snippets and inaccessible identifiers do not leak hidden Letters, users or workflows. |
| Audit | Authorized scoped audit access works without granting Letter content access. Structured events preserve actor/time/reason/context; sensitive content, credentials, tokens and inaccessible details are absent from projections. Business audit remains separate from technical file logs. |
| Reason policy | Global reason requirements are enforced on the server for the configured operations, including direct API requests. Policy metadata is readable in its permitted scope; missing/blank/oversized reasons fail consistently and supplied reasons are audited correctly. |
| Profiles | Field types, options, applicability, requiredness, editing authority, inactive definitions and retained values behave as documented. Profile incompleteness does not become an unrelated login/approval blocker. Profile-photo access and validation cannot bypass private media rules. |
| Setup | Protected setup resumes safely, validates finalization and blocks business actions before completion while keeping permitted setup/auth/health paths usable. Setup status does not disclose secrets. Demo designation does not change actual deployment profile/security. |
| Seed/reset | Development seed is repeatable under its documented contract and has no production path. Factory reset requires protected authority, confirmation/re-authentication and exclusive coordination, preserves protected identity/deployment configuration, clears intended operational data, records required external evidence and recovers safely from a deliberate failure. |
| System Overview | Super User-only bounded aggregate diagnostics contain no secret values or unrestricted Letter content. An unavailable component yields an honest partial/unavailable result rather than a false success or entire unbounded query. |
| HTTP and media safeguards | Real HTTP tests exercise authentication, stale/revoked authority, CSRF refresh flows, request validation, consistent Problem Details/request IDs and object-level read/write denials. Valid images/PDFs remain supported; unauthorized/stale media references, unsafe uploads and failed cleanup do not bypass storage/scan rules. |
| Operational defaults | Dev scanner remains disabled by default within the user’s resource limit. Production scanner enforcement, public minimal health response and dev/demo/prod separation remain tested; no real antivirus download is required to rerun protocol/configuration tests. |
| Permanent contracts | Published API routes/DTOs and runtime OpenAPI match; docs explain authentication, scopes, lifecycle, errors, migration/setup and frontend breaking changes. Build/runtime/test tooling has no dependency on temporary plan files. |

If one of these scenarios is covered by several methods in an existing test class, record that mapping. Do not duplicate it solely to create a preferred class name. Conversely, a smoke test that only returns HTTP 200 is not evidence for the privacy or transaction guarantee in the table.

## 5. Three joined journeys

`BackendAcceptanceIT` should already implement these small end-to-end backend journeys with reusable fixture setup. Running them as part of C5 is enough; do not repeat them manually through a browser.

1. **Ordinary Letter:** an eligible creator saves a draft, selects a valid entry, submits, an eligible shared reviewer atomically edits+verifies, the final approver finalizes, a recipient performs personal acknowledgement, and queue/history reflect the correct transitions. Include one unrelated user denied from content/media.
2. **Fork, correction and source:** dispatch creates a continuing Letter and derived Letter from one pinned revision; active correction affects only its own Letter; one branch ends while another continues; finalized resubmission uses the configured allowed version or returns the explicit unavailable reason.
3. **Administrative impact:** a normal permission/staffing change that would destroy coverage is rejected; an authorized emergency suspension succeeds promptly, affected admissions wait while unaffected work remains available, and a valid replacement recovers coverage without changing completed history.

Setup/reset isolation is covered in its dedicated tests because mixing destructive reset into ordinary journeys makes failures harder to diagnose. Do not broaden these journeys into frontend or load testing.

## 6. Failure triage and rerun budget

Read the first failing assertion and relevant cause. Group failures sharing the same source. Keep full logs local, and provide only redacted short excerpts in the chat/handoff.

| Failure class | Response |
|---|---|
| Environment unavailable | State the failed command and precise dependency. Request Docker startup only if actually unavailable; do not ask the user to reapprove ordinary already-authorized tests. Resume Phase 05 when fixed. |
| Formatting/import/DTO fixture typo | Make a small correction, verify only the changed file/class and run C3. A confirmed public-contract change may require regenerating OpenAPI once. |
| API export differs from runtime | Compare the changed operations/schemas. If implementation matches the settled contract, regenerate using the Phase 04 helper and rerun C6; otherwise return the contract defect to the implementation model. Do not hand-edit JSON to conceal a runtime problem. |
| Old tree/HR test assertion | Migrate the test to the documented replacement behavior and preserve its meaningful protection. Do not retain an obsolete runtime endpoint merely for the old test. |
| Security/privacy/concurrency/finality/reset/migration defect | Escalate the smallest reproducible failure to the higher-intelligence model in this same phase. Include expected rule, method, inputs without secrets, actual output, relevant files and the exact narrow rerun. |
| Broad failures after one shared fix | Expand only to tests directly affected by that shared change. One fresh full run is justified only if the prior full-suite evidence is invalidated by a broad correction; write that reason explicitly. |
| Same root cause survives two corrective attempts | Stop speculative fixing and mark blocked with evidence. Do not spin through alternate commands or weaken checks. |

Never mark tests passed when they were not run. Never treat Docker-disabled integration tests, missing selectors, all-skipped tests or a successful package with skipped tests as acceptance. Do not use Flyway repair, delete operational data, relax authorization, remove a database constraint, suppress a failing test or disable a CI check to obtain a green result.

## 7. Completion and deletion readiness

Mark this phase complete only when the required verification actually passes and any material unverified behavior is explicitly reported. A remaining critical authorization, data-loss, migration, concurrency or lifecycle defect means `BLOCKED`, even if unrelated tests are green.

Write a concise final entry in `STATUS.md` containing:

- Exact tested commit or working-tree state and the command/evidence source for C5/C6.
- Surefire/Failsafe actual counts, failures/errors/skips, route/OpenAPI result and any targeted reruns.
- Any files changed in this phase and the reason; permanent documentation/API changes where applicable.
- A short list of unresolved limitations or environment checks, distinguishing failures from unexecuted checks.
- The permanent documents the frontend agent should read, plus the backend API changes it must integrate.
- Confirmation that `planning/backend-upgrade/` can be deleted without breaking builds, migrations, tests or runtime code. Older discussion/planning material may be deleted after its agreed rules have been copied into enduring docs; do not delete it automatically in this phase.

Use the same temporary `STATUS.md`; do not maintain old implementation-status reports or a second completion diary. The real persistent outputs are backend code, tests, migrations and concise permanent architecture/API/setup documentation.

**STOP. Report the backend acceptance result and outstanding limitations. Do not start frontend implementation, production deployment, a fresh audit, another phase, or an automatic push.**
