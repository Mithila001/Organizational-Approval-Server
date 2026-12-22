# Organizational Approval — client

React 19, TypeScript, Vite, Tailwind CSS 4, TanStack React Query, Axios, Ant Design 6.7.2 and Lucide. The client presents configured workflow graphs, organization administration and personal workspaces. The server owns authorization and domain rules. See the [root README](../README.md) for the project overview.

## Run locally

Follow [installation and configuration](../docs/GETTING_STARTED.md) to prepare the local database and backend. From the repository root:

```powershell
python oas.py start --env dev --service frontend
```

Vite reads exactly one root mode file: .env.dev for npm run dev, .env.prod for npm run build, or .env.demo with npm run build -- --mode demo. The default API base is /api/v1 for a CI build without a mode file. Plain .env and client environment files are ignored. The optional OAS_API_PROXY_TARGET overrides the default local API address; OAS_API_PORT and OAS_FRONTEND_PORT configure the local ports. No client environment file is needed. Never expose credentials through VITE_ variables.

The protected Super User has no ordinary Letter workspace. It configures the organization and roles, provisions ordinary accounts, and inspects protected system operations. Use a scoped ordinary workflow manager to create and publish a DAG.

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

For architecture, current behavior and implementation conventions see [frontend development](../docs/development/FRONTEND.md), [API integration](../docs/api/CLIENT_INTEGRATION.md) and [UI guidelines](../docs/development/UI_GUIDELINES.md). Visual review and authenticated end-to-end acceptance remain necessary; a build alone does not establish behavioral acceptance.
