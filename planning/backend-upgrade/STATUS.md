# Temporary backend-upgrade handoff

## Phase 04 ? IN PROGRESS, not complete

- Changed role coverage validation to inspect updated role state inside the transaction and reject/roll back coverage-breaking changes. `WorkflowDefinitionIT` contains a regression assertion; it has not been run.
- Added initial protected setup/readiness/finalization and reason-policy metadata/configuration services, controller mappings and `OrganizationSetupIT`. The new routes remain gated by `LiveAccountFilter`: setup readiness does not yet include the profile configuration, and these features require integration and security review before enabling. The tests have not been run.
- Added `server/docs/api/route-manifest.json` and migrated `server/scripts/verify_routes.py` away from historical planning files. The inventory includes gated and interim routes and must be reconciled as Phase 04 progresses. Added OpenAPI bearer annotations and security/typed-request checks; `server/scripts/test_verify_routes.py` has not been run. Backend CI path filters no longer depend on planning files.
- Java 25 `./server/mvnw.cmd -f ./server/pom.xml -B -ntp -DskipTests spotless:apply test-compile` passed. No runtime OpenAPI export or test suite was run. The sandboxed Maven attempt could not reach Maven Central; compilation succeeded with approved cache/network access.
- Subsequent work: added explicit credential-version checks to setup and policy services; applied current reason policy and transactional audit to acknowledgements and workflow draft changes; added initial scoped notification projections and associated test assertions. Notification and new setup/policy routes remain gated. `spotless:apply test-compile` passed after these changes; tests were not executed.
- Phase 04 remains incomplete: workspaces and queue, safe Letter collections, notification and audit projections, profiles/photos, complete setup and development initialization, factory reset/recovery, system overview, documentation, disposable OpenAPI tooling and required tests are outstanding. Complete and verify reason-policy integration and setup (including maintenance and credential-version revalidation), reconcile manifest, then remove gates. Continue Phase 04; do not begin Phase 05.

## Phase 03 handoff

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
