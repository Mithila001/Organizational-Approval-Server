# UI refinement — implementation guide

Status: active owner-requested implementation plan, not completed work.
Target: `feature-a`; source review baseline `1f189650f6d51c0d143f21dd41631d2299dc5a2f` (includes the searchable-select change after the original review of `4878006`).
Purpose: adopt Ant Design as the primary frontend UI component library and implement the owner's complete UI feedback, including actual interaction/state fixes, not merely a restyling pass.

## 0. Read this before coding

This document is the assignment. Do not replace it with a shorter speculative plan or stop after extracting components. Complete each work package and its acceptance criteria. Implement in the current checkout; preserve unrelated changes. If the checkout has advanced, check the named functions against current code and adapt, rather than undoing intervening work.

Read root [AGENTS.md](../../AGENTS.md), [UI guidelines](../../client/docs/UI_GUIDELINES.md), [client architecture](../../client/docs/ARCHITECTURE.md), [UI development skill](../../.agents/skills/ui-development/SKILL.md) and relevant skill references (interaction/content, layout, components/motion, visual workspaces). Use the current workflow and personal-workspace specifications and the API handover when needed: [workflows](../../docs/specs/workflows.md), [letters/workspaces](../../docs/specs/letters-and-workspaces.md), [frontend handover](../../server/docs/project/FRONTEND_HANDOVER.md), [administrative API](../../server/docs/api/ADMINISTRATION.md). Use the repository verification skill.

All source paths below are relative to client/src unless qualified otherwise. Mounted routes originate at app/AuthenticatedApp.tsx. The active DAG implementation is features/current/; old tree/HR screens are not authoritative. The newer components/SearchableSelect.tsx is already in the branch; migrate its presentation to Ant Design where suitable while preserving its server-driven selection contract. It is not a substitute for the requested centered workspace or staffing modal. Do not reintroduce the old adapter or redesign unrelated features.

### Non-negotiable design rules

- This is a compact desktop operational application, not a marketing site. Preserve the current blue/neutral light theme, dark theme, typography, navigation shell and component geometry. Use semantic theme tokens, existing Lucide icons and button variants. No hardcoded white backgrounds, gratuitous shadows, gradients, decorative illustrations, giant headers, redundant explanatory paragraphs or one card per tiny option.
- Ant Design is the primary UI component library for the entire active client, not just the workflow designer. Replace or modify existing standard UI primitives with Ant Design equivalents as specified below. Preserve meaningful OAS-specific wrappers, layout and domain behavior; do not maintain duplicate competing libraries for ordinary controls. New custom components need a concrete interaction or layout reason. Do not add a graph library for simple SVG routing or an animation package for CSS hover transitions.
- Desktop first: use width intelligently; align labels, inputs, buttons and sibling panel edges. Common controls should have the same height; use compact spacing (roughly 8–12 px within controls/sections, existing page spacing between panels), consistent icon size (normally 16–18 px) and visible focus. Use existing sizing tokens rather than making a new token system. Avoid fixed column widths that clip long labels. At narrow sizes, wrap/stack intentionally without horizontal page overflow. Let canvas and tables own their necessary scrolling.
- One primary action per local task. Use primary blue for Connect, Save and Apply; success green only for a positive lifecycle action such as Publish. Neutral actions remain quiet; destructive actions use danger styling. Selection must be distinguishable without color alone.
- Explain ambiguous labels using compact help overlays. Never hide consequential warnings, validation errors or authorization failures behind a tooltip. No UI filler.
- Server owns authorization, coverage, policy/reason checks, audit, lifecycle, data visibility and concurrency. Do not fabricate labels, choices, permissions, eligibility, validation results or completion. Never use a broader directory, global workflow list or client-side guesses to bypass server scope. Never bypass expectedVersion, publish validation, or reason policy. Do not change Letter reviewer draft semantics.
- Separate visual interaction state from business definition state. No unintended network mutations, automatic publication or fake server save. Use actual server data and a real authenticated dev session for acceptance where possible.

### Ant Design adoption — mandatory scope and constraints

The owner has chosen to use Ant Design broadly and has already installed the package in the local client. This is an implementation requirement, not an optional experiment. Use it as the default choice for standard UI components throughout the mounted application, including login/setup/recovery, authenticated navigation, ordinary workspaces, administrative pages, and workflow configuration. The goal is a coherent, professional OAS interface with fewer hand-built primitives, not a pixel-identical clone or an indiscriminate replacement of every HTML element. The functional and acceptance requirements of A–F remain mandatory and take precedence over component convenience.

**Dependency and version policy.** Inspect the actual checkout's client/package.json, package-lock.json and installed package (e.g. `npm ls antd --depth=0`). Keep the owner's installed stable release; do not run an unqualified `npm install antd`, upgrade/downgrade it, or add a second component library. Pin the actual resolved direct dependency to an exact version (no ^, ~ or latest), synchronize the existing npm lockfile without changing that resolved version, and commit both manifest and lockfile with the implementation. Use `npm ci` for clean/reproducible installations after the lockfile is correct. If the installed version cannot be established from the checkout, report that discrepancy and recover the owner's chosen version rather than guessing. Use APIs and documentation applicable to the pinned release. Future upgrades are deliberate reviewed changes, including necessary security fixes; no automatic dependency upgrades. Assets must be bundled locally with the existing Vite build, not loaded from an external Ant Design CDN.

**Theme and application integration.** Establish one application-wide Ant Design ConfigProvider and context-aware feedback provider (Ant Design App where applicable) above all routes, including auth/recovery and loading states. Integrate with the existing useTheme/data-theme preference rather than adding a second theme switch or source of truth. Map the current semantic light/dark colors from styles/index.css to Ant Design global/component tokens: primary, page/surface/field/border, text and secondary text, hover, disabled, success/warning/danger. Retain approximately the existing blue/neutral palette, Segoe UI/system font, compact desktop density, control heights and moderate radii. Use the pinned version's light/dark algorithms and supported compact/token configuration as appropriate; slight visual differences are acceptable. Keep the existing CSS/Tailwind utilities for layout and specialized visuals. Coordinate CSS resets, inheritance, component-specific overrides and portal containers so Tailwind and Ant Design do not fight; avoid global !important patches or styling private .ant-* internals when supported tokens/props suffice. Both themes must cover portal-rendered menus, notifications, tooltips and modals. Preserve the application shell's compact layout and collapsed navigation; Ant Design does not determine the product's information architecture.

**Component selection and migration.** Start from existing shared primitives and their actual callers. Replace their implementation when a small compatibility wrapper preserves meaningful behavior; otherwise migrate callers to the native Ant Design API directly. Retain wrappers such as PagedTable, CommandDialog, field labels/errors and domain-specific pickers where they enforce OAS behavior. Avoid wrapping every Ant Design component, generic design-system frameworks, forwarding fake DOM events, or maintaining old and new visual variants indefinitely.

