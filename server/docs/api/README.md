# HTTP API

The `0.1.0-alpha.1` backend uses `/api/v1`. JSON uses camelCase and UUID identifiers. The backend is an alpha; project-owned software is licensed under PolyForm Noncommercial 1.0.0. The complete method/path inventory is [route-manifest.json](route-manifest.json); controller annotations generate the live OpenAPI document at `/v3/api-docs` in dev/demo. The checked-in [openapi.json](openapi.json) is validated against a disposable runtime export by `server/scripts/check_openapi.py`; use its compare result when assessing whether that generated artifact matches the checkout.

## Consumer guides

- [Authentication and current authority](AUTHENTICATION.md): CSRF, bearer/refresh tokens, setup gates and protected principals.
- [Letters, personal workspaces and deliveries](LETTERS.md): unified responsibilities, visible revisions, content actions and private attachments.
- [Administration](ADMINISTRATION.md): roles, target restrictions, account lifecycle, employee profiles, workflow management, audit and protected operations.
- [Client API integration](../../../client/docs/API_INTEGRATION.md): request ordering, navigation, preconditions and replacement routes.

## Common list contract

Paged collections return `items`, `page`, `size`, `totalItems`, and `totalPages`. `page` is zero based; `size` defaults to 20 and accepts 1–100. `search` accepts at most 250 characters, performs a case-insensitive literal substring match, and treats `%` and `_` as literal characters. `direction` is `ASC` or `DESC`; supported `sort` keys are specific to each route. Sorting includes a stable ID tie-breaker. Scope and content visibility apply before filtering, counting and pagination.

Bounded catalogues and graph definitions may return complete arrays. `/me/delivery-acknowledgements` and `/workflows/{workflowId}/versions` retain their documented bounded array shape with page/size parameters. Do not infer response shape solely from the presence of pagination parameters.

A workspace uses the workflow's stable identity. The query parameter is **`workflowId`**, including on `/letters`, `/me/work-queue`, and `/me/work-queue/counts`. There is no `workspaceId` parameter. Notifications are global by default and only filter by workflow when explicitly requested.

## Authentication and errors

Application-controlled failures use RFC 9457 Problem Details. `code` identifies the failure, `requestId` matches `X-Request-Id`, and `instance` identifies the occurrence without including the request path or query. Some invalid requests include an `errors` array with a safe `code`, `detail`, and optional `field`. Missing multipart parts identify the submitted part name with a `REQUIRED` issue. Reason-policy failures also include the current `mode` and `policyRevision`. Setup, profile, and workflow responses may include authorized `issues`, `version`, `fieldIds`, `diagnostics`, and diagnostic targets when applicable. These extensions are optional and do not appear on every problem response. Clients should use codes to choose recovery and must not automatically replay mutations. Health, transport-generated responses, and already-committed streams retain their own response behavior.

`GET /health` is public and returns general `UP`/`DOWN` status without private dependency information. `GET /auth/csrf` establishes the CSRF cookie/token. Login, refresh and logout use the CSRF cookie/header flow; protected resource routes use `Authorization: Bearer …`. Refresh cookies do not authorize resource reads or commands.

Errors use RFC 9457 `application/problem+json` with a stable `code` and request ID. Typical codes are `AUTH_REQUIRED`, `FORBIDDEN`, `PASSWORD_CHANGE_REQUIRED`, `RATE_LIMITED`, `INVALID_REQUEST`, `INVALID_SCOPE`, `INVALID_MULTIPART_REQUEST`, `INVALID_LETTER_CONTENT`, `INVALID_WORK_QUEUE_FILTER`, `INVALID_PAGINATION`, `REASON_REQUIRED`, `STALE_VERSION`, and `RESOURCE_NOT_FOUND`. Resource-specific problems may use `STALE_REVISION`, `TASK_ALREADY_COMPLETED`, `WORKFLOW_UNAVAILABLE`, or policy-specific codes. A scoped-out resource can return 404. Do not retry a stale action automatically: refresh current authority, resource state and reason metadata, then obtain the user's renewed intent.

Known uniqueness conflicts use `DUPLICATE_USERNAME`, `DUPLICATE_UNIT_NAME`, `DUPLICATE_ROLE_KEY`, or `DUPLICATE_PROFILE_FIELD_KEY` only at the matching write boundary and may include an `errors` field path (`username`, `name`, `key`, or `definition.key`). Missing required writable profile values may include a `REQUIRED` issue at `profileValues.<field UUID>` while retaining `fieldIds`. These are additive details; consumers should tolerate absent optional fields and should not infer resource access from a validation response.

## Establish a usable organization

