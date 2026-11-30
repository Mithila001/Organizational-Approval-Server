# Phase 04 — Workspaces, profiles, setup and operational integration

**Model:** more capable implementation model. **Prerequisite:** Phase 03 implemented, with its source/test compilation and handoff recorded. **Run this phase only, then stop.** Phase 05 owns consolidated execution of the tests you author here.

## 1. Outcome and read order

Finish the backend around the new engine: safe workspace/queue/Letter views, global notifications, scoped audit, employee profiles/photos, protected setup/policy/overview/reset, repeatable development initialization, and accurate permanent API/operation docs. Make the backend usable without relying on the old frontend or any temporary plan.

Read `README.md`, `STATUS.md`, `AGREED_REQUIREMENTS.md`, relevant `REPOSITORY_MAP.md` rows and the actual Phase 01/03 public service/DTO contracts. Inspect these existing files before editing their concerns:

- `letter/LetterService.java`, `WorkQueueController.java`, `LetterController.java`; `workflow/WorkflowQueries.java`, `WorkflowMembershipReader.java`.
- `notification/NotificationService.java`, `NotificationController.java`; `audit/AuditReader.java`, `AuditController.java`.
- `user/IdentityAdminService.java`, `IdentityAdminController.java`, `IdentityBootstrap.java`, `DevelopmentSeed.java`; the new authority/setup/reason service files recorded in the handoff.
- `media/MediaFiles.java`, `MediaStaging.java`, `MediaValidation.java`, `common/FoundationProperties.java`, `FoundationHealth.java`, `ServerApplication.java`.
- `server/scripts/verify_routes.py`, `check-openapi-ci.sh`, `check-dev-seed.ps1`; root `scripts/setup.ps1`, `start-backend.ps1`, `.github/workflows/backend.yml`; existing API and deployment/development docs.

Java paths abbreviated above share `server/src/main/java/com/oas/server/`. Use final WS/OP/EP/OS and capability rules from `AGREED_REQUIREMENTS.md`; consult their linked source sections only for a specific ambiguity.

## 2. First integrate the Phase 03 contracts

1. Use the engine's live eligibility, availability and visible-revision policies. Do not recreate them inside queue SQL, notifications or audit endpoints. If a required read contract is missing, add it to the owning service with a small explicit DTO; do not read around it with broader joins.
2. Bind the Phase 01 prospective-coverage port to the Phase 03 validator for role/permission/account/unit changes. Remove any temporary fail-closed implementation restrictions once the real validation is available. Confirm no permissive placeholder remains.
3. Complete the retired endpoint inventory. Remove old leaf/tree commands, HR-scope endpoints, role/user blanket historical-read switches and blocking outcome-ack policy where replaced. The old frontend can be incompatible until its separate adaptation; do not keep an insecure compatibility path.
4. Finish migration V6 (or next unused number) for profiles/governance/read-model indexes. Preserve all earlier migrations, including Phase 01/03's V4/V5 when already recorded/applied. Keep immutable history/media references intact. Do not manufacture a current revision/outcome for legacy incompatible rows.
5. Keep exact principal/setup values aligned with Phase 01: `SUPER_USER` / `ORDINARY`; organization state `INITIALIZING`, `ACTIVE`, `RESETTING`, `RESET_FAILED`. A separate workflow lifecycle must not be substituted for organization readiness.

## 3. Workspace catalogue and submission choices

Add `GET /api/v1/me/workspaces` for personal context. Return stable workflow identity/name, current applicable responsibilities, `historyOnly`, suspension/availability summary and permitted navigation metadata. Page/search it if it can grow; do not require create/submit capability simply to list reviewer/recipient/history workspaces.

