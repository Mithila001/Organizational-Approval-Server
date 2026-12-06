# Backend error management completion

Phase 1 implementation handoff for the supplied backend error-management plan. Reviewed baseline `45d5b564c59c4a6701efe08f7a709f724840f728`, branch `feature-a`. Scope remains backend only. Phase 2 remains locked until the owner explicitly authorizes it.

## Phase 1 status

Phase 1 is **partially implemented and not complete**. Implemented work now covers most applicable source changes in E01-E08 and permanent documentation under E09. Runtime OpenAPI refresh remains blocked, so the generated contract has not been verified against this working tree.

- `ContractProblem` carries an immutable `ErrorDefinition` with stable code, HTTP status, classification, and safe detail. Its raw status/code/detail constructor has been removed. `InvalidInput` and `ForbiddenOperation` now require typed definitions; all backend call sites were migrated from message-only construction. Generic authorization denials still deliberately serialize as `FORBIDDEN` / `Access denied.`.
- Additional typed definitions now cover selected account lifecycle, profile, identity configuration, setup, reason policy, workflow execution/definition/staffing, notification, reset, and common privacy-preserving errors.
- Message-only invalid-input callers now select reusable identity, workflow, Letter, profile, multipart, and common definitions. Delegation target/permission/effect and scope cases retain typed field issues. Unclassified `EmptyResultDataAccessException` is a sanitized 500; explicit selected-resource and missing-identity cases retain 404 behavior.
- Known username, unit, role-key, and profile-field-key unique conflicts translate at their owning writes to distinct safe 409 codes and field issues. Generic integrity handling no longer guesses from controller or method names.
- Profile field-definition validation returns issues for its current rules. Missing required writable profile fields report `REQUIRED` at `profileValues.<UUID>` while retaining legacy `fieldIds`.
- Workflow diagnostics use workflow-owned definitions with specific titles. Checkpoint key/size and edge failure categories are more precise; duplicate checkpoint-key diagnostics target both submitted fields. Selected settings, actions, edges, routes, and cycle targets have more precise references. Cycle targets identify ordered actual DFS cycle members. The legacy internal references map remains the bridge to serialized typed targets.
- Live-account checks validate the JWT subject UUID and credential-version claim shape before database lookup.
- Problem responses carry a server UUID consistently in the body, header, and occurrence URN. The request filter reuses it across error dispatch. The Problem DTO documents existing optional extensions.
- The HTTP boundary now checks optional extension names and value shapes before serialization. A focused test rejects malformed mode, version, and field extension values.
- Delegation inputs use reusable safe definitions and typed issues. The Windows OpenAPI helper omits Unix-only socket settings and uses a project-local temporary directory.
- Workflow dispatch SQLSTATE traversal is bounded to eight causes. `SafeFailureSummary` now shares bounded cause/stack formatting across MVC, notification, dispatch, and reset failure logs without logging exception messages. Media cleanup retry logs include SQLSTATE. Retry, cleanup, and transaction behavior are unchanged.
- Foundation guidance describes the definition convention and focused tests. API docs record duplicate codes and optional profile issue paths for a later client task. Spotless formatting has been applied to Java files touched for Phase 1.

Remaining Phase 1 work is the runtime OpenAPI export/compare. Its disposable database helper timed out during startup; the fixture was stopped and removed, but its `pg_ctl` process tree could not be terminated because the OS denied access. No listener remains on fixture port 56363. The legacy workflow references map remains for existing diagnostic serialization and should be reviewed against the runtime export. No frontend files were changed. Phase 2 acceptance has not started.

## Contract handoff

Known uniqueness conflicts may return `DUPLICATE_USERNAME`, `DUPLICATE_UNIT_NAME`, `DUPLICATE_ROLE_KEY`, or `DUPLICATE_PROFILE_FIELD_KEY`, with optional field issues at `username`, `name`, `key`, or `definition.key`. Missing required writable profile values may add `errors` at `profileValues.<UUID>` with `REQUIRED`; existing `fieldIds` remains. Workflow cycles can identify ordered `checkpoints`. These details are additive; consumers should tolerate absent optional fields. The generated OpenAPI still needs a runtime refresh before its contract can be claimed current.

Typed request failures retain `INVALID_SCOPE` for delegation scope issues and introduce `INVALID_MULTIPART_REQUEST`, `INVALID_LETTER_CONTENT`, `INVALID_WORK_QUEUE_FILTER`, `INVALID_PAGINATION`, and `REASON_REQUIRED`. Workflow diagnostics now also distinguish `DEFINITION_LIMIT`, `INVALID_CHECKPOINT_KEY`, `UNKNOWN_EDGE_ENDPOINT`, `SELF_EDGE`, `MISSING_EDGE_SIGNAL`, `INCOMING_ENTRY_EDGE`, `DUPLICATE_EDGE_KEY`, and `DUPLICATE_DESTINATION`; duplicate checkpoint keys target both submitted fields. Generic forbidden operations remain indistinguishable. These response code deltas are documented in `server/docs/api/README.md`; OpenAPI generation is still pending.

## Checks and blockers

- `mvnw.cmd spotless:apply "-Dtest=ApiErrorsTest,SafeFailureSummaryTest,LiveAccountFilterTest,WorkflowGraphTest,ProfileValueValidationTest,MediaValidationTest" test` passed 28 tests: 0 failures, 0 errors, 0 skipped. This compiled 101 backend source files and 34 test source files with Java 25.
- `mvnw.cmd spotless:check` passed with 0 files needing changes.
- `python scripts/check-docs.py` passed for 102 Markdown files with 0 errors when run with a command-local Git safe-directory setting.
- `python server/scripts/verify_routes.py` matched all 116 route manifest entries.
- `python -m py_compile server/scripts/check_openapi.py` passed. Static search confirmed there are no message-only `InvalidInput` constructors in backend production sources.
- `git diff --check` passed after the latest edits.
- Runtime OpenAPI refresh was attempted again with installed PostgreSQL 17 binaries. `pg_ctl start` timed out after 45 seconds without an export. The helper cluster was stopped and its temporary directory removed. The helper's `pg_ctl` process tree remains due OS access-denied errors from both `Stop-Process` and `taskkill`; no listener remains on the fixture port 56363. Docker runtime is unavailable. Do not hand-edit generated JSON.
- Do not run the full acceptance gate or frontend checks in Phase 1.

## Phase 2 priorities

Only after explicit owner authorization, evaluate typed-definition coverage, database-backed duplicate races, scoped not-found behavior, profile atomicity, real HTTP/filter behavior, workflow preview/publication parity and diagnostic privacy, worker logging, transaction/recovery invariants, and generated OpenAPI alignment. Use targeted checks and preserve actual evidence.
