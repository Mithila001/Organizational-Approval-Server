# Administration API

All paths are relative to `/api/v1` and require bearer authentication. Current ordinary capabilities, operation-specific role targets, unit scope and workflow scope are independent checks. `SUPER_USER` is a protected principal kind outside the ordinary role hierarchy. It does not confer business membership or blanket Letter-content access. Ordinary administration and provisioning require an `ACTIVE` organization.

## Identity and authority

| Route | Contract |
|---|---|
| `GET /units` | Unit metadata within current unit scope. Optional `operation` selects active choices for that account operation. |
| `POST /units`, `PATCH /units/{unitId}` | `unit.manage` and appropriate scope, or protected authority. Creation requires all-unit scope; updates require `expectedVersion`. |
| `GET /roles`, `POST /roles`, `PATCH /roles/{roleId}` | Protected full role configuration; updates use `expectedVersion` and policy-compliant `reason`. |
| `GET /roles/choices?operation=CREATE` | Minimal active target-role choices. Other operations: `ROLE_TARGET`, `ROLE_DESTINATION`, `READ`, `PROFILE_EDIT`, `TRANSFER`, `OVERRIDE`, `RESET`, `DISABLE`, `ENABLE`, `SUSPEND`. |
| `GET /permissions` | Typed ordinary capability catalogue using semantic keys. |
| `GET /roles/{roleId}/permissions`, `PUT /roles/{roleId}/permissions` | Protected role grants. Write `{expectedVersion,permissionKeys,reason?}`; user overrides are retained. |
| `PUT /roles/{roleId}/delegation`, `PUT /users/{userId}/delegation` | Protected delegation replacement: `expectedVersion`, role-target `targets` entries with `slot`/`roleId`, and delegated `permissions` entries with `key`. Individual entries use `ALLOW`/`DENY`. |
| `PUT /users/{userId}/administrative-scope` | Protected independent unit/workflow scope configuration: `unitMode`, `workflowMode`, `unitIds`, `workflowIds`, `expectedVersion`, and reason where required. |
| `GET /users`, `GET /users/{userId}` | Scoped ordinary account summaries, never credential material. |
| `POST /users` | `{username,displayName,unitId,roleId,temporaryPassword,profileValues?}`; creates the account and applicable required profile values atomically. |
| `POST /users/{userId}/change-role`, `POST /users/{userId}/transfer-unit` | Destination `roleId` or `unitId`, `expectedVersion`, and policy-compliant `reason`. |
| `PATCH /users/{userId}/permission-overrides` | `{expectedVersion,changes:[{permissionKey,effect}],reason?}`; `effect=ALLOW|DENY|INHERIT`. |
| `POST /users/{userId}/disable`, `/enable`, `/emergency-suspend`, `/reset-password` | Versioned lifecycle commands; reset also supplies `temporaryPassword`. Session revocation and prospective coverage checks apply to the operation. |

User lists support `roleId`, `unitId`, `status`, `profileIncomplete`, standard pagination/search/direction, and `sort=displayName|username|createdAt`. Profile completeness is evaluated only for already authorized users. Unit sort is `name`; role sort is `displayName|key`. Search does not inspect private profile values.

New usernames use 1–128 ASCII letters/digits, beginning with a letter, and are stored lowercase. New role keys use lowercase snake_case (`^[a-z][a-z0-9_]{0,99}$`); `super_user` is reserved. Existing role keys are converted by additive migration V12 after invalid-key and case-fold collision checks.

`OWN_UNIT`, `OWN_AND_SELECTED`, and `ALL_UNITS` are unit-scope modes; `SELECTED_WORKFLOWS` and `ALL_WORKFLOWS` are workflow modes. Current effective permissions combine role inheritance and individual ALLOW/DENY overrides. Account operations also enforce their own role-target slots; a generic administrator label is insufficient. `letter.edit`, `letter.submit`, `letter.verify`, `letter.approve`, `letter.reject`, and `letter.resubmit` require `letter.read`. `letter.acknowledge` may stand alone.

Missing versions fail validation; stale versions require reload. Scoped-out resources may return 404. The former HR-scope, blanket historical-reading and additive individual-permission routes have been removed from the current contract. Role labels and any legacy stored HR metadata do not authorize these operations.

