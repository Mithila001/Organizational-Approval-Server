# Letters, review and attachments

Use bearer authentication on every route. Paths below are relative to `/api/v1`.

| Method and path | Behavior |
|---|---|
| POST `/letters` | Create a draft with optional `title` and `body`. Requires `letter.create`. Returns 201 and a Letter Location. |
| GET `/letters` | Page Letters by `view=accessible\|mine\|history`. The default includes every readable Letter. `mine` selects authored Letters. `history` selects actual participation with a role or individual historical-reading grant. Filter by `state` or a case-insensitive title substring `search`. |
| GET `/letters/{letterId}` | Read the current saved content, ordered attachments, and action hints. A draft has `draftVersion`. A submitted Letter has `instanceId` and `currentRevisionId`. The current assignee also gets `currentStepId`. |
| PUT `/letters/{letterId}/draft` | Replace the full draft content and ordered attachments at `expectedVersion`. Requires authorship and `letter.create`. |
| POST `/letters/{letterId}/submit` | Submit the saved draft using `{workflowId, expectedVersion}`. Returns the submitted detail. |
| POST `/letters/{letterId}/verify` | Verify the current non-root step, with optional complete `changes`. |
| POST `/letters/{letterId}/approve` | Approve at the current root, with optional complete `changes`. |
| POST `/letters/{letterId}/reject` | Reject the latest saved revision using `{expectedStepId, expectedRevisionId, reason}`. Extra editor fields are ignored. |
| POST `/letters/{letterId}/copy` | Copy the readable current snapshot to a new draft. Returns 201 and its Location. |
| POST `/letters/{letterId}/correct` | Create a draft from the rejected Letter as its original author or current eligible originating-node occupant. Returns 201 and its Location. |
| GET `/letters/{letterId}/revisions` | Page immutable revision summaries newest first. |
| GET `/letters/{letterId}/revisions/{revisionId}` | Read an exact revision, its author snapshot, and ordered attachment metadata. |
| GET `/letters/{letterId}/history` | Read the resolved route, recorded decisions, recorded actors, outcome, and acknowledgement history. |
| POST `/letters/{letterId}/uploads` | Stage one validated JPEG, PNG, or PDF in multipart field `file`. Malware scanning occurs only when enabled. Returns 201 and a preview Location. |
| GET or DELETE `/letters/{letterId}/uploads/{fileId}` | Preview or cancel your own unexpired, unattached staged file while you have edit authority. Cancellation returns 204. |
| GET `/letters/{letterId}/attachments/{fileId}` | Stream a current saved attachment through its readable Letter. |
| GET `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` | Stream the file when it belongs to that exact revision of a readable Letter. |

Lists use `page` and `size` with defaults 0 and 20 and a maximum size of 100. Letter states are `DRAFT`, `UNDER_APPROVAL`, `APPROVED`, `REJECTED`, and `TERMINATED`. Letter summaries omit the body. Drafts start at version 0. Each PUT advances the version. The server trims the title and preserves body whitespace. The title and body limits are 250 and 100,000 UTF-16 code units.

Authorship, current review assignment, an outstanding acknowledgement, and responsibility for a rejected Letter at its originating node each confer contextual access. The historical-reading grant also requires an actual recorded action on the Letter. A waiting reviewer, HR administrator, or Super User needs an independent reading basis. Pause or a blocked downstream stage preserves the current reviewer's reading access. A linked source is exposed as `rejectedSourceId` only if the caller can independently read it.

## Submit and review

1. Save a nonblank title and body. Read `/me/eligible-workflows` and POST the chosen workflow ID with the saved draft version. The server uses the current route at submission. An originating root returns `APPROVED` immediately, with Submit and Auto-approve recorded against the same first revision and step.
2. For review, use `currentStepId` and `currentRevisionId` from the latest detail. Verify and approve accept the same request. Omit `changes` to keep the saved content. Supply a complete snapshot only with `letter.edit_review`:

   ```json
   {
     "expectedStepId": "8f7a982a-b7d0-4553-8ace-8e23dfe47d1c",
     "expectedRevisionId": "110ec710-3be6-415b-87a3-82a823a60650",
     "changes": {
       "title": "Updated subject",
       "body": "Updated Letter text.",
       "attachmentIds": []
     }
   }
   ```

