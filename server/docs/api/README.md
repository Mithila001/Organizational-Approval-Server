# API

Application release `0.1.0-alpha.1` uses the v1 HTTP API.

Base path is `/api/v1`. The running server exposes its OpenAPI document at `/v3/api-docs`. The checked-in `openapi.json` describes the earlier API and is awaiting regeneration. Use the narrative documentation for the current workflow and Letter contracts. JSON uses camelCase and UUID identifiers. Unit, role and user list routes accept zero-based `page` (default `0`) and `size` (default `20`, maximum `100`); responses contain `items`, `page`, `size`, `totalItems`, and `totalPages`. User filters are `unitId`, `roleId`, `status` (`ACTIVE` or `DISABLED`), and case-insensitive `search` over username/display name. Authorization and HR scope are applied before counting or paging.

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
4. Create a workflow identity, save its draft definition and staffing, then publish it.

## Workflow definitions and staffing

All paths are relative to `/api/v1` and require a bearer token. Ordinary managers need the operation capability and explicit workflow scope. Workflow creation requires all-workflows scope.

| Method and path | Request and result |
|---|---|
| POST /workflows | Send `name`. Returns 201 with `workflowId` and the initial `versionId`. |
| POST /workflows/{workflowId}/versions | Optionally send `sourceVersionId` from the same workflow. Returns 201 with a new draft ID. Cloning copies the definition and leaves staffing empty. |
| GET /workflows/{workflowId}/versions/{versionId} | Returns the version lifecycle, optimistic version, checkpoint IDs by client key, and definition with active staffing. |
| PUT /workflows/{workflowId}/versions/{versionId}/definition | Send `expectedVersion` and `definition`. Replaces the draft and returns the new optimistic version. |
| POST /workflows/{workflowId}/validate | Send an unsaved definition and proposed staffing. Returns `valid`, diagnostics and upper bounds for Letter instances and recipient records when validation succeeds. |
| POST /workflows/{workflowId}/versions/{versionId}/publish | Send `expectedWorkflowVersion`, `expectedDraftVersion`, and a policy-compliant `reason`. Returns the new workflow version counter. |
| PUT /workflows/{workflowId}/versions/{versionId}/checkpoints/{checkpointId}/staffing | Send `expectedVersion`, the complete desired `userIds` set and `reason`. Returns the new version counter. |
| POST /workflow-staffing/replacements | Send `targets` and `reason`. Each target contains `workflowId`, `versionId`, `checkpointId`, `expectedVersion` and `userIds`. Returns each updated version counter. |

Definitions contain typed checkpoints, allowed actions, edges, explicit primary routes, a history policy, and a resubmission policy. Publication checks bounded graph rules and validates staffing against current authority. It atomically switches the workflow's current pointer. Existing instances retain their pinned versions and published definitions remain immutable.

Each named occupant must match the checkpoint's required role and individually hold the entire capability set for that checkpoint. A staffing change preserves ended assignments and commits only if each affected required checkpoint retains coverage. A stale version or inadequate operational coverage returns 409. Bulk requests apply atomically.

## Letters, private media and acknowledgements

See [Letters, review and attachments](LETTERS.md) for draft and revision preconditions, workflow decisions, correction, historical media, acknowledgement completion and policy settings.
