# Phase 01 — Identity, authorization and shared foundations

**Model:** higher-intelligence implementation model. **Run only this phase, then stop.**

## Outcome and boundaries

Deliver the new identity/security foundation, V4 migration, reusable reason/list contracts, setup gate, and tests ready for Phase 02 to execute. The backend must compile and deny unfinished operations safely. Phase 03 implements the workflow graph and Letter runtime; Phase 04 completes workspace, profiles, setup/reset and integration. Do not implement those later features here merely because a related table or interface is needed.

Read the plan [README](README.md), [agreed requirements](AGREED_REQUIREMENTS.md), current `STATUS.md`, and this file first. The repository baseline is `5cce6148e3a71e7229228b8cb1add57196dfe4e2`. The scope below is based on inspected source, not an assumption that the original design was already implemented. Exact new table/class/endpoint names are the selected engineering baseline; agreed business semantics take precedence if a coherent local adjustment is necessary.

### Essential local preparation

1. Inspect `git status --short` and current HEAD. Preserve unrelated local changes. Do not re-audit the whole repository.
2. Read root `AGENTS.md`. Its `/helper.txt` instruction means the user's **repository-root `helper.txt`**, which is ignored by Git and unavailable in the remote snapshot. The user explicitly permits reading its temporary development credentials, database name and related settings. Use those values locally; never echo credentials, copy them into tracked files, include them in notes, or commit the file. Do not search unrelated machine locations for it.
3. Docker is already started by the user. Check availability only when a required database command actually needs it. If Docker is unavailable, ask the user to start Docker and mark the affected check blocked; continue independent code work. Do not install/reconfigure Docker or start ClamAV to satisfy this phase.
4. Keep the existing Maven/Java toolchain and current dependency versions. The inspected POM declares Java 25 and Spring Boot 4.2.0; do not spend this phase upgrading the stack.
5. Use the shared migration route in `README.md` and `AGREED_REQUIREMENTS.md`. V1–V3 remain immutable. Use an isolated database for checks; do not reset the user's existing database or volumes as a shortcut.

## 1. Focused source map

All Java paths below are relative to `server/src/main/java/com/oas/server/`.

| Current source | What it currently does | Phase 01 change |
|---|---|---|
| `user/IdentityAdminService.java` | Large SQL service with `is_hr`, `hr_scopes`, additive individual grants and repeated authorization SQL | Split authority evaluation from administration; replace HR logic, implement overrides/targets/scopes and guarded mutations |
| `user/IdentityAdminController.java` | `/api/v1` units, roles, users, individual permissions, HR scope and history-grant routes | Typed new contracts; granular operations; remove obsolete public routes; nullable bounded reason input |
| `user/IdentityBootstrap.java` | Creates protected role plus HR/Executive units and a role-bound Super User | Create dedicated system principal and setup record without mandatory business role/unit/HR |
| `user/DevelopmentSeed.java` | Seeds old permission keys and tree-based workflows | Prevent stale seed from running; preserve explicit dev opt-in; new complete seed belongs to Phase 04 |
| `security/AuthenticationService.java` | JWT/refresh rotation, password changes, `/auth/me`; profile joins require role/unit | Preserve token mechanics; support system principal, current effective capabilities and setup/account gating |
| `security/LiveAccountFilter.java` | Live account status, credential version, forced-password gate | Include suspended/setup state; preserve generic unauthorized response and credential checks |
| `common/AuthorizationGuard.java` | Transactional shared/exclusive PostgreSQL advisory lock; actor lookup inner-joins role/unit | Retain guard and lock ID; separate ordinary/system account validity and enforce setup/maintenance state |
| `audit/AuditWriter.java` | Transactional append and role/unit actor snapshot | Support system-principal attribution without dummy business membership; retain immutable historical snapshots |
| `workflow/WorkflowMembershipReader.java` | Legacy tree membership and current-workflow locking | Expose temporary conservative integrity adapter; Phase 03 replaces its legacy query model |
| `common/PageParameters.java`, `common/ApiErrors.java` | Page-size validation and RFC 9457 response shape | Small reusable list types and structured security/integrity/policy conflict errors |
| `db/migration/V1__baseline.sql`, `V2__permission_catalogue.sql`, `V3__media_reservations.sql` | Original schema, 14 old permission keys, media reservations | Read them; add V4 rather than edit applied scripts |