| Existing UI or need | Default Ant Design building blocks / migration boundary |
| --- | --- |
| Button, ButtonLink, IconButton; ordinary toolbar actions | Button, Dropdown where useful; keep accessible names, router links, action hierarchy, explicit button types, loading and permission gates |
| Input, Select, Textarea, SearchInput, fields, SearchableSelect | Input, Input.TextArea, Input.Search or Input with allowClear, Select, appropriate field labeling/validation; preserve controlled values, submit/clear behavior, remote search and pagination |
| Permission and policy controls | Checkbox, Radio.Group, Segmented, Switch; use accessible grouping, correct semantic status colors and exact existing values |
| DataTable, PagedTable, Pagination, FilterBar, record lists | Table, Pagination, Select, Input and compact Flex/Space; controlled server paging/filter/sort, stable row keys, selection, loading/empty/error and existing row actions |
| Dialog, ReasonDialog, CommandDialog, workflow/staffing selectors | Modal and suitable list/table/checkbox controls; keep OAS reason validation, confirmation, pending state, cancel behavior and explicit commits |
| StatusBadge, State, QueryState, ToastViewport/toastStore | Tag/Badge as appropriate, Spin, Skeleton, Empty, Alert, context-aware notification/message; preserve persistent critical errors and compact top-right stacked feedback |
| Sidebar/header, breadcrumbs, account menus, tabs | Menu, Breadcrumb, Dropdown, Avatar, Tabs, Tooltip where useful; preserve actual route gates, navigation structure and selection context |
| Panels, settings, inspectors, descriptions | Card, Collapse, Descriptions, Form layout, Divider, Flex/Space or retained simple layout wrappers where appropriate; avoid extra cards or decorative framing |
| Attachments, media and split workspaces | Upload, Image, Splitter only when they fit current behavior; no automatic upload or change to attachment authorization, file validation, draft saving or workspace geometry |

Use Ant Design directly for ordinary new controls unless a shared OAS wrapper provides a concrete benefit. Do not force Table on a custom graph, Transfer on a server-paginated staffing selection, or a standard Select in place of the centered workflow modal required by C. Keep the custom workflow graph/SVG routing, pan/zoom, draggable palette, Tiptap rich-text editor, specialized Letter/receipt content, workspace layouts and existing application state/domain/API layers. Ant Design can style controls around those features without replacing their implementation. Keep existing Lucide icons for consistency.

**Functional safeguards.** Ant Design event and value contracts differ from native DOM controls. Migrate controlled callbacks, nullable/cleared values, validation and form submission explicitly; preserve exact backend payloads. For server-driven tables/pickers, do not filter or sort only a single page as if it were the entire dataset; convert UI page indices to the existing API convention; preserve selected authorized records across searches/pages, no automatic selection or wider queries. Do not treat a component's local form store as the authoritative workflow draft; A owns its state and persistence. Modal dismissal, mask clicks, Escape, close buttons, pending commands, focus restoration and nested overlays must respect existing guards and intentional cancellation. Avoid mixing Ant Design portals with native top-layer dialogs unless the popup container/focus behavior is explicitly handled. Reuse the application query layer; do not replace it with UI-library state, bypass authorization, or introduce new API behavior simply for a component.

## 1. Implementation sequence and source map

| Work package | Primary source | Required result |
| --- | --- | --- |
| A — state/save safety | features/current/WorkflowPages.tsx, shared.tsx, app/App.tsx, layouts/AppLayout.tsx | Lossless local editing, guarded leave, server save stays in editor |
| B — shared Ant Design adoption | app/App.tsx, styles/, components/, features/current/shared.tsx and all mounted page components | Shared themed controls, tables, forms, dialogs, feedback, clear search, grouped checkboxes, segmented choices, floating help |
| C — navigation and context | app/AuthenticatedApp.tsx, app/navigation.ts, layouts/AppLayout.tsx, features/current/WorkspacePages.tsx | Breadcrumbs, navbar workflow modal with independent selected state |
| D — graph interaction | features/current/GraphCanvas.tsx, graphModel.ts, current.css | Orthogonal edges, right-button pan, draggable floating palette |
| E — inspector | features/current/WorkflowPages.tsx, graphModel.ts, contracts.ts | Name editing, existing edges, staffing modal, policy help, validation result view |
| F — acceptance and documentation | client/docs, existing test/verification infrastructure | All tests and UI walkthroughs, lasting standards maintained |

A and E share editor state: design the state boundary in A before moving controls; integrate and verify it when completing E. Establish the minimal Ant Design theme/provider foundation as needed, then complete A before broad component replacement in B. Apply the same library throughout C–E; finish the full-client consistency sweep and verification in F. Do not leave both old and new controls visible. Each package has executable acceptance scenarios below.

## A. Workflow editor save and data-loss protection (P0)

### A1. Fix the state boundary, not just the Save button

Observed code: WorkflowEditorPage renders Designer with a key of versionId + ':' + data.data.version. Designer stores definition, positions, past/future, selected and tab. NodeFields has its own draft and occupant text and is keyed by selected + formRevision. Unapplied changes are not reflected in dirty, which currently compares JSON.stringify(definition) to JSON.stringify(server.definition). CommandDialog calls broad useRefresh() after successful commands and on a 409. The version-dependent key can cause a complete editor remount during refresh. There is no route guard. The top toolbar already has Save; the Workflows link navigates away. The owner reports losing data on navigation/attempted save; do not assume the Save handler itself explicitly navigates (the inspected handler does not).

Use stable identity of authenticated actor + workflowId + versionId for editor ownership, not revision. Keep:
- last confirmed server baseline (definition, version and relevant returned metadata);
- working local definition, including incomplete yet editable checkpoint fields;
- local presentation state (node positions, zoom, scroll/pan, selected node/edge, open/collapsed inspector, undo/redo);
- pending modal/field edits that are not yet in the working definition, if any;
- save/validation/conflict state.

Prefer a modest editor-specific hook or reducer if it improves clarity. Do not build a generic state framework. Ensure dirty comparison covers all meaningful persisted fields and unapplied local edits; exclude viewport movement. Treat layout-only state separately. Stable keys for checkpoints and edges must not change on rename. Reconcile selection after deletion/undo/redo, not on every re-render. Keep controlled forms synchronized with the local model; no stale copies that overwrite later changes. Do not replace the editor with a loading component when background refetching with existing data.

