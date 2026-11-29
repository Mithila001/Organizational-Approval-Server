# Organizational Approval — client

React + TypeScript + Vite, Tailwind CSS 4, React Router, Axios, TanStack Query, Lucide and TipTap.

## Local development

Use Node.js 22.12 or newer (an active LTS version is recommended).

```powershell
cd client
npm install
npm run dev
```

Open http://127.0.0.1:5173. Development uses the real API by default. Follow the [local development setup](../server/docs/project/DEVELOPMENT.md) to start PostgreSQL and Spring Boot and seed accounts. Web Locks require a secure context such as loopback localhost. First sign-in with a temporary password requires changing the password and signing in again.

The API defaults to /api/v1, proxied to http://127.0.0.1:8080 during development. Copy .env.example to .env.local to change the proxy target. Do not put credentials in VITE_* variables.

For the offline preview, set `$env:VITE_DEV_PREVIEW = 'true'` before starting Vite. Remove that variable before starting a real API session. Preview uses a fictional combined-access profile and an in-memory adapter. Reload resets the preview. Some operations, including occupant swaps and emergency termination, explicitly report that they are unavailable in preview. Production builds always use real authentication. Real API failures surface as errors.

```powershell
npm run typecheck
npm run lint
npm run build
```

## Architecture

- src/app: application routing and navigation.
- src/auth: in-memory access tokens, cookie/CSRF authentication, Web Locks coordination and route guards.
- src/api: Axios transport, Problem Details mapping, shared DTOs and TanStack Query configuration.
- src/components: shared forms, dialogs, tables, pagination and states.
- src/features: domain-specific API adapters and screens.
- src/styles: semantic theme tokens, layout and document typography.
- src/dev: isolated mock fixtures and terminal API adapter; shared application routes are used in both modes.
- Backend authorization is authoritative. Frontend capability gates and allowedActions are presentation hints.
- Mutations are not automatically retried. Version conflicts require an explicit reload/review.

## Rich text and media

Real Letters use plain-text bodies and React escapes content when rendering. The mock editor retains its `oas-richtext-v1` preview format and sanitizes HTML with DOMPurify. Bringing formatting into the real application requires owner approval for a contract amendment defining how to distinguish legacy plain text from formatted content, which tags and attributes are permitted, how validation and size limits apply, and how other consumers safely render and export the result. Attachments use authorized staging and authenticated blob downloads.

## Scope and remaining verification

The frontend resolves work-queue titles using cached authorized Letter detail requests. My Workflows uses the submission eligibility endpoint, which covers submission memberships. HR workflow staffing tools depend on the caller's existing user and role discovery permissions. The full individual-grant picker requires Super User access to the permission catalogue. Scoped historical-reading toggles use their dedicated routes. Save Letter edits before navigating within the app.

## UI conventions

- Use shared Button, ButtonLink, IconButton, Input, Select and StatusBadge from src/components/ui.tsx. Icon buttons have a fixed 34px control and 18px non-shrinking icon; never combine text-button padding with icon-button dimensions.
- Use PageHeader and Panel / PanelHeader / PanelBody / PanelFooter. Equal-height sibling panels use ui-panel-grid, flexible bodies and bottom-aligned action footers. Keep full-width list pages; use focused grids for detail workspaces.
- Use ui-filter-bar for list filters and the shared DataTable/Pagination. Theme tokens are centralized in styles/index.css and reusable primitive styles in styles/components.css.
- Motion is intentionally limited to short CSS transitions, page entrance and dialog entrance, respecting prefers-reduced-motion. No animation library is needed for these effects.

## Shared interactive components

- components/buttons.tsx: button, link and icon variants, including loading state. Existing ui.tsx imports remain supported.
- components/fields.tsx: Input, Select and Textarea with optional inline errors, help text and accessible expandable hints.
- components/SearchInput.tsx, FilterBar.tsx and useListFilters.ts: composable basic/advanced filters with explicit apply and reset. Advanced filters start collapsed and retain values until reset. Used in Users, Letters and Audit History.
- DataTable accepts optional pagination, column width/header classes and an accessible horizontally scrolling region.
- ToastViewport and toastStore provide compact action feedback independently of page rendering. Success/info messages last 3.8s, errors/warnings 6.5s; hover/focus pauses automatic dismissal. Eight recent toasts are retained at most. Mutations opt in with meta.successMessage; direct async operations use toast.success. Keep actionable errors inline, including inside native modal dialogs.
- Editor toolbar subscribes only to relevant state. Rich-text sanitization is performed before persistence and before HTML rendering; unsaved editor HTML stays local. The workflow tree indexes children rather than scanning all nodes for each node.
- Queries use a short cache lifetime and explicit invalidation. Automatic tab-focus refetch is disabled to avoid bursts; Letter detail refreshes on entry, and versioned mutations still require server preconditions. The queue currently needs individual authorized Letter detail calls because its API exposes IDs but no titles; a small title field in the queue API would remove this remaining overhead.
