# Phase 02 — Focused foundation evaluation

**Model:** cost-effective evaluation model. **Predecessor:** Phase 01 complete. **Scope:** run the bounded foundation checks, make simple evidence-backed corrections, report the result and stop. This is an intermediate checkpoint; it is not the final backend test pass.

## 1. Read only the relevant handoff

1. Read this directory's `README.md`, `STATUS.md` and [COMMANDS.md](COMMANDS.md).
2. Read Phase 01's acceptance checklist and the changed-file list in its handoff. Do not reread the entire architecture discussion or rediscover all requirements.
3. Inspect the specific test methods listed below. Open implementation code only to investigate an actual failure or a clearly missing assertion.

The agreed requirements are the test oracle. Do not change product rules to match old tests or accept a passing test whose assertions still encode superseded HR/tree behavior. Routine evaluation should not redesign the Phase 01 implementation.

## 2. Preconditions and immediate blockers

- `STATUS.md` identifies Phase 01 as complete, names its commit or working-tree state, and records compilation results and any deliberately unavailable later-phase endpoints.
- Phase 01 delivered the test classes named in C2. New `AuthorizationPolicyTest` and `IdentityAuthorizationIT` are deliberate deliverables, not baseline files claimed to exist already.
- Phase 01 delivered `server/scripts/verify_test_reports.py` with the documented C4 CLI, so C2 verifies every selected current report rather than relying on Maven success alone.
- The migration path is explicit: append forward migrations to V1–V3; the user database has not been wiped. Phase 01 has authored a V3-to-new-schema fixture and a fresh-schema path on disposable PostgreSQL.
- The local checkout contains the Phase 01 changes. Preserve unrelated user edits and follow existing repository instructions.
- Docker was already started by the user. If this session has not checked Docker, run C0. If Docker is unreachable, ask the user to start/resume it and mark this phase `BLOCKED`; do not substitute H2 or mark integration tests skipped as passed.

An absent expected test, missing migration fixture, undocumented broad data rewrite or an endpoint that remains reachable with removed authorization is an implementation handoff defect. Report it concretely. Do not spend this lower-cost phase designing the missing subsystem.

## 3. Exact batch to run

Run **C2** in [COMMANDS.md](COMMANDS.md) once. It executes these selections in one Maven invocation:

| Selection | What it establishes |
|---|---|
| `AuthorizationPolicyTest` | Pure truth tables for default grants, ALLOW/DENY overrides, prerequisite checks and scope/target decisions |
| `IdentityAdminControllerTest` | Request validation and HTTP-facing DTO/argument handling after the identity changes |
| `ArchitectureTest` | Controllers remain out of persistence; technical/domain packages keep their intended dependency boundaries |
| `FoundationTest` | Transactional authorization guard, health redaction, scanner/profile safeguards and JWT configuration invariants |
| `LoginThrottleTest` | Existing authentication throttling remains intact |
| `SchemaIT` | Real PostgreSQL/Flyway fresh install and upgrade invariants |
| `IdentityAdministrationIT` | Provisioning, account lifecycle, bootstrap and ordinary management rules |
| `IdentityAuthorizationIT` | Override, delegation, target restrictions, unit/workflow scopes and protected operations with real database transactions |
| `RefreshReplayIT` | Refresh-token replay revocation still commits and rejects the replay |

Inspect exit code and Surefire/Failsafe reports for this invocation. Maven success without the selected integration classes running is not success. No fixed test count is specified because assertions and methods are being added; report the actual number and require no unexpected skips.

Do **not** run `LetterMediaIT`, the entire Maven suite, route/OpenAPI export, HTTP tests through the frontend, a benchmark, a dependency audit or a second broad review here. Graph/lifecycle behavior is implemented in Phase 03. Unified workspace, profiles and full setup/reset behavior arrive in Phase 04.

## 4. Required foundation assertions

Use this table to inspect the named tests' coverage once before or while interpreting C2. If a required assertion is absent, identify the exact omission; add a small obvious test where the implementation contract is already settled, otherwise return it to the implementation model. Do not create a second parallel test framework.