## Employee profiles

`GET /me/profile` returns only the employee-visible applicable fields of the authenticated user. `GET /users/{userId}/profile` requires `user.read`, its target-role restriction and unit scope. The administrative `includeRetained=true` option adds retained retired/inapplicable values as noneditable history. Self service cannot request administrative retained history.

Both profile routes support `PATCH` with `{expectedVersion,displayName?,profileValues?}`. `profileValues` maps field UUIDs to JSON scalar values; self writes require `employeeEditable`, while administration requires `user.profile_edit` and its own target/scope checks. A prohibited or invalid field rejects the whole write. Profiles never mutate passwords, roles, scope or account status.

A profile response contains `userId`, `displayName`, `version`, `fields`, `missingRequiredFieldIds`, and `photoPresent`. Each field entry contains its definition, value, editability and retained flag. Required-field evolution or role changes can produce completeness gaps; those gaps do not prevent authentication or Letter work. Self service only reports gaps the employee can meaningfully supply. To provision a new account, first request `GET /users/profile-fields?roleId=...&unitId=...`; `user.create` destination authority covers the initial applicable form and required values without a second existing-user edit grant.

Photographs use `GET`, multipart `POST`, and `DELETE` on `/me/profile/photo` or `/users/{userId}/profile/photo`. Mutations supply `expectedVersion` as a query parameter; upload exactly one `file` part containing JPEG or PNG. Mutations return `{userId,version,present}`. Ownership is separate from Letter media. Replacement is atomic and keeps the previous photo on validation/transaction failure. Reads require the same private-profile authorization. See [Media](../development/MEDIA.md).

Protected profile configuration lives at `/system/profile-fields`: paged `GET` with `search`, `direction` and optional `state`; `POST {definition,reason?}`; `GET`/`PUT /{fieldId}`; and `POST /{fieldId}/publish|retire|reactivate`. Updates/transitions require `expectedVersion`.

Definitions include `key`, `label`, `helpText`, `type`, `required`, `allRoles`, `roleIds`, `employeeVisible`, `employeeEditable`, `displayOrder`, numeric `minimum`/`maximum`, and select `options:[{key,label,active}]`. Types are `SHORT_TEXT`, `LONG_TEXT`, `NUMBER`, `DATE`, `EMAIL`, `PHONE`, `BOOLEAN`, and `SINGLE_SELECT`. Defaults are at most 100 active/draft definitions, 100 options, short values up to 250 characters, long values up to 4,000, and help text up to 1,000. Numbers accept at most 24 significant digits and absolute scale 8; phone numbers remain strings. Editable fields must be employee-visible. Published stable key/type/option identity are immutable; retirement preserves values, and numeric changes cannot exclude retained values.

Contract owners: [ProfileController](../../server/src/main/java/com/oas/server/profile/ProfileController.java), [ProfileFieldController](../../server/src/main/java/com/oas/server/profile/ProfileFieldController.java), and [AccountLifecycleController](../../server/src/main/java/com/oas/server/user/AccountLifecycleController.java).

## Workflow operations

Management uses workflow scope and current capability independently of personal workspaces. `GET /workflows` requires `workflow.read_config` and the caller’s workflow scope, or protected system authority. It returns paged metadata (`id`, `name`, `currentVersionId`, `mode`, `suspended`, `terminated`, `version`) with `search`, `sort=name|createdAt`, `direction`, `page` and `size`; it grants no personal Letter access. Graph creation, version editing/publication and staffing are described in the [API index](README.md).