- Derive inclusion from valid present staffing/entry relationships, pending personal obligations or retained authorized Letter/delivery/history relationships across applicable versions.
- Current/draining versions of one workflow produce one workspace entry. Detailed tasks still identify their pinned version.
- Explicit management scope alone does not make an administrator a personal participant. Keep administrative `/workflows` separate.
- Removing staffing cannot erase already authorized history automatically; current active account/read authority and pinned historical policy still apply.
- Include an authorized workspace with suspended or blocked responsibilities; expose availability rather than pretending it has no work.
- Include a workspace with an authorized notification-only personal acknowledgement even without `letter.read`; return safe workflow/responsibility metadata and no Letter title/body/content navigation. Do not apply a document-read gate to the entire workspace catalogue.
- Use Phase 03's `GET /api/v1/me/workspaces/{workflowId}/entries` for meaningful ordinary submission-purpose options. One eligible entry may be selected automatically; several need distinct purpose labels. Preserve source-resubmission entry context separately.

## 4. Unified work queue

Replace the old `LetterService.QUEUE`/`work`/`workCounts` coupling with a focused `WorkQueueReader` (or equivalently named existing package component). Keep SQL in the owning read model and share authorization predicates with Letter/runtime code.

### Contract

`GET /api/v1/me/work-queue?workflowId=...&kind=...&availability=...&search=...&sort=createdAt&direction=desc&page=0&size=20`

Require the intended stable `workflowId` for workspace queue operations. `kind` is optional; omission returns the unified collection. Use `DRAFT`, `HUMAN_TASK`, `ACKNOWLEDGEMENT` as the new typed presentation kinds; adapt existing plural enum names rather than keeping two taxonomies. Human action names remain Submit/Verify/Approve/Reject, not extra queue action types.

Recommended row fields: `id`, `kind`, `letterId` where authorized, `workflowId`, `workflowName`, pinned `versionId` where relevant, `responsibilityLabel`, safe `title`, `createdAt`, `updatedAt`, `availability`, `unavailableReason`, `allowedActions`, `inherited`, optional `deliveryId`, optional `visibleRevisionId`, and a safe detail target. Use stable responsibility IDs, not Letter ID for every row. Expose current preconditions when an action requires them.

### Semantics and query work

- Build an authorized UNION of own editable/unsubmittable retained drafts, pending shared human tasks for this actor, and own outstanding personal acknowledgement tasks. Apply one search/filter/order/page to that whole set. Do not page each branch then concatenate.
- Return title and workflow name directly; eliminate one Letter detail request per row. For a notification-only acknowledgement without document access, omit Letter title/content/navigation and use safe notification/responsibility metadata. `letter.acknowledge` does not globally require `letter.read`.
- Several responsibilities involving one Letter remain separate rows. A shared human task has one ID across occupants; after one valid commit, it disappears from all competing queues. A personal acknowledgement disappears only for its owner.
- Keep authorized unavailable work visible. Availability is separate from kind: for example `AVAILABLE`, `WORKFLOW_SUSPENDED`, `VERSION_SUSPENDED`, `COVERAGE_UNAVAILABLE`, `ADMISSION_CLOSED`. Resolve actual supported codes once with Phase 03; do not disclose hidden occupants/routes in the reason.
- Informational delivery with no personal obligation is not outstanding queue work. A committed later live revision must not recreate an acknowledged task.
- `/me/work-queue/counts` accepts the same workspace/search/availability filters and returns total plus counts by kind from the same authorized population. Do not merge kinds into one actionable Letter row or count private work for a dashboard.
- Add only useful indexes on actor/recipient, pending state, workflow identity, task creation time and stable tie-breakers, based on actual SQL. No separate search server/materialized analytics layer is needed.

## 5. Letters, deliveries, history and list safety

Keep `GET /api/v1/letters` as one authorized collection, with `workflowId`, relationship (`created`, `reviewed`, `received`), Letter state/outcome, date and shared search/sort/page parameters. Reconcile old `view=mine|accessible|history` into the documented relationship contract; no need for two implementations.

The core row normally represents one Letter identity, but it must not discard the user's distinct delivery relationships. Return bounded relationship summaries or an authorized paginated delivery endpoint when many exist. Use `GET /letters/{letterId}/deliveries/{deliveryId}` for a specific received reference; detail navigation must carry the receipt/revision context when needed.

