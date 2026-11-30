# Frontend implementation handover

**Status:** Discussion notes only; not authorization to start the frontend upgrade before backend acceptance. Do not treat the examples as a new API specification.

## Existing frontend (repository snapshot reviewed November 30)

The client is already a React 19 / TypeScript / Vite application using Tailwind CSS 4, React Router, TanStack React Query, Axios, Lucide React, TipTap and DOMPurify. No graph/canvas library was present in the inspected `client/package.json`. Recheck after backend work; dependency contents may change.

Useful existing implementation:
- `client/src/layouts/AppLayout.tsx` — shell, navbar, left navigation and persisted sidebar preference.
- `client/src/styles/index.css` and `components.css` — centralized light/dark tokens, panel/field/button/table styles and sizing.
- `client/src/components/` — DataTable, FilterBar, SearchInput, Pagination, useListFilters and existing UI primitives.
- `client/src/features/workflows/` — legacy TreeEditor, WorkflowTree, WorkflowDetailPage, API and types. The old parent-based tree and single-occupant assumptions do not support the new finalized DAG. Replace the outdated representation rather than patching it into a pseudo-graph; reuse useful UI conventions and API infrastructure.
- Earlier refinements in [frontend-refinements.md](../architecture-discussion/frontend-refinements.md) still matter, but use the new backend contracts instead of building temporary old-endpoint workarounds.

## Proposed package direction

| Package | Use / decision |
|---|---|
| `@xyflow/react` (React Flow) | Preferred graph canvas library; custom React nodes/edges, handles, selection, snap, pan/zoom and connection validation |
| `elkjs` | Preferred candidate for hierarchical layout and optional routed edges; test whether needed and feasible |
| `@dagrejs/dagre` | Simpler layout alternative; choose one layout engine only |
| Selected Radix UI primitives | Optional accessible floating UI (popover, dropdown, tooltip, context menu, etc.) where existing primitives are insufficient |
| `lucide-react`, TanStack React Query, existing Tailwind CSS | Retain and reuse |
| Playwright | Consider as development-only browser regression/visual verification support if not already available |

