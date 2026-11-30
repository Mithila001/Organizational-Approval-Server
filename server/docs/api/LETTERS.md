# Letters, review and attachments

All paths are relative to `/api/v1` and require bearer authentication.

| Method and path | Behavior |
|---|---|
| POST `/letters` | Create a draft with a fixed `workflowId`, optional `title` and `body`. |
| PUT `/letters/{letterId}/draft` | Save the creator's draft with `expectedVersion`, content and ordered `attachmentIds`. |
| DELETE `/letters/{letterId}?expectedVersion=...` | Delete the creator's unsubmitted draft. Requires `letter.delete_draft`. |
| GET `/me/workspaces/{workflowId}/entries` | List eligible Entry purposes and their availability. |
| POST `/letters/{letterId}/submit` | Supply `expectedVersion` and, when necessary, an `entryId`. |
| POST `/letters/{letterId}/actions` | Supply `taskId`, `expectedRevisionId`, an action, an optional complete content snapshot and a policy-controlled reason. |
| POST `/letters/{letterId}/resubmissions` | Create a new draft from an authorized finalized Letter and `sourceRevisionId`. |
| GET `/letters/{letterId}`, `/revisions`, `/revisions/{revisionId}`, `/history` | Read the visible revision and authorized history. |
| POST `/letters/{letterId}/uploads` | Stage a scanned file. Active editing requires `taskId` and `expectedRevisionId` query parameters. |
| GET or DELETE `/letters/{letterId}/uploads/{fileId}` | Preview or cancel the creator's or task editor's staged file, using the same task context. |
| GET `/letters/{letterId}/attachments/{fileId}` | Download an attachment of the visible revision. |
| GET `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` | Download an attachment from an authorized revision. |
| GET `/me/delivery-acknowledgements` | List the caller's personal delivery acknowledgements. |
| POST `/delivery-acknowledgements/{ackId}/complete` | Complete the caller's personal acknowledgement. |

Submission pins a published workflow version. Each action applies all matching edges, with the explicitly selected continuing edge retaining the original Letter. Additional human destinations create independent derived Letters in the same execution group. A continuing END finalizes an approval or rejection, while Submit and Verify produce neutral completion. Delivery work is durable and does not delay Letter finality.

A creator can read their own human-created Letter. Reviewers see their current responsibility and history allowed by the pinned policy. Former participants see the revisions received and committed in their tasks, or the full committed history when that policy is configured. Snapshot deliveries show their delivered revision and status. Live deliveries follow the current committed revision of the same Letter. Notification-only deliveries do not grant content access.

A reviewer may change content only during an editable task action. Upload reservations are tied to the task and expected revision. Staged content becomes visible when its action commits. A disabled or unavailable scanner returns `503 SCANNER_UNAVAILABLE`.