Typing a valid new name should affect the working node/canvas immediately, or commit on blur/Enter while keeping interim typing safely tracked. An incomplete node must still be renameable. Independent valid configuration changes must not be blocked by a missing role or another unfinished field. For transient invalid inputs (e.g. empty name while editing), preserve text and show a relevant field error; don't silently revert or submit it. Coalesce undo history by meaningful edits (e.g. one rename), keep existing bounded history, and preserve undo/redo across node selection. Incomplete draft editing is not permission to save an invalid server payload. Check save shape requirements against the actual server.

### A2. Explicit server save, automatic local editing/recovery

The owner's autosave desire is protection from accidental loss, not permission to perform unaudited writes. Keep a visible Save action near Validate and Publish. Use local state automatically; add session-scoped recovery only if project data-handling requirements allow storing this configuration. Key by actor/workflow/version, include schema and base revision, never store credentials, reasons or Letter content, clear on discard/logout/success (or replace with explicitly unsaved newer edits). Guard against stale or another-account recovery. On re-entry offer recovery of matching unsaved work; do not auto-merge mismatched revisions. If browser persistence is not allowed, use memory and state the refresh-recovery limitation. Do not automatically write to the backend while typing.

Actual contract: PUT /workflows/{workflowId}/versions/{versionId}/definition sends {expectedVersion, definition, reason?}. WorkflowController.replaceDefinition returns a numeric new revision, NOT a complete VersionDefinition object. WorkflowDefinitions.replaceDraft checks workflow.edit_draft, draft/expectedVersion, reason, shape and selector scope; when previous staffing exists or any occupants are supplied it also checks workflow.staffing_manage and staffing validity. Respect this even for an apparently structural-only change; don't remove occupants to make the save pass. Reason mode comes from /me/runtime-metadata, or applicable system policy where appropriate, through existing command logic. REQUIRED needs a user reason; OPTIONAL allows it; OFF omits it. No default fabricated reasons.

Recommended save flow:
1. Snapshot working definition and current confirmed revision. Check client-side serializability/shape, show actionable errors; do not require publication readiness if draft saves legitimately allow incomplete coverage.
2. Lock conflicting edit/save/publish actions during the save request (simplest safe approach). Use existing audited CommandDialog, or an editor-specific wrapper sharing the same reason behavior. Cancel preserves the working state.
3. Send the snapshot and expected revision once. On success, immediately record the returned numeric revision and snapshot as the confirmed baseline. Refresh exact version query and relevant lists/metadata; reconcile confirmed server representation and checkpointIds without remounting the designer or clearing positions. Handle server normalization. If an edit slipped in during the save, do not mark it saved unless it was in the accepted snapshot.
4. Stay on the same editor route, retain selected checkpoint/edge, panel, zoom, scroll and positions. Status becomes Saved only after confirmed success. A refresh failure after accepted save is a separate recoverable refresh error, not a reason to repeat the write.
5. On validation, network or permission error, retain working edits and clearly expose the failure. On 409 retain local data and latest remote revision separately, show conflict and explicit reload/discard/review choices. Never silently rebase or retry a mutation with a new expectedVersion. If response is lost, fetch authoritative revision/definition before allowing retry. If access is revoked, obey auth gates; do not retain inaccessible data in browser storage.

Toolbar layout: title + lifecycle badge + small save state; right side compact Validate (secondary), Save (primary), Publish (success, gated as before). Keep a Workflows/back link only if useful alongside breadcrumb. State labels: Saved, Unsaved changes, Saving…, Save failed, Version conflict. Don't show a false Saved label for local-only recovery. Critical error needs a visible persistent message, not only a toast.

Publish still requires saved definition, permitted authority, expectedDraftVersion and expectedWorkflowVersion, server validation and confirmation/reason. Published structural fields remain read-only. Do not alter published staffing command behavior.

### A3. Navigation guard

While working changes are dirty or an unsaved modal/field edit would be lost, block all voluntary editor departures: sidebar, breadcrumb, Workflows link, logo, browser back/forward, route/version switch, programmatic navigation. Use one router-aware guard; do not attach independent confirmation handlers to every link. Existing App.tsx uses BrowserRouter; verify installed React Router v7 support for blockers. If a data-router setup is required, migrate minimally to supported routing while preserving all existing route gates, login/password/setup/reset recovery, deep links and scroll behavior. Do not monkeypatch history or rely only on click listeners.

Center Dialog:
  Unsaved workflow changes
  Your changes have not been saved.
  [Stay here] [Discard and leave] [Save and leave]

Stay closes dialog and cancels attempted transition. Discard explicitly clears recoverable working changes and allows the pending destination once. Save and leave uses the same save function and required reason dialog; proceed exactly once only after confirmed success. Cancel reason, failed save, conflict or invalid draft stays on editor. Prevent double submits; don't stack multiple active leave dialogs. Consider whether a user-initiated sign-out requires confirmation; forced auth/security sign-out must still be possible and must clear user-scoped recovery. Native beforeunload while dirty for reload, tab close and external navigation (browser controls the text). Clean up guards and listeners when saved/unmounted. Don't claim browser close can perform a reliable server save.

### A4. Canvas layout retention

Positions are a separate local map from checkpoint key to x/y; no layout field in Definition. Preserve positions after server save/refetch and selection changes; newly added nodes get explicit positions, removed nodes are cleaned up/reconciled for undo. Default autoLayout on first open or explicit Auto layout, not on every modification. If permitted, retain positions for this actor/version in session-scoped presentation state. Do not submit positions as unknown backend fields or make a shared durable layout claim. Panning/zoom are never definition edits.

### A acceptance

- Create a staffed checkpoint, rename it before choosing role, select another and return: name retained; dirty visible; undo/redo behaves sensibly.
- Edit a field then click Workflows, sidebar, breadcrumb and browser Back (separately): guard appears; Stay leaves all edits intact. Discard goes to exact intended page. Refresh prompts while dirty. Clean editor leaves without warning.
- Save without leaving; verify actual PUT success and numeric revision update, selection and viewport unchanged, reload authorized server draft to confirm. Required/optional/off reasons, cancellation, validation failure, network failure and 409 must behave correctly. Save and leave with failed/cancelled reason must never navigate. Test repeated clicks and background query invalidation.
- Two sessions change same version; second stale save cannot overwrite first. Verify published/read-only and staffing authority behavior. No API request for every keystroke, no silent autosave or publish.

## B. Shared application UI patterns and Ant Design migration

### B0. Replace standard UI across the active frontend