**Choose visible content before searching or ordering it.** Reuse Phase 03's `LetterAccessPolicy`/reader. If several grants exist, the ordinary summary may use the newest revision the actor is independently entitled to read; it must not use a newer inaccessible revision. A fixed-delivery detail always stays on its fixed revision even if another context also grants broader access. Preserve the original delivered revision/status metadata for live references.

- Limited prior-reviewer access covers only allowed received/committed revisions and permitted outcome metadata; full historical policy covers that Letter's committed history. No automatic ancestor/child document visibility.
- Creator draft metadata follows own-draft authority, including retained but currently unsubmittable drafts. Submitted Letter revisions remain immutable.
- The `created` relationship and creator-access predicate apply to actual human-created drafts/resubmissions. Exclude `SYSTEM_DERIVED` attribution: a copied `author_user_id`, origin or trigger actor does not grant automatic access to child Letters.
- Search only authorized title/reference and documented safe fields. Never search a hidden current title/body and then return an older visible title. The same rule applies to filters, sort values, total counts, attachment counts and revision navigation.
- Authorize attachment bytes by owning Letter/revision/delivery context; raw storage ID is not a read grant. Preserve prior validated media staging/retention behavior.
- Resource relationship loss or inactive account means no ordinary read. Temporary execution suspension is not automatic loss of historical reading rights. Management inspection uses separate metadata-only DTOs.

Roll the shared list helpers out to users, roles, units, administrative workflows, workspaces, Letters, queue, notifications, audit and profile-definition lists where unbounded. Bounded permission catalogues, reason catalogues and one graph definition may remain whole responses. Select sort keys per domain; never concatenate caller-supplied SQL column names. Use consistent filters/count predicates and ID tie-breakers.

## 6. Global notifications and contextual audit

### Notifications

Retain `GET /api/v1/me/notifications` globally across authorized workflow identities; optional workflow/unread/event/date filtering is useful, but changing active workspace must not silently hide all other notifications. Return safe event summary, read state, workflow context and an authorized target only when readable. Pin old-version references correctly after a new version becomes current.

Keep notification read (`POST .../{notificationId}/read`) separate from the Phase 03 personal acknowledgement command. Notification-only is not Letter access. For any private title/body metadata, resolve current authorized projection on read. A reference no longer readable may retain a safe event record without a live content link.

Required workflow notification/delivery semantics use Phase 03's durable intent and receipt machinery, not the old best-effort `afterCommit` implementation. The existing in-app preference may suppress optional presentation notifications; it must not drop required workflow dispatch or personal acknowledgement obligations. Document this distinction; do not let a preference falsely mark a required delivery successful.

### Audit

Refactor `AuditReader` away from `hr_scopes`/`o.is_hr` and raw unrestricted `context` JSON. Audit `read` requires its capability and the event's authorized unit/target/workflow scope. For events spanning multiple units/workflows, require full relevant scope unless a deliberately safe projected record is implemented. Filter before search/count/page; an event with no public unit context is not automatically visible to ordinary audit readers.

- Persist event actor and target snapshots independent of current role/unit labels; protected Super User can have no ordinary role/unit.
- Classify protected setup/security/maintenance events; ordinary audit readers cannot acquire them through an empty/unknown scope.
- Project a safe event DTO. Never return credential material, private profile values, Letter body or a hidden revision/title through free-form audit JSON.
- Super User may read protected administration metadata but still has no blanket Letter content grant.
- Keep audit write internal/transactional and append-only during ordinary operations. Reason mode OFF does not suppress an event. Factory reset's exceptional deletion is handled only by its protected coordinator.

## 7. Employee fields, values and photograph

Implement a small `profile` package with definition/value validation and authorized read/write services. Reuse identity authorization for administrative targets; self-service uses the fixed authenticated self context and per-field visibility/editability. Do not expose identity or authority mutation through dynamic fields.

### Tables and definitions

Use relational `profile_field_definitions`, `profile_field_roles`, `user_profile_values` and a current-photo association to validated media (names are engineering defaults). Definition fields include stable ID/key, label, help text, type, required flag, applicability mode, employee-visible/editable flags, display order, lifecycle and optimistic version. Values have a unique `(user_id, field_id)` pair, validated JSONB scalar/selection value, modification metadata/version. Selected-role applicability is normalized; all-role applicability does not need one row per role.

