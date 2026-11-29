# Organizational Approval — client

React + TypeScript + Vite, Tailwind CSS 4, React Router, Axios, TanStack Query, Lucide and TipTap.

## Local development

Use Node.js 22.12 or newer (an active LTS version is recommended).

```powershell
cd client
npm install
npm run dev
```

Open http://127.0.0.1:5173. Development opens the full application in mock mode by default, without login or backend requests. To use the real backend, set VITE_DEV_PREVIEW=false in .env.local and restart Vite. Start the Spring Boot server with the configured PostgreSQL database, JWT key pair and bootstrap account. Follow ../server/docs/api/AUTHENTICATION.md for setup. Set the server's OAS_ALLOWED_ORIGINS to http://127.0.0.1:5173 if the frontend origin is not already allowed. Web Locks require a secure context (loopback localhost qualifies). First sign-in with a temporary password requires changing the password and signing in again. A Super User can administer the organization, but is not a Letter participant.

The API defaults to /api/v1, proxied to http://127.0.0.1:8080 during development. Copy .env.example to .env.local to change the proxy target. Do not put credentials in VITE_* variables.

Mock mode uses the same real screens and routes, with a development-only Axios adapter and a fictional combined-access profile. All responses and supported edits are held in memory; reload resets them. Some complex operations (including occupant swaps and emergency termination) return an explicit preview-not-supported error. Sample attachment metadata is illustrative; locally uploaded files can be downloaded in the preview. This is not a business-rule simulator and never falls back to the network for an unsupported endpoint. The mock profile is not a real account. Production builds always require real authentication, regardless of VITE_DEV_PREVIEW.

```powershell
npm run typecheck
npm run lint
npm run build
```

The initial install generates package-lock.json; commit it after successful local checks. Installation, compilation and browser integration have not been verified in the authoring environment.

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

The existing backend accepts an opaque body string. The frontend uses a client format, oas-richtext-v1 followed by a newline and restricted HTML, to distinguish formatted content from existing plain-text bodies. DOMPurify allowlists only basic document tags and no attributes. Plain text is escaped; formatted content is sanitized before rendering and storage. Links, embedded images, scripts, inline styles and arbitrary HTML are not supported. Attachments are staged and scanned through authorized API routes, and downloaded through authenticated blob requests. The backend's body size limit includes the format marker and markup.

The server contract does not yet define this format or perform rich-text semantic validation. Review and formally document it before other clients, exports, previews or backend rendering rely on it. All consumers must treat body content as untrusted; never directly inject it as HTML.

## Scope and remaining verification

Administration, workflow configuration, Letter drafting/review, history, personal work, notifications, audit and settings have implementation code. Real runtime verification remains pending, including authentication/refresh, permissions, file scanning, workflow lifecycle and Letter decisions. The work queue only exposes Letter IDs, so the frontend resolves titles using authorized detail requests cached per Letter. Eligibility data lists submission memberships, not every reviewer-only membership. Scoped HR workflow operations can be limited by user/role discovery endpoints that require other administrative capabilities. The full individual-grant picker is Super User-only because the permission catalogue is not exposed to HR; scoped historical-reading toggles use their dedicated endpoints. Unsaved Letter content is not auto-saved; browser reload/close warns, but in-app route changes can discard edits; server-side permission checks remain intact. No backend changes were made by the frontend implementation.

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
