# Client architecture

React 19, TypeScript, Vite, Tailwind CSS, React Router, TanStack Query, Axios and Ant Design 6.7.2. App provides the Ant Design theme and feedback context using the existing theme preference. The browser presents server-authorized data; it is not an authority engine.

| Path | Responsibility |
| --- | --- |
| [src/app](../src/app/) | Authenticated routes, navigation and setup/recovery gates |
| [src/auth](../src/auth/), [src/api](../src/api/) | Authentication, token coordination, request/problem handling |
| [src/layouts](../src/layouts/) | Shared shell and workspace layout |
| [src/components](../src/components/) | UI primitives, dialogs, lists, filters, pagination, toast and query states |
| [src/features/current](../src/features/current/) | Current DAG integration: identity, system, workflow, Letter, workspace, profile and records pages; typed contracts and common query helpers |
| [src/styles](../src/styles/) | Theme and shared styling |

Start from [AuthenticatedApp.tsx](../src/app/AuthenticatedApp.tsx) and the mounted feature. Older tree/HR screens remain unmounted during the transition; do not use them as contract authority or restore the offline adapter. Reuse existing primitives and current contract/query helpers before extracting additional code.

## Integration rules

- Read the [frontend integration handover](../../server/docs/project/FRONTEND_HANDOVER.md) and relevant [API guide](../../server/docs/api/README.md) before changing a contract. Request shapes and capabilities are server-defined; do not fabricate missing fields or traces.
- Keep server state in TanStack Query, include actor, workflow and applied filters in query identity where relevant; invalidate affected data after mutations and avoid stale cross-account or cross-workflow data. Keep unsaved UI/presentation state local. The authenticated shell owns personal workflow selection, resolves it through authorized workspace pages, and shares it across workspace routes. An account-keyed browser-session entry remembers the last explicit choice across sign-out; it contains only a workflow ID and is revalidated before use. The data router enables the workflow editor leave guard. Unsaved workflow definitions and local positions may be kept in sessionStorage under actor, workflow and version identity for explicit recovery at the same server revision; sign-out and access denial clear the stored recovery. Reasons, credentials and Letter content are not stored there. Use the shared authenticated HTTP layer, CSRF and refresh coordination.
- Protected setup/forced credential change/reset recovery are separate from ordinary workspaces. UI gates are convenience only, not authorization. Respect 401/403/404, stale preconditions and policy changes; no automatic replay of human decisions or destructive actions.
- Use exact receipt detail URLs and visible revision context. Work Queue is the unified server collection; do not concatenate paginated categories or infer document links for metadata-only rows.
- Workflow designer uses [GraphCanvas.tsx](../src/features/current/GraphCanvas.tsx), [graphModel.ts](../src/features/current/graphModel.ts) and workflow pages. Canvas positions, edge endpoint sides, segment offsets, label anchors and zoom are presentation, not executable graph. GraphCanvas owns pointer/viewport gestures using a translated and scaled camera over signed world coordinates (no native scrolling); Designer owns committed structural and layout commands and bounded snapshot history. Server validation is authoritative; preview is diagnostics/workload, not a replay. Published definitions are immutable. Only version-scoped staffing replacement may change published assignments. Version detail supplies authorized workflow identity/counter and labels for actual assigned occupants, not general directory access. The editor compares definitions by semantic keyed/set content and handles a newer remote revision explicitly without overwriting dirty work. Personal layout is stored client-side under the actor/workflow/version key; schema 2 adds confirmed edge geometry and reads legacy position maps. Negative and positive finite node coordinates up to ±100000 are accepted; the viewport itself pans without content-size bounds. Unsaved geometry remains in the session recovery envelope. Layout changes do not modify definition/revision or send a server write. Layout persistence is not a server contract.

See [UI guidelines](UI_GUIDELINES.md) and [verification](../README.md#verification). The current alpha still needs real authenticated browser and visual acceptance; don't equate a build with behavioral verification.
