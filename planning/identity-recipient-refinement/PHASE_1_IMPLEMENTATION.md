# Phase 1 — Identity and notification-recipient refinement (implementation)

Status: ready for implementation. Reviewed baseline `64f227c7e33bd746b2c85873727322fbeb5337fa`, branch `feature-a`, 2026-12-07. Scope: approved remaining-work items B02–B05. Recheck the actual checkout and root [agent guide](../../AGENTS.md) before editing. Phase 2 is a separate [evaluation plan](PHASE_2_EVALUATION.md), not authorization to run it automatically.

## 1. Execution rules

- Backend first, frontend second. Establish the authoritative rules and API contracts, perform bounded backend checks, then align the client. Use the current domain services, typed errors, existing components, repository-local skills and verification tooling. No unrelated refactoring, new framework, generalized audience engine or duplicate validation infrastructure.
- Keep B01 architecture, B06 delegation/scope management, C01–C04 business rules and Group A/D general backlog outside this change. Existing delivery, authorization, lifecycle, acknowledgement, reason-policy, recovery and concurrency behavior must be preserved.
- Implementation checks are deliberately small. Group related changes, extend existing tests where useful, and avoid repeating full builds, regression suites, exhaustive browser matrices or database resets after each item. Do not weaken authorization or omit a necessary targeted check merely to save time.
- A development reset is permitted only for the explicitly disposable local `oas_dev` environment when required and after verifying the target. Do not reset demo/prod, change user-owned services without authorization, rewrite applied Flyway migrations or silently alter real login identities.

## 2. Backend implementation (all server changes before client alignment)

### B02 — Active roles first

- Inspect `IdentityConfigurationService.roles` and `roleOrder`, including the system role management list and scoped list consumers. For the management collection, prepend active descending to the existing validated sort, preserving deterministic ID tie-break, search, paging and requested ascending/descending order within each status group.
- Do not reorder just one client page or change existing active-only assignment/staffing selectors. Preserve existing eligibility, protected-role exclusion and inactive-role restrictions.

### B03 — Username standardization

- Accepted new username: ASCII `^[A-Za-z][A-Za-z0-9]{0,127}$`. Stored lowercase using locale-independent normalization. No whitespace, dots, hyphens, underscores or leading digits. Validate the original input before normalization; do not trim or strip illegal characters into another account name. Keep case-insensitive uniqueness; `Mithila01` and `mithila01` represent the same canonical username.
- Trace actual provisioning from `AccountLifecycleController` / `AccountLifecycleService.provision`, `IdentityAdminController` / `IdentityAdminService` (including retained callers), `IdentityBootstrap`, `DevelopmentInitialization`, `DevelopmentSeed` and `CeylonAxisSeed`. Reuse one small authoritative validation/normalization rule for all live creation paths; use existing safe typed field feedback and duplicate handling.
- Apply the new rule to bootstrap configuration, all seed inputs, fixture login helpers, examples and provisioning tests. Review authentication separately: retain current case-insensitive login normalization and do not lock out existing accounts merely because new provisioning is stricter. For nonconforming persisted usernames, explicitly document legacy compatibility and required remediation; never silently remove punctuation, rename accounts, resolve collisions arbitrarily or reset a non-disposable database. If strict stored-data enforcement for all existing accounts is desired, require an approved migration/remediation mapping before imposing a constraint that blocks existing account operations.
- Use new valid, deterministic and unique fixture usernames; reconcile all references across fixtures, tests, scripts and documentation. Preserve account IDs, display names, roles, profile values and Letter scenarios as applicable. Review initialization fixture length handling and align with the agreed 128-character contract.

### B04 — Role and profile field keys

- Canonical lowercase snake_case for role keys and profile field definition keys: ASCII `^[a-z][a-z0-9_]*$`, beginning with a letter; role max 100 and profile field max 64. Do not introduce additional underscore restrictions. Profile-field definition keys already use the desired convention; reuse the existing behavior rather than rebuilding it.
- Update the authoritative role validation (`IdentityConfigurationService` and any remaining role creation paths), fixture validation, role-key references and safe errors. Preserve protected reserved-role checks: where a persisted or reserved role key is used, standardize it to `super_user`; the distinct `SUPER_USER` principal-kind enum, protected system identity, capability keys, workflow signals and other unrelated identifiers must remain unchanged.
- Inspect SQL statements, views/functions, constraints, migrations, configuration, fixture references, API examples and Java comparisons. Use an additive Flyway migration after the current latest migration for persisted role-key conversion and any dependent SQL objects that embed old literals. Do not edit historical migrations. Preserve UUIDs, assignments, grants, profile mappings, staffing, scope and historical meaning. Check invalid keys and case-fold collisions before any conversion; abort safely with an actionable remediation requirement instead of silently merging or renaming conflicting roles.
- Review external configuration/API consumers that use the old key convention and document the compatibility boundary. Fresh and existing non-conflicting databases must converge to the same role-key convention. Update all organization/workflow/activity fixture references consistently, not just display labels.

