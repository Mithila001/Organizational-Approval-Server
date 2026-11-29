# Hierarchical Approval System — API contract

> **Temporary policy amendment, 29 November 2026.** The owner approved validation-only uploads in dev and demo when scanning is disabled. These uploads are not malware-scanned and are limited to trusted development/demo data. Production must enable a real scanner. An enabled scanner that is unavailable or fails rejects uploads and makes readiness DOWN. This amendment supersedes conflicting scanner requirements below while in effect. Real-scanner deployment verification remains required. See `server/docs/project/MEDIA.md` and `server/docs/project/PHASE_07_ACCEPTANCE.md`.

**Version:** 0.1 · Design, 29 November 2026  
**Audience:** React client developers, API consumers and server implementers.  
**Companion:** `approval-server-database-design.md`  
**Status:** Proposed contract before implementation. Paths and DTOs are design targets, not working endpoints; OpenAPI will be generated from implemented controllers and DTOs and verified against the contract. No frontend implementation or repository changes.

## 1. General conventions

Base URL `/api/v1`. HTTPS on deployed systems; development can use loopback HTTP. JSON request/response unless multipart upload or binary download. UTF-8, camelCase property names, opaque UUID IDs as strings, ISO 8601 UTC timestamps. List endpoints use `page` (zero-based), `size` (default 20, max 100), stable ordering with ID tie-breaker and documented filters; response `{"items":[],"page":0,"size":20,"totalItems":0,"totalPages":0}`. Apply authorization before counting, pagination and sorting. No generic success envelope. Single resource returns DTO; creation 201 with Location, updates/actions 200 with DTO or 204 where specified, binary download 200. `expectedVersion` for mutable draft/user/workflow configuration; `expectedStepId` and `expectedRevisionId` for review. These are concurrency preconditions, not authorization. Do not automatically retry non-idempotent business actions; refresh resource on conflict. Limit request sizes, validate lengths/shape, reject unrecognized input fields where feasible; the Reject operation explicitly discards any editor content. Do not accept actor identity, owner, state, assigned user, permissions or reviewed revision as authoritative from client input. Server derives current facts; IDs and expected values merely identify target/precondition.

Bearer access token on protected endpoints. Cookie-backed refresh endpoints use CSRF protection. CORS restricted to configured frontend origins; no wildcard credentialed CORS. Resource lookups that would expose inaccessible document existence return 404; known resource but disallowed action can return 403. Never expose private source Letter links, participants, media paths, internal exception or role/scope information the caller is not authorized to see.

### Error responses

Use `application/problem+json`, RFC 9457. Example:

```json
{
  "type": "about:blank",
  "title": "Workflow conflict",
  "status": 409,
  "code": "WORKFLOW_PAUSED",
  "detail": "This workflow is currently paused.",
  "instance": "/api/v1/letters/01916c5b-919f-4db2-982f-054f639c1caa/verify",
  "requestId": "req-example"
}
```

Validation uses an optional `errors` array with `field`, `code`, `message` (no raw sensitive rejected values). Request ID returned in response header and technical logs. Security filters use same format where applicable. Health is a deliberate exception, returning aggregate health only.

| HTTP | Meaning | Example code |
|---|---|---|
| 400 | Malformed/invalid input | `VALIDATION_FAILED`, `INVALID_REQUEST` |
| 401 | Missing/invalid/expired authentication | `AUTH_REQUIRED`, `INVALID_CREDENTIALS`, `TOKEN_EXPIRED`, `REFRESH_INVALID` |
| 403 | Authenticated but action prohibited | `FORBIDDEN`, `SCOPE_REQUIRED`, `PASSWORD_CHANGE_REQUIRED` |
| 404 | Missing or inaccessible resource | `RESOURCE_NOT_FOUND` |
| 409 | Concurrent/stale or conflicting business state | `STALE_VERSION`, `STALE_STEP`, `STALE_REVISION`, `ALREADY_SUBMITTED`, `WORKFLOW_PAUSED`, `WORKFLOW_NOT_OPEN`, `ROUTE_UNAVAILABLE`, `WORKFLOW_NOT_CLEAN`, `NODE_IN_USE`, `INVALID_STATE`, `ASSIGNMENT_CONFLICT`, `LAST_SUPER_USER` |
| 413 | Request/file too large | `UPLOAD_TOO_LARGE` |
| 415 | Unsupported media | `UNSUPPORTED_MEDIA_TYPE` |
| 422 | Well-formed request cannot satisfy content/business requirements | `LETTER_NOT_READY`, `INVALID_TREE`, `INELIGIBLE_OCCUPANT`, `FILE_VALIDATION_FAILED` |
| 429 | Throttled | `RATE_LIMITED` |
| 500/503 | Unexpected failure / dependency unavailable | `INTERNAL_ERROR`, `SERVICE_UNAVAILABLE`, `SCANNER_UNAVAILABLE` |