Read these business references only for the relevant sections: [final capability matrix](../../docs/architecture-discussion/capability-and-authorization-matrix.md), [identity final rounds](../../docs/architecture-discussion/identity-and-authorization.md), [operational policies](../../docs/architecture-discussion/operational-policies.md), [setup closure](../../docs/architecture-discussion/organization-setup-and-system-overview.md), and [list conventions](../../docs/architecture-discussion/backend-list-conventions.md). Older “open” proposals in those documents do not supersede the final rounds.

## 2. Fixed rules to implement

### Identity and authority

- An ordinary account has exactly one active role and one organizational unit. A role may combine administrative and Letter capabilities. Role/unit names, including “HR”, confer no authority.
- Super User is one protected system identity outside ordinary role/unit membership and workflow occupancy. Use a dedicated principal kind, not a configurable wildcard role.
- Super User has system-administration authority, **no automatic Letter body, revision or attachment access**. Keep system administration and contextual business access as separate checks.
- Effective ordinary capabilities are `(role grants ∪ individual ALLOW) − individual DENY`; absence of an override means inherit. There is one row per account/capability, never contradictory ALLOW and DENY rows.
- Empty ordinary roles are valid. A role with insufficient effective capabilities cannot staff a corresponding responsibility.
- Possessing a capability does not permit delegating it. Ordinary permission-override administration requires its own capability, a Super User-controlled grant/removal allowlist, valid operation/target restrictions and scope.
- Initially only the defined business `letter.*` capabilities are eligible for ordinary delegated override changes. Protected/system keys and administrative/delegation capabilities cannot be delegated by ordinary managers.
- No self-modification of security authority. Self-service password/profile operations remain separate from administrative security mutations.
- Existing privileged targets are protected based on effective **or role-inherited** administrative/delegation authority and protected scopes/delegation, including authority temporarily masked by DENY. Sensitive changes to those targets require Super User. The universal default own-unit scope and empty workflow scope alone do not classify every ordinary employee as privileged; non-default protected scope/delegation is assessed explicitly.
- Explicitly authorized provisioning or reassignment of an eligible, unprivileged, different account into an administrative role is allowed. Do not reject merely because the destination role is more powerful.

### Reset behavior is precise

| Change | Individual permission/target/delegation exceptions | Extended unit scope | Workflow management scope | Workflow implications |
|---|---|---|---|---|
| Assigned role changes | Clear all; apply new role defaults | Reset to own unit | Reset to empty selected scope | First remove/replace **all operational assignments**, even when another occupant could cover |
| Unit changes only | Retain | Reset to new own unit | Retain | Validate prospective domain integrity and both source/destination scopes |
| Shared role definition changes | Retain explicit account exceptions | Retain | Retain | Recompute all affected accounts and validate required coverage |
| New account | Inherit role defaults; no creator exceptions | Own unit | Empty selected scope | No implicit assignment or privileged access |

Do not invent extra permission-delta approval on valid role reassignment. Removing a previous DENY as part of a role change is intentional; the actual actor authorization and integrity rules still apply. A same-role no-op must not be a hidden “reset all exceptions” operation.

### Scope and lifecycle