Implement the theme integration and component mapping in section 0. Inspect mounted routes, shared components, and actual usage before editing; migrate shared primitives first, then remaining direct custom controls and page-specific styling in all active screens. Include authentication/setup/recovery, dashboard, work queue, Letters and receipts, account/profile, notifications, employee/unit/role/access administration, system settings, audit and workflow lists/designer as applicable. Do not revive unmounted legacy screens; remove obsolete primitives/styles only after confirming they have no callers. Preserve component-specific exceptions when Ant Design cannot satisfy an explicitly required interaction or specialized layout. Maintain compact page composition and avoid duplicate headers, filters, dialogs or toasts.

Acceptance: standard controls visibly follow one Ant Design-based system across the active application in both themes; common buttons/fields/tables/dialogs are consistent; original interactions, data, permissions and routes still work. Record material custom exceptions with concrete reasons. A page-level migration is not complete if its reusable controls or remaining ordinary custom elements are left in an inconsistent competing style.

### B1. Search clears automatically (P1)

Active useList() in features/current/shared.tsx holds draft + applied search + page. ListControls uses list.setDraft directly. Change the shared setter to update draft and, when the trimmed input becomes empty after a nonempty search/input, clear applied search and reset page=0 immediately; use undefined for omitted search at existing query sites. Typing nonempty input does NOT apply search. Enter/Search button applies trimmed term and resets page. A clear X/button clears draft and applied term in one action, including unapplied text; show clear affordance when draft or applied search is nonempty. Preserve status, unit, relationship, workflow, availability, page size and other filters. Clearing a search is not Reset all filters. Avoid effects that issue duplicate requests or reset page when simply focusing an already blank input. Keep one search box per list and proper button types. Check SearchInput/useListFilters/FilterBar for mounted usage; align active behavior, don't refactor dormant routes unnecessarily. Use server paging/query keys and cancellation already provided by useData.

Acceptance: search for a known term via Enter/button, delete final character via Backspace or Ctrl+A/Delete, observe unsearched page 0 automatically; repeat with clear control and spaces. Nonempty typing does not fetch until apply. Active filters survive. Test Employees, Units, Roles, Workflows, Profile fields, Work Queue/Letters, audit/records and other mounted PagedTable consumers. Test paginated results, no matches, errors and rapid clear/retype. Searchable picker input can filter choices immediately (debounced if appropriate); it is a different interaction from explicit record-list search.

### B2. Group long checkbox collections

RolePermissions in features/current/IdentityPages.tsx currently maps the entire catalogue to a flat 2/3-column grid showing raw keys. Identify other large actual checkbox lists (including DelegationDialog where applicable). Group by functional domain, using catalogue keys as stable identifiers and presentation labels as a separate mapping; e.g. Letter operations, Employee management, Workflows, Units, Access/delegation, Audit and System. Derive groups from real keys and actual access; include fallback Other for unknown keys. Use domain-specific meaningful labels, preserve technical key only as secondary/contextual help if needed. Do not assume a missing group means permission denied, do not change filtering of grantable choices, and do not auto-select related permissions. No indiscriminate Select all on sensitive grants.

Layout reference:
  Letters                              Employees
  [ ] Create Letter                    [ ] View employees
  [ ] Read Letter                      [ ] Transfer employees
  [ ] Submit Letter                    ...
  Workflows                            Audit
  [ ] View configuration               [ ] View audit history
  [ ] Validate workflow
Use fieldset/legend or equivalent accessible grouping, compact group heading, consistent row height; two/three columns when enough width, one column when cramped. Avoid individual bordered boxes around each checkbox; use minimal separators between groups. Keep save/confirmation and protected grants exactly as existing. Optional group counts only if useful.

Acceptance: all original authorized choices accounted for, selected values unchanged on layout/group changes, no silently dropped new keys, keyboard selection, long labels and both themes; compare submitted permissionKeys with expected values.

### B3. Fixed-choice segmented control

SystemPages.tsx PolicyEditor renders REQUIRED/OPTIONAL/OFF selects per operation. Replace with one reusable controlled Ant Design Segmented or Radio.Group with contiguous button styling when needed for accessibility or semantic colors. Show exactly Required | Optional | Off, all visible; one selected. Selected Required uses existing warning/amber tokens, Optional primary blue, Off neutral; unselected subtle surface/border. Never make three saturated buttons compete. Use selected indicator/focus/accessible label, arrow-key navigation and non-submit behavior. Use same-height compact controls, equal segment widths when possible; group label and segmented control align horizontally on desktop. Reason operation labels use readable humanized labels; wrap long labels rather than clipping. The existing grid 6rem label column is too narrow for many operations; use flexible label + sufficiently wide control, stack on small widths. Panel group layout should not force rows into uneven widths.

Policy values remain exact enums; editing doesn't persist until Save policies. Preserve expectedPolicyRevision, system.policy.update reason, protected access. Do not expand this page to ordinary users who cannot currently access it. Review other known 2–4-option fields (history/resubmission, permission effect, scope) when they fit; prefer segments for fixed short single choices, switches for binary enablement, checkboxes for independent choices, searchable choice/modal for dynamic or large data. Do not replace every dropdown mechanically. Long labels, user-defined lists and nullable options require appropriate controls.

Acceptance: visible all three modes at once; keyboard works; changes update only local operation; save exact enum, errors and cancellation work; no unauthorized policy access; check long labels in both themes.

### B4. Floating contextual help and profile alignment

components/fields.tsx FieldFrame already has hint + CircleHelp, but opens an in-flow paragraph on click. Replace the in-flow help with a shared Ant Design Tooltip/Popover-based trigger/overlay. Label and small question-mark icon on one baseline; hover opens short floating tooltip, keyboard focus opens, Escape dismisses, click/touch can toggle. Tooltip must not occupy layout height, trigger input focus or toggle adjacent controls; avoid duplicate native title and custom tooltip. Use aria-describedby/accessibly associated help text, unique ids. Position near trigger with viewport-aware flip/clamp; portal/container approach must also work inside the migrated Ant Design Modal (or any genuinely retained native dialog) without clipping or z-index issues. Keep error/helper text support for required visible guidance. Do not convert critical warnings or validation errors to hidden help.

In ProfilePages.tsx FieldInput, existing common uses helperText:d.helpText. Route optional profile descriptions to hint, using actual backend FieldDefinition.helpText (including Office extension; do not hardcode an extension field or alter schema). Ensure ProfileEditor grid aligns fields at start and label/input top edges match Display name; avoid stretch alignment or arbitrary padding to compensate for description. Multi-line controls intentionally taller; errors still visible. Apply shared help to workflow policies in E and inspect other ambiguous configuration labels rather than add an icon next to every obvious field.

Acceptance: normal account with Office extension displays Display name and Office extension input on same horizontal baseline; no explanatory text beneath extension; hover/focus/click shows actual help without movement. Repeat inside modal, at scroll edges, light/dark, with errors and long text.