Choose one stable code per semantic failure; detailed catalogue maintained in API docs and OpenAPI. Return generic messages for credential failures. No stack traces, SQL strings or private policy information. A nonterminal stale request never partially changes a Letter or review.

## 2. Public health and authentication

| Method and path | Request / result | Access |
|---|---|---|
| GET `/health` | `200 {"status":"UP"}` or `503 {"status":"DOWN"}` | Public, no details |
| GET `/auth/csrf` | Obtain CSRF token/cookie for auth operations; no-store | Public |
| POST `/auth/login` | `{username,password}`; access token and expiry, refresh HttpOnly cookie | Public + CSRF/throttle |
| POST `/auth/refresh` | Refresh cookie + CSRF header; rotated cookie and new access token | Valid refresh session |
| POST `/auth/logout` | Refresh cookie + CSRF header; revoke session, clear cookie, 204 (idempotent) | Cookie context |
| GET `/auth/me` | Current profile, role/unit, effective capabilities and own membership summary | Authenticated |
| POST `/auth/change-password` | `{currentPassword,newPassword}`; revoke sessions, clear cookie, require fresh login | Authenticated including forced-change account |

Token response proposal: `{"accessToken":"...","tokenType":"Bearer","expiresIn":600,"mustChangePassword":false}`. Cookie scoped to `/api/v1/auth`, HttpOnly, Secure in deployed environments, SameSite=Lax for same-site first-party deployment; never put refresh token in JSON/browser storage. Use a documented Spring Security CSRF token mechanism on login/refresh/logout and any cookie-authenticated mutation. Bearer-only business API does not accept refresh cookie as authority. Use strict allowed origins and explicit credentials configuration for local dev. A truly cross-site frontend would require a deliberate cookie/CSRF redesign; prefer same-site production routing. Store access token in memory; after reload obtain CSRF token then refresh. Client should serialize refresh requests across concurrent API failures and browser tabs to avoid token-reuse revocation. A forced-password-change account can use only designated auth/change-password functions until changed. Reuse detection invalidates refresh family; access JWT is short-lived, live account and credential checks enforce deactivation/reset immediately on later requests. Normal logout's existing JWT may remain valid until expiration (documented). No raw token values in logs or API documentation examples.

Public health aggregates DB, required media storage and scanner readiness when scanning is enabled (mandatory in demo/prod; disabled by default in native dev), with bounded probes and no component details, versions, hostnames or paths. If server is stopped, timeout/connection failure is equivalent to unavailable. Internal liveness/readiness endpoints separate and protected/network restricted. In dev with scanning intentionally disabled, aggregate UP does not imply uploads are available; an enabled scanner that is unavailable makes health DOWN. Health does not report whether individual workflows are paused or blocked; those are normal business states.

## 3. Authorization model for API consumers

Each request is evaluated against current account, permission, scope and actual responsibility. A permission is not blanket access. Super User can administer, not automatically read Letters or approve without assignment. HR scope applies to all affected units. `/auth/me` capabilities and `allowedActions` hints improve UI only; server revalidates every action. Ordinary users cannot inspect other users' complete permissions or audit records merely because of a shared unit/role/workflow.

