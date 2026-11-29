# Organizational Approval — client

React + TypeScript + Vite, Tailwind CSS 4, React Router, Axios, TanStack Query, Lucide and TipTap.

## Local development

Use Node.js 22.12 or newer (an active LTS version is recommended).

```powershell
cd client
npm install
npm run dev
```

Open http://127.0.0.1:5173. The application uses the real backend by default. Start the Spring Boot server with the configured PostgreSQL database, JWT key pair and bootstrap account. Follow ../server/docs/api/AUTHENTICATION.md for setup. Set the server's OAS_ALLOWED_ORIGINS to http://127.0.0.1:5173 if the frontend origin is not already allowed. Web Locks require a secure context (loopback localhost qualifies). First sign-in with a temporary password requires changing the password and signing in again. A Super User can administer the organization, but is not a Letter participant.

The API defaults to /api/v1, proxied to http://127.0.0.1:8080 during development. Copy .env.example to .env.local to change the proxy target. Do not put credentials in VITE_* variables.

For an isolated layout preview only, set VITE_DEV_PREVIEW=true in .env.local and restart Vite. It displays development fixtures; it does not authenticate, contact the backend or simulate successful mutations. Disable the flag for real application usage. Preview routes are excluded from production builds.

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
- src/dev: isolated development preview.
- Backend authorization is authoritative. Frontend capability gates and allowedActions are presentation hints.
- Mutations are not automatically retried. Version conflicts require an explicit reload/review.

## Rich text and media

The existing backend accepts an opaque body string. The frontend uses a client format, oas-richtext-v1 followed by a newline and restricted HTML, to distinguish formatted content from existing plain-text bodies. DOMPurify allowlists only basic document tags and no attributes. Plain text is escaped; formatted content is sanitized before rendering and storage. Links, embedded images, scripts, inline styles and arbitrary HTML are not supported. Attachments are staged and scanned through authorized API routes, and downloaded through authenticated blob requests. The backend's body size limit includes the format marker and markup.

The server contract does not yet define this format or perform rich-text semantic validation. Review and formally document it before other clients, exports, previews or backend rendering rely on it. All consumers must treat body content as untrusted; never directly inject it as HTML.

## Scope and remaining verification

Administration, workflow configuration, Letter drafting/review, history, personal work, notifications, audit and settings have implementation code. Real runtime verification remains pending, including authentication/refresh, permissions, file scanning, workflow lifecycle and Letter decisions. The work queue only exposes Letter IDs, so the frontend resolves titles using authorized detail requests cached per Letter. Eligibility data lists submission memberships, not every reviewer-only membership. Scoped HR workflow operations can be limited by user/role discovery endpoints that require other administrative capabilities. The full individual-grant picker is Super User-only because the permission catalogue is not exposed to HR; scoped historical-reading toggles use their dedicated endpoints. Unsaved Letter content is not auto-saved; browser reload/close warns, but in-app route changes can discard edits; server-side permission checks remain intact. No backend changes were made by the frontend implementation.
