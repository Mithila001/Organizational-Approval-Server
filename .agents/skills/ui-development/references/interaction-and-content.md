# Interaction and content

## Copy subtraction

- Read all visible headings, subtitles, captions, button labels, and help text together. Remove repeated meaning, self-describing sections, and explanations of obvious controls. Prefer "Users" and "New user" over "User Management", "Manage users", and an introductory paragraph explaining the same page.
- Use consistent, familiar terms and concise action labels. Use recognizable icons for familiar actions; retain a visible label or accessible name when an icon would be ambiguous. Do not hide essential information in hover-only tooltips.
- Keep substantive content, unfamiliar concepts, constraints, errors, warnings, and decision consequences. Place optional field help or secondary details in contextual disclosures where appropriate.

## Efficient workflows

- Make common actions readily available, preserve useful context when navigating, and reduce unnecessary clicks and confirmations. Do not remove confirmations for consequential, destructive, or irreversible actions. Show the exact affected target and consequence before committing them.
- Use popovers for small selections, filtering, and short contextual controls; dialogs for bounded configuration or confirmation. Use full pages or split workspaces for complex edits and sustained work. Avoid nested modals and tiny dialogs containing large forms. Restore focus and preserve inputs when a recoverable error occurs.
- Use collapsible sections for genuinely secondary settings, not essential controls. Keep the primary action clear, and place related actions next to the affected content. Prefer in-context actions over navigation to a separate page when the operation is short and self-contained.
- Preserve filters, selection, and unsaved input when appropriate to the workflow. Never silently discard user work or replay a consequential command after a stale-version conflict. Avoid hiding failures behind success feedback.

## Lists and operational states

- Prefer one unified collection for records serving the same task, with clear kind/status tags and filters, rather than separate lists or dashboard cards that duplicate work. Preserve distinctions between different responsibilities, availability, and permissions.
- Use a single search control per list. A compact/collapsed search or expandable advanced filters can conserve space. Include useful filters and sorts supported by the data source, not generic controls with no purpose. Reset pagination when applied search/filter/page size changes; show useful ranges and recover invalid pages after deletion. Do not present client-side sorting of one server page as a global sort.
- Keep dense table columns readable, consistent, and relevant. Use contextual row actions rather than many buttons in every row. Provide empty, no-results, loading, error, unavailable, and permission states with a meaningful next action when available.
- Display real pending/disabled state during requests. Use concise inline errors for recoverable failures and durable messages for critical issues. Do not rely on color or a transient toast alone.
- Make keyboard navigation, visible focus, accessible labels, dialog focus behavior, and non-hover access part of normal UI work. Do not make decorative elements look clickable.