Proposed initial capability families (exact fixed permission keys to finalize when implementing): `letter.create`, `letter.submit`, `letter.review`, `letter.edit_review`, `letter.read_history`, `letter.acknowledge`, `user.manage`, `user.transfer`, `access.grant_individual`, `access.historical_read_manage`, `workflow.occupant_manage`, `workflow.leaf_manage`, `workflow.pause`, `audit.read`. Required workflow capabilities must not be revoked in ways that strand operational node responsibilities, except emergency deactivation. Super User-only actions use protected authority checks, not user-supplied roles. HR delegated capabilities and selected/organization-wide scope are distinct. No generalized allow/deny override. No public role creation or registration. Exact catalogue and bootstrap role definitions belong to project security documentation and generated API permissions annotations.

Reading bases for Letters: authorship; current assigned reviewer (including blocked/paused reads); outstanding acknowledgement; specific current originating-node inherited rejected-Letter correction access; explicitly enabled historical-participant access; any separately approved wider reading policy (not in initial scope). Waiting reviewers and unrelated shared roles/units/workflows have no automatic access. Revisions and media follow the authorized Letter context; linked source/descendant requires independent authorization. Historical actors identified from actual recorded actions, never inferred from current occupancy.

## 4. Organization, accounts and access administration

All paths below prefixed `/api/v1`. SU = Super User; HR = authorized HR within scope and capability. GET operations return appropriately scoped DTOs; no password hashes, tokens or sensitive internal fields.

| Method/path | Request / behavior | Access |
|---|---|---|
| GET `/units` | Paginated units, scope-filtered for admin management | SU/HR; safe lookup for eligible consumers if needed |
| POST `/units` | `{name}` create ordinary flat unit | SU |
| PATCH `/units/{unitId}` | `{name,active}`; retire only when valid; designated HR cannot be removed | SU |
| GET `/roles` | Role summaries; filters as documented | SU/HR eligible lookup |
| POST `/roles` | `{key,displayName}` ordinary role | SU |
| PATCH `/roles/{roleId}` | `{displayName,active}`; key stable, safeguard role usage | SU |
| GET `/permissions` | Fixed catalogue and individually grantable flags, filtered as appropriate | SU/authorized HR |
| GET `/roles/{roleId}/permissions` | Role grants | SU/authorized HR only as needed for delegated functions |
| PUT `/roles/{roleId}/permissions` | `{permissionIds:[...]}` replace ordinary role grants atomically; protected capabilities excluded | SU |
| PUT `/roles/{roleId}/historical-reading` | `{enabled}` single narrow grant operation | SU / specifically delegated organization-wide HR |
| GET `/users` | Scoped filters: unit, role, account status, search | SU/HR |
| POST `/users` | `{username,displayName,unitId,roleId,temporaryPassword}` | SU; HR only eligible regular users in scope |
| GET `/users/{userId}` | Scoped account and current membership summaries | SU/HR |
| PATCH `/users/{userId}` | `{displayName,expectedVersion}` ordinary profile changes | SU/HR |
| POST `/users/{userId}/change-role` | `{roleId,expectedVersion,reason}`; validate all operational memberships | SU/HR eligible regular role |
| POST `/users/{userId}/transfer-unit` | `{unitId,expectedVersion,reason}`; both source/destination scope, preserve eligible memberships | SU/HR dedicated authority |
| POST `/users/{userId}/disable` | `{reason,expectedVersion}` emergency-capable; immediate account security, dependent route blocked | SU/HR allowed scope; protected account safeguards |
| POST `/users/{userId}/enable` | `{reason,expectedVersion}` validate eligibility; does not restore old ended occupancy | SU/HR permitted |
| POST `/users/{userId}/reset-password` | `{temporaryPassword,reason}`; revoke sessions, force change | SU/HR permitted regular account |
| GET `/users/{userId}/individual-permissions` | Allowlisted grants | SU/authorized HR |
| PUT `/users/{userId}/individual-permissions` | `{permissionIds:[...]}` only authority-allowed grants; preserve protected/nonmodifiable grants, fail invalid requests | SU/HR eligible users |
| PUT `/users/{userId}/historical-reading` | `{enabled}` narrow delegated grant; role grant still effective if individual removed | SU/authorized HR in scope |
| GET `/users/{userId}/hr-scope` | Scope kind + unit IDs | SU |
| PUT `/users/{userId}/hr-scope` | `{kind:"ALL_UNITS"|"SELECTED_UNITS",unitIds:[...]}`; `null` scope via DELETE | SU |
| DELETE `/users/{userId}/hr-scope` | Remove scope, not existing pause records | SU |

