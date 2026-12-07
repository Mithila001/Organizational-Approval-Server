# Phase 2 — Identity and notification-recipient refinement (evaluation)

Status: planned; run only after [Phase 1](PHASE_1_IMPLEMENTATION.md) is complete and the owner authorizes evaluation. Use the actual Phase 1 commit/working tree as the baseline. Scope B02–B05 only; this is not general production-readiness or a new implementation round.

## 1. Preparation

- Review the Phase 1 handoff, final API/migration changes and remaining blockers. Follow [backend verification](../../server/docs/project/VERIFICATION.md), [development fixtures](../../server/docs/project/DEVELOPMENT.md), and [agent guidance](../../AGENTS.md).
- Use the documented Docker PostgreSQL test environment and authorized disposable fixture resources. Do not assume existing M-1 accounts have workflow drafts or appropriate scoped editors. Prepare only the fixtures needed for the cases below; reuse the full local Ceylon Axis fixture or targeted disposable test fixtures. An explicitly authorized development reseed is allowed if required; verify the local `oas_dev` target, coordinate service shutdown, preserve unrelated owner data and never reset demo/prod.
- Run the consolidated evaluation once. Re-run targeted cases after a correction, then only the affected final gate where justified. Do not create a new test framework, duplicate existing coverage, or add unrelated CI automation.

## 2. Acceptance scenarios

| Item | Minimum meaningful evidence |
| --- | --- |
| B02 — Roles | Active roles precede inactive roles across page boundaries, including search and both supported sort directions; ordering is stable; status is correct and existing inactive-assignment restrictions are unchanged. |
| B03 — Usernames | Valid ASCII and mixed-case inputs store lowercase; leading digit, whitespace, punctuation, non-ASCII and over-length inputs fail with useful field feedback; boundary lengths and normalized duplicate conflicts work. Check actual provisioning, bootstrap and seed paths, valid login and retained legacy-login compatibility where applicable. |
| B04 — Keys | Roles and profile field definitions use the agreed canonical rules and type-specific lengths. Check invalid keys, duplicate/case collisions, protected reserved-key rejection, preserved SUPER_USER principal isolation, grants and staffing. Verify additive migration on both fresh and representative pre-change data, with collision/invalid-data failure and unchanged UUID references. |
| B05 — Recipients | A permitted draft editor without general directory read access can search/select only existing ordinary accounts within their authorized unit scope, including retained selections across search/pages; wrong workflow/version, missing authority and out-of-scope/protected accounts are rejected without information leakage. Existing availability/reference/acknowledgement/deduplication and audience resolution remain unchanged, including mixed sources and derived Letters. |

Use existing integration and unit tests for these scenarios. Add only coverage of a materially missing invariant, not separate tests for every UI label or implementation detail.

## 3. Consolidated automated gate

- Run the current full backend regression gate (`mvnw.cmd spotless:check verify` on Windows) once; validate fresh Surefire/Failsafe reports using the documented helper. Inspect actual failures, errors and skips rather than trusting historical pass counts.
- Verify the maintained source-route inventory and normalized runtime OpenAPI against the committed contract (use the existing isolated runtime helper; refresh only if legitimately needed after a correction). Run documentation and diff whitespace checks.
- Run client typecheck, lint, build and the relevant existing key/recipient/graph-recovery scripts once. Do not repeat checks solely because each item is listed separately. Record warnings and distinguish new issues from known baseline warnings.

## 4. Focused authenticated browser walkthrough

Use representative real accounts and a disposable editable workflow. Record the tested commit and fixture identities by role (no credentials in evidence).

1. Role management: active-first list across pages, search and status display. Create a valid role, exercise invalid/duplicate key feedback and verify a protected account cannot be changed through ordinary role operations.
2. Employee creation: inspect validation guidance, try a malformed username, create a valid mixed-case username, confirm canonical username and login/forced-password behavior. Confirm seed-login helper references correspond to the updated fixtures.
3. Notification configuration: open the popup from an editable draft; configure all four sources with an authorized editor, including one lacking general `user.read`. Search across results, retain selections, cancel and reopen, Apply, save and reload; check compact summary, ordinary error feedback, unavailable labels and published/read-only behavior.
4. Negative authority sample: use a restricted editor or direct authorized API fixture to demonstrate out-of-scope or protected accounts are not disclosed or assignable. Confirm a mixed-source notification resolves the same intended audience with deduplication and unchanged delivery/reference behavior.
5. Review the changed forms/popup at a representative desktop size in light and dark mode; check keyboard focus, Escape/cancel and long selections. Do not repeat the unrelated full canvas or all-page visual matrix.

## 5. Completion

Fix concrete defects within B02–B05 using the smallest correct change. Escalate new business/authorization decisions, unsafe data remediation or unrelated defects rather than expanding the assignment. Report actual command exits and fresh test counts, browser cases, migration/seed result, exact blockers, and any unverified scenario.

Consolidate enduring evidence into `server/docs/project/ACCEPTANCE.md` and appropriate living docs. Once accepted, remove these temporary plans from the active checkout, preserving a commit-pinned historical reference only if useful. Leave B06, Group C, wider Group D/Group A acceptance and production readiness separate; do not mark them complete on the strength of these checks.
