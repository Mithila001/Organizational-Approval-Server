# Backend error management completion

Implementation handoff for the supplied backend error-management plan. Reviewed baseline `45d5b564c59c4a6701efe08f7a709f724840f728`, branch `feature-a`. The owner authorized Phase 2 on 2026-12-06. Phase 2 backend acceptance passed for the current working tree, based on `d2c10ba4a2f41a5048f60d08c624e5328ab01795`, with the correction described below. Frontend work remains out of scope and no frontend files were changed.

## Phase 1 status

Phase 1 implementation is **complete**. E01-E09 source/documentation changes and the runtime OpenAPI export are complete.

- `ContractProblem` carries an immutable `ErrorDefinition` with stable code, HTTP status, classification, and safe detail. Its raw status/code/detail constructor has been removed. `InvalidInput` and `ForbiddenOperation` now require typed definitions; all backend call sites were migrated from message-only construction. Generic authorization denials still deliberately serialize as `FORBIDDEN` / `Access denied.`.
- Additional typed definitions now cover selected account lifecycle, profile, identity configuration, setup, reason policy, workflow execution/definition/staffing, notification, reset, and common privacy-preserving errors.
- Message-only invalid-input callers now select reusable identity, workflow, Letter, profile, multipart, and common definitions. Delegation target/permission/effect and scope cases retain typed field issues. Unclassified `EmptyResultDataAccessException` is a sanitized 500; explicit selected-resource and missing-identity cases retain 404 behavior.
- Known username, unit, role-key, and profile-field-key unique conflicts translate at their owning writes to distinct safe 409 codes and field issues. Generic integrity handling no longer guesses from controller or method names.
- Profile field-definition validation returns issues for its current rules. Missing required writable profile fields report `REQUIRED` at `profileValues.<UUID>` while retaining legacy `fieldIds`.
- Workflow diagnostics use workflow-owned definitions with specific titles. Checkpoint key/size and edge failure categories are more precise; duplicate checkpoint-key diagnostics target both submitted fields. Selected settings, actions, edges, routes, and cycle targets have more precise references. Cycle targets identify ordered actual DFS cycle members. The legacy internal references map remains the bridge to serialized typed targets.
- Live-account checks validate the JWT subject UUID and integral credential-version claim before database lookup. The shared numeric validator accepts normal integral JWT numeric representations consistently between token validation and the live-account filter.
- Problem responses carry a server UUID consistently in the body, header, and occurrence URN. The request filter reuses it across error dispatch. The Problem DTO documents existing optional extensions.
- The HTTP boundary now checks optional extension names and value shapes before serialization. A focused test rejects malformed mode, version, and field extension values.
- Delegation inputs use reusable safe definitions and typed issues. The Windows OpenAPI helper omits Unix-only socket settings and uses a project-local temporary directory.
- Workflow dispatch SQLSTATE traversal is bounded to eight causes. `SafeFailureSummary` now shares bounded cause/stack formatting across MVC, notification, dispatch, and reset failure logs without logging exception messages. Media cleanup retry logs include SQLSTATE. Retry, cleanup, and transaction behavior are unchanged.
- Foundation guidance describes the definition convention and focused tests. API docs record duplicate codes and optional profile issue paths for a later client task. Spotless formatting has been applied to Java files touched for Phase 1.

The legacy workflow references map remains as a private, ignored compatibility bridge to the existing serialized typed targets and first-error extensions; replacing it would expand this corrective pass without changing the wire contract. The API documentation and generated runtime export reflect the current public shape. An earlier native PostgreSQL helper process tree remains OS-protected after its timeout, but no listener remains on port 56363. The Docker-backed helper succeeded with its own disposable container, which was removed; existing owner containers remained running. No frontend files were changed.

## Contract handoff

Known uniqueness conflicts may return `DUPLICATE_USERNAME`, `DUPLICATE_UNIT_NAME`, `DUPLICATE_ROLE_KEY`, or `DUPLICATE_PROFILE_FIELD_KEY`, with optional field issues at `username`, `name`, `key`, or `definition.key`. Missing required writable profile values may add `errors` at `profileValues.<UUID>` with `REQUIRED`; existing `fieldIds` remains. Workflow cycles can identify ordered `checkpoints`. These details are additive; consumers should tolerate absent optional fields. Runtime OpenAPI was refreshed and checked against the unchanged 116-route manifest.