Protected Super User/HR delegation management uses the same guarded account/permission operations with SU-only policy; no generic arbitrary privilege endpoint. HR must never create/manage HR or Super User accounts, expand own scope or alter protected grants. Individual grant replacement must define exactly the caller-editable subset, not delete other grant categories. Planned departures use explicit occupant handover/retirement, not disable as normal shortcut. No hard delete of referenced identities. Exact unit/role retirement UI, password recovery, user self-service preferences beyond notification setting are deferred. Initial SU bootstrap occurs through documented operator procedure, not public API.

## 5. Workflow configuration and operational controls

Workflow detail includes ID/name/mode, active structural version, current active nodes with parent, required role, permitted occupant summary, derived availability, active pauses, and version precondition. Admin scope filters details; a regular participant uses own eligible workflow list, not unrestricted configuration access. Structural activation accepts a complete tree, not arbitrary parent/role edits on active rows. Every significant change includes reason and audit.

| Method/path | Request / behavior | Access |
|---|---|---|
| GET `/workflows` | Scoped administrative list, mode and unfinished count | SU/authorized HR |
| POST `/workflows` | `{name,nodes:[...]}` complete validated initial tree; starts CLOSED, open explicitly | SU |
| GET `/workflows/{workflowId}` | Current configuration and derived controls | SU/authorized HR, redacted as necessary |
| PATCH `/workflows/{workflowId}` | `{name,expectedVersion,reason}` metadata only | SU |
| GET `/workflows/{workflowId}/versions` | Structural version history | SU/authorized HR |
| GET `/workflows/{workflowId}/versions/{versionId}` | Historical tree and configuration context | SU/authorized HR |
| GET `/workflows/{workflowId}/changes` | Paginated config history; authorized metadata | SU/authorized HR |
| POST `/workflows/{workflowId}/activate-version` | `{expectedVersion,reason,nodes:[...]}` full tree; continuing node IDs supplied, new nodes use client keys | SU; clean only |
| POST `/workflows/{workflowId}/nodes` | `{parentNodeId,requiredRoleId,occupantUserId,expectedVersion,reason}` safe leaf | SU/HR scope covers new occupant and parent |
| POST `/workflows/{workflowId}/nodes/{nodeId}/retire` | `{expectedVersion,reason}` safe non-root leaf, no unfinished dependency | SU/HR affected scope |
| POST `/workflows/{workflowId}/nodes/{nodeId}/replace-occupant` | `{replacementUserId,expectedOccupantUserId,expectedVersion,reason}` | SU/HR both units, eligibility |
| POST `/workflow-occupant-swaps` | `{first:{workflowId,nodeId,expectedOccupantId,expectedVersion},second:{...},reason}` same- or cross-workflow swap; same validators and transaction | SU/HR all affected units |
| POST `/workflows/{workflowId}/drain` | `{expectedVersion,reason}` stops submissions only | SU |
| POST `/workflows/{workflowId}/end-draining` | `{expectedVersion,reason}` restores OPEN, leaves pauses | SU |
| POST `/workflows/{workflowId}/pauses` | `{expectedVersion,reason}` adds caller authority-class pause | SU/authorized HR full affected scope |
| POST `/workflows/{workflowId}/pauses/{pauseId}/lift` | `{expectedVersion,reason}` specific restriction only | SU; HR only HR pause with scope |
| GET `/workflows/{workflowId}/termination-impact` | Count and safe metadata of affected active instances, version | SU |
| POST `/workflows/{workflowId}/terminate` | `{expectedVersion,reason,confirm:true}`; irreversible termination and close | SU |
| POST `/workflows/{workflowId}/reactivate` | `{expectedVersion,reason}` CLOSED -> OPEN only valid clean configured tree; does NOT reopen Letters | SU |
| GET `/me/eligible-workflows` | Eligible memberships for submission, unavailable reasons without unrelated private metadata | Authenticated creator |

