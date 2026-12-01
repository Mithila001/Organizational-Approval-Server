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

## Color and themes

- Preserve an existing palette and its semantic roles. For a new theme, use a coherent neutral/mid-tone base and a restrained accent; blue is a common preference, not a mandatory brand color.
- Make light mode comfortable through gently differentiated surfaces instead of pure white everywhere. Make dark mode comfortable through layered dark-to-mid tones instead of near-black everywhere. Build related themes through semantic tokens, not mechanical inversion.
- Differentiate meaningful statuses, categories, selection, and actions with consistent colors and text/icon cues. Avoid both excessive color and unnecessarily monochrome interfaces.
- Maintain readable contrast in both themes: aim for WCAG AA (4.5:1 normal text, 3:1 large text and essential non-text indicators). Do not achieve subtlety by fading essential labels. Check hover, focus, selected, disabled, and destructive states against their actual backgrounds.
