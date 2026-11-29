# Organizational Approval — client

React + TypeScript + Vite, Tailwind CSS 4, React Router, Axios, TanStack Query and Lucide.

## Local development

Use Node.js 22.12 or newer (an active LTS version is recommended). From the repository root:

```powershell
cd client
npm install
npm run dev
```

Open http://127.0.0.1:5173. Stage 01 does not require the backend to run. The dashboard, work queue filters, sample Letter detail, personal memberships, navigation, and light/dark theme use development-only fixtures. The other routes are intentionally marked as pending.

```powershell
npm run typecheck
npm run lint
npm run build
```

The initial install generates package-lock.json; commit that file after successful local checks. The dependency install/build could not be executed in the authoring environment.

## API integration

The default API base is /api/v1, with a development proxy to http://127.0.0.1:8080. For a different local backend, copy .env.example to .env.local and set OAS_API_PROXY_TARGET. Production hosting must route /api/v1 to the backend or configure VITE_API_BASE_URL for an authorized origin.

No requests are sent by the preview UI. No mock credentials or backend authorization bypass are present. Production builds intentionally do not mount the development preview. Authentication and authorized routes must be implemented before deployment. Follow ../server/docs/api/AUTHENTICATION.md, including in-memory access tokens, CSRF, credentialed refresh cookies, cross-tab refresh serialization, and forced password change.

## Design and implementation

- Full-width desktop workspace, 48px header, 210px collapsible sidebar (56px collapsed).
- Central semantic CSS variables and Tailwind color aliases in src/styles/index.css.
- Shared controls, table, dialog, page header and states in src/components.
- Feature pages under src/features; development fixtures and preview routes under src/dev.
- Do not add a UI Lab or Playwright at this stage.
- The backend remains the source of authorization and workflow truth. UI action visibility is not security enforcement.
- Rich-text storage/sanitization must be agreed with the backend before submitting rich text.

Stage 01 is the foundation only. Next: actual organization, user and access management pages; workflow configuration; Letter editor and review; real queues and acknowledgements; sign-in and integration.