Use one swap operation with two node references, for same- or cross-workflow swaps. The initial scope requires validating both destinations, not a separate transfer engine. Replacement can fill a vacancy via `expectedOccupantUserId:null`; never skip missing step. New workflow nodes use unique request-local `clientKey`, optional existing stable `nodeId` for activation, `parentClientKey` (null at root), `requiredRoleId`, `occupantUserId`. Require exactly one root, acyclic connected tree, valid role/occupant and at most one node per user in workflow. Omitted prior node retired only during valid major activation; no active instance migration. Safe leaf changes keep structural version. Operation locks workflow and increments configuration version, including occupancy/control changes. Activation mode is not silently changed; draining/pauses survive unless explicit authorized action; closed cannot progress active instances. Termination closes and preserves previous terminal outcomes. Pending acknowledgements independent of workflow mode and pause. `reactivate` applies to the closed workflow configuration only, never to terminal Letters.

## 6. Letter and review API

Letter DTO contains `id`, author reference, `state` (DRAFT, UNDER_APPROVAL, APPROVED, REJECTED, TERMINATED), current authorized title/body/attachments, `createdAt`, and optional `draftVersion`, `currentRevisionId`, `instanceId`, `currentStepId` where applicable, plus safe `allowedActions` hints. State derived from instance existence/outcome; no client-managed status. Include source link only if independently readable. List summary excludes full body; detail includes full content, safe revision/history links. Current step is exposed only where authorized; waiting reviewer no independent access. Review-specific editor uses current saved revision and temporary UI changes; no reviewer Save endpoint.

| Method/path | Request / result | Access and constraints |
|---|---|---|
| GET `/letters` | Paginated authorized list; `view=mine|accessible|history`, optional state/search filters | Authenticated with applicable reading basis |
| POST `/letters` | `{title,body}` create independent draft; empty allowed during preparation | Creator capability |
| GET `/letters/{letterId}` | Current content and allowed actions | Valid reading basis |
| PUT `/letters/{letterId}/draft` | `{expectedVersion,title,body,attachmentIds:[...]}` complete mutable draft content | Original authorized author, draft only |
| POST `/letters/{letterId}/submit` | `{workflowId,expectedVersion}`; creates instance/revision and resolved route, or root-origin final approval | Author + eligible selected membership + open/available workflow |
| POST `/letters/{letterId}/verify` | `{expectedStepId,expectedRevisionId,changes?}`; verify and forward, optional meaningful content update | Current actionable non-root reviewer, edit capability for changes |
| POST `/letters/{letterId}/approve` | Same as Verify; terminal root approval | Current actionable root reviewer, edit capability for changes |
| POST `/letters/{letterId}/reject` | `{expectedStepId,expectedRevisionId,reason}`; ignore all unsaved editor fields | Current actionable reviewer incl. root; no edit save |
| POST `/letters/{letterId}/correct` | Create independent prefilled draft with rejected-source link; 201 | Rejected source; original author or eligible current originating replacement; read/create rights |
| POST `/letters/{letterId}/copy` | Create independent prefilled draft; 201 | Any authorized readable Letter plus create rights; no copied route/history |
| GET `/letters/{letterId}/revisions` | Paginated revision summaries | Valid reading basis |
| GET `/letters/{letterId}/revisions/{revisionId}` | Exact immutable content and attachment list | Valid Letter reading + revision belongs to Letter |
| GET `/letters/{letterId}/history` | Ordered resolved steps, decisions, actors, outcomes and relevant acknowledgements; no administrative audit details | Valid reading basis |

`changes` is either omitted (no edit) or an entire proposed content snapshot, e.g.:

```json
{
  "expectedStepId": "8f7a982a-b7d0-4553-8ace-8e23dfe47d1c",
  "expectedRevisionId": "110ec710-3be6-415b-87a3-82b823a60650",
  "changes": {
    "title": "Revised subject",
    "body": "Revised document content.",
    "attachmentIds": []
  }
}
```