### B05 — Notification recipient discovery

- Preserve the four current sources: originating creator (including ancestry), actual participants of this Letter, workflow-version staffed roles, specific employee accounts. Keep the existing selector shape, configured bounds, deduplication, delivery-time eligibility/reference checks and independent notification/acknowledgement behavior. No changes to the execution engine unless a concrete compatibility defect requires correction.
- Inspect `WorkflowDefinitions.checkSelectorScope` and the current workflow/version authorization and role-discovery routes. The existing explicit-account rule requires an existing ordinary account within the editor's authorized unit scope; it does not itself require account availability at delivery. Reuse that policy for discovery rather than granting `user.read` or using the staffing eligibility filter as a substitute.
- If no existing endpoint satisfies this purpose, add one narrowly scoped paginated/searchable recipient discovery read under the authorized workflow draft/version, requiring the existing draft-edit capability and workflow scope. Check matching workflow/version and draft lifecycle, exclude protected principals and out-of-unit-scope accounts, and expose only the identity fields needed for selection (ID, display name, username if useful, and a minimal availability/status indicator if warranted). Do not expose profile values, individual permissions or unrestricted directory data.
- Allow bounded selected-ID label resolution under the same policy so permitted retained choices stay understandable across pages/search. Never reveal labels for unauthorized or missing accounts; use a safe unavailable label and explain the required correction. Do not implicitly remove stored selections when search results change. Maintain existing save/validate/publish/copy scope checks and delivery-time resolution. No new permission or business rule unless separately approved.
- Document the discovery contract and authorization boundary. If the route inventory changes, update the maintained route manifest; refresh the generated OpenAPI from the runtime using the existing helper, not manual JSON edits.

## 3. Frontend alignment

After server contracts and focused checks are complete:

- B02: use server-provided ordering and accurate status tags. Keep current filtering/pagination and do not add a client-only reorder.
- B03: update employee creation, setup/provisioning UI where relevant, seed-login helpers and fixtures. Show concise username guidance; reject invalid raw input (including whitespace) and display server field errors. Accept valid mixed case; do not silently sanitize malformed input. Preserve unrelated name/email/password rules.
- B04: align `roleKey.ts`, `profileFieldKey.ts`, `IdentityPages.tsx`, profile-field configuration, other role comparisons and fixture examples with the canonical rules. Normalize case where helpful without silently transforming malformed identifiers. Update the existing key checks to the new convention.
- B05: replace the primary inline configuration in `RecipientFields.tsx` / `WorkflowNodeFields.tsx` with a compact summary and **Configure recipients** action using an existing themed Ant Design modal pattern. Include four clearly described sources, searchable role and employee selections, retained selection labels, bounded counts and practical loading/empty/error/unavailable feedback. Use the authorized workflow recipient discovery contract, not a general directory permission gate. Keep role lookup reuse where appropriate.
- Keep changes local to the popup until Apply; Cancel/Escape/close discard local edits without changing the checkpoint. Apply updates the existing selector once, participates in normal draft dirty/recovery/save behavior, and does not independently save or publish the workflow. Preserve invalid-saved-selector recovery, read-only inspection, published immutability, disabled/pending state and both themes. Use accessible focus and existing error presentation; no unrelated canvas redesign.

## 4. Permanent documentation and handoff

Update the relevant living specs (`docs/specs/identity-and-authorization.md`, `organization-and-policies.md`, `letters-and-workspaces.md`, `workflows.md` as appropriate), coding standards/agent references, API documentation, development/seed guidance and frontend conventions. Keep authoritative username and key rules in one appropriate source and link to them. Record actual constraints and compatibility decisions, including any migration blocker. Update the changelog/backlog so completed work is not counted again.

## 5. Phase 1 minimum verification (not full acceptance)

- Before adapting the frontend, format/compile the changed backend and run one consolidated focused batch of existing tests covering changed identity/provisioning rules, role ordering and recipient authorization (extend existing test cases where necessary). Check the new migration on a disposable database if it changes persisted keys. Verify/refresh runtime OpenAPI once after the server changes are settled if the public contract changes. Do not use a full Maven acceptance suite for each item.
- After client alignment, run typecheck and affected existing key/selector checks once, and a single build if necessary to confirm integration. Run documentation and diff checks once at handoff. No full browser-role matrix, performance tests, deployment verification or repeated seed reset in Phase 1.
- Report changed files, contract/migration decisions, commands and actual results, blockers and Phase 2 prerequisites. Mark implementation complete only when all four items are present and minimum checks pass; explicitly identify anything not executed. Stop and obtain owner authorization before Phase 2.
