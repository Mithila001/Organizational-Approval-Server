# Application design direction

**Status:** Temporary discussion record. Owner-confirmed principles are distinguished from suggested defaults. Final visual decisions require rendered review.

## Product and users

Design for an employee or administrator who uses the application daily. A trained user should be able to scan the screen, identify controls and perform repeated work efficiently without rereading introductory instructions. Keep the interface pleasant without treating it as entertainment, and functional without making it look dated.

The owner explicitly wants consistent geometry across the application, recognizable region boundaries, compact spacing, a coherent blue-based color identity, useful overlays and a minimum of repetitive explanatory copy.

## Shared layout foundation

Retain one application shell for authorized pages. Standardize the following levels rather than inventing a separate composition for every feature:

| Level | Convention |
|---|---|
| Application shell | Global navbar, collapsible left navigation, main content area |
| Page | Consistent page heading/action alignment, content width, page padding and vertical spacing |
| Section | Aligned header, content and optional footer/action area |
| Component | Shared control sizes, text hierarchy, internal padding, border radius, focus and feedback |

Provide a small set of page variants through composition of shared layout primitives:

- Standard page: settings, administration, organization configuration and ordinary forms.
- Data-list page: employees, Letters, Work Queue and workflow lists. Shared search/filter/sort/table/pagination region.
- Split workspace: Letter reading/review, detail and other master/detail work; balance document space with relevant properties/actions.
- Full workspace: workflow designer uses available height/width with minimal outer padding and its own toolbar and right panel. Temporarily collapse normal left navigation when appropriate; restore previous preference on exit. Avoid competing vertical scroll containers.

Page variants may differ where the task demands it; they should not look like different products. Keep layout stable during asynchronous loading. Use responsive CSS grid/flex; main and scrollable children need appropriate min-width/min-height. Desktop first, but provide usable narrow-screen behavior rather than relying on arbitrary fixed dimensions.

### Panels and cards

For equivalent cards in one row, align top/bottom boundaries, heading and body insets, header height and action alignment. Stretch peers using grid/flex rather than independent hard-coded heights. Allow natural height for unrelated sections and stacked layouts. A panel does not need a decorative heading, nested card, shadow or footer if none is useful.

Use surface contrast, shared edges, spacing and typography to group information; avoid card soup. A table, toolbar or settings section can be a single coherent surface. Do not introduce redundant summary counters or widgets unless the underlying product requires them.

## Theme direction

Light mode need not mean everything is pale. Use confident mid-tone blues for meaningful navigation emphasis, active sections and primary actions; use white or neutral/pale blue-grey surfaces for content. Dark mode has a related blue identity, layered dark slate/blue-grey surfaces and readable accents, not a mechanical inversion or all-black treatment.

Visual hierarchy should be immediately recognizable: navigation, main workspace, section boundaries, controls, data and primary actions are distinguishable at a glance. Do not color all surfaces indiscriminately or rely only on thin low-contrast borders.

Build on the centralized CSS variables in `client/src/styles/index.css` and existing component styles. Introduce semantic tokens only when necessary; do not hardcode separate colors in feature components. Ensure readable foreground colors for each surface, including mid-tone blue navigation and selected controls.

Illustrative candidate values (not a fixed palette):

| Role | Light | Dark |
|---|---|---|
| Navigation emphasis | #2C619B | #2C4D70 |
| Sidebar | #DCE5EF | #202C3C |
| Page background | #EDF2F7 | #192331 |
| Main surface | #FDFEFE | #243142 |
| Primary | #3675B6 | #82ACDF |
| Text | #24364C | #E2E8F0 |
| Border | #CED9E6 | #3D4E62 |
| Soft selection | #DCEAFB | #30445F |

Choose actual pairings based on contrast and rendered review; for example, a blue action needs a suitable on-primary text color. Distinguish navigation/selection colors from semantic status colors. Use green for success, amber/yellow for warning, red for errors/blocking/destructive operations, teal for informational/delivery distinctions where useful, and neutral tones for inactive/secondary elements. Preserve text or recognizable icons alongside semantic color. Target WCAG AA contrast, including focus indicators, essential non-text controls and readable small text.

### Density defaults (recommendations, not rigid sizes)

| Element | Default/range |
|---|---|
| Global header | 48–52 px |
| Sidebar expanded / collapsed | 210–220 / 56 px |
| Workflow right panel | 340–380 px initially, user-resizable |
| Page padding | 16–20 px |
| Section gap | 16 px |
| Panel body padding | 12–16 px |
| Control height | 36 px; compact 30 px where appropriate |
| Table rows | 40–44 px, allow content to wrap |
| Normal text / secondary text | 14 px / 12–13 px |
| Page heading | 20–22 px |
| Control/panel radius | 4–8 px |