| Route | Behavior |
|---|---|
| `PUT /workflows/{workflowId}/admission` | `{expectedVersion,enabled,reason?}`; opens/closes current new admissions. Draining preserves existing pinned work. |
| `POST /workflows/{workflowId}/suspension` | Same toggle shape; suspends/resumes identity execution. |
| `POST /workflows/{workflowId}/versions/{versionId}/suspension` | Suspends/resumes a published version. |
| `PUT /workflows/{workflowId}/versions/{versionId}/resubmission-admission` | Independently toggles admission back into a source version. |
| `POST /workflows/{workflowId}/versions/{versionId}/retire` | `{expectedVersion,reason?}`; requires closed source admission and no unfinished instances or dispatches. |
| `GET /workflows/{workflowId}/versions/{versionId}/operations` | Scoped operational metadata for that pinned version. |
| `GET /workflows/{workflowId}/versions/{versionId}/staffing/roles` | Ordinary role names for a scoped draft editor; `workflow.edit_draft` and workflow scope required. With prospective `type`, `actions`, and `editing`, includes inactive roles and eligible counts by unit (counts require staffing authority). Search and page are server-side. |
| `GET /workflows/{workflowId}/versions/{versionId}/staffing/choices` | Minimal eligible account identity and unit name, paged and searched after eligibility filtering by default. `includeIneligible=true` also includes accounts of the chosen role only where existing `user.read` target and unit scope permit; full Letter capabilities and diagnostic reasons are limited to that directory authority. Eligible cross-unit candidates expose only the currently required capabilities. Supports `unitId`, `unitSearch`, `selectedIds` (up to 100 IDs for rechecking selections across pages), `eligibility=all|eligible|ineligible`, `sort=name|username|unit`, and `direction=ASC|DESC`. The same visibility projection applies to selected IDs and filters. Requires `workflow.staffing_manage` and workflow scope. Draft prospective `roleId`, `type`, `actions`, and `editing` also require `workflow.edit_draft`; published versions use the server checkpoint settings identified by `checkpointId`, ignoring prospective parameters. |
| `GET /workflows/{workflowId}/termination-impact` and version equivalent | Protected advisory impact before termination. |
| `POST /workflows/{workflowId}/terminate` and version equivalent | Protected `{expectedVersion,confirm:true,reason?}`; terminates unfinished execution and retains committed history/receipts. |

The authorized version detail (`GET /workflows/{workflowId}/versions/{versionId}`) includes `workflowName`, `workflowVersion`, and `staffingLabels` keyed by checkpoint client key. Labels expose only the persisted required role and current assigned occupants of that version, with each occupant's current eligibility calculated using the same complete capability rule as staffing replacement. The `coverageRequired` flag indicates whether an Entry/Human checkpoint currently requires at least one eligible occupant; commit-time checks remain authoritative. Retained ineligible assignments are not dropped. The existing workflow read-config capability and workflow scope are required; this projection does not expose unassigned accounts or broaden directory authority.

Staffing choices use live account availability and the complete effective capability set, including overrides. They are a workflow-scoped projection, not general directory authority; commit-time staffing and coverage validation remains authoritative. Resume revalidates operational coverage. A required occupant must have the exact active role and complete capability set for that checkpoint. Do not treat another user's permission or an aggregate role union as coverage for an ineligible occupant. The [WorkflowController](../../server/src/main/java/com/oas/server/workflow/WorkflowController.java) owns these routes.

## Global notifications

`GET /me/notifications` returns own messages globally, optionally filtered by `workflowId`, `unread=true|false`, exact `event`, and `search` over event key. Sort keys are `createdAt` and `event`, with descending creation time by default and standard pagination. A message contains `id`, `eventKey`, workflow context, authorized `letterId`/`deliveryId` when readable, `createdAt` and `readAt`. A message may remain as safe metadata after its Letter link becomes inaccessible. No private title/body is read from free-form stored notification context.

`POST /me/notifications/{notificationId}/read` marks only the caller's message read. It does not complete personal acknowledgements. `/me/notification-preferences` supports GET and PUT `{inAppEnabled}` for optional presentation notifications. Required workflow dispatches, durable receipts and personal obligations are never removed by that preference. See [NotificationController](../../server/src/main/java/com/oas/server/notification/NotificationController.java).

## Contextual audit

`GET /audit-events` requires current `audit.read` and full event scope, or protected system authority. Optional exact filters are `actorId`, `targetKind`, `targetId`, and `action`; dates are `from` inclusive and `to` exclusive. Search matches only action/target-kind metadata. Sort keys are `occurredAt`, `action`, and `targetKind`; default is descending event time with standard pagination. `GET /audit-events/{eventId}` applies the same scope.

