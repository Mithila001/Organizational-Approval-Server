# Workflow designer — canvas and controls

**Status:** Temporary frontend design handover. The owner approved the full-width editor, multifunctional collapsible right panel and useful simulation animation. Specific interaction details below are proposed defaults.

## Purpose and business boundary

The workflow designer is a core administrative workspace, not an ordinary modal form and not a BPMN/general-purpose drawing application. Use the finalized workflow contract in [workflow architecture](../architecture-discussion/workflow-architecture.md) and [agreed requirements](../../planning/backend-upgrade/AGREED_REQUIREMENTS.md). It is a directed acyclic graph, supports multiple entry points, and has exactly five initial checkpoint types. Published graph definitions are immutable; active instances are pinned to their version. Ordinary users work with their Letters and responsibilities rather than having to interpret the graph.

## Workspace layout

Use a full-width/full-height editor inside the application shell, with normal left navigation collapsible. The central canvas is the primary working area. A compact page header contains workflow identity, relevant version/status, unsaved-state indication and appropriate Validate, Simulate, Save and Publish actions (only when supported and authorized). Keep basic view controls in a floating canvas toolbar: quick add, undo/redo, auto-layout, grid/snap and find node. Provide compact zoom, pan, fit-view and optional minimap.

The right panel is a real workflow control panel, not a decorative property card. It is independently scrollable, collapsible, resizable by its left boundary, and can remember an appropriate preferred width. Start around 340–380 px; reserve enough room for the actual canvas. Closing it should not discard edits. Offer clear reopen affordance. Keep related data and actions grouped by context. Proposed sections:

| Section | Contents |
|---|---|
| Build | Five draggable building blocks with concise labels; click-to-add and quick-add alternatives for keyboard users |
| Configure | Workflow settings, selected node/edge properties, staffing, per-signal routing, advanced policy configuration |
| Evaluate | Validation, diagnostics, simulation scenario and playback controls, authorized impact analysis |
| Records | Authorized version history, configuration changes, operational records and selected object information |

Selecting a node or connection gives quick access to its properties without forcibly interrupting playback/evaluation. Consider a compact bottom diagnostics drawer/status strip only if useful; do not duplicate the same full results in two panels. Do not require an always-visible left-side node palette. Small selections/configuration tasks use popovers or context menus. Significant operations use appropriately scoped dialogs.

## Node catalogue and appearance

Use consistent compact custom React nodes, with node-type icon, meaningful name and a small amount of important metadata. Node-specific variation should not create inconsistent geometry. Type accents (e.g. entry green, human blue, passive teal, notification purple, END neutral) are proposed; use a distinct icon/text for type and separate diagnostic markers so type color is not confused with simulation status.

| Node | Configuration/summary |
|---|---|
| Entry | Submission-purpose name, required role, assigned occupants, eligibility |
| Human responsibility | Responsibility name, required role, multiple eligible same-role occupants, supported Submit/Verify/Approve/Reject actions, contextual editing enabled/disabled |
| Passive delivery | Same-role recipients, fixed snapshot or live read-only Letter reference, informational or personal non-blocking acknowledgement |
| Workflow notification | Bounded recipient selectors, notification-only or authorized fixed/live read-only reference, acknowledgement mode |
| END | Explicit actionable termination, optional meaningful name if supported; no staffing |

Human action choices are configuration of one node type, not separate node types. Do not add unsupported scripts, expression engines, arbitrary conditional nodes, generic integrations, join nodes or cross-version transfer blocks. Passive delivery and notification are self-completing non-actionable destinations. END does not manufacture a business approval.

Use searchable role/occupant selectors, compact selected-user lists and eligibility/availability feedback from the authoritative contract. A shared human responsibility can be fulfilled by one independently eligible occupant, not all occupants; same account may occupy distinct nodes where allowed. Do not reuse old tree-editor rules requiring unique occupants across the entire graph. Display current coverage without exposing unauthorized personal data or relying on role names to decide permissions. Keep detailed staffing in the right panel or a popover, not on every node.

## Connections and routing

Connections have business semantics. Every applicable action-result dispatch must have exactly one actionable or END destination retaining the incoming Letter, with additional actionable destinations receiving independent derived Letters. Delivery/notification do not create independent Letters. The designer configures the continuing destination for the applicable result; the acting employee never chooses the routing. An edge may match more than one supported signal, so display/configure the continuing/derived role per applicable signal when necessary, rather than assuming a single immutable color or role for an edge.

Use directional arrowheads, short trigger labels, and distinguish continuing, derived and delivery routing through line treatment and explicit text/legend. Prefer rounded orthogonal routing when readable; avoid needless crossings and overlapping labels. Distinct Letters arriving at the same checkpoint remain independent; do not represent convergence as a mandatory join or merge. END may retain the original while derived Letters continue.

