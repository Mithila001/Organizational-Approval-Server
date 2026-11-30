# Temporary backend-upgrade handoff

## Current state

- Phase 03 **COMPLETE** on the local working tree. Phase 04 is the next authorized phase after a separate owner instruction.
- V5 is `V5__workflow_graph_and_letter_engine.sql`. V1–V4 remain unchanged. Existing legacy workflow data is retained and non-admitting. Old operational instances require explicit reconfiguration and a supported data-handling decision before use with the new engine.
- Published definitions use bounded DAG validation, explicit primary routes, per-version staffing and prospective coverage checks. Draft saves and publication use optimistic versions and current authority. Workflow identity and version suspension, admission, source admission, retirement and protected termination are implemented.
- Letter drafts are workflow-bound. Submission creates a pinned instance and group. Task actions atomically commit revisions, actions, independent derived Letters, dispatches and audit. END finalizes the original Letter independently of pending delivery and siblings. Durable delivery retries, per-recipient grants, personal acknowledgements and revision-specific reads/uploads are implemented. Disabled scanning rejects uploads with `SCANNER_UNAVAILABLE`.
- Workflow, Letter, media and personal delivery routes are enabled. Workspace/list projections, general notification and audit routes remain gated for Phase 04. The legacy tree, leaf, root-decision and global acknowledgement HTTP routes have been retired. Legacy service code remains available to historical integration fixtures and is not exposed through these routes.
- DTO and route names are documented in `server/docs/api/README.md`, `LETTERS.md` and `ADMINISTRATION.md`. The checked-in `server/docs/api/openapi.json` still represents the earlier API. Regenerate it from the running server during the later API acceptance work.

## Verification

- Java 25. Final `spotless:apply test-compile` passed. Log: `runtime/backend-upgrade-checks/phase-03-final-compile.log`.
- Isolated PostgreSQL/Testcontainers runs passed for `SchemaIT,WorkflowDefinitionIT,WorkflowRuntimeIT`, and targeted reruns of `IdentityAdministrationIT,IdentityAuthorizationIT,WorkflowDefinitionIT,WorkflowRuntimeIT`. V5 was applied only to temporary test databases. Logs: `phase-03-postgres.log`, `phase-03-coverage-final.log`, `phase-03-identity-final.log`, `phase-03-admission.log`, `phase-03-runtime-final.log`.
- `WorkflowGraphTest,WorkflowEligibilityTest,ArchitectureTest,GraphLetterRoutesTest` and `LetterMediaIT` passed in focused runs. The runtime fixture combines delivery, access, administration and concurrency coverage. Logs: `phase-03-media.log`, `phase-03-rules-final.log`, `phase-03-graph-final.log`, `phase-03-routes.log`.
- Full Maven verification, broad API/schema acceptance and real scanner integration remain for Phase 05. No user database was migrated and no real scanner was started.

## Carry forward

- Use `LetterAccessPolicy` for Phase 04 lists, search, counts and previews. Do not reuse the old Letter list projection.
- Existing organization data may include incompatible legacy workflows and Letters. No automatic tree-to-DAG or active-instance conversion is provided. Use a separately verified disposable development database for isolated initialization, or decide a supported migration for retained data.