- Unit scope modes: `OWN_UNIT`, `OWN_AND_SELECTED`, `ALL_UNITS`; ALL includes future units. Administrative scope does not establish organizational membership or Letter visibility.
- Workflow management scope is independently `SELECTED_WORKFLOWS` or `ALL_WORKFLOWS`, empty selected by default. Participation is separate. Ordinary workflow creation requires the creation capability and all-workflows scope.
- Operation target-role restrictions are allowlists. Missing restrictions deny delegated security operations. Being allowed to create a role's accounts does not imply authority to modify existing accounts of that role.
- Transfer checks both source and destination units; role change checks permitted existing target role and destination role.
- Ordinary account deletion is unsupported. Disablement preserves attribution and undergoes coverage validation. Emergency suspension promptly denies the account and invalidates sessions even if coverage fails; it never bypasses actor/target authorization.
- Only Super User manages protected role definitions, delegation configuration, scope extensions, organization policies/setup/profile definitions, system overview, factory reset or exceptional workflow termination. None is a grantable ordinary permission.

## 3. Ordered implementation work

### A. Add V4 identity and foundation migration

Create `server/src/main/resources/db/migration/V4__identity_and_foundation.sql`. Use normal foreign keys/checks/unique constraints and indexes on lookup pairs; do not introduce a generic policy document or JSON rule evaluator.

| Table/change | Selected representation and invariant |
|---|---|
| `users.principal_kind` | `ORDINARY` or `SUPER_USER`; ordinary requires role/unit; system principal has neither. Make legacy role/unit columns nullable only with a conditional check; enforce one system principal with a partial unique index |
| `users.account_status` | Extend to `ACTIVE`, `DISABLED`, `SUSPENDED`. Preserve version and credential-version counters; protected system identity cannot be ordinary disabled/suspended/reassigned |
| `roles.version`, `organizational_units.version` | Nonnegative bigint, default 0, for optimistic configuration changes. User override/delegation/scope writes share and increment `users.version`; shared role configuration writes share and increment `roles.version` |
| `user_permission_overrides` | `(user_id, permission_id)` primary key, `effect` ALLOW/DENY; no INHERIT row |
| `role_operation_targets` | `(role_id, operation_key, target_role_id)` primary key; fixed operation-slot vocabulary, not arbitrary strings supplied by organizations |
| `user_operation_target_overrides` | Same operation/target pair per user, ALLOW/DENY; role defaults plus explicit exceptions |
| `role_delegable_permissions` | Default allowlist per role; only catalogue-defined business keys are ordinary delegable |
| `user_delegable_permission_overrides` | Individual allowlist additions/removals controlled by Super User; reset on role reassignment |
| `user_unit_scopes`, `user_unit_scope_units` | One mode per ordinary account and optional extra units; missing row means OWN_UNIT. Own unit is derived live, not copied into extensions |
| `user_workflow_scopes`, `user_workflow_scope_items` | One mode plus selected workflow IDs; missing row means empty selected. Can reference existing `workflows` identity table; Phase 03 retains/reconciles that identity |
| `organization_settings` | Singleton: `setup_state` INITIALIZING/ACTIVE/RESETTING/RESET_FAILED, `organization_name`, `demo_designation`, `version`, `policy_revision`, `finalized_at`. Phase 04 owns full setup/finalization/reset |
| `reason_policy_overrides` | One row per known operation key with mode REQUIRED/OPTIONAL/OFF; absence uses server catalogue default |
| Security-impact marker | Minimal durable `account_security_impacts` record or equivalent transactionally persisted marker identifying account/version needing post-suspension coverage recomputation; no queue framework |

Migration treatment:

