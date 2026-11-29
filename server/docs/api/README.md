# API

Application release `0.1.0-alpha.1` uses the v1 HTTP API.

Base path is `/api/v1`. The backend implements all 82 baseline operations. The [runtime OpenAPI export](openapi.json) includes success responses and common authentication and problem responses; use the narrative API documentation for operation-specific error codes and behavior. JSON uses camelCase and UUID identifiers. Unit, role and user list routes accept zero-based `page` (default `0`) and `size` (default `20`, maximum `100`); responses contain `items`, `page`, `size`, `totalItems`, and `totalPages`. User filters are `unitId`, `roleId`, `status` (`ACTIVE` or `DISABLED`), and case-insensitive `search` over username/display name. Authorization and HR scope are applied before counting or paging.

## Public and authentication routes

- `GET /health` returns HTTP 200 with `{"status":"UP"}` or HTTP 503 with `{"status":"DOWN"}`. It is public and sends `Cache-Control: no-store`. Dependency details are private.
- `GET /auth/csrf` returns a no-store CSRF token and sets the CSRF cookie.
- `POST /auth/login` accepts `{ "username", "password" }`; returns an access token and sets the opaque refresh cookie.
- `POST /auth/refresh` rotates the refresh cookie and returns a new access token.
- `POST /auth/logout` revokes the cookie's session and clears the cookie; returns `204`.
- `GET /auth/me` returns the authenticated user's profile, effective capability keys, and active workflow membership summary.
- `POST /auth/change-password` accepts `{ "currentPassword", "newPassword" }`, invalidates all refresh sessions and requires a fresh login.

Login, refresh, and logout require the CSRF cookie/header flow. Business APIs use bearer access tokens only; the refresh cookie does not authorize them. Access tokens are short lived and kept in client memory. The refresh token is HttpOnly, scoped to `/api/v1/auth`, and never appears in JSON. Clients must serialize refresh requests across tabs because reuse revokes that session family. Password changes and administrative resets invalidate existing access credentials through the live credential version check.

## Organization and identity routes

- `GET /units` returns all unit summaries to Super Users, or active ordinary units within the HR caller's scope.
- `POST /units` accepts `{ "name" }` and returns `201` with a `Location`; `PATCH /units/{unitId}` accepts `{ "name?", "active?" }`. Super User only.
- `GET /roles` returns all role summaries to Super Users and active ordinary role summaries to HR callers for user assignment.
- `POST /roles` accepts `{ "key", "displayName" }` and returns `201` with a `Location`; `PATCH /roles/{roleId}` accepts `{ "displayName?", "active?" }`. Super User only; role keys are stable and `SUPER_USER` is protected.
- `GET /permissions` returns the fixed permission catalogue. Super User only.
- `GET /roles/{roleId}/permissions` returns permission IDs; `PUT` accepts `{ "permissionIds": [...] }` and replaces ordinary grants atomically. Super User only.
- `PUT /roles/{roleId}/historical-reading` sets `{ "enabled" }`. Super User, or organization-wide HR with `access.historical_read_manage`.
- `GET /users` returns a paged, scope-filtered list. `GET /users/{userId}` returns a scoped user summary.
- `POST /users` accepts `{ "username", "displayName", "unitId", "roleId", "temporaryPassword" }` and returns `201` with a `Location` for the forced-change account.
- `PATCH /users/{userId}` accepts `{ "displayName", "expectedVersion" }`.
- `POST /users/{userId}/change-role` accepts `{ "roleId", "expectedVersion", "reason" }`.
- `POST /users/{userId}/transfer-unit` accepts `{ "unitId", "expectedVersion", "reason" }`.
- `POST /users/{userId}/disable` and `/enable` accept `{ "expectedVersion", "reason" }`.
- `POST /users/{userId}/reset-password` accepts `{ "temporaryPassword", "reason" }` and revokes all sessions.
- `GET` and `PUT /users/{userId}/individual-permissions` read or replace the caller-editable grant set. GET returns an array of permission UUIDs. PUT accepts `{ "permissionIds": [...] }` and returns 204. General individual grants are only `letter.edit_review` and `letter.read_history`. Super Users can separately grant protected HR delegations to HR accounts using this same endpoint; HR callers cannot grant protected keys or edit HR accounts.
- `PUT /users/{userId}/historical-reading` accepts `{ "enabled" }`; Super Users or scoped HR with `access.historical_read_manage` may change a regular user's individual historical grant. Removing that grant does not remove an inherited role grant.
- `GET /users/{userId}/hr-scope` returns `{ "kind", "unitIds" }`; `PUT` accepts `{ "kind": "ALL_UNITS" | "SELECTED_UNITS", "unitIds": [...] }`; `DELETE` removes the scope. Super User only. Selected scopes must contain active ordinary units; all-units scope has no child IDs.

