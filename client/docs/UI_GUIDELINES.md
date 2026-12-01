# UI guidelines

OAS is a compact desktop-first working environment used repeatedly by employees and administrators. These are enduring design goals, not claims that every feature below is already implemented.

## Layout and visual language

- Use the shared shell, consistent page padding, grid, card geometry, controls and table/list patterns. Keep sidebar collapsible; use available width with a compact header. Use standard pages for settings/forms, data-list pages for collections, split workspaces for Letter work, and full canvas for workflow design. Preserve navigation preferences when entering/exiting the designer.
- Light theme: comfortable mid-tone blue/neutral palette; avoid overly bright or dark surfaces. Support coherent dark theme through existing tokens. Use restrained hierarchy and consistent icon sizing. Keep text minimal, clear and task-oriented; avoid explanatory paragraphs beneath every control. Put help in contextual overlays when useful.
- Use Ant Design 6.7.2 as the primary library for standard controls, with the application theme provider in App. Migrate existing shared controls where their OAS behavior is still needed; retain specialized workspace and graph interactions. Reuse shared fields, dialogs, lists and feedback where they enforce OAS behavior. Align shared component geometry, disabled/focus states and spacing. Use accessible labels, keyboard controls and visible focus. Toasts are compact, stack vertically at top right, slide in/out subtly; do not rely on a toast alone for a critical error.
- Use popovers/dialogs for bounded selections/configuration, not as substitutes for complex workspace pages. Avoid competing scroll regions, unnecessary animation and repeated visual chrome; honor reduced-motion.

## Data and interaction

- Use compact route-aware breadcrumbs and a centered, explicitly committed personal workflow selector. Do not automatically choose the first workflow; retain selection independently of picker search. Group long permission lists by domain and present fixed reason modes as a single choice.
- Clearing a record-list search immediately clears the applied term and resets its page without clearing other filters; typing a nonempty term still requires Search or Enter. Use floating contextual help beside labels for optional explanations.
- Use a single searchable selection input when users need to find and choose an option; show matching choices beneath it and retain server-side pagination. One search input per list; useful server-supported filters/sorts only. Reset page on applied filter/size change, recover out-of-range pages after mutation, show item range/page size where useful. Do not sort a single server page as a global collection.
- Show real loading, empty, error, permission and unavailable states. Keep work type separate from availability; one unified Work Queue preview/list with readable kind tags, not three independent task dashboards.
- Only show actions/context supported by current server contract. Reason policy controls whether input is shown/required. Preserve unsaved user intent on recoverable errors; never auto-replay a decision. Use clear confirmation for destructive operations. Exact receipt links and metadata-only obligations follow server authorization.
- Prefer short familiar labels, progressive details, meaningful status indicators and a clear primary action; never use color alone to communicate errors or warnings.

## Workflow designer

- Use a full-width canvas with a collapsible right inspector for selection, policies and operational records. Place draggable checkpoint tools in a compact floating palette on the canvas, with a keyboard alternative. Show validation in a bounded results view. Keep zoom/fit and graph navigation accessible. Nodes are responsibilities; use the five current types. Preserve explicit routing/continuing choice; never infer an edge from proximity.
- Support smooth, practical pan/zoom and deliberate layout; horizontal-first automatic layout on request, not continuous rearrangement. Use subtle grid and clear connection handles; provide keyboard/non-drag alternatives to essential actions. Keep published graphs structurally read-only, editable drafts separate; position changes never change business execution. Save the working definition explicitly with the server revision and guard unsaved changes during navigation.
- Render real server validation diagnostics; distinguish errors (red) and warnings (amber) with labels and affected references. Functional edge animation is a design goal only when driven by actual diagnostic/trace data; current validation does not supply a traversal. Do not fabricate simulation progress. Local presentation positions are not durable shared routing.
- Specific tab sets, spacing values, diagram libraries, minimaps, undo/redo and shortcuts are design choices, not mandatory unimplemented features. Evaluate them only for a concrete need.

For visual changes check rendered representative pages in both themes, dense lists, dialogs, long labels, keyboard operation, loading/error and designer panel states. See [client architecture](ARCHITECTURE.md) and [client checks](../README.md#verification). Historical design detail: [owner-confirmed frontend discussion](https://github.com/Mithila001/Organizational-Approval-Server/blob/7246db2c3344b2687c8e3e09e23079e846ad75ca/docs/frontend-discussion/README.md).