Ordinary readers must cover every affected unit, every relevant workflow (including explicit multi-workflow context), and user targets allowed by `user.read` role restrictions. Role-change events require both recorded before/after roles where present. A known workflow event without units still requires workflow scope. Unknown target/scope records and protected `system.*`/authentication/maintenance events are hidden from ordinary readers. Empty context is not a grant.

Responses contain typed actor snapshots, affected-unit snapshots and allowlisted operational context such as workflow/version/task IDs and status/version changes. They never serialize the raw stored `context`: private profile values, passwords, tokens, Letter body/title and arbitrary nested data are excluded even for Super User. Search/count/page operate after scope, so hidden events cannot inflate totals. Audit is append-only in ordinary operation; protected factory reset is the explicit organizational-data exception. See [AuditController](../../server/src/main/java/com/oas/server/audit/AuditController.java) and [AuditReader](../../server/src/main/java/com/oas/server/audit/AuditReader.java).

## Setup and reason policy

Protected setup routes are `GET /system/setup`, `PATCH /system/setup/organization`, `GET /system/setup/readiness`, and `POST /system/setup/finalize`. Organization metadata uses `{expectedVersion,name,demoDesignation}`. Finalization uses `{expectedVersion,reason?}`, rechecks readiness atomically and changes `INITIALIZING` to `ACTIVE` once. Ordinary account/workflow activity is unavailable before activation. Normal endpoints do not reopen completed setup.

`GET /me/runtime-metadata` returns `policyRevision`, `supportedModes`, current capabilities and applicable reason operations. Protected `GET /system/reason-policies` returns the catalogue; PUT supplies `{expectedPolicyRevision,operations,reason?}` and replaces the complete known operation map. `REQUIRED` rejects blank, `OPTIONAL` normalizes blank away, and `OFF` rejects unexpected nonblank text. Policy conflicts include current metadata; the client should refresh and obtain intent instead of replaying a business action.

Contract owners: [SetupController](../../server/src/main/java/com/oas/server/user/SetupController.java) and [PolicyMetadataController](../../server/src/main/java/com/oas/server/policy/PolicyMetadataController.java). Operator initialization is documented in [Development](../development/BACKEND_DEVELOPMENT_PHASE2.md).

## Protected overview and factory reset

`GET /system/overview` returns safe runtime environment/version/start time/setup metadata, component readiness, effective limits, aggregate counts and storage/database-size metrics. It also reports API response totals, average latency, technical warning/error counts and JVM resources since server startup. Filesystem usage represents the containing filesystem, not just application media. Backup information comes from an operator-maintained status file. The server reports the schedule as unknown because scheduling is external. Missing metrics have null values plus explicit status/reason. Expensive aggregate metrics are briefly cached. No signing material, credentials, private paths or Letter/profile content are exposed.

Factory reset has a separate explicit confirmation protocol:

1. `POST /system/factory-reset/prepare` with `{password}` reauthenticates the protected actor and returns a short-lived one-use token, exact confirmation text, environment/organization identity, `expectedVersion`, expiry and optional operation ID. Preparation performs no deletion.
2. `POST /system/factory-reset` sends `{token,confirmation,expectedVersion,reason?}`. The token is bound to the actor/session and current organization version. Starting the durable operation invalidates existing credentials/sessions and gates ordinary traffic/workers while reset proceeds.
3. Read `GET /system/factory-reset/status` using the protected recovery login when fresh login is required. Status includes operation/state/step, safe failure code, timestamps, organization version and `requiresFreshLogin`.
4. For a failed durable operation, `POST /system/factory-reset/resume-prepare` supplies `{password,operationId}` to obtain a fresh one-use token. `POST /system/factory-reset/resume` uses the normal confirmation shape and resumes that recorded operation. It does not start a second independent reset.

Successful reset preserves the protected identity and operator-managed runtime configuration, clears organization-owned business/profile/media data, and returns to initialization. A failed cleanup remains gated and reports a safe recovery code. The application never automatically resets on startup or changes production configuration to imitate development.

Contract owners: [SystemOverviewController](../../server/src/main/java/com/oas/server/system/SystemOverviewController.java) and [FactoryResetController](../../server/src/main/java/com/oas/server/system/FactoryResetController.java). Use the [Deployment](../operations/DEPLOYMENT.md) operating procedure for recovery.
