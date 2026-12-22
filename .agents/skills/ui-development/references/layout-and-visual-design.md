# Layout and visual design

## Working environment and geometry

- Treat repeated-use tools differently from marketing pages. Prefer a compact shell, predictable navigation, clear working area, and information density suited to the task. Avoid oversized hero sections, decorative dashboards, and card grids by default.
- Use available desktop width for tables, editors, and diagrams. Limit reading measures deliberately for long prose, not for every page. Keep headers and sidebars compact; make sidebars collapsible when reclaiming space helps. Preserve existing collapse preferences.
- Match page structures to the work: full-width lists, focused forms, split document workspaces, or canvas with controls. Keep a consistent base shell, page insets, gutters, and alignment across related pages.
- Treat side-by-side peers as shared rows: align top and bottom edges, header baselines, content insets, and compatible widths. Fix grid/flex parents with stretch and min-width constraints rather than arbitrary fixed heights. Keep actions aligned at the bottom where appropriate. Do not force equal heights for unrelated content or on stacked mobile layouts.
- Group by whitespace, dividers, and alignment before adding cards. Avoid nested panels, repeated headers, excessive padding, and unused space. Keep enough breathing room for scanning; compact does not mean cramped.
- Support narrow layouts, long labels, and overflow without clipping controls or forcing competing scroll regions. Use natural stacking or intentional horizontal scrolling for wide data and canvases.

## Hierarchy and type

- Give each page one clear title. Use subordinate headings only to distinguish meaningful groups. Align related controls and data rather than adding headings for every small block.
- Prefer readable, restrained typography with a small number of roles: page title, section heading, body, and secondary metadata. Avoid decorative all-caps labels and excessive font sizes. Keep numbers and dense lists easy to scan.
- Make primary actions visually distinguishable from secondary and destructive actions. Reserve emphasis for useful decisions, statuses, and content, not every panel.

## Color, surfaces and themes

- For OAS, follow the approved blue-led identity across both themes and the [UI guidelines](../../../../docs/development/UI_GUIDELINES.md). The [palette module](../../../../client/src/styles/palette.ts) is authoritative; use its semantic roles in CSS/Tailwind and Ant Design. Do not introduce a competing palette or hardcode component colors. Preserve the approved softer light and Graphite–Blue Slate dark palettes unless explicitly asked to redesign them.
- Make light mode comfortable through gently differentiated surfaces instead of pure white everywhere. Make dark mode comfortable through layered dark-to-mid tones instead of near-black everywhere. Build related themes through semantic tokens, not mechanical inversion.
- Keep shell navigation saturated blue with high-contrast light foregrounds, darkened selected/hover states, and a neutral working area. Use solid semantic status fills with readable labels and solid red destructive actions. Keep sign-out a calmer red routine session action with light text and a restrained boundary in both themes. Keep the deep dark-mode shell independent of the moderate blue filled primary action and lighter interactive foreground accent; verify navigation selection, hover, focus, and action states against their actual surfaces. Keep secondary controls and ordinary content neutral; soft colors may support alert surfaces. Do not change status semantics to fit a color.
- Separate functional regions using three cooperating cues: page-to-panel tonal separation, a thin outer boundary, and spacing. Use less prominent internal dividers, a subtle table-header surface and distinct essential control borders. Avoid heavy outlines, decorative stripes, shadows on ordinary panels, and nested card soup. Use shadows only when an elevated overlay needs them.
- Use shared spacing and radius tokens; generally 8px within related groups, 16px panel padding and gutters, 24px for larger separation, 8px panel and 6px control radius. Adjust for real density and content, not per-page taste. At a quick glance, regions, section headings and actions should be identifiable while content dominates.
- Maintain readable contrast in both themes: aim for WCAG AA (4.5:1 normal text, 3:1 large text and essential non-text indicators). Do not achieve subtlety by fading essential labels. Check hover, focus, selected, disabled, and destructive states against their actual backgrounds.