## C. Navigation: breadcrumb + workflow selector

### C1. Breadcrumb in shared authenticated layout

AppLayout.tsx currently has header/sidebar/Outlet but no breadcrumbs; AuthenticatedApp.tsx uses explicit protected routes and navigation.ts defines visible groups. Create one compact shared breadcrumb rendered at top of main content, below header and above PageHeader. Height roughly one line (26–32 px), small muted ancestors, current item slightly stronger, chevron separators, no separate card. Ensure designer height calculations account for breadcrumb rather than causing viewport overflow. On root show Dashboard (ordinary) or System overview (system), not duplicate giant title. Use semantic nav aria-label Breadcrumb, links for real authorized destinations and aria-current=page on current. Use explicit route mapping/metadata, not raw URL splitting. Dynamic names must come from authorized detail queries or registered page metadata; fallback "Employee details", "Letter details", "Workflow designer", "Receipt" without showing UUID. Don't trust ?name= as authoritative, don't fetch forbidden metadata, don't display unverified hidden Letter titles.

Examples:
  Dashboard / Employees / New employee
  Dashboard / Employees / [authorized employee name]
  Dashboard / Letters / [authorized Letter title] / Receipt
  Dashboard / Workflows / [authorized workflow name] / Version designer
  System overview / Reason policies
Only actual, permitted intermediate routes are links; workflow name may be nonlink text because versions are managed in the list, not a separate route. Employees list requires its gate; create-only account must not receive unauthorized parent links. Preserve workflowId on workspace ancestors and exact receipt/Letter context. System/recovery accounts must have correct home destination; no ordinary dashboard link for protected Super User. Don't show authenticated breadcrumbs on login/forced-password routes outside shell. Breadcrumb participates in A guard.

Acceptance: direct deep links, back/forward, every mounted top-level page, create/detail/receipt/designer, long titles, collapsed sidebar, both principal kinds and recovery. No raw IDs, invented routes or inaccessible links; no duplicate breadcrumb in individual pages.

### C2. Navbar selector placement and modal design

WorkspacePages.tsx WorkspaceChooser now uses SearchableSelect in body with remembered record fallback and auto-select first item; search can still affect implicit selection. AppLayout builds workspace links from current URL only. Replace this with persistent shell-level workspace context. Navbar layout:
  [sidebar toggle] [brand]             [workflow icon  Select workflow  v] [theme] [bell] [account]
On selected state use real name (truncated with full accessible title if necessary), optionally compact History status. Do not display a second workflow search/dropdown in dashboard body. On no selection show a compact empty state: "No workflow selected" / "Select a workflow from the navigation bar." No big redundant chooser card or auto-select first record. Only ordinary eligible workspace users see selector; no Super User/system setup/recovery selector. Keep global notifications independent; don't add unintended workflow filters.

Click selector opens a centered Ant Design Modal, preferably through the migrated Dialog primitive (not a dropdown anchored under header, drawer or inline list). Use approximately 560–680 px desktop width, constrained viewport height, scroll only choices with sticky title/search/footer where practical; reuse wide Dialog only if dimensions fit. Wireframe:
  Select workflow                                      [X]
  [search icon  Search workflows...                       ]
  ---------------------------------------------------------
  Workflow name          [availability]              (selected check)
  Another workflow       History only                >
  ...
  [Previous]   Page / item range                      [Next]
Row click or Enter selects and closes. Esc/close/cancel leave current choice unchanged. Search and pagination stay inside modal; loading, retry, empty/no results and no authorized workflows distinguished. Show history-only and unavailable-but-authorized workspaces; don't hide them because they are not currently accepting new Letters. Use actual availability and names. Do not list admin management workflows.

### C3. Selection state contract

Use /me/workspaces (not /workflows) for personal choice. API is paginated GET and inspected WorkspaceController has no GET-by-id detail route. Maintain selected ID/validated record independently of modal search/page. Scope context/query identity to authenticated principal and clear on sign-out/account change; revalidate on auth/metadata change. Use URL workflowId for shareable direct links and navigation, preserve unrelated query params (taskId etc.) as appropriate. Do not overwrite explicit workflowId silently, and never rewrite a Letter/receipt's actual workflow. Direct link to a workspace beyond first page must resolve it even without opening selector: use authorized list pagination independent of modal search (bounded by server limits, stop when found, cancel on account/route change), or a narrowly authorized lookup only if justified. Don't fetch unbounded all-workflow catalogues on every render. Cache selected authorized record but do not indefinitely use remembered data after revocation. Distinguish "resolving", no selection, no access and request failure. No auto-selection, including when opening modal or clearing search.

Suggested architecture: one small authenticated WorkspaceProvider or equivalent shell-owned state, with URL synchronization for Dashboard, Work Queue, Letters, correct authorized deep links, and link construction shared with breadcrumbs. Other pages may retain selected context without forcing query params onto unrelated URLs; upon returning to workspace route include selected workflowId. On the workspace collection routes selecting a different workflow updates that route; do not silently switch the actual Letter/receipt on a detail page or replace a workflow designer identity. If selector is shown outside workspace routes, choose intentionally: update context for future workspace navigation without mutating unrelated record route, or navigate to Dashboard explicitly. Prefer the former; show clear context. Keep My Workflows "Open queue" existing action (selects its authorized workflow). Do not reassign existing Letter drafts. All list/count/entry queries and New Letter action are bound to verified selected workspace only; no stale previous workspace response shown on switch. Preserve work queue filter equality between count and list. Global notifications remain global.

Acceptance: no default selection on first ordinary login; opening/cancelling modal no change; searching/page change no change even when selected item isn't in results; select row updates navbar/dashboard; navigate Dashboard → Queue → Letters → Account → Dashboard retains selection. Direct URL for record on later page resolves; invalid/revoked ID yields truthful state, no data leak; account switch clears selection; history-only/blocked states preserved, no new Letter when ineligible; protected system account no selector. Test long workflow names, small desktop width, no duplicate selector.

## D. Canvas interaction and layout

Affected GraphCanvas.tsx, graphModel.ts, WorkflowPages.tsx and current.css. Existing implementation uses HTML buttons for nodes, SVG for edges, scaled stage with scroll container, existing five node types, positions and autoLayout. Retain architecture.

### D1. Orthogonal (boxy) edges