Initial type catalogue: `SHORT_TEXT`, `LONG_TEXT`, `NUMBER`, `DATE`, `EMAIL`, `PHONE`, `BOOLEAN`, `SINGLE_SELECT`. Phone/identifier values are strings. Dates are calendar dates; numeric precision/range are explicit. Selected options have stable IDs/keys and labels. Reject unknown field IDs, mismatched types, oversized values, invalid options, inapplicable fields and unauthorized fields. Avoid arbitrary regex/script/expression execution and nested forms.

Choose bounded defaults in the validator and permanent API docs: at most 100 active definitions, 100 options per field, short text 250 characters, long text 4,000 characters; retain existing request-body limits. These are practical initial engineering limits, not new product requirements. Do not add arbitrary uniqueness to every custom field or private-field search.

### Lifecycle and requiredness

- Draft definitions are broadly editable. On publication, stable key/type/meaning are immutable; allow safe label/help/order/visibility updates, new options, requiredness changes, retirement and compatible reactivation.
- Retire populated definitions/options rather than deleting or repurposing meaning. Retain values; exclude retired/inapplicable values from ordinary active forms. Admin history access remains scoped.
- A new required field or role change may leave an existing profile incomplete. Compute/report gaps to an authorized editor; do not block login, role transfer, Letter work or unrelated security actions solely on that gap.
- Creation must supply applicable required fields through an authorized administrative creation path. A subsequent profile edit validates fields the actor can meaningfully supply. Employees cannot be forced to supply hidden/admin-only fields; administrators can fill those gaps. Reject a prohibited field write atomically rather than silently ignoring it.
- Extend Phase 01's `POST /users` DTO/application transaction to accept `profileValues` and create the account plus required initial values atomically. The authorized `user.create` operation covers valid initial creation fields within its destination role/unit context; do not accidentally require an existing-target `user.profile_edit` grant to provision a new account. Later profile edits use the separate edit authority. A failed required-field check creates neither account nor partial values.
- `employeeEditable=true` requires `employeeVisible=true`. No ordinary workflow reviewer automatically receives private employee data. Role changes retain old values and recompute active applicability/completeness.

### API and photo

| Route family | Access and behavior |
|---|---|
| `GET /me/profile`; `PATCH /me/profile` | Own visible/applicable profile fields; patch only self-editable fields and ordinary allowed self-profile attributes; version precondition |
| `GET /users/{userId}/profile`; `PATCH /users/{userId}/profile` | `user.read` / `user.profile_edit`, target restrictions and unit scope; authorized field projection |
| `/system/profile-fields` and `/{fieldId}` | Super User definition list/create/edit; explicit publish/retire/reactivate actions with version precondition |
| `/me/profile/photo`; `/users/{userId}/profile/photo` | Authorized upload/read/replace/remove of one current photo, with self/admin rules; no arbitrary Letter-media reuse |

Reuse `MediaValidation` for actual JPEG/PNG decoding, size bounds, path safety/scanning and private storage. Do not accept PDF as a photograph merely because Letter attachments allow it. Use a dedicated ownership/type relation; upload replacement publishes new association atomically and schedules safe cleanup of unreferenced prior image. Photo URLs/storage IDs confer no access. Failed replacement must not remove the previous photo. Profiles never become a route for changing passwords, roles, scopes, account state or protected identity.

## 8. Complete operational policy metadata

Phase 01 introduced `ReasonPolicyService`; finish its use on every supported business/administrative action, including the Phase 03 engine. Remove remaining unconditional `@NotBlank reason` and incompatible SQL checks for configurable operations. Do not remove all text bounds or security confirmation.

Use capability-like keys for ordinary operations and the Phase 01 `system.*` keys for protected operations. Keep a fixed typed catalogue with defaults. Read-only/trivial operations need no reason key. Ensure keys are not silently renamed between phases.

