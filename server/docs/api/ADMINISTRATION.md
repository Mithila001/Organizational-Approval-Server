# Lifecycle, personal work and administrative audit

All paths are relative to `/api/v1` and require a bearer access token. List requests accept zero-based `page` (default 0) and `size` (default 20, maximum 100). List responses have `items`, `page`, `size`, `totalItems` and `totalPages`.

## Workflow lifecycle

| Request | Access and response |
|---|---|
| POST `/workflows/{workflowId}/activate-version` | Super User. Send `expectedVersion`, `reason` and a full `nodes` tree. Returns 200 with `id`, `name`, `mode`, new `versionId` and configuration `version`. |
| POST `/workflows/{workflowId}/nodes/{nodeId}/retire` | Super User or HR with `workflow.leaf_manage` and scope covering the node and its parent. Send `expectedVersion` and `reason`. Returns 204. |
| GET `/workflows/{workflowId}/termination-impact` | Super User. Returns 200 with `workflowId`, `version`, `mode` and advisory `affectedInstances`. |
| POST `/workflows/{workflowId}/terminate` | Super User. Send `expectedVersion`, `reason` and `confirm: true`. Returns 200 with the same fields as impact, using the actual affected count and the new configuration version. |

Use the configuration `version` from workflow detail, distinct from the numbered structural version. Reasons are nonblank and at most 1,000 characters. Read the workflow again after `409 STALE_VERSION` and review changes before resubmitting.

Each activation node specifies `clientKey`, `parentClientKey` (null at the root), `requiredRoleId` and `occupantUserId`. Set `nodeId` for continuing responsibilities and omit it for new ones. The full tree requires one root, unique client keys and occupants, and eligible staffing. All unfinished instances, including paused or blocked instances, prevent activation with `409 WORKFLOW_NOT_CLEAN`. Activation preserves existing operational mode and pauses. Omission retires the node and cancels its outstanding acknowledgements. Pending acknowledgements at continuing nodes survive activation and follow their eligible occupant.

Retirement is for a current non-root leaf without any unfinished required stage. An origin that already submitted its Letter may qualify. `409 NODE_RETIREMENT_CONFLICT` means the node still has a dependency or its shape requires structural activation. A vacancy uses the most recent recorded assignment unit for scope. A node without reliable unit history requires a Super User. History records resolved tasks as `NO_LONGER_REQUIRED`; completed acknowledgements retain their recorded actor and time.

For emergency termination, refresh the preview, explicitly confirm and supply an operational reason.

```json
{"expectedVersion":12,"reason":"Suspend processing while the workflow configuration is reviewed.","confirm":true}
```

A concurrent decision can change the actual affected count. The command terminates remaining active instances in one transaction, preserves prior terminal outcomes and closes the workflow. Terminated Letter history includes its termination change ID and reason. Reactivation can open the workflow to future submissions. It leaves terminated Letters terminal.

## Work queue and notifications

- `GET /me/work-queue?kind=DRAFTS|REVIEWS|ACKNOWLEDGEMENTS` returns work of the selected kind. Each item has `id` (Letter, step or task ID respectively), `letterId`, `createdAt`, `actionable`, `inherited` and a nullable `restriction`. Drafts sort by update time, reviews by the time the step became current, and acknowledgements by creation time. IDs break timestamp ties.
- `GET /me/work-queue/counts` returns `drafts`, `reviews` and `acknowledgements` for the caller across all pages. Current paused or blocked reviews count as work. Their restrictions are `WORKFLOW_PAUSED`, `ROUTE_UNAVAILABLE` or `WORKFLOW_CLOSED`. Waiting steps are absent. A review is inherited when the current occupancy began after the step became current and the assignee did not own it at that time. An acknowledgement is inherited when a different actor performed the participating step.
- `GET /me/notification-preferences` and `PUT /me/notification-preferences` read and return `{"inAppEnabled":true}` or `false` for the caller. The default is enabled. Updates affect future delivery. Existing messages and workflow responsibilities remain available.
- `GET /me/notifications` pages the caller's messages. Omit `unread` for all, use `true` for unread and `false` for read. Messages contain `id`, `eventKey`, `letterId`, `createdAt` and nullable `readAt`.
- `POST /me/notifications/{notificationId}/read` marks an owned message read and returns 204. Repeating it preserves the original read time. The acknowledgement completion endpoint records workflow acknowledgement independently.

Event keys are `REVIEW_READY`, `RESPONSIBILITY_INHERITED`, `LETTER_APPROVED`, `LETTER_REJECTED` and `WORKFLOW_TERMINATED`. The current eligible reviewer receives review notices. The Letter author receives outcome and termination notices. The new eligible assignee can receive notices about inherited work. Notifications are best effort and written after the business transaction commits. A message may appear late or be absent. Open `/letters/{letterId}` to retrieve the current authorized view. Staffing, scope or workflow changes may make a linked Letter unreadable.

## Audit

`GET /audit-events` supports `actorId`, `targetKind`, `targetId`, `action`, and ISO-8601 UTC timestamps `from` (inclusive) and `to` (exclusive). `GET /audit-events/{eventId}` returns the same event representation with `id`, nullable `actorId`, `action`, `targetKind`, nullable `targetId`, `occurredAt`, nullable `reason`, `actorSnapshot`, `context` and `affectedUnits`. Snapshot and context fields depend on the event type. Lists sort newest first and filter scope before counting.

Super Users can read the administrative stream. HR requires `audit.read` and coverage of every affected unit recorded at the event. Events with no affected unit are Super User only. A scoped-out event returns 404 to an otherwise authorized HR caller. Audit records administrative metadata and actor snapshots. Use the [Letter history route](LETTERS.md) for contextual actions, revisions and acknowledgements.
