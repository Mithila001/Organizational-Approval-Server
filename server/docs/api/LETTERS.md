# Letter drafts and attachments

Use bearer authentication on all operations. Paths below are relative to `/api/v1`.

| Method and path | Phase 04 behavior |
|---|---|
| POST `/letters` | Create a draft with `{ "title": "", "body": "" }`. Requires `letter.create`. Returns 201 and a Letter Location. |
| GET `/letters` | Paginate your drafts. `view=mine` and `view=accessible` (default) return the same authored drafts. `view=history` and non-DRAFT state filters return empty pages. `search` is a case-insensitive title substring. |
| GET `/letters/{letterId}` | Read your draft, including body, ordered attachment metadata, `draftVersion` and `allowedActions`. |
| PUT `/letters/{letterId}/draft` | Replace the full draft content and ordered attachments at the supplied version. Requires ownership and `letter.create`. |
| POST `/letters/{letterId}/uploads` | Stage one scanned JPEG, PNG or PDF via multipart field `file`. Returns 201 and a preview Location. |
| GET `/letters/{letterId}/uploads/{fileId}` | Preview your unexpired staged file while you have draft edit access. |
| DELETE `/letters/{letterId}/uploads/{fileId}` | Cancel your own unattached upload in this Letter. Returns 204. |
| GET `/letters/{letterId}/attachments/{fileId}` | Stream an attachment that is currently associated with your readable draft. |
| GET `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` | Returns 404 during Phase 04. Historical byte access arrives with submitted-Letter authorization in Phase 05. |

Drafts start at version 0. Each successful PUT increments the version. The server trims the title and preserves body whitespace. The title and body limits are 250 and 100,000 UTF-16 code units respectively. Both can be empty while preparing a draft. Lists omit the body and use the standard pagination envelope. UI action hints reflect draft edit and upload capabilities. Submitted views, workflow progression and review upload authorization are Phase 05 work. Review attachment changes will be associated through Verify or Approve as part of their complete content snapshots.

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

2. Preview through the upload Location if needed. PUT the draft with the entire attachment ID list in display order:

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
| 409 | `STALE_VERSION` | The draft changed before save or while an upload was in progress |
| 413 | `FILE_TOO_LARGE` | File type or multipart request exceeded its byte cap |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Unsupported signature or explicit type mismatch |
| 422 | `INVALID_FILE`, `MALWARE_DETECTED` | Malformed or disallowed bytes, or detection by the scanner |
| 422 | `INVALID_ATTACHMENT`, `ATTACHMENT_LIMIT` | File unavailable for this draft, or attachment count or aggregate exceeded |
| 429 | `RATE_LIMITED` | Upload concurrency or request quota exceeded |
| 503 | `SCANNER_UNAVAILABLE`, `STORAGE_UNAVAILABLE` | Scan disabled or unable to complete, or storage unavailable |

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

Refresh the draft and reconcile the changes before retrying a stale PUT. [Media limits and retention](../project/MEDIA.md)