The array is the complete ordered attachment set. Every ID must belong to the authorized current draft/revision or an unexpired READY upload staged by that actor for this Letter. No arbitrary cross-Letter attachment IDs. Existing current revision remains if no meaningful change; otherwise append new revision and record decision against it in one transaction. `changes` requires edit authority even if content later compares equal. Reject command does not parse/persist editor changes, only expected IDs and reason. Reviewer cannot save without Verify/Approve, creator cannot edit or withdraw after submission, no reopening or resubmission. Copy/correction is a separate Letter with no inherited approvals and chooses eligible workflow on its own submission. Correction does not automatically acknowledge prior outcome. Draft deletion/discard is not a confirmed requirement, so no DELETE Letter endpoint in initial contract. No terminal deletion.

## 7. Attachment API

| Method/path | Request / result | Access |
|---|---|---|
| POST `/letters/{letterId}/uploads` | Multipart field `file`; one JPEG/PNG/PDF; validates and scans synchronously, returns 201 metadata for ready staged file | Authorized draft author or current actionable reviewer with edit permission |
| DELETE `/letters/{letterId}/uploads/{fileId}` | Cancel unattached upload owned by caller in this Letter context; mark for cleanup, 204 | Upload owner and applicable edit authority; never deletes referenced file |
| GET `/letters/{letterId}/attachments/{fileId}` | Current draft/latest-revision attachment bytes | Letter reading + actual current association |
| GET `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` | Historical immutable attachment bytes | Letter reading + exact revision and file association |
| GET `/letters/{letterId}/uploads/{fileId}` | Preview own ready staged bytes; private/no-store | Upload owner + current edit authority; never serves quarantine |

Upload result example:

```json
{
  "id": "f052f5e7-ab6b-4fe9-b2cf-6d7dc40d8392",
  "originalName": "report.pdf",
  "mediaType": "application/pdf",
  "sizeBytes": 48210,
  "state": "READY",
  "expiresAt": "2026-12-01T09:00:00Z"
}
```

Upload is staged independently from content save. Only draft save or successful Verify/Approve associates the uploaded files. Submit snapshots saved draft associations. Rejected unsaved changes leave unused staged files for cleanup. Use contextual protected API; no direct storage path, no unauthenticated signed URL initially. Authorization header used for protected bytes (React can fetch blob then create/revoke object URL; native image tag must not expose bearer tokens in URL). PDF delivered as attachment by default, images inline with safe `Content-Type`, `X-Content-Type-Options: nosniff`, private/no-store and safe content disposition. Reject unsupported/oversize/malformed/scanner-failed files; disabled or unavailable scanner rejects actual uploads with HTTP 503 `SCANNER_UNAVAILABLE` in every runtime profile; no serving until READY. Proposed limits 10 MiB images, 25 MiB PDFs, 10 attachments, aggregate attached bytes 50 MiB; all configurable and documented at implementation. Staging expiry and cleanup grace configurable. No video/chunks/transcoding. Historical referenced bytes retained regardless of current attachment removal.

## 8. Work queues, acknowledgements and notifications

| Method/path | Request / result | Access |
|---|---|---|
| GET `/me/work-queue` | `kind=DRAFTS|REVIEWS|ACKNOWLEDGEMENTS`, paginated; actionable/blocked distinctions, inherited flag | Current user's authorized work only |
| GET `/me/work-queue/counts` | Counts by category, authorized before aggregation | Current user |
| GET `/me/acknowledgements` | Own outstanding tasks; optional completed-by-me history filter | Current user; no unrelated predecessor history |
| POST `/acknowledgements/{ackId}/complete` | Complete outstanding task, record actor/time; 200 | Current eligible occupant of participating node |
| GET `/settings/acknowledgement-policy` | Two independent booleans | SU |
| PUT `/settings/acknowledgement-policy` | `{requireRejectionAck,requireApprovalAck,reason}`; future outcomes only | SU |
| GET `/me/notification-preferences` | `{inAppEnabled}` | Current user |
| PUT `/me/notification-preferences` | `{inAppEnabled}` | Current user |
| GET `/me/notifications` | Paginated own optional messages, unread filter | Current user |
| POST `/me/notifications/{notificationId}/read` | Mark own message read, 204 | Current user |