- `GET /api/v1/me/runtime-metadata`: authenticated safe capability/policy metadata with `policyRevision`, supported reason modes and applicable effective operation metadata. Per-resource `allowedActions` still comes from live domain evaluation.
- `GET /api/v1/system/reason-policies`; `PUT /api/v1/system/reason-policies`: protected read/configuration for Super User; update with expected policy revision and validated known keys/modes. Audit configuration changes.
- REQUIRED rejects blank; OPTIONAL normalizes blank to absent; OFF rejects unexpected nonblank input with a structured current-policy error. Validate current DB policy at commit; never trust client policy mode/revision as authorization.
- Use the exact operation keys/defaults in Phase 01 section F: submit/acknowledge OFF; Verify/Approve/publish OPTIONAL; reject/role change/staffing/suspension/termination REQUIRED; emergency account suspension OPTIONAL. There is no generic rename key; a rename follows the owning operation's documented key (for example `system.role.update` is OPTIONAL). All supported actions remain configurable to any mode, including disruptive operations.
- A stale policy response tells the frontend to refresh metadata and request user intent before retrying. No automatic replay of a business action with an invented reason.

## 9. Organization initialization and development fixtures

Extend Phase 01's organization singleton and setup gate; reuse unit/role/delegation/profile/policy services rather than a second wizard implementation.

| Endpoint | Contract |
|---|---|
| `GET /api/v1/system/setup` | Protected current state, saved steps/version, safe organization/demo designation and readiness issues |
| `PATCH /api/v1/system/setup/organization` | Protected bounded organization metadata update with version; setup state guard |
| `GET /api/v1/system/setup/readiness` | Protected typed field/resource issues from shared validators, no mutation |
| `POST /api/v1/system/setup/finalize` | Protected expectedVersion, readiness recheck under exclusive guard, transition INITIALIZING -> ACTIVE exactly once |

Setup sequence: protected identity/password readiness; organization information; units; roles/capabilities and delegation; custom profile definitions/operational policies; readiness/finalize. Profile definitions may be empty; valid defaults may satisfy policies. Do not require employees, workflows or current tasks to finalize. Do require a meaningful organization name, valid configured units/roles/delegation with no dangling references, and no invalid draft configuration selected for activation. Empty ordinary roles are valid; do not invent a universal “every role must approve Letters” rule.

Only protected Super User can authenticate/use setup while INITIALIZING. Ordinary account creation/login/refresh and workflow business actions remain gated until ACTIVE. Domain services enforce gates as well as controllers so a development helper cannot bypass them. After activation, valid ordinary additions/evolution remain possible; normal endpoints never reopen setup.

**Repeatable development path:** add a bounded non-secret JSON configuration example at `server/config/dev-organization.example.json` and a development initialization runner using the same services. JSON is selected because both Java and PowerShell can parse it without a new YAML-tool dependency. It describes organization metadata, units, roles/capabilities/delegation, profile fields and reason policy; no SQL, scripts or production credential material. Reject unknown keys, invalid references and unsupported schema version before applying writes.

Expose an explicit development/demo invocation through existing setup/start conventions (document exact finished commands in `server/docs/project/DEVELOPMENT.md`). It must check actual runtime dev/demo, refuse production, and never run implicitly just because a sample file exists. Support retry/resume safely with stable config keys and expected setup version; repeated identical input does not duplicate data, changed input after activation does not silently rewrite the organization or reset it.

Update `DevelopmentSeed` to finalize organization through this same path **before** optional employee/workflow fixtures. Fixture accounts inherit target role defaults; no bypass inserts that omit scope/coverage rules. Obtain local fixture credentials from authorized local configuration/environment; never copy `helper.txt` into a tracked example or the API export. Keep ordinary production provisioning's forced-password-change/session safeguards; any existing explicit dev-only fixture convenience stays confined to dev mode.

Document a simple fixture scenario covering creator, two same-role reviewers, recipient, scoped manager and protected system identity, including current/draining versions and a forward correction. Users need predictable local account names; secrets remain in local settings. Update the seed-check helper to accept a backend base URL (`http://localhost:8080/api/v1`) and work without the frontend's port 5173 proxy.