Current SVG path uses cubic C with source right center and target left center. Replace with deterministic polyline using M/H/V/L (90-degree turns; slight corner radius optional only if still clearly orthogonal). Extract a small pure route geometry function in graphModel or related module. For typical left-to-right spaced nodes, leave source by right port, use a horizontal stub, vertical segment at sensible mid-channel, horizontal approach to target. For targets above/below, overlapping x extents or moved to the left, choose safe side ports/corridor outside connected boxes, avoid drawing through source/target rectangles. For branches use distinct sensible channels or offsets where possible; handle same-height straight paths. Use a bounded simple approach, not an elaborate auto-router; if unrelated obstacles cannot always be avoided, do not promise universal collision avoidance. Keep extents inside scrollable stage (padding as needed), arrows point into destination, labels on actual path segment not arbitrary midpoint, preserve legible signal/continuing labels. Transparent wide hit path and keyboard selection remain; primary vs other dashed/solid semantics, selected/error/warning styles and marker colors remain. Prevent label/edge hit areas intercepting checkpoint drags. Stable geometry when zoom changes.

Acceptance: straight, forward-offset, backwards visual placement (DAG direction unchanged), branching and overlapping x ranges; no curved noodles, no line through its own node, clear arrows and labels, clickable/selectable connection at various zooms. Moving node updates all connected edges smoothly. Existing graph cycle rules unchanged.

### D2. Right-mouse-button drag pan

Use current graph viewport/scroll ref. Pointerdown button===2 begins pan, record start client coordinates and scroll offsets, capture pointer, show grabbing cursor; pointermove update scrollLeft/Top by negative client-coordinate delta (viewport pixels, not scaled model units). Release/cancel/lost capture resets state; suppress native context menu only inside canvas viewport. Exclude toolbar, palette, dialogs and non-canvas UI. Right drag starting on node should pan, not move/select it; left drag continues existing node behavior with zoom conversion. Preserve standard scrollbars/wheel and zoom/fit/find. Ensure scroll extents allow practical movement when zoomed and content extends; don't confuse pan with changing node positions. Read-only graphs can still pan/zoom; if local layout movement allowed, clarify it does not change definition. Do not write graph/history on pan. Avoid animation lag on pointermove.

Acceptance: right-drag empty and node areas at 50/100/150% zoom; scroll changes smoothly, node coords and selection unchanged, release outside viewport ends gesture, native context menu works outside canvas. Left-click/drag and edge selection still work.

### D3. Floating checkpoint palette

Remove five Add buttons from right Build tab. Place compact floating palette in bottom-left of visible canvas (above graph legend, inset ~12px), sibling of scroll stage, unscaled and above grid; don't create giant extra panel/row. Five rounded icon buttons (~34–40 px square, 6–8 px gaps) use existing type icon mapping and labels: Entry, Human responsibility, Passive delivery, Workflow notification, End. Resting state icons only. Hover/focus on one item expands its width to reveal name inline, then collapses on leave; restrained ~120–180 ms CSS transition, reduced-motion immediate. Do not merely replace expansion with tooltip or expand entire palette to full width. Keep hit targets stable enough to initiate drag, palette anchored and not clipped; narrow layout can wrap or reveal a bounded label. Optional help after ~1s only if genuinely useful; not a long explanation. Use same palette in both themes.

Drag behavior: left press/hold and drag from palette, show suitable drag preview and canvas drop affordance; create node only on valid drop inside viewport. Use native drag/drop or pointer approach already compatible with UI; keyboard alternative (select type then explicit place action/default insertion) required, not the normal click-to-random-place behavior. Convert drop coordinates to graph-model position using stage rect and zoom, e.g. (clientX-stageRect.left)/zoom and (clientY-stageRect.top)/zoom; rect already includes scroll, don't subtract scroll twice. Account for chosen anchor offset, clamp within valid nonnegative model space, extend stage bounds, set positions[nodeKey] immediately before/with definition update. Preserve other positions. Select new node and open Configure. Use makeNode, nodeTypes, graph limits and permissions; do not create if cancelled/outside, read-only, evaluating/saving, or max nodes reached. Keep drag preview distinct from actual node. Position palette so it doesn't cover graph controls/legend; viewport must remain usable under it.

Acceptance: drag all five types at 50/100/150%, scrolled horizontally/vertically; drop appears under cursor without overlapping from coordinate bug; cancel/outside creates none; no node creation on plain mouse hover; new node selected; keyboard fallback; read-only no active create controls; hover expansion and collapse smooth.

## E. Workflow inspector, staffing, policies and validation

Target desktop hierarchy:
  Breadcrumb: Workflows / [workflow name] / Designer
  Title + lifecycle + save status                 Validate | Save | Publish
  +-----------------------------------+--------------------------+
  | Zoom - 100% + | Fit | Auto layout  | collapse | undo | redo   |
  |                                   | Configure | Policies | Records |
  | [Entry] --+-- [Human] --+-- [End]  | selected checkpoint type |
  |           |             |         | Name [.................] |
  |           |             +--[...]  | Staffing                |
  |                                   | role / occupant summary |
  |                                   | [Configure staffing]    |
  |                                   | Connections             |
  | [icon][icon][icon][icon][icon]     | existing rows           |
  | legend / counts                   | Add connection          |
  +-----------------------------------+--------------------------+
The drawing is layout intent, not fixed dimensions. Keep existing full-height wide canvas + collapsible right panel (~290–360px based on current CSS) and existing toolbar/find/zoom controls. If no selection show a concise hint. Build becomes Policies; only Configure, Policies, Records tabs remain. No redundant Validate in right panel. Adjust tab grid from four to three. Header/breadcrumb height and panel scroll must fit desktop viewport without forcing the entire page into an oversized layout; test narrow container stack behavior.

### E1. Configuration editing

Use A working state for name and other fields. Remove misleading all-or-nothing Apply configuration requirement for name. If keeping an Apply action for complex grouped configuration, it applies only that group and cannot silently discard incomplete edits on selection. Name editing must be independently possible, update canvas, preserve stable key and be included in Save. Keep existing type-specific controls/actions, editing permission flag, recipient limit/reference/acknowledgement and selectors. Group related actions and delivery configuration using clear compact headings. Do not change graph semantics, hardcoded recipient selector meaning or add arbitrary scripts. Preserve allowed checkpoint types and 100-node/client bounds as defined by server. Use meaningful humanized labels, no raw technical IDs as primary UI.

### E2. Existing connections and add/edit behavior

Current connect() creates new Edge with one signal, calls modify, selects edge, resets newDestination/newSignal. GraphCanvas selection resets these creation fields. These fields are a creation form, not a representation of existing edges. A node can have multiple outgoing edges: show a distinct existing Connections section computed directly from definition.edges where source===selected checkpoint key, not another stale local list. Each row has destination label, all signals, and per-signal route role where applicable (continuing original vs derived Letter for human branches; do not call passive delivery/notification a derived Letter). Optional incoming section only if it aids inspection. Compact list with edit/select and delete actions when authorized; empty "No outgoing connections" state. Clicking existing row opens existing EdgeFields or equivalent edge configuration, focuses/highlights edge. Returning to source always displays accurate connections after connect, rename, signal edit, deletion, undo/redo and reload.