Work queues query existing draft/step/ack records, no generic task table. Waiting steps never actionable; paused/path-blocked current reviews identifiable and readable by current assignee. Pending acknowledgements follow replacement, while original actor remains in history. Acknowledgement completion does not change Letter state, does not correct or reopen it, allowed even while closed/paused/draining provided actor eligible. Retirement resolves tasks as NO_LONGER_REQUIRED, never fabricated completion. Switches default on; no retroactive cancellation. Notifications optional and best effort; read status is not acknowledgement, opt-out never removes tasks, notification links reauthorize. Initial preference and event set proposed, not a general channel delivery engine.

## 9. Administrative audit API

| Method/path | Request / result | Access |
|---|---|---|
| GET `/audit-events` | Paginated `actorId`, `targetKind`, `targetId`, `action`, `from`, `to` filters; safe event metadata/context | SU/authorized HR with all affected units covered |
| GET `/audit-events/{eventId}` | Authorized historical event, actor snapshot, reason, scoped before/after context | SU/authorized HR full scope |

No document content or file bytes in administrative audit. Events have immutable ID/time/actor/target/action, reasons as required. HR with incomplete scope cannot retrieve full event; no unit associations does not imply permission. Administrative audit not a technical log reader. Letter's business history is separate, served by `/letters/{letterId}/history` under Letter authorization. Technical logs and internal health details not exposed through public API.

## 10. Consumer walkthroughs

### Create and submit

1. Login, inspect `/auth/me`, create a draft.
2. Upload files to the draft and save complete draft with current `expectedVersion` and attachment IDs.
3. Fetch eligible workflows, select one, submit using current draft version.
4. Server atomically creates initial immutable revision and resolved route, removes mutable draft, and returns active or root-origin approved Letter. Refresh work queue.

### Review with or without edits

1. Read current queue and Letter detail; get expected step/revision identifiers.
2. If authorized, stage attachments or edit locally; no reviewer save.
3. Verify or Approve with optional full `changes`; server persists meaningful changes and decision together. Reject sends reason + expected IDs only, never applies edits.
4. On 409 reload Letter/queue; do not blindly resubmit. If access has ended, handle 404/403 and remove item from actionable queue.

### Correct rejection

Read rejected Letter if authorized (including current originating-node replacement), optionally acknowledge if task exists, then `POST /correct` creates a new independent draft. Select eligible workflow at later submission. Prior rejection remains immutable and acknowledgement is not automatically completed.

### Staffing change

Fetch authorized workflow configuration and current version. Replace occupant with eligible user or swap two explicit nodes; server checks both affected scopes/roles, closes/opens occupancy periods atomically and records history. Existing pending work derives new occupant, completed actors unchanged. Re-fetch configuration after conflicts.

## 11. Documentation and implementation acceptance

The API folder should be usable without reading Java code: `README.md` (quick start), `AUTHENTICATION.md`, `CONVENTIONS.md`, `ERRORS.md`, `EXAMPLES.md`, generated `openapi.json` and optionally a compact access/authorization guide. OpenAPI contains actual paths, schemas, security schemes, operation-level permissions, errors and examples. Export from implemented Springdoc contract and check for drift in CI; do not maintain a second handwritten endpoint catalogue after implementation. Swagger UI in dev/demo restricted where appropriate, production access restricted or disabled. No invented URLs or example passwords. Explain token refresh, error recovery, attachment staging, stale preconditions, policy-dependent acknowledgement, scope and authorization boundaries clearly.

Design-only remaining items: exact permission keys, final DTO property schema/limits, bootstrap and password recovery, exact role/unit retirement behavior, optional notification events, exact deployment origins/keys/secrets. New technical decisions proposed: one general swap endpoint, `/reactivate` for closed workflow, plain-text body, ordered attachments, opaque UUIDs, page defaults, token lifetimes, optional in-app notification preference, upload limits and forced-password-change bootstrap. Choose final names consistently before generating OpenAPI. No migrations or APIs have been built or tested yet.