Reuse existing spacing and typography tokens. Letter content needs its own comfortable reading/editing width and typography rather than being compressed to table density.

## Contextual and floating UI

Owner-confirmed: use compact pop-up UI for small selections, configuration forms, lists and inputs so users can retain focus on the content behind them. Prefer the least disruptive surface that suits the task.

| Surface | Suitable use |
|---|---|
| Tooltip | Brief icon label, optional field help |
| Dropdown/menu | Simple selection or action list |
| Popover | Searchable role/occupant selection, multi-select, advanced filters, small connection/configuration form |
| Context menu | Object-specific actions, e.g. configure/duplicate/add connected node/focus/delete |
| Side panel | Persistent, medium or advanced configuration and related data |
| Dialog | Consequential confirmations or contained complex forms |
| Dedicated workspace/page | Sustained work requiring substantial space |
| Toast | Brief, non-blocking feedback; actionable errors remain available inline |

Provide a clear Apply/Cancel boundary for multi-field popovers where an explicit commit is appropriate. Single selections can apply directly when unambiguous. Keep the trigger's current value or selection count visible. Use collision-aware positioning, appropriate scroll bounds, keyboard navigation, Escape dismissal and focus restoration; do not clip overlays inside scrollable panels/canvas. No arbitrary auto-save for business writes. Preserve unsaved input or confirm discard when necessary. Use accessible primitives, not a different bespoke overlay per feature. A small popover is not an appropriate substitute for important impact review.

Retain the compact stacked top-right toast convention with short entry/exit animation. Do not use disappearing toasts as the only place to communicate an error that requires corrective action.

## UI copy: design for the hundredth use

Owner-confirmed: avoid permanent explanatory content written as though every visit were the user's first. Users are employees who may receive training and use the system daily. Their competence should be respected.

Use one meaningful page title, direct verbs, consistent business terms and short controls. Remove duplicate headings, redundant subtitles, category eyebrows, unnecessary search instructions and text that merely narrates a recognizable control. Do not replace removed paragraphs with more badges or captions. Prefer familiar icons for conventional compact actions, with accessible names and tooltips; do not use icon-only controls for unfamiliar or consequential business actions.

| Avoid | Prefer |
|---|---|
| Employee Management / Employee Directory plus a repeated description | Employees |
| Manage Workflow Configuration | Workflows |
| Add a new employee to the organization | New employee |
| Save your current changes | Save |
| Run workflow validation | Validate |
| Start workflow simulation | Simulate |
| Enter employee name to search for employees | Search employees |
| View detailed information | Details |
| No employees are currently available to display | No employees found |

Use labels for Submit, Verify, Approve, Reject, Publish and other business actions whose meaning must be clear. Use conventional icons for undo, redo, search, expand, refresh, close, settings and similar actions where recognizable. A tooltip should be optional help, not the sole place for an essential warning or required instruction.

Before accepting each screen, recursively review every heading, description, field label, helper, placeholder, button, badge and tooltip. Ask whether the text adds unique information, changes a decision, remains useful after repeated use, or is already communicated by context/visuals. Delete unnecessary text completely. Retain decision-critical validation, limitations, consequences, accessibility labels and genuinely helpful unfamiliar configuration guidance. Optional detailed help belongs in contextual disclosure or documentation.

## Repeat-use interaction and accessibility

Keep common actions direct, less frequent actions in contextual menus, advanced configuration progressively disclosed, and errors visible at their relevant field/element. Preserve appropriate UI-only preferences such as sidebar width, theme and filter settings within the correct user/workspace scope. Avoid retaining confidential Letter data without a deliberately authorized design.

Use clear hover, focus, selected, disabled, loading, empty and failure states; avoid treating noninteractive rows as clickable. Favor keyboard tab order and relevant shortcuts. Confirm irreversible or high-impact operations, not every harmless reversible action. Keep interface motion short and purposeful, avoid unnecessary page transitions and respect reduced motion.

## Visual acceptance

Review actual rendered pages in light and dark themes, including realistic data, long names, narrow space, empty and loading states, blocked tasks, error states and keyboard interaction. Confirm shared edges, peer card heights, consistent control sizes, concise text, clear regions and comfortable contrast. Check that common actions remain easy to reach and overlays do not steal the main workspace. Measure/observe responsiveness of typing, scrolling, canvas dragging and menu interaction. Passing typecheck/build alone is not a visual acceptance test.