Super User authority is a protected role classification and is never a grantable permission. HR accounts must belong to the designated HR unit and have explicit capabilities. HR operations require both the relevant capability and scope. HR cannot manage Super User or HR accounts, extend scope, assign protected delegations, or grant outside the caller-editable individual permission set. Passwords must be 12â€“128 characters. Temporary passwords are never returned. For user profile updates, role changes, transfers, disable and enable, send the current user `version` as `expectedVersion`. A missing or null version returns `400 INVALID_REQUEST`. Reload after `409 STALE_VERSION`.

Errors use RFC 9457 `application/problem+json` with stable `code` and request ID; they do not include SQL, submitted secrets, or stack traces. Common codes include `AUTH_REQUIRED`, `FORBIDDEN`, `PASSWORD_CHANGE_REQUIRED`, `RATE_LIMITED`, `INVALID_REQUEST`, `STALE_VERSION`, `CONFLICT`, and `RESOURCE_NOT_FOUND`. Workflow configuration is covered below.

See [Authentication and security](AUTHENTICATION.md) for key, bootstrap, rate-limit, and cookie configuration details. The implementation follows the request and authorization rules in `planning/baseline/API_CONTRACT.md`.

## Set up the first workflow

1. Sign in as the bootstrapped Super User and change the temporary password. Sign in again for a fresh token.
2. Create the ordinary units and roles. Read `/permissions` to get permission IDs. Assign `letter.review` and `letter.acknowledge` to participant roles, and `letter.create` and `letter.submit` to roles that originate Letters. Grant `letter.edit_review` to eligible roles or users that can edit during review.
3. Create ordinary users with temporary passwords. Users sign in and change their password before they become eligible occupants.
4. Create the workflow with a complete tree and use the returned version to reactivate it. Each participant can check their current submission memberships at `/me/eligible-workflows`.

## Workflow configuration

All routes require a bearer token. Workflow lists, versions, changes and eligible memberships use the standard pagination envelope. Authorized HR can see workflows with an in-scope current occupant, or all workflows when their delegation covers all units. Out-of-scope occupant identities and privileged history details are omitted.

Workflow list items contain `id`, `name`, `mode`, `version`, and `unfinishedCount`. Eligible membership items contain `id`, `name`, `mode`, `versionId`, `nodeId`, `available`, and nullable `unavailableReason`. Workflow detail includes `structuralVersion`, `nodes`, and `activePauses`; node occupant identities may be null when outside the reader's scope. Change history's `reason`, `actorSnapshot`, and `context`, and pause details' `imposedBy` and `reason`, are only included for Super Users. Historical version nodes do not include current occupant fields. The generated specification describes each of these response shapes separately.

| Method and path | Behavior |
|---|---|
| GET /workflows | Administrative list with mode, version and unfinished count |
| POST /workflows | Super User creates a closed workflow. Returns 201 and Location |
| GET /workflows/{id} | Current tree, structural version, version precondition and active pauses |
| PATCH /workflows/{id} | Super User renames with name, expectedVersion and reason |
| GET /workflows/{id}/versions | Structural versions and activation intervals |
| GET /workflows/{id}/versions/{versionId} | Version tree with node addition and retirement times |
| GET /workflows/{id}/changes | Configuration history |
| POST /workflows/{id}/nodes | Add a leaf with parentNodeId, requiredRoleId and occupantUserId |
| POST /workflows/{id}/nodes/{nodeId}/replace-occupant | Supply replacementUserId and expectedOccupantUserId. Use null for a vacancy |
| POST /workflow-occupant-swaps | Supply first and second assignments, each with workflowId, nodeId, expectedOccupantId and expectedVersion, plus reason |
| POST /workflows/{id}/drain | Super User changes OPEN to DRAINING |
| POST /workflows/{id}/end-draining | Super User changes DRAINING to OPEN |
| POST /workflows/{id}/pauses | Add a pause for the caller's authority class |
| POST /workflows/{id}/pauses/{pauseId}/lift | Lift the named pause within the caller's authority |
| POST /workflows/{id}/reactivate | Super User opens a clean CLOSED workflow with a valid staffed tree |
| GET /me/eligible-workflows | Own submission memberships, availability and unavailableReason |

Creation accepts a name and a nodes array. Each node has clientKey, requiredRoleId and occupantUserId. The root has a null parentClientKey. A child names its parent's clientKey. Keys and occupants must be distinct within the workflow. The server supplies stable node IDs.

Mutations of existing workflows require expectedVersion and reason. Stale version or occupant preconditions return 409. Staffing and leaf changes preserve stable node IDs and the current structural version. Scoped HR needs the capability and scope over the affected units, including the parent occupant for leaf addition. Occupants require review and acknowledgement capabilities. Submission also requires create and submit permissions. A pause blocks progression and submission. Draining stops new submissions. Mode transitions preserve pauses. Eligible memberships report WORKFLOW_PAUSED, WORKFLOW_NOT_OPEN or ROUTE_UNAVAILABLE when applicable.

See [Workflow lifecycle, queues, notifications and audit](ADMINISTRATION.md) for the remaining administrative and personal routes.

## Letters, private media and acknowledgements

See [Letters, review and attachments](LETTERS.md) for draft and revision preconditions, workflow decisions, correction, historical media, acknowledgement completion and policy settings.