Official references: [React Flow](https://reactflow.dev/), [React Flow playground](https://play.reactflow.dev/), [ELK](https://eclipse.dev/elk/), [Radix Primitives](https://www.radix-ui.com/primitives).

These are choices proposed for the frontend implementation, not installed or verified in this handover. Verify current stable compatible versions, license terms, advisories and transitive dependencies; commit the lockfile for any additions. Reuse existing functionality before adding packages. Do not install a separate diagram engine, Konva, GSAP, general BPMN editor or a new broad state-management framework by default. Use a dedicated additional dependency only if a concrete requirement justifies it. Avoid unnecessary wrappers or abstractions.

## Shared component development

Refine the existing components before creating duplicates. Recommended groups:
- Layout: application shell, standard page, page header, section, split/full workspace, reusable aligned grids.
- Containers: Panel/Card, optional shared header/body/footer.
- Lists: DataList/DataTableView composed from DataTable, FilterBar, SearchInput, Pagination and list-state helpers.
- Forms: Input, Select, searchable single/multi-select, Checkbox, Switch, field validation.
- Floating UI: Tooltip, Popover, Dropdown, ContextMenu, Dialog.
- Feedback: compact Toast, Skeleton/loading, EmptyState, ErrorState, StatusIndicator.
- Workspaces: resizable/collapsible panel, toolbar, tabs.
- Workflow-specific: canvas, node palette, node/edge renderers, node/edge/workflow configuration, diagnostics, simulation controls.

Use domain-specific components within their feature folder. Separate graph domain data from presentation positions, local editor selection/history, simulation results and API adaptation. Keep server data in existing React Query infrastructure and editor UI state in suitably scoped React state/reducer; do not introduce a large global store without a demonstrated need. Use stable IDs and callbacks; group undo history by meaningful edits (e.g. drag completion, not each pointer event). Avoid a different general button/field/panel per feature and a single enormous editor component.

## Unified list experience

The owner wants a common reusable search/filter/pagination experience. Compose the existing components into a consistent DataList or DataTableView rather than a monolith that knows all domain filters. Page supplies supported columns, filters, sorting keys, query, row actions and permissions. Keep search visible; secondary filters in a compact popover with applied count and clear/reset behavior; avoid permanently consuming several rows with rarely used controls.

- One meaningful search input, consistent applied filter behavior, optional validated sort controls and stable pagination. Existing explicit Apply/Search is a useful starting point; choose a consistent policy and avoid firing a request per keystroke unless intentionally debounced.
- Use actual server-side search/sort/filter/page over the full authorized result set. Do not search, sort or filter just the current page and imply global behavior. Counts and projections must be authorization-safe. Do not fetch every page for ordinary lists or large selectors.
- Human-readable page numbers, record range/total, first/previous/next/last and direct page navigation when useful, page-size selection (e.g. 10/20/50/100 if supported), zero results, stale/out-of-range page recovery.
- Reset to first page when applied query/size changes; include all scope/search/filter/sort/page/size values in query keys. Keep previous data only for safe same-scope transitions, never show another workflow/user's previous authorized results.
- Accessible header sorting and labels, predictable keyboard controls, loading/error/empty states, consistent row action placement and long-text handling.

The dashboard should have the previously agreed unified Work Queue preview rather than separate Pending Reviews, Drafts and Outstanding Acknowledgements sections. Reuse the new server's unified queue, stable responsibility identity and meaningful work-kind/status distinctions. Distinguish personal acknowledgement from informational receipt and blocked/suspended responsibilities from completed work. Avoid inventing dashboard metrics from the illustrative UI examples.

## Integration after backend acceptance

Review final server DTOs/endpoints, authorization capabilities, workspace scope, state/version/concurrency preconditions, error and reason metadata, list contracts, graph configuration/staffing, validation and simulation capabilities before preparing detailed frontend tasks. Remove obsolete tree-only assumptions and old interim query workarounds. Do not infer eligibility from the role label or expose actions solely because a UI control exists. UI permissions improve usability; server authorization remains the security boundary.

Preserve agreed backend behavior: workflow identity not version in ordinary workspace selector; user tasks reference pinned definitions; creator-only Letter drafts; atomic reviewer edit+decision without Save Draft; distinct active correction, derived Letter and fresh resubmission; immutable finalized content; non-blocking acknowledgement; authorization-safe lineage/history/records; capability- and scope-aware administration; organization setup/profile and policy changes follow final contract.

Map authorized diagnostics and server errors to relevant UI surfaces. Respect stale human decision conflicts rather than auto-submitting a retried decision. Do not store confidential content in browser recovery by default or use raw untrusted HTML for node/diagnostic text; retain existing content sanitization and safe rendering conventions. Never place sensitive content in debug/visualization fixtures.

## Suggested future sequence

This is a proposed ordering for a later implementation plan, not a second active plan/status tracker.

1. Confirm backend acceptance and inspect the actual implementation/API contracts and changed client baseline.
2. Establish/refine design tokens, base layout variants, shared geometry and UI text/interaction standards.
3. Consolidate existing components, floating UI, list controls and page conventions. Verify representative rendered screens in both themes.
4. Implement workflow canvas and control panel with graph adapters, editing and read-only modes; implement real validation and supported simulation presentation.
5. Integrate remaining feature pages and operational flows with final APIs and authorization; prioritize the user's ordinary Work Queue and Letter workflows as well as admin operations.
6. Complete application-wide consistency, accessibility, performance and functional verification, including realistic long labels, graphs, overlays, keyboard interaction and both themes. Run existing typecheck/lint/build and appropriate frontend tests. Verify behavior against a real backend or contract-based test fixtures, not just attractive mock data.

The final task breakdown, exact package selection, layout metadata persistence, unsaved candidate recovery, editor actions, simulation/trace API and design token values remain open. Keep useful permanent design conventions after implementation; retire these temporary discussion documents when they no longer serve a purpose.