1. Identify the legacy Super User by the protected legacy role, verify there is at most one, migrate its identity explicitly, and preserve its password hash/credential metadata. If ambiguous, stop migration with actionable diagnostics; never pick an arbitrary user.
2. Do not create an HR unit or copy `is_hr` into new authority. Leave legacy columns/tables readable only where required until the later code replacement removes their consumers.
3. Insert the complete final ordinary capability catalogue by stable semantic key. Keep legacy records only as migration evidence until later cleanup; the new resolver/catalogue excludes obsolete keys. Never infer new broad administrative authority from `user.manage`, `workflow.leaf_manage` or old historical-read grants.
4. Do not silently expand old additive grants into new permission sets. Exact overlapping keys can be preserved only with their new contextual safeguards; any unsupported mapping remains unavailable pending explicit reconfiguration. Target allowlists and scopes default to least authority. Record the actual mapping choice in the handoff.
5. A fresh database starts INITIALIZING. Existing legacy rows do not prove the new organization setup is valid; do not automatically mark them ACTIVE. Preserve data and give a clear one-time reconfiguration/isolated-development-database path. Today's upgrade does not promise lossless conversion of old active Letter executions.
6. Do not wipe an existing database to make V4 succeed. An isolated new development database is the non-destructive fallback. Preserve applied Flyway checksums.
7. Add schema tests for fresh V1→V4 installation and V3→V4 upgrade fixtures. Do not remove the legacy workflow tables in V4; Phase 03 owns V5.

### B. Centralize live authority evaluation

Add focused classes under `security/` (or a small `security/authorization/` package): `AccountAuthorityReader`, `EffectiveAuthority`, `AuthorizationPolicy`, `AdministrativeScope`, and `ProtectedOperation`. Keep SQL persistence helpers small; retain JdbcTemplate rather than converting this project to JPA.

`AccountAuthorityReader` returns a typed snapshot: principal kind, current status/credential version, role/unit state, effective capability keys, inherited administrative keys, target restrictions, delegation allowlist and scopes. Never return hashes or tokens. Prefer one bounded query/batch per request or transaction, not per list row. Avoid a long-lived cache requiring invalidation design today; transaction/request reuse is sufficient.

`AuthorizationPolicy` exposes explicit operations, for example `requireProtected(actor, operation)`, `requireCapability(actor, key)`, `requireManageTarget(actor, operation, target, destination)`, and scope predicates. Never use “Super User means every business action succeeds”. Public contracts use semantic keys, while the database may retain UUID permission IDs internally.

Use fixed target-operation slots:

- `user.create.destination` for permitted new-account role.
- `user.role_change.target` and `user.role_change.destination` separately.
- Existing-target slots for `user.read`, `user.profile_edit`, `user.transfer`, `user.permission_override`, `user.credentials_reset`, `user.disable`, `user.enable`, and `user.emergency_suspend`.

A role may have distinct allowlists per supported operation; no organization-created policy code. SU-only configuration writes validate that referenced roles/permissions exist and that protected system identity cannot be a target role. Individual additions/removals apply over role defaults; deny wins. Return structured immutable views rather than raw SQL maps.

Role-validation prerequisites are deliberately small: `letter.edit`, `letter.submit`, `letter.verify`, `letter.approve`, `letter.reject`, and `letter.resubmit` need effective `letter.read` for the relevant document action; actual create/resubmit/entry requirements and node-specific required actions remain workflow/Letter context checks. `letter.acknowledge` may resolve an authorized notification-only personal item without granting or requiring Letter body access; do not make `letter.read` its global prerequisite. Do not require every administrative role to have every read capability. Do not silently add missing permissions. Validate contradictions and known escalation paths, not an exhaustive proof of every possible business configuration.

### C. Preserve transactional authorization and add prospective integrity contract

Keep `AuthorizationGuard` and its advisory lock. Every sensitive mutation obtains the exclusive authorization lock **before** reading authoritative account/role/scope state and before resource locks. Ordinary business transactions use its shared form; sorted workflow IDs and then sorted resource IDs establish consistent lock order. Preserve the existing bounded lock timeout and map lock failures to actionable conflicts.

Fix the live actor query so ordinary accounts require active role/unit while the protected system principal does not need either. Share the actor-validity rules with login/refresh/filter checks; do not paste divergent predicates into every service.

Add a typed prospective-validation port in the workflow domain:

```java
// Under workflow.validation; these are value contracts, with no user-service imports.
record AuthorityChangeSet(
    ChangeKind kind,
    Map<UUID, EffectiveActor> proposedActors,
    Set<UUID> affectedRoleIds) {}

// workflow.WorkflowIntegrityValidator application facade.
void validateProspectiveChange(AuthorityChangeSet change);
```

`EffectiveActor` contains only rule inputs (account ID, ordinary/available state, role/unit IDs, effective capability set), not credentials or profile data. `ChangeKind` distinguishes role reassignment, role grants, permission overrides, transfer, ordinary disable/enable and eligibility changes. Validation failure returns bounded authorized diagnostics such as workflow/version/node IDs and missing coverage; no Letter content. Phase 03 extends the same facade for publication/staffing and implements the shared graph rules.

For Phase 01's legacy adapter, deny ordinary mutations that would affect legacy workflow responsibility when safe prospective validation cannot yet be established. Do not use “no pending task” as proof of safety. Role reassignment is always rejected while any operational assignments remain. Record temporary coverage limitations explicitly. Phase 03 replaces the conservative adapter; it must not persist as a second validation engine.

Emergency suspension is different: authorize actor/target, commit SUSPENDED + credential-version increment + refresh revocation + audit + durable recomputation marker in one short transaction. Coverage preview/recomputation runs after that denial is durable; failure leaves work marked for recomputation and never restores account access. Do not perform expensive graph simulation under the suspension transaction. Existing transactions admitted before suspension are serialized by the guard; all subsequent requests fail live checks.

### D. Rework administration methods and contracts

Keep controllers thin. Split the current large service into coherent authorization, role configuration and account-administration services as needed; no one-class-per-method framework. Reuse the transactional `AuditWriter`.

| Contract under `/api/v1` | Work in this phase |
|---|---|
| `GET /auth/me` | Principal kind, ordinary role/unit if applicable, effective capabilities, safe scope summaries, forced-password/setup state; no invented role for SU |
| `GET/POST /units`, `PATCH /units/{id}` | `unit.read`/`unit.manage`, scoped metadata, all-unit scope for ordinary creation; prevent unsafe retirement; remove `isHr` from public contract |
| `GET/POST /roles`, `PATCH /roles/{id}` | SU-only full role configuration; scoped administrators receive only their permitted minimal role choices through explicit operation context |
| `GET /permissions` | Typed fixed ordinary catalogue; protected operations are separate and unassignable |
| `PUT /roles/{id}/permissions` | SU only; semantic `permissionKeys`, expected version and optional bounded reason; preserve all individual exceptions; validate affected coverage |
| `PUT /roles/{id}/delegation` | SU only; operation-target allowlists and delegated business-permission allowlist; no implicit scope grant |
| `GET /users`, `GET /users/{id}`, `POST /users` | Capability + target role + unit scope; ordinary setup gate; creation inherits defaults and protected temporary-credential protocol |
| `POST /users/{id}/change-role` | Source/destination role authorization, protected/self checks, assignment removal prerequisite, reset exceptions/scopes, audit |
| `POST /users/{id}/transfer-unit` | Source/destination unit checks, protected/self checks, reset unit extensions only, prospective validation |
| `PATCH /users/{id}/permission-overrides` | Explicit list of `{permissionKey,effect:ALLOW\|DENY\|INHERIT}`, expected version, reason; only listed keys change; check every removal/reset against same delegation allowlist |
| `PUT /users/{id}/delegation` | SU-only individual target/delegation exceptions; shared role defaults remain unchanged |
| `PUT /users/{id}/administrative-scope` | SU-only unit mode/selected IDs and independent workflow mode/selected IDs; validate targets; never treat scope as a capability |
| `POST /users/{id}/disable`, `/enable`, `/emergency-suspend`, `/reset-password` | Granular capabilities, target protection, concurrency checks, session lifecycle and audit |
| `GET /system/setup` | Protected status/organization metadata/readiness placeholder fields that truthfully identify unfinished setup; no fake finalization |

