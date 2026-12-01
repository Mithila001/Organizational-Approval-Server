# Correction pass status

Baseline: `0d62d0dab8cc43d9bd3fecdc07dfc31cf6ac0aa8`. Branch: `frontend-update`. See [CORRECTIONS.md](CORRECTIONS.md) and [PLAN.md](PLAN.md).

## Source implementation

The correction commits implement the targeted changes below. This is source completion progress, not a claim of integrated acceptance.

| Phase | Implemented source changes | Relevant commits |
| --- | --- | --- |
| 1 | Revision reconciliation, dirty-state conflict preservation, semantic definition equality, request guards, navigation/recovery checks, stale validation invalidation, published staffing synchronization | `2ead56f`, `24cf5e9`, `b08071a` |
| 2 | Ten shared list callers and version list use typed Ant Table columns; controlled selects/checkboxes, pagination, switches, status/feedback, compact inspector segmented control and one themed notification presenter; no dependency changes | `abb148f`, `25a95e4`, `b08071a` |
| 3 | Actor-scoped workspace query invalidation and bounded resolution, real Letter/receipt workflow context and authorized breadcrumb names, centered selector, server workflow counter/name instead of URL-supplied labels | `7fd5c04`, `24cf5e9` |
| 4 | Scoped assigned-role/occupant labels and eligibility, typed discovery results, selected-name preservation across pages, pending/atomic staffing changes, connection labels and compatible destinations, read-only summary | `7fd5c04`, `24cf5e9`, `b08071a` |
| 5 | Orthogonal facing-port routing for close gaps, backward placement and overlap corridors; node pointer release handling and narrow palette wrapping | `ef3b1e5`, `b08071a` |
| 6 | Focused isolated checks, API prose, permanent UI/architecture guidance, this handoff | See verification below |

The custom shell, graph, draggable palette, Letter/Tiptap/document/media interactions, some specialized form layout and legacy unmounted routes are retained deliberately. Ordinary native destructive/role-change confirmation prompts remain in the designer; review these as part of the final interaction pass and use contextual Ant confirmation where it improves the flow without changing cancellation semantics. No backend authorization predicate, write route, migration or reason policy was weakened. Two existing read DTOs gained authorized metadata; generated OpenAPI must be refreshed from the running server.

## Actual verification

Node `v22.16.0`, isolated copies of source and scripts in a temporary directory. Each of the six Git blob hashes matched its corresponding committed file.

| Command (repository-root equivalent) | Result |
| --- | --- |
| `node --experimental-strip-types client/scripts/check-graph-routes.mjs` | PASS: 150 geometry cases |
| `node --experimental-strip-types client/scripts/check-workflow-recovery.mjs` | PASS: seven assertions |
| `node --experimental-strip-types client/scripts/check-workflow-revision.mjs` | PASS: ten assertions |

These tests do not exercise React rendering, real requests, database authorization, or actual pointer gestures. Git clone from the execution environment failed with DNS resolution error, so the full checkout and dependencies could not be installed. No client build/typecheck/lint, Maven integration tests, live OpenAPI generation, repository documentation checker or authenticated browser acceptance was run here. Backend tests were added/extended, not executed.

## Final local coding agent handoff

1. Pull `frontend-update`, inspect this status and the correction/original plans. Preserve the current commits, exact Ant Design version and unrelated work.
2. Use the repository verification instructions and disposable local environment. Run clean client install, typecheck, lint, build, all three focused scripts; run targeted WorkflowDefinitionIT and WorkspaceVisibilityIT (plus appropriate full server integration gate), checking actual authorization and the new additive response fields. Refresh and compare generated OpenAPI using the repository's existing runtime tool; do not hand-edit generated schemas. Run documentation and diff whitespace checks.
3. Exercise the original A–F acceptance matrix and correction scenarios: real save/recovery/leave/conflict/staffing commands (including lost responses and permission changes), stale validation, personal context/deep links, selection across pages, receipts and breadcrumb authorization, all mounted pages and feedback, both themes, keyboard/modal focus, graph pan/drop at several zoom levels. Verify visible details at 1440x900 and 1280x720 and a narrower viewport. Confirm the remaining custom controls are purposeful, resolve visual/functional defects found, and record actual evidence.
4. Commit only necessary verified fixes, generated contract and concise evidence. Do not mark the correction pass accepted, archive plans, or merge until the outstanding checks pass. Report any unverified item explicitly.

## Local verification update — 2026-12-01

Checked source based on `1f73871`, with the formatter and generated contract changes in this update. Acceptance remains open.

- A clean `npm ci` in an isolated copy passed; typecheck, lint and build passed there. Lint reported 22 warnings; Vite reported chunks over 500 kB. The checkout's `npm ci` failed on a locked `lightningcss` binary and left its `node_modules` incomplete.
- All three focused scripts passed (150 graph cases, recovery assertions, 10 revision assertions). The documentation checker passed (46 Markdown files); source and generated OpenAPI each matched 113 routes; Python verification tooling passed 7 tests; `git diff --check` passed.
- `spotless:check verify` compiled server and tests and passed 31 unit tests. The integration run failed one `LetterMediaIT` case because the database clock returned an end time about 1.2 seconds before the start time; the cause is unconfirmed. A fresh targeted rerun passed all 10 `LetterMediaIT` tests. `WorkflowDefinitionIT` and `WorkspaceVisibilityIT` each passed. The original full gate was not green. The initial clean failed on a locked pre-existing `target/diagnostics-tmp` directory.
- `check_openapi.py --refresh` passed its runtime security and contract checks against disposable PostgreSQL and regenerated the export. A stale second JAR was temporarily moved and restored to satisfy the helper's single-JAR requirement.
- The isolated production client displayed the login form in a browser; no authenticated environment was established. The A–F interaction matrix, both themes, viewport and keyboard checks, actual graph gestures, and save/conflict/recovery/staffing scenarios remain unverified. Do not mark this pass accepted.