3. The decision receipt contains `letterId`, `stepId`, `revisionId`, `decision`, and the resulting Letter `state`. An unchanged snapshot reuses the saved revision. A meaningful edit creates one revision and records the decision against it. Rejection accepts the two expected IDs and a nonblank `reason` of up to 1,000 characters. The receipt points to the saved revision even if the client sent extra unsaved editor data.
4. For correction, POST to `/correct` without a body. The returned draft belongs to the caller and still needs a workflow selection on submission. Correction and acknowledgement are independent operations. An ordinary copy also starts a new draft with its own version and contains no source link.

## Acknowledge an outcome

`GET /me/acknowledgements` lists outstanding responsibilities for the caller. Use `completed=true` for tasks personally completed by the caller. The response is paginated. `inherited` identifies a task derived from a step that someone else performed. POST to `/acknowledgements/{ackId}/complete` without a body to record completion. An eligible current occupant can complete an outstanding task while the workflow is paused, blocked, draining, or closed.

Super Users can GET `/settings/acknowledgement-policy` and PUT `{requireRejectionAck, requireApprovalAck, reason}` to the same path. Both switches default on and apply at the time of a future outcome. Each participating step contributes at most one task. The root-origin case contributes one task, even though it records two actions.

## Staging and saving

1. POST multipart with exactly one file under the field name `file`. A successful upload returns metadata like this:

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

2. Preview through the upload Location if needed. Draft authors and current actionable reviewers with edit permission can stage files. PUT drafts with the entire attachment ID list in display order. Reviewers send this list inside `changes` on verify or approve.

   ```json
   {
     "expectedVersion": 0,
     "title": "Budget review",
     "body": "Please review the attached report.",
     "attachmentIds": ["f052f5e7-ab6b-4fe9-b2cf-6d7dc40d8392"]
   }
   ```

3. After saving, use the contextual `/attachments/{fileId}` path. Cancel unused uploads or let them expire after 24 hours by default. Removing a file from a draft means omitting it from the next complete PUT. An attachment referenced by a retained revision keeps its immutable bytes.

Byte responses use a verified media type, `X-Content-Type-Options: nosniff`, `Cache-Control: private, no-store`, and a server-generated disposition filename. Images are inline and PDFs are attachments. Browser clients can fetch with the bearer header, display an object URL and revoke it when finished.

## Error responses

Errors use RFC 9457 with an application `code` and request ID.

| Status | Code | Situation |
|---|---|---|
| 400 | `INVALID_REQUEST` | Invalid draft input, duplicate attachment IDs, or invalid multipart structure |
| 403 | `FORBIDDEN` | Missing create or edit capability |
| 404 | `RESOURCE_NOT_FOUND` | Missing or unreadable Letter/file context |
| 409 | `STALE_VERSION`, `ALREADY_SUBMITTED` | The draft version or submission state changed |
| 409 | `STALE_STEP`, `STALE_REVISION` | The expected current step or revision changed |
| 409 | `WORKFLOW_NOT_OPEN`, `WORKFLOW_PAUSED`, `ROUTE_UNAVAILABLE` | The workflow currently blocks submission or progression |
| 409 | `INVALID_STATE` | The decision or acknowledgement is no longer available in the current state |
| 422 | `LETTER_NOT_READY` | Submission or edited review content requires a nonblank title and body |
| 413 | `FILE_TOO_LARGE` | File type or multipart request exceeded its byte cap |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Unsupported signature or explicit type mismatch |
| 422 | `INVALID_FILE`, `MALWARE_DETECTED` | Malformed or disallowed bytes, or detection by the scanner |
| 422 | `INVALID_ATTACHMENT`, `ATTACHMENT_LIMIT` | File unavailable for this draft, or attachment count or aggregate exceeded |
| 429 | `RATE_LIMITED` | Upload concurrency or request quota exceeded |
| 503 | `SCANNER_UNAVAILABLE`, `STORAGE_UNAVAILABLE` | Enabled scan unable to complete, or storage unavailable |

Example response for a stale save:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "The draft has changed.",
  "instance": "/api/v1/letters/f052f5e7-ab6b-4fe9-b2cf-6d7dc40d8392/draft",
  "code": "STALE_VERSION",
  "requestId": "550e8400-e29b-41d4-a716-446655440000"
}
```

After a stale response, reload the Letter if you still have access and reconcile your edits against the new saved state before retrying. [Media limits and retention](../project/MEDIA.md)
