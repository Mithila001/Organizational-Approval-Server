# UI guidelines

OAS is a compact desktop-first working environment used repeatedly by employees and administrators. These are enduring design goals, not claims that every feature below is already implemented.

## Layout and visual language

- Use the shared shell, consistent page padding, grid, card geometry, controls and table/list patterns. Keep sidebar collapsible; use available width with a compact header. Use standard pages for settings/forms, data-list pages for collections, split workspaces for Letter work, and full canvas for workflow design. Preserve navigation preferences when entering/exiting the designer.
- Light theme: comfortable mid-tone blue/neutral palette; avoid overly bright or dark surfaces. Support coherent dark theme through existing tokens. Use restrained hierarchy and consistent icon sizing. Keep text minimal, clear and task-oriented; avoid explanatory paragraphs beneath every control. Put help in contextual overlays when useful.
- Reuse DataTable, FilterBar, SearchInput, Pagination, Dialog, shared buttons/fields and toast store/viewport. Align shared component geometry, disabled/focus states and spacing. Use accessible labels, keyboard controls and visible focus. Toasts are compact, stack vertically at top right, slide in/out subtly; do not rely on a toast alone for a critical error.
- Use popovers/dialogs for bounded selections/configuration, not as substitutes for complex workspace pages. Avoid competing scroll regions, unnecessary animation and repeated visual chrome; honor reduced-motion.

## Data and interaction

- Use a single searchable selection input when users need to find and choose an option; show matching choices beneath it and retain server-side pagination. One search input per list; useful server-supported filters/sorts only. Reset page on applied filter/size change, recover out-of-range pages after mutation, show item range/page size where useful. Do not sort a single server page as a global collection.
- Show real loading, empty, error, permission and unavailable states. Keep work type separate from availability; one unified Work Queue preview/list with readable kind tags, not three independent task dashboards.
- Only show actions/context supported by current server contract. Reason policy controls whether input is shown/required. Preserve unsaved user intent on recoverable errors; never auto-replay a decision. Use clear confirmation for destructive operations. Exact receipt links and metadata-only obligations follow server authorization.
- Prefer short familiar labels, progressive details, meaningful status indicators and a clear primary action; never use color alone to communicate errors or warnings.

## Workflow designer

- Full-width canvas with a substantial collapsible right control panel for draggable building blocks, selection/configuration, diagnostics and operational records. Keep zoom/fit and graph navigation accessible. Nodes are responsibilities; use the five current types. Preserve explicit routing/continuing choice; never infer an edge from proximity.
- Support smooth, practical pan/zoom and deliberate layout; horizontal-first automatic layout on request, not continuous rearrangement. Use subtle grid and clear connection handles; provide keyboard/non-drag alternatives to essential actions. Keep published graphs structurally read-only, editable drafts separate; position changes never change business execution.
- Render real server validation diagnostics; distinguish errors (red) and warnings (amber) with labels and affected references. Functional edge animation is a design goal only when driven by actual diagnostic/trace data; current validation does not supply a traversal. Do not fabricate simulation progress. Local presentation positions are not durable shared routing.
- Specific tab sets, spacing values, diagram libraries, minimaps, undo/redo and shortcuts are design choices, not mandatory unimplemented features. Evaluate them only for a concrete need.

For visual changes check rendered representative pages in both themes, dense lists, dialogs, long labels, keyboard operation, loading/error and designer panel states. See [client architecture](ARCHITECTURE.md) and [client checks](../README.md#verification). Historical design detail: [owner-confirmed frontend discussion](https://github.com/Mithila001/Organizational-Approval-Server/blob/7246db2c3344b2687c8e3e09e23079e846ad75ca/docs/frontend-discussion/README.md).