1. Bootstrap the protected principal, sign in, change its temporary password and sign in again.
2. Use `/system/setup`, organization metadata, units, roles/delegation, optional profile fields and reason policies to configure the organization. Inspect readiness and finalize setup using its current version.
3. Provision ordinary accounts with role/unit IDs, applicable required profile values and temporary passwords. Each ordinary user changes their temporary password before becoming an eligible workflow occupant.
4. An ordinary workflow manager with the relevant capabilities and all-workflows scope creates a workflow, saves a graph definition and staffing, and publishes it. Protected Super User authority does not itself create business participation or Letter access.
5. Ordinary participants load `/me/workspaces`, choose `workflowId`, and load the unified queue and Letter collection for that identity.

## Workflow definitions and staffing

`GET /workflows/{workflowId}/versions/{versionId}/recipient-choices` is a paginated/searchable read for workflow draft editors. It requires `workflow.edit_draft`, a matching editable draft and workflow scope, and returns only ordinary accounts in the editor's authorized unit scope. The projection contains ID, username, display name and account status. `selectedIds` may contain at most 100 UUIDs. When nonempty, it selects exact-ID lookup mode (the search term is not applied): only requested, authorized existing accounts are returned, with normal pagination. Omit it for ordinary name/username search. Missing or out-of-scope identities are not exposed.

These are management operations. Each ordinary manager needs the corresponding current capability and explicit workflow scope; creation requires all-workflows scope.

| Method and relative path | Request and result |
|---|---|
| `GET /workflows` | Paged management metadata; requires `workflow.read_config` and workflow scope, or protected authority. `search`, `sort=name|createdAt`, `direction`, `page`, `size`. |
| `POST /workflows` | `{name}`; returns 201 with `workflowId` and an initial draft `versionId`. |
| `POST /workflows/{workflowId}/versions` | Optional `sourceVersionId` and `reason`; returns a new draft ID. Cloning preserves the graph but starts with empty staffing. |
| `GET /workflows/{workflowId}/versions` | Bounded version summaries with `page`/`size`. |
| `GET /workflows/{workflowId}/versions/{versionId}` | Version lifecycle/counter, checkpoint IDs by client key, graph definition with staffing, authorized workflow name and identity counter, and version-scoped assigned staffing labels/eligibility. |
| `PUT /workflows/{workflowId}/versions/{versionId}/definition` | `{expectedVersion,definition,reason?}`; replaces an editable draft and returns its new counter. |
| `POST /workflows/{workflowId}/validate` | Unsaved definition and proposed staffing; returns diagnostics and bounded workload estimates. |
| `POST /workflows/{workflowId}/versions/{versionId}/publish` | `{expectedWorkflowVersion,expectedDraftVersion,reason?}`; atomically switches the current version. |
| `PUT /workflows/{workflowId}/versions/{versionId}/checkpoints/{checkpointId}/staffing` | `{expectedVersion,userIds,reason?}`; complete desired occupant set. |
| `POST /workflow-staffing/replacements` | `{targets,reason?}`; each target contains workflow/version/checkpoint IDs, `expectedVersion` and `userIds`; applies atomically. |

Workflow validation diagnostics identify the issue by code and severity, with a title, explanation and typed targets. Targets can identify a checkpoint, edge, signal, staffing selection or configuration field. Definition-size limits and invalid or duplicate checkpoint keys have distinct diagnostics; duplicate keys target both submitted positions. Edge issues distinguish unavailable endpoints, self-connections, missing signals, incoming Entry connections, duplicate keys and duplicate destinations. Validation returns a successful response for an evaluated invalid definition. Publication checks the saved definition again and includes diagnostics when it rejects a design. A workload is a bounded design estimate when the graph is measurable, including when staffing requires attention.

When graph validation fails after the definition's shape is usable, both preview and publication include independently detected staffing issues. Configuration targets may identify an indexed submitted primary route; clients should resolve the index against the definition that was evaluated. Duplicate-key conflicts are classified only for the corresponding account, unit, role or profile-field operation and known database constraint; unexpected database integrity failures remain technical errors.

Graphs contain typed Entry, Human, Passive Delivery, Workflow Notification and End checkpoints; permitted actions; signal-labelled edges; explicit continuing routes; and pinned history/resubmission policies. Publication validates graph limits and live role/capability coverage. Existing instances continue on their pinned versions after publication of a new current version. A shared task can have several eligible occupants; the first valid commit resolves it for all of them.

For suspension, admission, retirement, termination, profiles and system operations, see [Administration](ADMINISTRATION.md). For exact task/revision/receipt navigation, see [Letters](LETTERS.md).

### Personal default workflow

- `GET /api/v1/me/workspaces/default` resolves the caller's saved preference using the authorized personal workspace catalogue. Returns `defaultWorkflowId` and `defaultWorkflowName` (both null when unset). An inaccessible or permanently terminated workflow is cleared; suspension does not clear it.
- `PUT /api/v1/me/workspaces/default` accepts `{ "defaultWorkflowId": "<workflow UUID>" }` or `{ "defaultWorkflowId": null }` and returns the same preference shape. Invalid selections return `DEFAULT_WORKFLOW_UNAVAILABLE`. No preference grants workflow or Letter access.
