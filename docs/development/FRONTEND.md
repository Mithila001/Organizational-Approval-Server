# Client architecture

The frontend is a desktop-first React application providing organization administration, a workflow designer and personal Letter workspaces. It uses React 19, TypeScript, Vite, Tailwind CSS, React Router, TanStack Query, Axios and Ant Design 6.7.2. App provides the Ant Design theme and feedback context using the existing theme preference. The browser presents server-authorized data; it is not an authority engine.

| Path | Responsibility |
| --- | --- |
| [src/app](../../client/src/app) | Authenticated routes, navigation and setup/recovery gates |
| [src/auth](../../client/src/auth), [src/api](../../client/src/api) | Authentication, token coordination, request/problem handling |
| [src/layouts](../../client/src/layouts) | Shared shell and workspace layout |
| [src/components](../../client/src/components) | UI primitives, dialogs, lists, filters, pagination, toast and query states |
| [src/features/current](../../client/src/features/current) | Current DAG integration: identity, system, workflow, Letter, workspace, profile and records pages; typed contracts and common query helpers |
| [src/styles](../../client/src/styles) | Theme and shared styling |

Start from [AuthenticatedApp.tsx](../../client/src/app/AuthenticatedApp.tsx) and the mounted feature. The current DAG screens own the active routes and contracts. Reuse existing primitives and current contract/query helpers before extracting additional code.

## Integration rules

Problem Details are normalized in the shared Axios boundary. Trust the HTTP status for recovery, validate optional issue and diagnostic extensions, and display only safe server details or controlled local messages. Mutations are never retried automatically. After stale or uncertain outcomes, refresh authoritative state and require deliberate review before another submission. Keep field issues beside visible, writable controls and summarize unmatched issues in the active form. Preserve user entries during refresh. A successful write followed by a failed refresh remains a successful write with unconfirmed current state.

- Read the [client API integration](../api/CLIENT_INTEGRATION.md) and relevant [API guide](../api/README.md) before changing a contract. Request shapes and capabilities are server-defined; do not fabricate missing fields or traces.
- Keep server state in TanStack Query, include actor, workflow and applied filters in query identity where relevant; invalidate affected data after mutations and avoid stale cross-account or cross-workflow data. Keep unsaved UI/presentation state local. The authenticated shell owns personal workflow selection, resolves it through authorized workspace pages, and shares it across workspace routes. An account-keyed browser-session entry remembers the last explicit choice across sign-out; it contains only a workflow ID and is revalidated before use. The data router enables the workflow editor leave guard. Unsaved workflow definitions and local positions may be kept in sessionStorage under actor, workflow and version identity for explicit recovery at the same server revision; sign-out and access denial clear the stored recovery. Reasons, credentials and Letter content are not stored there. Use the shared authenticated HTTP layer, CSRF and refresh coordination.
- Protected setup/forced credential change/reset recovery are separate from ordinary workspaces. UI gates are convenience only, not authorization. Respect 401/403/404, stale preconditions and policy changes; no automatic replay of human decisions or destructive actions.
- Use exact receipt detail URLs and visible revision context. Work Queue is the unified server collection; do not concatenate paginated categories or infer document links for metadata-only rows.
- Workflow designer uses [GraphCanvas.tsx](../../client/src/features/current/GraphCanvas.tsx), [graphModel.ts](../../client/src/features/current/graphModel.ts) and workflow pages. Canvas positions, edge endpoint sides, segment offsets, label anchors and zoom are presentation, not executable graph. GraphCanvas owns pointer/viewport gestures using a translated and scaled camera over signed world coordinates (no native scrolling); Designer owns committed structural and layout commands and bounded snapshot history. Server validation is authoritative; preview is diagnostics/workload, not a replay. Published definitions are immutable. Only version-scoped staffing replacement may change published assignments. Version detail supplies authorized workflow identity/counter and labels for actual assigned occupants, not general directory access. The editor compares definitions by semantic keyed/set content and handles a newer remote revision explicitly without overwriting dirty work. Personal layout is stored client-side under the actor/workflow/version key; schema 2 adds confirmed edge geometry and reads legacy position maps. Negative and positive finite node coordinates up to ±100000 are accepted; the viewport itself pans without content-size bounds. Unsaved geometry remains in the session recovery envelope. Layout changes do not modify definition/revision or send a server write. Layout persistence is not a server contract.

See [UI guidelines](UI_GUIDELINES.md), [verification](../verification/VERIFICATION.md#frontend-verification) and [sampled project acceptance evidence](../verification/ACCEPTANCE.md#earlier-evidence). The browser sample does not certify untested mutation, outage or media recovery paths. Do not equate a build with behavioral verification.

## Local development

Use the [installation guide](../GETTING_STARTED.md) to configure and start the frontend. Vite reads the root `.env.dev` for development and the selected `.env.prod` or `.env.demo` mode for builds. Plain `.env` and client environment files are ignored. `OAS_API_PROXY_TARGET` can override the local API proxy; never expose credentials through `VITE_` variables. The deployment bundle uses the relative API path.

The shared UI primitives, Ant Design theme and semantic palette are described in the [UI guidelines](UI_GUIDELINES.md) and [design system](../../DESIGN.md). Follow the [client verification commands](../verification/VERIFICATION.md#frontend-verification) for lint, build and targeted checks.