Separate Add connection form: destination + signal selection, valid choices from graph model, primary-blue Connect button. Filter incompatible target types, existing destination if duplicate edge, invalid signals; use connectionError guard and retain user feedback for cycle/duplicates. Use empty placeholder for unselected signal rather than accidental implicit choice. Existing destination with additional permitted signals should be editable through its edge configuration; do not create duplicate edges. Never infer continuing route from selection or proximity. When editing source actions, explicitly show consequential removal of affected signals/primary routes, avoid leaving invalid empty edges silently; use actual graph validation behavior and user-confirm destructive effects. Maintain primaryRoutes references on deletion/change; use changeSignals/removeEdge/removeNode/setPrimary helpers. No structural changes on published versions.

Acceptance: create two different outgoing destinations and configure multiple signals where valid; select another node and return, all connections shown; edit one, rename destination, delete edge, undo/redo; reflected on canvas and inspector without duplicate/stale entries. Cycle, duplicate, incompatible destination, invalid signal rejected. Primary/derived semantics preserved. Save/reload and repeat.

### E3. Staffing configuration modal (one button)

Current NodeFields shows SearchableSelect Role choices AND raw Required role ID; occupants are a limited first-page checkbox list plus raw comma-separated Occupant IDs. Remove visible UUID inputs for required role and occupants. Replace with concise summary and one Configure staffing button, e.g.:
  Staffing
  Required role     Department manager
  Occupants         2 employees
  [users icon Configure staffing]
If no role/occupants, use truthful Not selected / None. Existing role/occupant names come from authorized records; show unavailable/unknown label if server cannot resolve, not a fabricated name. Don't expose raw IDs as normal inputs. Keep internal UUIDs exactly as server expects.

Open centered Ant Design Modal (via the migrated Dialog where useful), ~720–840 px desktop, constrained max height:
  Configure staffing                                      [X]
  Required role   [searchable role picker                   ]
  Occupants                                           2 selected
  [Search employees...                         ] [optional filters]
  [ ] Employee display name     username / unit        status
  [x] Employee display name     username / unit        status
  ...
  [Previous] page information [Next]
  Selected: compact list/chips with remove, independent of current result page
                                             [Cancel] [Apply staffing]
Use real authorized role picker (reuse the migrated SearchableSelect if appropriate, or compact searchable list in modal), employee paged multi-selection with Ant Design checkboxes/table or list; search by supported fields only; filter by required role and server eligibility/availability. Use server paging not just page 0/20. Selection state is a set of IDs plus minimal authorized display labels retained across query pages and searches; selected records absent from current search still visible. Search changes reset choice pagination, not selected IDs. Changing role explicitly warns before removing existing occupants; cancel role change retains old role/selection. Do not clear selections when same role reselected. Cancel/Escape/close discard modal edits (confirm when meaningful), Apply commits role + occupants atomically to local draft. No direct server write just because a draft modal selection changes. Show loading, errors/retry, empty, permission failure, no eligible users and selected-but-now-ineligible assignments separately. Don't silently remove retained assignments; explain and permit authorized replacement. Avoid excessive row cards; one compact list and readable checkboxes.

Authorization is a real integration concern, not a UI excuse. Existing role choices GET /roles/choices?operation=READ and GET /users?roleId=...&status=ACTIVE&search=...&page=... are user.read/role-target/unit-scope constrained; workflow scope is independent. Role and employee lists may not be available to a valid workflow designer/staffing manager. Check actual capabilities, target and scope. Active status/role alone does not prove eligibility (complete effective checkpoint capabilities and coverage matter). Use actual server eligibility rules and existing endpoints where sufficient; if inadequate, a small dedicated workflow-scoped choices/selected-label lookup may be necessary, with only minimal identity fields, workflow/version/checkpoint or prospective checkpoint context, proper capabilities and server-side pagination/authorization. Document/test any such backend contract separately following repo domain-change guidance. No broad user.read grants, no all-users endpoint, no fake eligibility, no raw UUID fallback. If authorization prevents legitimate selection and a safe endpoint cannot be implemented, report a blocker visibly instead of claiming complete. Preserve draft save staffing authorization noted in A.

Published staffing: structural role/name/actions remain read-only. Authorized workflow.staffing_manage for published staffed checkpoint can replace occupants using existing PUT /workflows/{workflowId}/versions/{versionId}/checkpoints/{checkpointId}/staffing, with actual server checkpointIds, expectedVersion, userIds and reason. Role fixed in that dialog. Reuse the selection UI, label action Replace staffing, preserve pending/ineligible assignment rules and explicit audited confirmation. It must not call structural draft definition save. Refresh returned revision/labels without resetting viewport. Read-only/unauthorized inspector still shows safe summary where provided, no enabled mutation button.

Acceptance: select role, page/search employees, select several, selected list/count stable, cancel leaves node unchanged, role-change confirmation, Apply updates draft; save/reload confirms actual IDs while UI shows names. Test no results, failed query, ineligible/retained, no user.read but valid workflow authority, insufficient scope, read-only, published replacement reason/conflict. Verify no visible Required role ID or Occupant IDs fields and no fabricated labels.

### E4. Policies and contextual help

Build tab becomes Policies after palette relocation. Keep History policy and Resubmission policy controls (two fixed options; use segmented control if labels fit comfortably, otherwise maintain Select with help). Use improved B4 question marks beside labels, not paragraphs:
- History policy: "Controls which committed revisions authorized participants can read for this Letter. Existing access rules still apply." Explain Participant revisions vs Full committed history per current specs (does not grant blanket access).
- Resubmission policy: "Determines whether an eligible resubmission uses the current or the source version of this workflow." Clarify source must remain operational/valid/open for resubmission; no automatic fallback.
Preserve exact PARTICIPANT_REVISIONS / FULL_COMMITTED_HISTORY and CURRENT / SOURCE enum values. Short contextual explanation; no invented behavior. Read-only published policy values visible but cannot edit. Update working definition and dirty state on choice; no immediate server writes.

Acceptance: hover/focus both question marks, no row movement/clipping; policy changes saved correctly with exact values and existing gate.

### E5. One Validate action; retain diagnostics

