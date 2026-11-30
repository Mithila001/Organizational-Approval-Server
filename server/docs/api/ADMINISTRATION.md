# Administration API

Routes below are relative to `/api/v1` and require a bearer session. Super User can read `GET /system/setup`. The response provides setup state, organization metadata and version counters. Readiness is unavailable until the setup implementation is available. Ordinary provisioning and account changes require an `ACTIVE` organization.

| Route | Contract |
|---|---|
| `GET /units` | Unit metadata in the actor's authorized unit scope. An optional `operation` selects active units for the corresponding account operation. |
| `POST /units`, `PATCH /units/{id}` | `unit.manage` with appropriate scope, or Super User. Creation requires all-unit scope. Updates use `expectedVersion`. |
| `GET /roles`, `POST /roles`, `PATCH /roles/{id}` | Full role configuration for Super User. Patches use `expectedVersion` and policy-controlled `reason`. |
| `GET /roles/choices?operation=CREATE` | Minimal active role labels for the specified operation. Other operations include `ROLE_TARGET`, `ROLE_DESTINATION`, `READ`, `PROFILE_EDIT`, `TRANSFER`, `OVERRIDE`, `RESET`, `DISABLE`, `ENABLE`, and `SUSPEND`. |
| `GET /permissions` | Typed ordinary catalogue using semantic keys. |
| `GET /roles/{id}/permissions`, `PUT /roles/{id}/permissions` | Super User reads or replaces the role's `permissionKeys`. The write requires `expectedVersion` and policy-controlled `reason`. Individual overrides are retained. |
| `PUT /roles/{id}/delegation`, `PUT /users/{id}/delegation` | Super User replaces operation-target and capability delegation configuration. Send `expectedVersion`, `targets` entries with `slot` and `roleId`, and `permissions` entries with `key`. Individual entries use `effect` of `ALLOW` or `DENY`. |
| `PUT /users/{id}/administrative-scope` | Super User sets independent `unitMode` and `workflowMode` with `unitIds`, `workflowIds`, and `expectedVersion`. |
| `GET /users`, `GET /users/{id}`, `POST /users` | Scoped ordinary users. Creation takes role/unit IDs and an operator-supplied `temporaryPassword`. |
| `POST /users/{id}/change-role`, `POST /users/{id}/transfer-unit` | Send the destination `roleId` or `unitId`, `expectedVersion`, and policy-controlled `reason`. |
| `PATCH /users/{id}/permission-overrides` | Send `changes` entries with `permissionKey` and `effect` of `ALLOW`, `DENY` or `INHERIT`, plus `expectedVersion` and policy-controlled `reason`. |
| `POST /users/{id}/disable`, `/enable`, `/emergency-suspend`, `/reset-password` | Versioned lifecycle changes. Reset also takes `temporaryPassword`. Suspension revokes sessions and records a durable coverage impact. |

Identity lists use zero-based `page`, `size` from 1 to 100 with default 20, `search` up to 250 characters, `sort` and `direction=ASC|DESC`. User sort keys are `displayName`, `username` and `createdAt`. User filters are `roleId`, `unitId` and `status`. Unit sorting uses `name`. Role sorting uses `displayName` or `key`.

Versioned user authority changes return 204 on success. Errors use the shared problem response. Scoped-out records can return 404. A reason-policy mismatch includes the current `mode` and `policyRevision`. Workspace queue, notification, and audit routes return `503 BACKEND_UPGRADE_INCOMPLETE` while their replacement APIs are unavailable. The former HR-scope, historical-reading and additive individual-permission routes are unavailable.

Role grants and effective user overrides require `letter.read` when they include `letter.edit`, `letter.submit`, `letter.verify`, `letter.approve`, `letter.reject` or `letter.resubmit`. Acknowledgement may be granted independently.

## Workflow operations

An authorized workflow manager can open or drain new admissions with `PUT /workflows/{workflowId}/admission`, and can suspend or resume the identity or a published version with an expected version and a policy-controlled reason. Resuming validates operational coverage. Source-version resubmission admission is controlled independently. Retirement requires closed source admission and no unfinished instances or dispatches.

The protected Super User can inspect termination impact and terminate a workflow identity or one published version with an expected version, confirmation and reason. Termination ends unfinished tasks, instances and dispatches while retaining revisions, delivery grants and finalized outcomes. Version termination affects only that version.