Full profile fields/photos and self-service profile APIs belong to Phase 04. The existing display-name edit may remain as scoped `user.profile_edit`, but it must accept only profile fields, never role/unit/password/status/scope from a general patch object.

Remove or explicitly make unavailable `/historical-reading`, `/hr-scope`, and additive `/individual-permissions` contracts; no alias should retain old broad grants. Remove the obsolete `max=14` permission-count assumption. Full role definitions, target restrictions and delegation configuration must not be exposed through the ordinary role-choice endpoint. Unit/role selectors must return sufficient permitted labels without requiring global admin access.

Use expected-version checks for all security mutations (including role/delegation/scope changes); increment the relevant version in the same transaction. Conflicts must not partially reset exceptions or scopes. Apply audit before commit and include actor, target, before/after safe authority metadata and policy-normalized reason. Never audit passwords, refresh/access tokens, signing keys or unrestricted profile values.

Temporary credentials must remain one-time first-login credentials with forced password change. Keep the current password-hashing and refresh replay protections. Privileged provisioning must not yield a reusable password or session impersonation facility; deliver the temporary credential only through the authorized creation/reset response or accepted operator input and never persist plaintext. The plan does not authorize sending credentials through email or messaging.

### E. Setup and live authentication gates

Bootstrap creates only the protected system principal and INITIALIZING organization record. Remove mandatory HR/business-unit creation. Re-running configured bootstrap must not overwrite an existing system principal or credentials. Adapt `AuditWriter.actorSnapshot` and authentication/profile SQL to the new nullable business membership.

While INITIALIZING, allow the authenticated Super User to access setup, relevant protected configuration and own credential operations; deny ordinary provisioning/authentication and operational workflow activity. There is no requirement to have employees or published/staffed workflows before finalization. Phase 04 owns readiness and finalization; Phase 02 may seed a valid ACTIVE organization **inside isolated tests only** to exercise ordinary provisioning. No production/dev HTTP bypass to force ACTIVE.

RESETTING/RESET_FAILED are maintenance states reserved for Phase 04: ordinary access and mutations fail safely, while the narrow protected recovery path remains possible. Runtime deployment mode and demo designation are separate fields; demo metadata cannot bypass production security.

Login and refresh must recheck active ordinary role/unit and setup state, in addition to status and credential version. Forced password change restricts operations to the existing narrow route set. Disabling, emergency suspension and credential reset revoke refresh sessions and invalidate old access tokens. Enablement never restores previously revoked sessions. Role/grant/scope changes use current DB authority on the next request, regardless of JWT age.

Gate unfinished legacy workflow/Letter/media/queue/acknowledgement/audit route families with an explicit temporary unavailable response such as `503 BACKEND_UPGRADE_INCOMPLETE`. Preserve auth, health and completed identity routes. A small temporary availability guard is sufficient; do not create an elaborate feature-flag system. Document each gated family in `STATUS.md`; Phase 03/04 removes gates when the replacement implementation is complete. Never deploy an intermediate phase as the finished backend.

### F. Reason policy and shared list/error foundation

Add `policy/ReasonPolicyService` with a fixed server-owned operation catalogue, default modes and override lookup. `check(operationKey, rawReason)` reads the current effective policy under the mutation transaction and returns normalized reason or structured validation failure. SU policy CRUD and authenticated startup metadata are Phase 04 work, but ordinary identity mutations call this service now; Phase 03 reuses it.

| Default | Initial operation keys |
|---|---|
| REQUIRED | `letter.reject`, `user.role_change`, `user.transfer`, `user.disable`, `user.credentials_reset`, `user.permission_override`, `workflow.staffing_manage`, `workflow.suspend_resume`, `workflow.retire`, `workflow.admission_manage`, `system.role.permissions`, `system.delegation.update`, `system.scope.update`, `system.factory_reset`, `system.workflow.terminate` |
| OPTIONAL | `letter.verify`, `letter.approve`, `workflow.publish`, `user.enable`, `user.emergency_suspend`, `system.role.update`, `system.policy.update`, `system.profile_field.update` |
| OFF | `letter.submit`, `letter.acknowledge`, `workflow.edit_draft`, `system.setup.finalize` |

