# Organizational Approval System — Frontend-only refinements

**Status:** Deferred implementation handover  
**Scope:** Changes that can be delivered without altering the existing backend API, database schema or business rules.  
**Basis:** Current main branch source review and subsequent product discussion.

**Sequencing update (2026-11-30):** The owner has decided to finalize, implement and verify the backend before updating the frontend. Keep this note until then. The interim work-queue and current-API approaches below were originally proposed as standalone refinements; use the finalized backend contracts instead wherever those replace the old endpoints. Do not implement interim work solely to remove it later.

## Overview

Refine the existing React/TypeScript interface without redesigning the product or changing server behavior. Retain the existing design tokens, light/dark themes, shared components, TanStack Query and API client. This document is intentionally separate from the backend architecture discussion; no implementation is authorized by this note alone.

## 1. Dashboard work queue preview

- Replace the three separate Drafts, Pending Reviews and Outstanding Acknowledgements dashboard sections and category cards with one compact **Work Queue** preview.
- Use the existing category endpoints for now. Fetch a bounded preview from each category, annotate each item with its work type, merge the results and order by the same date field as the backend. Fetch at least the desired preview length from each category; use deterministic tie-breaking. Do not load every page to construct the preview.
- Use readable colored tags: Draft (neutral), Review (amber), Acknowledge (blue). Keep availability/restrictions and inherited responsibilities separate from work type. Reuse existing authorized letter-title queries until the server supplies titles directly.
- Retain existing authorized New Letter and administration actions. A View all link opens the dedicated queue page.
- Display loading, partial failure and empty states accurately; do not represent partial data as a complete queue.
- This is a bounded dashboard preview, not a unified globally searchable or paginated queue. The eventual unified endpoint will replace the three category requests.

**Related files:** `client/src/features/dashboard/LiveDashboard.tsx`, `client/src/features/work-queue/LiveWorkTable.tsx`, `client/src/features/work-queue/api.ts`.

## 2. Shared table sorting interface

Extend DataTable with optional controlled sort state, sortable column metadata, and a sort-change callback. Use accessible header buttons, ascending/descending indicators and aria-sort. Leave action columns and other non-sortable columns unchanged.

For datasets already loaded in full, local sorting is valid. For server-paginated tables, do not enable clickable sorting until the corresponding API accepts a validated sort key and direction. Never sort only the visible page and present that as global sorting. This shared interface is frontend-only; application-wide server sorting is deferred.

**Related file:** `client/src/components/DataTable.tsx`.

## 3. Pagination and list interaction

Standardize the shared pagination and filter behavior using existing server page metadata. The server already supports zero-based pages and sizes from 1 to 100; the UI should show human-readable one-based pages.

- Add first/last and direct page navigation where appropriate, an item-range label, and a consistent page-size selector (e.g., 10, 20, 50, 100).
- Pass the selected size through existing paginated API clients and include it in query keys. Reset to page zero when page size or applied filters change.
- After mutations, clamp or re-request an out-of-range page. Handle zero records cleanly.
- Standardize loading/disabled states; retain previous data for same-scope page transitions where appropriate. Do not display previous-workflow data during a context change.
- Reuse FilterBar, SearchInput and useListFilters wherever supported by the current API. The dedicated queue can reuse the filter bar for its current category filter, but global queue search must wait for backend support.

**Related files:** `client/src/components/Pagination.tsx`, `DataTable.tsx`, `FilterBar.tsx`, `SearchInput.tsx`, `useListFilters.ts`, and the existing list API clients.

## 4. Field help overlay

Replace the click-to-expand inline hint in FieldFrame with a shared floating tooltip. Open on pointer hover and keyboard focus; dismiss on pointer departure, blur or Escape as appropriate. Provide a touch-friendly alternative. Use collision-aware positioning and avoid layout shifts or clipping by panels and dialogs. Keep essential validation and required instructions visible outside the tooltip.

**Related file:** `client/src/components/fields.tsx`.

## 5. Sidebar toggle

Move the expand/collapse control from the top navigation bar into the sidebar. Keep it visible and accessible when the sidebar is collapsed. Preserve the current preference persistence, responsive layout, keyboard focus, and accessible control labels.

The top navigation workflow selector itself is deferred until the backend can provide a complete authorized workspace list and workflow-scoped data. Do not present a selector that changes only the visual label without changing the actual data.

**Related file:** `client/src/layouts/AppLayout.tsx`.

## 6. Libraries and quality checks

Reuse native browser capabilities and the existing component system first. Selected Radix UI Tooltip/Popover primitives are a reasonable optional addition for accessible floating UI. Floating UI is an alternative, not an additional mandatory dependency. Consider TanStack Table only if the existing table becomes too complex to maintain. Playwright is a useful development-only option for browser regression tests. React Hook Form and Zod may be evaluated later for dynamic profile forms and guided setup, outside this frontend-only scope.

Review stable versions and dependency advisories before installing; keep the package lockfile. Preserve design consistency, keyboard accessibility and reduced-motion behavior. Run the existing typecheck, lint and production build and test relevant screens in both themes, including empty data, long labels, page changes and responsive layouts.