Typed request failures retain `INVALID_SCOPE` for delegation scope issues and introduce `INVALID_MULTIPART_REQUEST`, `INVALID_LETTER_CONTENT`, `INVALID_WORK_QUEUE_FILTER`, `INVALID_PAGINATION`, and `REASON_REQUIRED`. Workflow diagnostics now also distinguish `DEFINITION_LIMIT`, `INVALID_CHECKPOINT_KEY`, `UNKNOWN_EDGE_ENDPOINT`, `SELF_EDGE`, `MISSING_EDGE_SIGNAL`, `INCOMING_ENTRY_EDGE`, `DUPLICATE_EDGE_KEY`, and `DUPLICATE_DESTINATION`; duplicate checkpoint keys target both submitted fields. Generic forbidden operations remain indistinguishable. These response code deltas are documented in `server/docs/api/README.md`; the Phase 2 runtime contract check confirms the committed OpenAPI export is current.

## Checks and blockers

- `mvnw.cmd spotless:apply "-Dtest=ApiErrorsTest,SafeFailureSummaryTest,LiveAccountFilterTest,WorkflowGraphTest,ProfileValueValidationTest,MediaValidationTest" test` passed 28 tests: 0 failures, 0 errors, 0 skipped. This compiled 101 backend source files and 34 test source files with Java 25.
- After the integral JWT claim correction, `mvnw.cmd "-Dtest=ApiErrorsTest,SafeFailureSummaryTest,LiveAccountFilterTest,WorkflowGraphTest,ProfileValueValidationTest,MediaValidationTest" test` passed 29 tests: 0 failures, 0 errors, 0 skipped. `mvnw.cmd -DskipTests compiler:compile` forced a fresh compile of all 101 backend source files; the final `mvnw.cmd -DskipTests package` passed.
- `mvnw.cmd spotless:check` passed with 0 files needing changes.
- `python scripts/check-docs.py` passed for 102 Markdown files with 0 errors when run with a command-local Git safe-directory setting.
- `python server/scripts/verify_routes.py` matched all 116 route manifest entries.
- `python server/scripts/check_openapi.py --refresh` passed the isolated runtime security/contract checks, matched all 116 route pairs, and refreshed `server/docs/api/openapi.json`. `python server/scripts/verify_routes.py server/docs/api/openapi.json` also matched all 116 pairs. The helper's disposable Docker container was removed afterward.
- `python -m py_compile server/scripts/check_openapi.py` passed. Static search confirmed there are no message-only `InvalidInput` constructors in backend production sources.
- `git diff --check` passed after the latest edits.
- The native PostgreSQL attempt timed out, but was superseded by the successful isolated Docker runtime refresh. Its old `pg_ctl` process tree remains due OS access-denied errors from both `Stop-Process` and `taskkill`; no listener remains on fixture port 56363. The runtime helper's own disposable Docker container was cleaned up. Do not hand-edit generated JSON.
- Do not run the full acceptance gate or frontend checks in Phase 1.

## Phase 2 acceptance

Phase 2 was authorized on 2026-12-06 and completed backend-only. The first full run exposed a compatibility regression: a self-service attempt to write a non-writable profile field returned `INVALID_PROFILE_VALUES`, while the established HTTP acceptance contract expects `INVALID_REQUEST`. `ProfileValues` now retains `INVALID_REQUEST` for that concealed/non-writable case; actual profile value validation continues to use `INVALID_PROFILE_VALUES`. The existing HTTP acceptance assertion was preserved and passed after the correction.

- Targeted `BackendAcceptanceIT`: 1 test passed, 0 failures/errors/skips.
- Full `spotless:check verify`: BUILD SUCCESS; Surefire 52 tests across 19 classes and Failsafe 30 tests across 15 classes, 0 failures/errors/skips. Fresh report validation passed for both suites.
- Python verification tooling: 7 tests passed.
- Source route verification and runtime OpenAPI/security contract validation passed; all 116 method/path pairs matched, and runtime OpenAPI matched the committed export.
- `git diff --check` passed after the permanent documentation update. `python scripts/check-docs.py` passed for 102 Markdown files and local skills with 0 errors; it required only a process-local Git `safe.directory` setting because the checkout is owned by the signed-in user.

The full gate omitted Maven `clean` because `server/target/diagnostics-tmp/hsperfdata_user` is held by an owner process; deleting `target` would affect that process-owned directory. The lifecycle and checks otherwise ran on the final source tree. Testcontainers and the runtime API helper used disposable PostgreSQL containers. Existing owner containers and databases were left untouched. No migrations, dependencies, or frontend files changed.
