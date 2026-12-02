# Workflow canvas delivery — Part 1 handoff

## Part 2 handoff ? 2026-12-02

Branch `feature-a`; Part 1 base `5f766f3`, implementation `d7a993b`. Part 2 changes are in the working tree; record the resulting commit when committed. The complete Part 3 matrix has not been run. A later browser pass added Passive delivery and Workflow notification nodes to the same disposable draft and connected Entry to Passive delivery and notification using the inspector; this did not complete T01.

- Fixed automatic connection-label placement to consider both sides of segments and bounded clearance around nodes. Manual anchors retain their existing offset. On the published fixture no label/node overlaps remained at desktop or 1024?768 dark Fit. Tight layouts can place a label farther from its line; general obstacle avoidance remains out of scope. Focused assertions are in `check-graph-routes.mjs`.
- Added viewport-sized scroll margins around the stage to preserve cursor anchoring when the graph is smaller than the viewport. Existing world coordinates, node positions and saved layouts are unchanged. Fit, initial viewport and locate account for the margin; resize preserves the stage position. Wide-view wheel zoom preserved the cursor world point within 0.3 units, resize preserved the stage origin, Fit included all six fixture nodes, and drag/undo restored position. `check-canvas-model.mjs` checks the zoom offset calculation. Scroll bounds still apply at the outer edge of the new margins.
- From `client`, initial typecheck, lint, build and all five focused scripts passed. After fixes, typecheck, lint, build, route and canvas-model checks passed; lint has 23 existing warnings and build warns about large chunks. From root, `python scripts/check-docs.py` passed. `git diff --check` was clean.
- Real browser and existing API: created disposable draft `Canvas Part 2 verification 2026-12-02`, workflow `b8290568-f829-4d7d-9a81-bdf4918c282d`, version `8f0e2701-000c-40e4-8176-edf1f8e867f5`; the fixture remains in the development database. Added three unstaffed checkpoints, connected Entry to Human and saved. Inspector reconnection to End and Ctrl+Z worked. Escape cancelled a node drag and a connection gesture. Staffing role/employee flow preserved a selection across filtering, applied role/occupant/editing, recovered pending changes after reload, and discarded pending changes through the confirmation. The earlier applied changes were discarded on leaving.
- Published fixture: layout movement survived reload without a PUT or dirty status; Ctrl+A, group drag and undo worked. A restricted Reviewer was blocked by the client route guard from the disposable draft; this does not prove server rejection or restricted picker behavior. `WorkflowDefinitionIT` passed on a disposable PostgreSQL 18.4 Testcontainers database (1 test, zero failures/errors/skips), including server-side restricted metadata and eligibility cases.
- A temporary synthetic fixture rendered 100 nodes/400 edges without console errors; a 15-step drag took 838 ms end-to-end. It was removed. This is a smoke observation, not a frame-time benchmark. Hardware touchpad, dual-session conflicts and restricted-picker browser behavior remain for Part 3 or an environment with suitable fixtures. No owner database reset, reseed, deployment or backend changes were made.

Part 3 should run its prescribed acceptance matrix and record precise outcomes. Recheck zoom/pan at the outer scroll margins, narrow layouts, staffing permission scenarios and stress performance on representative hardware. Do not treat the selective Part 2 checks as full acceptance.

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


## Part 3 acceptance ? 2026-12-02

Tested commit: `05c28cf` (`feature-a`). Worktree was clean at test start. No source changes were made during Part 3. Client gate on this commit: typecheck PASS; lint PASS with 23 warnings; build PASS with existing >500 kB chunk warnings; graph route (157 cases), canvas model/layout, staffing model, workflow recovery and workflow revision (10 cases) scripts PASS. Root `git diff --check` PASS. The focused canvas scripts are in frontend CI. The disposable `WorkflowDefinitionIT` was already green on identical backend source at Part 2: 1 test, zero failures/errors/skips; backend unchanged, so it was not rerun. Documentation checker is run after this update.