## Deferred backend-dependent work

The following are excluded from this implementation batch and must be coordinated with the backend architecture decisions:

- A single searchable, filterable, globally sorted and paginated work queue with titles and workflow identity in the response.
- Server-side sorting and search standardization across list APIs.
- Workflow selection, workflow-scoped data and draft association; removal of workflow selection at submission once this context is authoritative.
- Backend-provided required/optional/off reason metadata and enforcement.
- Configurable employee profiles, profile photographs and role-specific fields.
- Guided organization setup and configuration lifecycle rules.
- Protected System Overview endpoint and interface, including development/demo/production mode, capabilities and operational status.

## Deferred visual workflow designer

This is backend-dependent work, not part of the frontend-only refinement batch. Round 3 of [workflow architecture](workflow-architecture.md#deferred-visual-workflow-designer--backend-dependent-handover) establishes the owner's design intent: a canvas-based editor with configurable checkpoint/node building blocks, connection tools, node/edge configuration, an explicit END building block and a proposed lightweight validation/simulation experience. The graph is acyclic; the same account may occupy distinct nodes, and shared human responsibilities require one role and independently eligible occupants.

Preserve the ability to show and edit the eventual backend-defined node types, configuration presets, action/result-triggered connections and supported destination selection policies; display authoritative validation diagnostics at the affected node or edge. Support on-demand simulation/validation of an unsaved candidate graph without requiring Save or Publish (round 4 agreed). Let designers repeatedly edit and simulate; show server diagnostics distinguishing non-blocking staffing issues from invariant-breaking errors once the contract is finalized. Preview is separate from authoritative commit-time checks. Round 5: surface possible timing-dependent convergence/competing arrivals as diagnostic warnings where behavior is defined; report invariant-breaking ambiguity as an error. Preserve Letter-centered ordinary work views and distinguish independent forked Letters by ID and a clear split/origin indication (not color alone), subject to authorized access. Do not expose full workflow execution internals to ordinary users merely because they have a task. Round 6 proposal: visualize which route retains the existing Letter and which routes create derived Letters, show potential multiplication and independently arriving related Letters in simulation diagnostics where determinable, and preserve independent actionable Letter identities in ordinary queues. Do not imply related Letters automatically merge at converging nodes or require the original to arrive. Round 7: primary/continuing connection selection belongs to the workflow designer; ordinary occupants should not see a route-selection control for this. Support passive delivery checkpoints with same-role recipient groups. Ordinary users should see contextual responsibility and available actions (information-board concept), including read-only delivery, not be granted approval/edit controls merely by role permission. Simulation should surface excessive branching/recipient workloads and enforce backend hard limits once defined. Round 8: provide designer configuration for fixed snapshot versus live read-only Letter reference; clearly distinguish delivery-time revision from latest committed revision when applicable. Surface continuing-visibility implications for live delivery in validation. Ordinary recipients can acknowledge/clear their personal outstanding item without blocking passive delivery or marking the entire execution pending. Historical revision access, unread/update indicators, delivery record and exact presentation/access rules are deferred. Round 9: expose understandable final decision responsibility and final Letter status in ordinary work views; distinguish local historical review results from final outcome. Future automatic checkpoints such as email sending or printing are examples of extensibility, not part of the current node palette or implementation scope. Round 10: finalized Letters are read-only; authorized corrections/resubmission create a distinct new Letter rather than reopening the completed Letter. Distinguish resubmission provenance from active fork lineage where authorized. Exact action eligibility and destination selection are deferred. Round 11: creator-only server-side drafts; reviewers have a single decision/submit action that commits any authorized edits, not a separate save-draft control. Handle already-resolved/stale review conflicts clearly and refresh authoritative task state; optional browser-local unsaved edit recovery is deferred and must protect confidential content. Future payload terminology does not change current Letter-focused UI. Explicit terminal behavior is required; exact canvas END representation for terminal checkpoint types is deferred. Consider separate draft editing, preview and publication states. Store layout independently from executable routing. The exact node/action/control catalogue is deliberately deferred until fundamental execution semantics are settled. Exact tool palette, UX, simulation contract, supported node/edge controls and execution semantics are still open; do not implement them prematurely or duplicate backend authorization/execution rules in the client. Backend architecture and implementation/verification come first.

### Round 12 lifecycle handover

Distinguish active same-Letter correction, automatic derivation and fresh resubmission in user views; expose authorized immediate source provenance, not the entire family automatically. Active edit controls depend on both contextual checkpoint editing configuration and effective permission. Display immutable final outcome independently of delivery/group progress, and a neutral completion status for non-decision Letters. Visualize explicit END on each actionable route; passive delivery is independently self-completing, and final decision can connect directly to END and delivery. Validate missing terminal routes and mixed END/derived dispatch. Preserve bounded historical visibility options and authorized revision access. A new live revision does not recreate acknowledgement work. A workflow-aware notification selector (original creator, actual participants, selected workflow accounts/roles) is proposed, with exact palette and behavior deferred. No inter-version transfer block is required by the recommended design; version lifecycle remains under discussion. Implement only against finalized backend contracts.

### Round 13 operational handover

Ordinary workspace selector lists distinct workflow identities, never versions. Merge authorized work across current and draining versions within the chosen identity; task details and actions use the task's pinned definition and current permissions. Version metadata is available in authorized administrative/designer views. Show staffing replacement as checkpoint occupant maintenance (including explicit validated bulk replacement across applicable versions), not rewriting historical actors. Show unavailable staffing, blocked affected work, suspended versions and retired versions distinctly; no automatic global downstream suspension after emergency account suspension. Support available-audience passive delivery with truthful skipped-recipient diagnostics. Drafts bind to workflow identity and normally submit to current version; source-version resubmission policy and fallback are under discussion. No cross-version checkpoint transfer block. Workflow/version suspension and exceptional termination are protected administrative operations; no individual execution-group termination UI required. Implement after backend contracts and verification.

### Round 14 conceptual workflow closure

Designer palette: Entry, Human responsibility, Passive delivery, Workflow notification, END. Human actions: Submit, Verify, Approve, Reject; contextual editing and explicit signal-triggered routing, with designer-owned primary destination. Multiple eligible entry choices are presented by meaningful purpose, never raw graph identifiers. Notification supports informational-only or fixed/live read-only access, with optional non-blocking personal acknowledgement; no mandatory blocking acknowledgement. Distinguish passive delivery from actionable Letter paths and preserve explicit END for each. Show available/skipped audiences accurately. Provide unsaved validation preview and actionable diagnostics; reuse the backend's validation for workflow and authorized user-management changes and emergency impact assessment. Show affected unavailable responsibilities and reject new admissions through affected entry routes; unaffected work continues. Resubmission follows source/current policy; unavailable configured destination is explained and blocks submission, with no automatic fallback or cross-version connection. UI implementation follows stable backend contracts.

### Round 15 workspace and list closure

Keep ordinary workspace selector scoped to stable workflow identity, including history-only workspaces when authorized. Unified Work Queue shows outstanding authorized tasks across versions and their availability (including suspended/blocked); separate Letters collection combines accessible documents with relationship filters while preserving fixed/live receipt history and authorized revision projections. Historical access survives staffing removal subject to current read authorization and pinned policy. Do not provide draft workflow reassignment; create a separate draft in the intended workflow. Global notification panel spans workflows; notification read is not Letter acknowledgement. A single shared search field per list searches selected important authorized fields server-side; provide meaningful sortable headers and filters only, not every column. Reuse shared pagination/filter/search controls; backend owns field mappings, scope, ordering and counts. Backend contracts and verification precede implementation.

### Round 16 operational policy and employee profile handover

Render reason UI from server-provided effective organization-wide metadata (REQUIRED/OPTIONAL/OFF). Super User exclusively manages policy; even disruptive-operation reasons are configurable, with purposeful defaults. Do not equate reason OFF with skipping confirmation/authorization/audit. Refresh stale metadata and reconfirm user intent when necessary. Resource-specific action availability remains authoritative on backend. Employee profile forms combine fixed identity and authorized common/role-applicable custom fields. Respect per-field visibility/editability, expose incomplete-profile diagnostics/filter for authorized administrators, do not block employee edits on inaccessible required fields, preserve retired values and allow compatible reactivation. Support one optional current profile photograph using existing validated media controls. Exact field, media and policy contracts follow backend consolidation. Backend first.

### Round 17 setup and System Overview handover

Provide a polished resumable step-by-step setup wizard for protected Super User against backend-owned setup progress, step validation and final readiness. Organizational readiness, not a staffed workflow, is sufficient. No ordinary employee provisioning/authentication until finalized; employee/workflow administration afterward. Demo designation is separate from actual deployment environment and does not change security controls. Show a clearly marked exceptional factory reset to Super User, including production, with explicit scope/consequences, fresh reauthentication and typed confirmation as recommended safeguards; precise contract follows final security review. Development/demo command-line tooling is not a frontend dependency. System Overview is read-only, business-readable and reports actual runtime settings and truthful availability; no fabricated numbers or secrets. Frontend library choice and detailed wizard/reset UX follow verified backend.

### Round 18 final authorization handover

Use backend-provided current contextual action availability and metadata; never infer authority from role names, selected workflow or unit scope alone. Support protected Super User operations separately from ordinary grantable capabilities; no automatic Super User Letter content or workflow actions. Own/selected/all unit scope and independent selected/all workflow management scope, explicit role/operation target restrictions and bounded override delegation; role/unit transfer reset rules and privileged-target protections. Show inherited vs individual exceptions and preserve them on shared role edit. No ordinary account deletion; scoped emergency suspension and audit reading, Super User-only exceptional workflow termination/reset. Reset preserves protected identity and deployment config; use verified backend confirmation and recovery contract. See final capability matrix. Frontend implementation remains deferred until stable backend.

## Completion boundary

This note records standalone interface work. Do not change authorization, permissions, workflow execution, database structure, reason requirements or API contracts under this scope. If a proposed UI change depends on unsupported server behavior, defer it instead of simulating that behavior as a production feature.