Connection assistance:
- Drag output to compatible input, highlight eligible targets, magnetically snap near a valid handle and show short rejection reasons for invalid targets.
- Prevent obvious self-edges, cycles, duplicate/unsupported edges and invalid source/target combinations locally; allow incomplete drafts where valid editing requires it. Final invariant and staffing checks remain server-authoritative.
- Drop an outgoing connection onto empty canvas to offer compatible node creation; provide a quick-add-connected-node action and keyboard-accessible equivalent.
- Select an edge to configure triggers and applicable routing; support deliberate reconnection/removal with accurate local state and validation.
- Do not create business connections merely because nodes are moved close together. Never silently choose the continuing route. Do not silently repair or delete unrelated edges when moving or deleting nodes.

Keep click targets/handles comfortable at normal zoom. Label important actions; context menu may include Configure, Duplicate, Add connected node, Focus and Delete. Deleting a node must clearly account for incident edges and respect undo and validation. Duplicating a node must not silently duplicate authorization or publish a structural change.

## Canvas behavior

- Subtle dotted grid in both themes; grid snapping toggle (16 canvas units proposed). Alignment guides may appear during drag if useful.
- Smooth pan/zoom, fit view, selection, multi-selection, undo/redo and search/focus by node name or authorized occupant.
- Horizontal-first automatic hierarchical layout on demand; manual movement always supported. Auto layout should not continuously rearrange a designer's work. Use a layout engine only if appropriate and one engine, not two.
- Preserve node positions and viewport preferences as presentation metadata separate from executable routing. Verify backend support before committing to shared layout persistence. Moving a node must not affect execution or mutate an immutable graph.
- Zoom/fit and minimap should remain accessible with the right panel open or collapsed. Avoid repeated full graph rerenders during pointer movement. Support reduced motion and keyboard operation; expose a non-drag alternative for essential edits.

## Simulation and validation

The owner explicitly wants smooth directional edge animations that communicate useful flow, red highlighting for actual errors/blocked routes and yellow/amber highlighting for warnings. Avoid decorative effects, gratuitous pulsing, perpetual animation and misleading simulated activity.

Distinguish validation (coverage, integrity, warnings, all relevant paths) from playback (selected scenario and supported trace). The backend's shared deterministic prospective validator/simulation rules are authoritative. The frontend does not implement a second workflow execution engine or infer success from animation. Unsaved candidate evaluation is read-only and does not create real Letters, delivery, notification, audit side effects or publish changes.

Suggested playback controls: play/pause, restart, step forward/back, speed and current event/timeline when the server supplies suitable trace data. Select scenario/entry and action results only through the supported contract. If the backend returns only analysis/diagnostics, show analyzed/highlighted graph results; do not fabricate a verified event sequence. Any demonstration fixture must be clearly labeled and isolated from real validation/publish eligibility.

| Simulation state | Visual treatment |
|---|---|
| Active traversal | Smooth directional movement of a small indicator/dash along the actual edge |
| Completed transition | Clear completed/visited indication, e.g. green and an icon |
| Warning | Amber/yellow highlight and warning symbol, remains inspectable |
| Error/blocked | Red highlight and error/blocked symbol; no animation implying successful traversal |
| Not involved | Muted inactive edge |

Use trace identity to distinguish the original Letter from independent derived Letters and read-only delivery. Multiple branches may animate concurrently if supported. Keep route semantics distinguishable from execution status (e.g. separate label/line pattern vs status overlay). A business rejection is a decision signal, not necessarily a simulation error. A successfully completed transition is not necessarily a final approved Letter. Distinguish neutral completion, final business outcome and group/acknowledgement progress.

Show relevant diagnostics at nodes/edges and in Evaluate results. Click a diagnostic to focus the related element and reveal its message. Show uncovered required responsibilities, missing/ambiguous routes, invalid topology, unavailable entries, excessive Letter multiplication/workload, delivery eligibility or skipped recipients, and incomplete analysis where the backend supplies them. Respect server severity and hard limits; do not invent thresholds or label an incomplete analysis as a proof of safety. Warnings and errors have different publication consequences according to backend policy.

Mark results stale when relevant graph, staffing or settings change. Avoid displaying old results as current during revalidation; ignore obsolete async responses. Disable editing during playback or stop/invalidate playback on change. Provide pause/step and static indicators for users with reduced-motion settings. Use SVG/CSS/native browser animation or React Flow's appropriate mechanisms initially; evaluate performance on representative graph sizes rather than adding a large animation library by default.

## Editor modes and application flow

Create or open a candidate graph -> design -> validate/simulate unsaved candidate -> review and publish through the server -> inspect operational version/staffing -> inspect historical immutable versions and authorized records.

Create a candidate version when editing a published definition. Treat structural edits separately from authorized staffing maintenance and exceptional operations. Old instances remain pinned to old definitions. Read-only canvas mode for published/historical inspection must not expose edit handles or mutate graph state. Operational graph inspection must respect workflow management scope and resource authorization; management permission is not blanket Letter access.

The exact draft save/recovery contract, version transitions, layout storage, endpoints, DTOs, signal enums and diagnostic/trace shape are deferred until backend acceptance. Do not infer server draft persistence from Letter drafts (which are a distinct creator-only concept). Do not auto-retry stale business writes or publish after an outdated simulation; use authoritative preconditions and rechecks.