Remove Evaluate tab and Validate candidate button from right inspector. Top toolbar Validate is the single initiating action. POST /workflows/{workflowId}/validate with actual current definition, including independently applied checkpoint edits; use current workflow.validate permission. Show loading/error and actual valid status, diagnostic severity/code/explanation/references and workload estimates in centered Dialog or dedicated results overlay opened by toolbar Validate. Prefer the migrated Ant Design Modal/Dialog for bounded results, compact scrollable list; one close button, no duplicate validation controls. If useful, same toolbar opens last current result when appropriate, but clear label distinguishes run vs view; no stale valid impression. Diagnostic click closes/adjusts results view and focuses real referenced checkpoint/edge (scroll into view, highlight, select Configure). Resolve array refs as well as scalar refs where present. Keep error/warning distinction and severity colors; actual workload only. No simulated traversal, fabricated diagnostic or dummy progress. If definition changes while preview is in flight, cancel/ignore stale response by request identity/snapshot; invalidate results on modification/undo/redo. Preserve graph diagnostic highlights for current snapshot. Do not equate validation with save or publication.

Acceptance: Validate runs once; loading then actual diagnostic data; select diagnostic focuses correct graph element even if offscreen; error retry, empty valid result, workload display; edit after validation clears stale badges. No Evaluate tab or duplicate Validate candidate, no lost configuration. Published inspect/permission cases obey existing authority.

## F. Final consistency, verification and maintenance

### F1. Runtime verification is mandatory where possible

In addition to all existing A–E scenarios, complete a full active-route component consistency sweep using the section 0 mapping. Confirm the exact Ant Design version and matching lockfile; exercise clean installation/build, both themes, controlled form submission, search/clear, server paging, selected-value retention, notification stacking, upload/attachment behavior, keyboard navigation, modal focus/dismissal and portal stacking. Inspect auth/recovery pages and ordinary/system layouts as well as the designer. Confirm no remote runtime UI asset dependency and no unintended API calls or authorization changes. Report any deliberately retained standard custom controls and reasons, and any unverified migrations.

Use a disposable dev environment and existing documented setup/seed/smoke tooling; never reset an existing operational DB, use real user credentials from private files or weaken security for screenshots. Test authenticated Super User, ordinary active account, workflow manager with draft edit/validate/publish, staffing manager, insufficient authority and read-only published graph. Use server-created fixtures/authorized data for actual behaviors. No fake mock UI presented as verification. If unable to start authenticated server/browser, state exactly which scenarios remain unverified; still run available checks and add focused repeatable tests for pure state/geometry/navigation logic as appropriate. Avoid large new test dependencies unless existing harness truly cannot cover a critical behavior; use repo verification guidance.

Commands from client/package.json: npm run typecheck, npm run lint, npm run build (use npm ci if needed and permitted by local setup). Run relevant existing tests and backend integration/contract checks if an API/authorization change was necessary. Root python scripts/check-docs.py after documentation changes. A green TypeScript build is NOT sufficient for UI acceptance.

For each A–E acceptance scenario, capture pass/fail/not run and evidence. Inspect actual rendered pages at 1440x900 and 1280x720 or comparable desktop sizes, plus narrow width, both themes, with long realistic labels and dense checkbox lists. At least review Dashboard no-selection/selected/modal, Reason policies, Roles & Permissions, Account office-extension row, workflow designer with multiple edges/selected node, staffing modal, validation modal and unsaved-leave modal. Check focus/keyboard and reduced-motion, no extra page overflow or clipped popovers, consistent field/control heights, inspector scroll, sidebar collapse and modal focus restoration. Take screenshots if browser available and keep verification evidence appropriately, not screenshots with private data.

### F2. Definition of done (do not skip)

| Owner issue | Mandatory proof |
| --- | --- |
| Ant Design adoption | Pinned installed version and matching lockfile; standard UI migrated across active pages; both themes coherent; material custom exceptions justified; existing domain interactions preserved |
| Search reset | Empty input automatically unsearches, no second click, other filters remain |
| Long checkbox sets | Functional groups, readable labels, exact original grants |
| Breadcrumb | Shared compact route-aware navigation across authorized pages |
| Reason policy | Required/Optional/Off all visible as segments, existing save/reason semantics |
| Workflow selector | Navbar only, centered searchable modal, explicit selection, no silent changes |
| Policy help | Question marks with floating explanations |
| Connect style | Primary blue; connection list accurately reflects graph |
| Edge geometry | Orthogonal edges with meaningful labels/arrows |
| Canvas pan | Right-button drag, no node move |
| Rename/configure | Independent name editing, retained state and successful save |
| Existing connection | All outgoing destinations/signals visible after revisiting |
| Staffing | One configuration button, centered role/occupant chooser, no raw ID input |
| Evaluate duplication | One top Validate action, actual results still available |
| Save/data-loss | Explicit reliable save, dirty status, guard, conflict retention, no unwanted navigation/remount |
| Palette | Bottom-left icon strip, hover expands inline label, true drag/drop at correct position |
| Account layout | Office extension help beside label, aligned inputs, no explanatory line below |

### F3. Maintain project knowledge

After verifying, update client/docs/UI_GUIDELINES.md with enduring standards (search reset, grouping, fixed-choice controls, breadcrumb, centered record-selection modals, floating help, palette and workflow saving). Correct obsolete designer guidance referring to right-panel draggable building blocks. Update client architecture only for real structural changes; API/spec/verification docs only for legitimate contract changes. Update the existing UI development skill and its component guidance with the durable Ant Design-first standard, version policy, theme/provider location, preferred shared wrappers and justified custom exceptions. Document the exact adopted version and migration conventions in the client guide and architecture as applicable. Do not duplicate this plan or create a separate skill. Follow planning/README.md: retain acceptance evidence and remove/archive completed temporary plan only when implementation is actually complete; do not delete it early.

Final implementation report must name changed files/components, describe each owner requirement outcome, commands and actual results, browser scenarios verified/not verified, any backend changes and security rationale, and remaining material limitations. Don't claim visual acceptance based on compiling. No unrelated redesign, dependency churn or new business rules.

## Decisions and scope notes

- Owner-approved frontend direction: Ant Design is the primary standard component library throughout the active client, using the already-installed version pinned exactly. Keep the blue/neutral light and dark identity, existing layout and specialized OAS interactions. Replace standard UI broadly, without forcing library components where they would degrade required behavior. Existing A–F requirements remain in force.
- Local recovery with explicit audited server Save, rather than automatic server writes, is the chosen safe interpretation of autosave. Browser persistence is conditional on project security rules.
- A list represents existing connections because nodes can have multiple outgoing edges; creation selects remain separate.
- Build becomes Policies; Evaluate results move to a dedicated view without deleting real diagnostics.
- This is a source-reviewed guide, not runtime reproduction or implementation. The later searchable-select commit is accounted for. The user asked for a concrete implementation plan, so do not ask them to re-explain these already stated design decisions. Escalate only a genuine unresolved business/security decision that cannot be handled by current specifications.
