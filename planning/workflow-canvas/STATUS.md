# Workflow canvas delivery — Part 1 handoff

Branch: feature-a. Implementation base: 5f766f34dee809bf12905498d86349b0ff456aad (contains the reviewed c3faa31 staffing/layout changes and PLAN.md). The implementation commit containing this handoff is the Part 1 revision; use git log and diff from the base above.

## Scope and status

Part 1 source implementation is present, not runtime-accepted. No server code, API contract, migration, dependency or lockfile changes. Existing two-step staffing, authorization, explicit save/revision, draft-without-role and published graph rules remain the baseline. No database operations or application deployment performed.

- P1-A: Designer owns guarded definition commands, multi-selection and snapshot history; GraphCanvas owns transient gestures and emits intents. Canvas confirmation/signal picker is controlled and rechecks the current definition/locks. Layout-only history is available to authorized movable view mode.
- P1-B: direct output drag and click-to-connect, valid/invalid target cues, existing dropdown, explicit multi-signal picker, reconnection handles and inspector endpoint selectors, duplicate/cycle/signal/type/fan-out/edge-limit checks, explicit continuing route and deletion confirmations. Additional End destination per action is blocked; an unfinished draft can still lack a primary. Backend remains authoritative for publish/coverage/workload.
- P1-C: rounded orthogonal path with endpoint-clearance fallback; non-scaling hit stroke and path halo, manual segment offset (one manual segment per edge) including straight dogleg, relative label anchor with collision-aware automatic placement, reset routing and label. General obstacle avoidance is deliberately not implemented; routing tests concern endpoint interiors. Multiple independent manual bends on one edge are a potential future enhancement.
- P1-D: world-aligned 16-unit snapping (Alt bypass), alignment guides, multi-select/marquee (intersection), group drag/align/distribute, pointer-capture cleanup, cursor-centered wheel zoom 15–180%, +/- and fit, right/middle/Space drag, shift/horizontal wheel pan. Desktop wheel/pinch defaults need local interaction verification, especially native touchpad and low zoom. No separate minimap/context menu.
- P1-E: per-type numbered labels plus session high-water, accessible type help, guarded Delete and Ctrl/Cmd+A/Z/Shift+Z/Y, bounded 40-snapshot history for structural/layout edits. Existing staffing confirmation and role/occupant logic kept.
- P1-F: same actor/workflow/version localStorage key, schema 2 {schema,positions,edges}; legacy flat map readable. Only confirmed node/edge keys and endpoint-matching geometry persisted. Schema-1 session recovery accepts optional edgeLayouts and retains staffing data. Each layout gesture commits once. Existing security cleanup preserved.

## Files and ownership

- client/src/features/current/graphModel.ts — pure domain candidate checks, node naming/help, remove/reconnect, geometry, group/selection helpers, validated layout storage.
- client/src/features/current/GraphCanvas.tsx — gesture/viewport state, SVG/HTML handles/path/label rendering, selection/snapping.
- client/src/features/current/WorkflowPages.tsx — commands, guarded dialogs, inspectors, history, layout persistence.
- client/src/features/current/WorkflowNodeFields.tsx — tooltip only (no staffing redesign).
- client/src/features/current/workflowRecovery.ts — compatible layout/recovery parsing.
- client/src/features/current/current.css — theme-aware graph interactions.
- client/scripts/check-graph-routes.mjs, check-canvas-model.mjs — revised geometry checks and new deterministic candidate/group/layout checks.
- .github/workflows/frontend.yml — preserves existing checks and adds the two above.
- client/docs/ARCHITECTURE.md, UI_GUIDELINES.md — lasting conventions.

## Checks performed

- Reviewed actual repository baseline and staged source against current workflow contracts and existing graph/staffing/recovery structure.
- GitHub connector staged file changes atomically; inspect final diff.
- Local repository clone attempt: BLOCKED (container DNS could not resolve github.com). No installed project checkout/dependencies. Therefore **typecheck, lint, build, all committed regression scripts, runtime browser testing, backend integration, and doc check: NOT RUN**. Do not infer PASS from source review.

## Part 2 priorities

Run one initial typecheck/lint/build and all five existing/new client scripts, fix failures with targeted reruns. Verify pointer capture / cancellation, actual scroll geometry and cursor-centered zoom at small scales, touchpad behavior, marquee, selection and undo/redo, path halo without rectangle, edge hit area and endpoint handles, label collision/legibility, confirmation/modal focus, palette drop/click, and published movable layout. Inspect 100-node/400-edge performance and light/dark theme. Check staffing pending Apply and conflict/save integration with real authorized dev test data. Inspect runtime selection/route geometry around overlapping nodes and labels with insufficient clearance. Preserve existing contracts and do not rebuild unrelated UI. Update this STATUS.md after Part 2 with results, fixes, head and test blockers. Then Part 3 executes the matrix in PLAN.md.

No core requested feature intentionally omitted; implementation may contain unverified defects. Known deliberate simplifications are one movable manual segment per edge, relative attached label position, endpoint-safe routing rather than global obstacle avoidance, and desktop-oriented gestures. No claim of compile/runtime readiness until Part 2.