These are selected engineering defaults, not hard safety minima. Every supported operation allows REQUIRED, OPTIONAL or OFF; protected confirmation/reauthentication and audit remain independent. Trim reason text; maximum 1,000 characters. Blank normalizes to absent. REQUIRED needs a nonblank reason; OPTIONAL accepts absence; OFF rejects nonblank reason with a clear policy-mismatch response. Include current policy revision/mode in an authorized error so the client can refresh metadata; never automatically resubmit a business action.

Remove unconditional reason `@NotBlank` checks for Phase 01 actions; retain length/type validation. Phase 03 removes conflicting checks on old workflow/Letter tables while replacing their logic. Do not weaken unrelated invariants or audit requirements. Changing policy increments `organization_settings.policy_revision` and participates in the exclusive authorization/configuration lock, so an action cannot mix policy versions mid-transaction.

For lists, keep zero-based pages, size 20/default and 1–100 bounds, the existing `items/page/size/totalItems/totalPages` response, one trimmed search string (maximum 250 characters, matching the common plan contract), a direction enum, and resource-specific allowlisted sort keys. Add a small shared `PageResult<T>` and `ListQuery`/sort helper; domain queries still own their SQL. Do not build a query DSL. Apply only to identity endpoints here; Phase 04 rolls out the remaining lists.

Identity list choices: users search username/display name and sort displayName/username/createdAt; filter role/unit/status. Units search name; roles search key/display name, with safe operation-context projection. Use stable ID tie-breakers, bound parameters, escaped literal substring search and identical authorization predicates for count and items. Never include private custom fields in generic search.

Preserve RFC 9457/requestId shape. Add precise codes for invalid capability/override/scope, protected target, self-authority change, assignments requiring replacement, workflow-integrity conflict, setup incomplete, stale version and reason-policy mismatch. Return 403 for denied operation, 404 for an inaccessible resource where existence must remain hidden, 409 for stale/domain conflicts, 400 for malformed fields, and explicit 503 for temporary unavailable features. Diagnostic details must respect the actor's scope.

## 4. Tests to author, with execution deferred

Phase 02 runs the bounded evaluation. Phase 01 is responsible for implementing the tests alongside the change, with clear fixtures and assertions. Do not leave design-heavy test writing to the cheaper model.

| Test | Required additions/changes |
|---|---|
| New `security/AuthorizationPolicyTest.java` | Table-driven inheritance/ALLOW/DENY, missing allowlist, grant vs removal, privileged role authority masked by DENY, ordinary/system separation and scope modes |
| New `user/IdentityAuthorizationIT.java` | Real PostgreSQL positive/negative target, unit/workflow scope, self/privileged mutation, permitted administrative provisioning and reassignment, scope reset, shared-role override retention, transactional denied-change rollback |
| `user/IdentityAdministrationIT.java` | Replace giant legacy HR/tree fixture with focused account lifecycle tests; assignment-removal rule, ordinary disable versus emergency suspension, credentials, audit attribution, setup provisioning gate |
| `common/SchemaIT.java` | Fresh schema plus V3→V4 upgrade; system-principal uniqueness and conditional membership, override uniqueness, scope constraints, protected catalogue absence, preserved migration checksums/data |
| `security/RefreshReplayIT.java` | Preserve replay coverage; add current-account/setup/credential denial paths without replacing the replay test with mocks |
| `user/IdentityAdminControllerTest.java` | New typed bodies, optional policy-controlled reasons, explicit override effects, unsupported legacy endpoints and redacted responses |
| `common/ArchitectureTest.java` | Preserve controller/no-persistence and technical-domain/no-orchestration rules; add only meaningful authorization/domain direction checks |