## 10. Protected factory reset and recoverability

Implement this requested capability; do not run it against the owner's working database. Keep dev/demo command helpers target-checked and production-refusing. The separately protected server API remains available in production under explicit Super User safeguards.

Recommended contract: `POST /api/v1/system/factory-reset/prepare` performs fresh Super User password reauthentication and returns a short-lived, single-use server token plus actual environment/organization and exact typed confirmation phrase; `POST /api/v1/system/factory-reset` supplies token, confirmation, expected organization version and reason per current policy. Bind token to principal/session, organization/version, purpose and expiry; store only token hash. A checkbox/demo label is never authority. Rate-limit and redact reauthentication requests.

Use a focused reset coordinator and durable maintenance record outside the organization data being cleared. State progression: READY/issued authorization -> RESETTING -> database cleared/media cleanup pending -> INITIALIZING; on recoverable failure retain RESET_FAILED with step/error class and a protected resume path. Names may align with Phase 01; do not create competing state machines. Do not mark success until required cleanup steps are complete.

1. Acquire the exclusive maintenance/authorization guard first; reread current protected principal, organization/version, policy and reset token, then verify fresh authority/confirmation and consume the token atomically. Stop new business admissions and wait for bounded in-flight transactions to finish or time out safely. All background delivery/media/refresh jobs must respect maintenance state. No transaction may recreate organization data during cleanup.
2. In a database transaction, clear the explicitly inventoried organization tables in dependency order, invalidate all refresh sessions/tokens and increment the preserved Super User's `credential_version` so existing access JWTs also become invalid. Preserve the protected identity/password hash and deployment configuration, retain reset-progress evidence, and leave setup gated. Do not drop Flyway history or the schema to implement reset. Include audit/notification/profile/policy data and ordinary accounts/units/roles/workflows/Letters.
3. Clean only managed organization media under the validated configured root, coordinated with durable reset progress and retryable bounded deletion. Never follow symlinks, delete the root's parent or deployment keys/logs/backups, or treat a configured path string as an unrestricted deletion target. Shared protected/system media, if any, must be explicitly retained.
4. Persist completion/failure and technical maintenance evidence outside wiped business audit. If deletion fails or the process crashes, keep ordinary operations gated and let Super User resume idempotently after reauthentication. Do not silently return ACTIVE with partly reset data.
5. On completion retain Super User account, require a fresh login because sessions were invalidated, restore INITIALIZING with default catalogue/policy behavior and no organization operational data. Demonstrate that bootstrap does not create a second protected identity.

Create isolated tests for wrong actor, wrong/expired/replayed token, confirmation mismatch, concurrency with an ordinary write, preserved identity/deployment config, partial media cleanup, process-step retry and successful reinitialization. Tests use a disposable DB and a dedicated temporary media directory; never invoke CLI reset against local helper settings. A reason policy OFF does not waive reauthentication, typed confirmation, audit evidence or exclusive gating.

During RESETTING/RESET_FAILED, explicitly permit the narrow protected recovery surface: CSRF/login/own credential operations needed for fresh Super User authentication, `GET /system/factory-reset/status`, `POST /system/factory-reset/resume-prepare`, and `POST /system/factory-reset/resume`. Resume preparation reauthenticates and binds a new one-use token to the existing maintenance operation; resume continues its durable step rather than starting a second reset. Ordinary authentication/access and unrelated configuration mutations remain gated. Recovery checks the protected principal directly; it cannot depend on ordinary roles/units that were cleared. Test this path through the actual security filters after the old Super User access and refresh tokens have been invalidated.

## 11. Protected System Overview

Add `GET /api/v1/system/overview`, protected Super User only. Read actual active deployment profile and configuration, not organization demo designation. Return meaningful sections: environment/version/start time/setup state; database/media/scanner readiness; effective file and session limits; authorized aggregate account/unit/role/workflow/Letter counts; available storage/database-size information.