| ID | Status | Evidence / limitation |
|---|---|---|
| T01 | BLOCKED | Browser created an Entry?Passive delivery edge and showed `Submitted ? Delivery`; Part 2 exercised Entry?Human click-to-connect. Drag/drop, dropdown, notification, End equivalence and full parity remain untested. A later notification-connect attempt did not increase the edge count. |
| T02 | BLOCKED | Multi-signal picker and cancel were not fully exercised in Part 3. |
| T03 | BLOCKED | Pure model checks cover topology rules; no full browser matrix including >400-edge interaction. |
| T04 | BLOCKED | Inspector destination reconnect and undo passed on disposable draft; source reconnect and incompatible/duplicate/cycle/primary cancel cases incomplete. |
| T05 | BLOCKED | Setting Entry?Human as primary changed label from Derived to Main; Ctrl+Z restored Derived. Primary replacement, fan-out and primary-to-delivery rejection remain incomplete. |
| T06 | BLOCKED | Unstaffed draft save passed; Validate returned actionable Missing primary for Submitted and did not require occupants for saving. Publish diagnostics were not completed. |
| T07 | BLOCKED | Both-theme screenshot/layout checks only; full mixed/error/warning edge state and hit-target cases incomplete. |
| T08 | BLOCKED | Default-route label overlap was fixed; manual segment/label dragging and adversarial geometry cases not all run. |
| T09 | BLOCKED | Wheel anchor, Fit, resize, Escape and pan smoke checks passed; touchpad and all pan modes/outer bounds not tested. |
| T10 | BLOCKED | Browser drag snapped node position to multiples of 16; Alt drag bypassed snapping. Palette click created both delivery/notification nodes. Alignment guides and palette drag/drop were not covered. |
| T11 | BLOCKED | Ctrl+A selected all five nodes; Ctrl-click toggled one off; Shift-click added it. Marquee selected Entry. Group drag/undo passed earlier. Align left and Distribute X changed positions; Ctrl+Z restored the layout. Remaining modifier combinations and spacing assertions are incomplete. |
| T12 | BLOCKED | Browser palette-created Passive delivery and Workflow notification with numbered names; Entry, Human and End also present. Custom notification rename to “Notice QA” and Ctrl+Z restore passed. All types via all supported creation methods, deletion/reopen and all tooltips not fully tested. |
| T13 | BLOCKED | Delete key opened edge confirmation; Cancel left 3 edges unchanged. Confirm removed one edge; undo/redo/undo restored it. Confirming deletion of Entry removed its three attached edges atomically; Ctrl+Z restored Entry and all three edges. Multi-node deletion, primary cleanup and attached manual layout restoration remain untested. |
| T14 | BLOCKED | Escape cancelled drag/connect. Ctrl+A in the name textbox selected its 23 characters natively. Staffing modal, reason field, blur and lost-capture shortcut cases remain incomplete. |
| T15 | BLOCKED | Published layout movement emitted no PUT; structural operation denial was not tested against server. Reviewer got client route guard ?Access unavailable? for draft; that is not server evidence. |
| T16 | BLOCKED | Published layout reload persisted with no PUT; corrupt/legacy storage, navigation prompt and route data validation not exhaustively tested. |
| T17 | BLOCKED | Recovery survived reload and draft save succeeded; conflict/second editor and confirmed-key persistence matrix incomplete. |
| T18 | BLOCKED | Basic save dialog opened and Cancel preserved work; discard-and-leave cleared the disposable session recovery. Reason policies, 409, failure and revocation cases not run. |
| T19 | BLOCKED | Two-step staffing, filter-retained selection, Apply, recovery and Cancel/discard observed; cross-unit restricted picker unavailable to reviewer account. Existing disposable server integration passed restricted metadata/eligibility assertions. |
| T20 | BLOCKED | Temporary 100-node/400-edge fixture rendered with no console errors; one 15-step drag took 838 ms. No repeat zoom/long-label or hardware performance benchmark. |

Readiness: automated client gate passes. Part 3 acceptance is **incomplete / not release-ready** because the matrix contains unrun cases, including authorization and persistence conflict scenarios. Reproduce the known environment block by using the Reviewer fixture against draft `b8290568-f829-4d7d-9a81-bdf4918c282d`, version `8f0e2701-000c-40e4-8176-edf1f8e867f5`: client route guard displays Access unavailable before the staffing picker. No production/owner data was changed. The Part 2 disposable draft remains in the local dev database. No deployment or merge performed.
