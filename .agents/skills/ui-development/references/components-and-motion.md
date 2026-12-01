# Components and motion

## Reuse and visual consistency

- Prefer Ant Design for standard controls, dialogs, feedback and data presentation; preserve shared OAS wrappers where they enforce behavior. Use the App theme provider and the exact pinned version. Keep custom canvas, rich text and specialized workspace interactions when standard components do not fit.
- Inspect the existing shared buttons, inputs, selects, search controls, filters, tables, pagination, panels, dialogs, and notification system. Extend a suitable component before duplicating markup or styles. Compose smaller primitives into larger components when it improves actual reuse.
- Standardize control heights, padding, radii, icon sizes, gaps, focus and hover states, and semantic variants. Keep icon-only controls distinct from text-button geometry. Centralize shared spacing, typography, surface, border, and color tokens; do not scatter one-off hex values or override layers. For OAS, update [palette.ts](../../../../client/src/styles/palette.ts) for shared colors, map them to Ant Design ConfigProvider/component tokens and CSS variables, and use existing shared component styles for contextual variants. Keep panel borders, dividers and necessary control boundaries distinct; do not solve weak surface separation with heavy borders.
- Keep common page shells and repeated list/form patterns consistent, but allow task-specific layout where justified. Avoid a rigid universal page template or an abstraction for a single trivial use. Preserve moderately complex, explicit, maintainable code rather than clever one-liners.
- Use the project's existing framework, icon family, and styling approach. Add a component or dependency only when it solves a demonstrated UI problem better than existing primitives. Keep visual-state changes separate from domain actions and authorization.

## Motion and responsiveness

- Use moderate, short motion for transitions, selection, disclosure, and feedback. Motion should communicate a change or improve continuity; omit decorative motion that competes with work. Honor reduced-motion preferences and do not require animations to understand state.
- Prefer lightweight CSS transitions for simple states; animate transform/opacity rather than large layout changes when suitable. Avoid animating large application grids, expensive shadows, or unrelated parts of a dense workspace. Avoid unnecessary renders, repeated layout measurement, and per-frame work in unrelated components. Investigate perceptible lag rather than hiding it with more animation.
- Use existing animation tools where already adopted and appropriate. Introduce a dedicated animation library only for genuinely complex interaction or visualization work with a clear benefit.
- Keep toast notifications compact, top-right, vertically stackable, and consistent with the theme. Slide in from the right, remain readable briefly, and slide back out; respect reduced motion. Bound bursts, allow dismissal, and pause automatic dismissal while the user interacts where appropriate. Keep critical errors inline and avoid duplicate toasts for one event.
- Verify actual responsiveness, keyboard behavior, and long/overflow content. Use browser inspection or profiling where available; do not assert smoothness from code or a successful build alone.