Reuse existing properties/health components with separate per-component results. Represent unavailable/unsupported metrics as null plus a status/reason code; never coerce unknown to healthy/zero. Keep public `/health` unchanged in intent: general status only. Cache expensive aggregate/storage queries briefly (30 seconds is a reasonable initial bound), use fixed bounded queries, avoid recursive filesystem walks per request, and return no absolute private paths, signing keys, credentials, tokens, employee private fields or Letter content. Do not display a last-backup timestamp without a trustworthy provider.

## 12. Permanent documentation and usable verification commands

This work is required before handing off to the cheaper Phase 05 agent. That agent should execute commands, not design missing acceptance infrastructure.

1. Update `docs/ARCHITECTURE.md`, `server/docs/project/FOUNDATION.md`, `DEVELOPMENT.md`, `DEPLOYMENT.md`, `MEDIA.md`, and `FRONTEND_HANDOVER.md` for the actual implementation. Add focused permanent workflow/authorization/profile/setup docs if these topics no longer fit clearly. Preserve useful existing text rather than duplicating the entire discussion archive.
2. Update `server/docs/api/AUTHENTICATION.md`, `LETTERS.md`, `ADMINISTRATION.md`, API index and the controller/DTO annotations that generate OpenAPI. Include scope/error/precondition behavior, list filters/sorts, task vs Letter IDs, safe receipt/revision navigation, setup and metadata contracts. Phase 05 performs the first runtime generation/refresh of `openapi.json`; record it explicitly as pending and do not hand-edit the large generated JSON. Add clear replacement-route notes for old frontend adoption; no frontend implementation.
3. Create durable `server/docs/api/route-manifest.json` (or a comparably simple checked-in machine-readable manifest) as the explicit expected HTTP method/path inventory. Change `verify_routes.py` to compare controllers and generated OpenAPI against it; remove the exact-82 assertion and obsolete tree/HR DTO assertions. Keep meaningful missing/untyped-route checks; do not merely weaken the verifier to accept any output.
4. Remove runtime/build/CI/script dependencies on `planning/` and `docs/architecture-discussion/`. The existing verifier reads the old endpoint phase map/API contract; replace those inputs. Update GitHub Actions path filters accordingly. Update ordinary documentation crosslinks that would break if all temporary plan/discussion records were deleted. Historical progress reports need not be maintained; archive/remove links to them as current operational guidance.
5. Make the runtime OpenAPI check executable on an isolated disposable target. Existing `check-openapi-ci.sh` assumes a one-use `oas_openapi` database/role and must not be pointed at a working DB. Add `server/scripts/check_openapi.py` with a compare-only default and explicit `--refresh` mode. Each invocation exports once from a fresh container and temporary media/key paths; use bounded startup wait, process/container cleanup in finally, a unique container name, and sanitized failure logs. Reuse existing secure key generation or the already installed JDK; document any required executable. Refuse credential-bearing working-database inputs; never reuse helper.txt for this check. No frontend or new application framework is required.
6. Preserve the existing positional `verify_routes.py FILE` CLI. The runtime helper must first validate exported routes and required DTO/security/error schema assertions against the independently authored permanent manifest/contracts, then compare or atomically refresh `server/docs/api/openapi.json`. In `--refresh`, report the changed operation/schema summary without printing the whole spec, and compare the written artifact with the same runtime export; one server startup is enough. Phase 05 runs `python server/scripts/check_openapi.py --refresh` on Windows or `python3 server/scripts/check_openapi.py --refresh` on Linux after C5, then the two C6 static checks. CI uses the default comparison mode. Update COMMANDS/STATUS only if a justified existing equivalent changes this exact interface. Normalize only genuinely nondeterministic server-location data, never missing operations/schemas/security. Use the ordinary runtime security configuration; do not add an export-only authentication bypass.
7. Adapt backend seed smoke commands so they call port 8080 directly. Root `scripts/check.ps1` and the existing seed helper currently assume the frontend; do not use them unmodified for acceptance. Put all lasting helpers under `scripts/` or `server/scripts/`, never the temporary plan folder.
8. Update getting-started/user instructions for first setup, new dev initialization, changed credentials/fixture handling, new workflow creation and common troubleshooting. Keep the alpha/MIT identity. Do not write that a full acceptance suite passed yet; Phase 05 records real evidence.