Minimum scenarios must include both allowed and denied cases. Use isolated PostgreSQL Testcontainers for DB behavior and concurrency; no H2 substitute, no silently skipped Docker tests. A small concurrent security-change/action scenario should prove that guard ordering prevents a revoked actor committing with a stale authorization snapshot. Avoid combinatorial test matrices and repeated fixture bootstraps where a parameterized case proves the same boundary.

Do not change production code merely to keep obsolete HR/tree assertions passing. Update tests to the new approved behavior, preserving meaningful historical safeguards. Other legacy tests may compile against temporary adapters, but their stale semantic expectations must be clearly tracked for Phase 03/04 replacement; do not mark them ignored just to report success.

Add the small permanent stdlib-Python helper `server/scripts/verify_test_reports.py` for the evaluation handoff. Its CLI is `--reports-root server/target --since EPOCH_SECONDS`, plus either `--expect-unit CSV --expect-it CSV` or `--all`. Read only JUnit `TEST-*.xml` in Surefire/Failsafe report directories, summarize counts, and fail on missing expected classes, reports older than this invocation, zero tests, failures/errors or skipped required tests. Match expected simple class names against full suite/class names and detect ambiguity; a comma-separated Maven selector matching some classes must not hide a missing class. `--all` validates all reports produced by the clean final run, requires both unit/integration reports, and emits a concise summary. No XML dumps, application logs, network access or new Python dependency. This helper is permanent verification support, not a second progress tracker; exact invocation is in COMMANDS C2/C4/C5.

## 5. Local verification budget

Use the root plan's implementation-phase command budget. The ordinary gate here is **one compile/test-compile pass**, plus formatter application to touched files if needed. Do not run `mvn verify`, the complete test suite, broad lint/dependency/security scans, Docker build, generated OpenAPI checks or exploratory experiments in this phase.

Run **C1** from [COMMANDS.md](COMMANDS.md), using its PowerShell or Bash block from the repository root. Its `test-compile` lifecycle target compiles production/test sources without executing tests. Keep the command output in the named ignored log and report only the exit result/relevant errors. If the wrapper cannot download but the user's matching Maven is installed, use `mvn` with the same arguments; record the choice once. Do not reinstall tools or repeatedly retry a blocked download.

Only if a specific unresolved high-risk rule cannot be established by inspection/compile, run **one narrowly named unit test or test method** that answers that question, then stop testing. A full integration sweep belongs to Phase 02. Fix actual compile errors and rerun that command as needed; do not broaden verification after it succeeds.

## 6. Completion and handoff

Before stopping, verify by focused inspection that:

- New ordinary capabilities, override semantics, scope and target rules have one authoritative implementation.
- System identity authentication/audit work without an ordinary role/unit; no new SU business-content bypass exists.
- V4 is additive and data-safe; incomplete legacy data is reported/gated, never silently migrated into broad authority.
- All completed identity mutations use transaction guard, expected version, current reason policy, current authority, protected-target checks and audit.
- Ordinary changes cannot bypass prospective validation; emergency denial commits before impact recomputation.
- Tests named above exist and compile, without fabricated pass claims or hidden Docker skips.
- Incomplete feature routes are explicitly gated; the replacement points and retirement phase are documented.

Update enduring identity/authentication API and architecture docs **only where their actual contract changed**. Do not maintain old `server/docs/project/IMPLEMENTATION_STATUS.md`, old seven-phase logs, or parallel progress diaries. Put all temporary progress in this folder's `STATUS.md`: phase outcome, changed areas, migration name/mapping decisions, commands actually run, gated routes, known blockers and the exact next evaluation selectors. Include no credentials or raw logs.

**Stop after Phase 01.** Report “Phase 01 complete; ready for Phase 02 evaluation” only when its implementation/compile gate is met; otherwise report the concrete blocker. Do not begin Phase 02, run its suite, or automatically proceed to another phase. The user will switch models and select the next phase.
