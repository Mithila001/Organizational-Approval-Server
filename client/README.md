# Organizational Approval — client

React 19, TypeScript, Vite, Tailwind CSS 4, TanStack React Query, Axios, Ant Design 6.7.2 and Lucide. The client presents configured workflow graphs, organization administration and personal workspaces. The server owns authorization and domain rules. See the [root README](../README.md) for the project overview.

## Run locally

Follow [installation and configuration](../docs/GETTING_STARTED.md) to prepare the local database and backend. From the repository root:

```powershell
.\scripts\start-frontend.ps1
```

Vite reads exactly one root mode file: .env.dev for npm run dev, .env.prod for npm run build, or .env.demo with npm run build -- --mode demo. The default API base is /api/v1 for a CI build without a mode file. Plain .env and client environment files are ignored. The optional OAS_API_PROXY_TARGET overrides the default local API address; OAS_API_PORT and OAS_FRONTEND_PORT configure the local ports. No client environment file is needed. Never expose credentials through VITE_ variables.

The protected Super User has no ordinary Letter workspace. It configures the organization and roles, provisions ordinary accounts, and inspects protected system operations. Use a scoped ordinary workflow manager to create and publish a DAG. The old offline preview adapter is intentionally disabled because its tree/HR contracts do not match the new server.

## Verification

From the client directory, install the locked dependencies if needed with `npm ci`, then run:

```powershell
npm run lint
npm run build
```

The build already runs `tsc -b`, so a separate `npm run typecheck` is useful for a focused type-only check, not necessary before a full build. Pull-request CI runs lint, the build, and the graph-route and canvas-model checks below. Use the other checks locally when their behavior changes or during focused release acceptance.

With Node 22.12 or later, from the repository root run the standalone regression checks:

```powershell
node --experimental-strip-types client/scripts/check-graph-routes.mjs
node --experimental-strip-types client/scripts/check-workflow-recovery.mjs
node --experimental-strip-types client/scripts/check-workflow-revision.mjs
node --experimental-strip-types client/scripts/check-diagnostic-targets.mjs
node --experimental-strip-types client/scripts/check-canvas-model.mjs
node --experimental-strip-types client/scripts/check-role-key.mjs
node --experimental-strip-types client/scripts/check-profile-field-key.mjs
```

The separate `client/scripts/check-staffing-model.mjs` remains a targeted local check, not part of the routine pull-request gate. A previously recorded standalone run failed because the staffing model imports `../../api/client` without an extension under native Node TypeScript loading. The runtime import still exists; its API module also expects Vite's `import.meta.env`. Recheck and resolve the test invocation before release; removing it from routine CI does not fix the harness or establish that staffing passed. See [release finalization](../planning/release-finalization/PLAN.md#2-focused-functional-and-visual-acceptance).

The current routes are in src/app/AuthenticatedApp.tsx. Current contract adapters and screens are in src/features/current; older tree/HR features remain unmounted during the transition. Shared UI, theme, authentication and secure token coordination are retained. See [API integration](docs/API_INTEGRATION.md) and [API reference](../server/docs/api/README.md).

## Current behavior and boundaries

- Workspaces use stable workflow IDs and the server's unified paged responsibilities. Received Letters open in their exact delivery context. Acknowledgements are independent of notification read state.
- Draft saves and review decisions use expected versions/task and revision IDs. Review changes are sent only as part of a decision. Letter detail exposes current task editability, which the UI checks alongside server authorization. Real Letter bodies remain plain text per the existing API contract.
- The DAG canvas uses SVG and React/CSS, with local node positions, zoom, auto-layout, node/edge configuration and server validation. Validation returns diagnostics and workload, not an execution trace; no simulated traversal is fabricated. Layout changes are presentation only and are not persisted to the backend.
- Role/occupant choices depend on the caller's discovery permissions. Some administrative configuration routes expose only replacement writes; the UI requires an explicit replacement confirmation rather than presenting an invented current configuration. Numeric profile edits are bounded to browser-safe precision.
- All real resource requests remain authorized by the server; mutations are not automatically replayed. Factory reset uses server preparation and exact confirmation. Never use it merely to test a working development organization.
- Problem Details use the shared API parser and safe field feedback. After stale or uncertain mutations, review refreshed server state before deliberate resubmission. Keep invalid workflow previews and technical validation failures distinct.

Visual review and real authenticated end-to-end acceptance remain necessary before treating the alpha as complete.

For implementation conventions see [client architecture](docs/ARCHITECTURE.md) and [UI guidelines](docs/UI_GUIDELINES.md).