## 13. Tests to author now; schedule execution in Phase 05

Use existing shared fixtures plus a small `BackendTestFixture` under test sources to avoid recreating setup/graph/users per story. Keep test setup through production domain services where their rules are relevant; low-level fixture builders may seed deliberate invalid/race states only when explicitly part of the test. New tests must be discoverable under Surefire `*Test` / Failsafe `*IT` and use real PostgreSQL where SQL/transactions matter.

| Class / owning concern | Required cases |
|---|---|
| `WorkspaceVisibilityIT` | reviewer-only and history-only workspaces; current + draining versions together; optional queue kind; distinct responsibilities; blocked work visible; counts/filter/order/pagination over authorized full set; notification-only ack row without private title; fixed recipient cannot search a hidden later title |
| `ProfileSetupPolicyIT` | field type/applicability and self/admin privacy; required-field evolution and role changes; photo ownership/replacement rollback; retire/reactivate retention; setup pre-activation gates/finalize/no normal reopen; all reason modes including disruptive OFF with audit preserved |
| `ScopedAuditIT` | scope across target units/workflows, protected event isolation, permission changes, search/count parity, no raw context secrets/body leakage, Super User metadata versus Letter content |
| `FactoryResetIT` | isolated successful reset, confirmation/reauthentication and token replay, concurrent writes/worker gate, preserved protected identity/config, media cleanup failure/resume and restart steps |
| `BackendAcceptanceIT` | Boot the real HTTP server/filter chain on a random port with PostgreSQL and temporary media; exercise login/CSRF/refresh, stale/denied authority and Problem Details, then setup -> provisioning -> publish -> submit -> competing review -> correction/final END + derived dispatch -> fixed/live delivery -> personal acknowledgement -> resubmission. Assert durable state/audit and private-media denial, not only HTTP 200. Reuse fixture helpers for setup without bypassing the boundaries under test. |
| `SystemOverviewTest` | runtime environment versus demo designation; typed absent metrics; effective limits; protected route/redacted projection; no fabricated backup status |
| Existing controller/media/security tests | changed DTOs/entry/queue contracts; retain CSRF/refresh, file validation and access protections while replacing obsolete tree/HR fixtures |

Keep parameterized authorization/reason/list cases compact. Complex reset orchestration and concurrency behavior belong in tests now so the lower-cost evaluation model only runs/fixes known cases. Do not defer implementing assertions to Phase 05. Tests must isolate state and close executors/containers/media roots to avoid artificial flakiness.

## 14. Allowed checks and final handoff

Use `COMMANDS.md`'s implementation compilation and small static-route checks. Compile production and test sources once after the coherent changes; format affected Java once if necessary. Do not run all `*IT`, a full Maven `verify`, the frontend suite, production reset or a load test in this phase. One narrowly targeted pure test is allowed for a concrete uncertainty, with the reason recorded.

Before stopping, inspect the affected diff and resolve any leftover temporary disabled route or placeholder required feature. Confirm API generation/verification helpers have exact commands and that no build/runtime dependency points into plan/discussion folders. Run only the source-route static check here; the committed OpenAPI export is explicitly pending Phase 05's first runtime refresh. Do not call stale generated JSON a passed contract check. Phase 05 will exercise runtime export and actual regression suites.

Update only temporary `STATUS.md` for progress with:

- Completed service/routes and significant changed files; any actual schema/API naming deviation from this plan.
- Final migration version range and legacy-data/initialization handling.
- Test class names and intentionally not-run selectors; exact test-compile/static results.
- Exact disposable OpenAPI export/compare and backend seed invocation on Windows/Linux.
- Confirmed permanent documentation/route-manifest locations; any unresolved blocker with a reproduction.
- Next action: **Phase 05 only, cost-effective evaluation model**.

Label this phase `IMPLEMENTED — awaiting Phase 05 acceptance`, not “all tests passed.” Then stop. A missing security boundary, failing compilation or required feature stub means `BLOCKED`, not a completed backend.