| Area | Required behavior | Principal test owner |
|---|---|---|
| Migration | Fresh V1–latest migration works; a populated V3 fixture upgrades without granting new authority; constraints reject invalid references or duplicate override rows | `SchemaIT` |
| Existing data | Original identity and durable audit references are retained; privileged status is mapped explicitly; old grants/scopes have documented mappings | `SchemaIT`, `IdentityAdministrationIT` |
| Override precedence | Role default grants apply; explicit ALLOW adds; DENY removes; absence means inherit; one permission has one effective individual override | `AuthorizationPolicyTest`, `IdentityAuthorizationIT` |
| Role changes | Account role reassignment clears individual overrides and resets extended unit scope to own unit; new role defaults apply; workflow-integrity validation remains enforced | `IdentityAdministrationIT`, `IdentityAuthorizationIT` |
| Shared role changes | Editing shared role permissions preserves existing individual overrides; current effective authority is recomputed | `IdentityAuthorizationIT` |
| Unit changes | Unit change clears prior extended administrative scope and returns to own-unit scope; unrelated workflow membership is not inferred from the organizational unit | `IdentityAuthorizationIT` |
| Unit scope | Own-unit, selected-unit and explicit all-unit administrative scopes work independently of an HR-marked unit; out-of-scope account access is denied | `IdentityAuthorizationIT` |
| Target restrictions | Provisioning, edit/status, role assignment and unit transfer use the operation's own target-role/scope restrictions; a generic manage permission is insufficient | `IdentityAuthorizationIT` |
| Delegation | Explicit allowlist controls granting **and removing** individual overrides; possessing a capability does not automatically delegate it; protected capabilities cannot enter ordinary delegation | `IdentityAuthorizationIT` |
| Administrative accounts | Security-sensitive modifications to accounts with administrative authority are Super User-only; ordinary scope or role-edit capability cannot bypass this | `IdentityAuthorizationIT` |
| Protected identity | The protected Super User identity cannot be disabled, emergency-suspended or converted into an ordinary account through generic administration | `IdentityAdministrationIT`, `IdentityAuthorizationIT` |
| Protected operations | Role permission policy, delegation policy, broad governance, factory reset and exceptional workflow termination reject ordinary actors; generic capability assignment cannot turn them into ordinary operations | `IdentityAuthorizationIT` |
| Workflow management scope | Selected workflows/all workflows is explicit and independent of own organizational unit or workflow participation; out-of-scope operations fail | `IdentityAuthorizationIT` |
| Current authority | A previously issued JWT does not preserve revoked authority; account suspension and credential/session invalidation are observed on protected requests | `IdentityAuthorizationIT`, `RefreshReplayIT` |
| Atomicity | A denied or stale administration change does not partially change grants/scopes/account state, does not write a false success audit, and releases locks | `IdentityAuthorizationIT` |
| Incomplete features | Replaced later-phase routes fail closed or are deliberately unavailable; they do not fall through to old weaker rules or return fake success | Relevant controller/integration assertion |

Some workflow-integrity cases need the Phase 03 graph validator. Phase 01 should preserve the existing invariant and provide the future shared validation boundary. Record the remaining graph-specific cases for Phase 05 instead of claiming they have already been exercised.

The protected Super User's administrative authority does not establish global Letter read access. Complete Letter/search/media privacy checks belong in Phase 05; Phase 02 must ensure the foundation has no new blanket content bypass.

## 5. Failures: decide once, act narrowly

| Failure evidence | Action allowed in this phase |
|---|---|
| Docker unreachable, image download blocked, wrapper dependency download blocked, wrong Java | Explain the concrete environment issue; ask only for the necessary user action; resume this same phase when available |
| Spotless failure in newly changed Java | Apply the repository formatter to the changed source and retry C2; do not reformat unrelated code |
| Missing import, clear constructor mismatch, obsolete test fixture column or enum | Make the small mechanical correction consistent with the accepted Phase 01 contract; run C3 for the affected class |
| Test assumes HR-unit membership grants authority | Replace that obsolete fixture/assertion with explicit administrative grants/scopes; preserve both positive and negative coverage |
| `SchemaIT` still asserts exactly 32 tables or the obsolete HR uniqueness rule | Replace the stale assertion with actual required schema invariants; do not merely delete migration tests |
| Missing selector, zero tests, skipped container test | Treat as incomplete evidence; locate the planned class once and correct a documented rename or escalate missing work |
| Failed authorization, delegation, protected identity or scope isolation | Stop speculative changes. Capture the smallest case, expected rule and actual outcome; escalate to the implementation model within Phase 02 |
| Migration checksum mismatch, ambiguous existing-data mapping, unexpected destructive SQL | Stop. Preserve the database and report the mismatch; do not run Flyway repair, edit old applied migrations or reset data |
| Failure in graph routes or workspace endpoints intentionally gated until later | Check whether the foundation test is accidentally exercising future work; preserve the gate and move that assertion to its agreed later suite |
| Repeated unrelated or flaky failures | Stop after two failed fixes to the same cause; report concise reproduction evidence rather than repeatedly running the batch |

The cost-effective model may fix clear mechanical issues. It may not weaken assertions, remove negative cases, grant extra authority, bypass a guard, lower validation, replace PostgreSQL with mocks for transaction guarantees, disable the scanner policy, or redesign lifecycle/routing semantics to pass a test.

For one correction, run the corresponding **C3** selector. If the fix changes a shared foundation used by the other C2 tests, rerun C2 once with that specific reason recorded. Do not run the whole backend suite. The expensive model takes over only the precise unresolved defect, then returns to the same evaluation phase.

## 6. Stop conditions and handoff

Mark **complete** only when the selected batch actually ran, all required foundation assertions are covered, all tests passed with no unexpected skips, and no foundation blocker remains. This does not mark the later backend features complete.

Update the existing `STATUS.md` entry with:

- Phase `02`, result `PASSED` or `BLOCKED`, and tested commit/working-tree identifier.
- Commands/selector names used, actual Surefire/Failsafe counts, failures/errors/skips and exit result.
- Exact files changed for simple corrections, or `none`.
- Any still-deferred graph/workspace verification already assigned to Phase 05.
- At most a few precise blocker items: failing test/method, expected rule, observed failure, relevant source path and next action.
- Next phase: `03`, requiring an explicit new user instruction and the higher-intelligence implementation model.

Keep full logs in ignored runtime storage, not tracked documentation. Do not update `server/docs/project/IMPLEMENTATION_STATUS.md`, old phase acceptance reports, every checklist in this repository or a separate work journal. There is one temporary implementation handoff.

**STOP after reporting this result. Do not begin Phase 03, push code, start the frontend, or run additional tests because time remains.**
