# Letters, workspaces and received references

All routes below are relative to `/api/v1` and require a live ordinary bearer principal. `letter.read` is necessary for Letter content. A notification-only personal acknowledgement can be available with `letter.acknowledge` alone.

## Personal workspaces

`GET /me/workspaces` accepts `search`, `sort=name|outstanding`, `direction=ASC|DESC`, `page`, and `size`. It returns one row per stable workflow identity across current, draining and retained historical relationships. Workflow management scope alone does not create a personal workspace.

A row contains `id`, `name`, `currentVersionId`, `historyOnly`, `hasDocumentAccess`, `availability`, `outstandingResponsibilities`, `queueUrl`, `lettersUrl`, and `entriesUrl`. Historical readers remain present after staffing ends while their live Letter authority and pinned history grant still apply. `lettersUrl` is absent for a metadata-only workspace. Use `/me/workspaces/{workflowId}/entries` for current eligible submission purposes; it returns `{id,label,available}` entries and requires the creation/submission capabilities.

## Unified work queue

`GET /me/work-queue` requires `workflowId`. Optional filters are `kind=DRAFT|HUMAN_TASK|ACKNOWLEDGEMENT`, `availability`, and `search`. Omit `kind` to obtain the combined collection. Sort keys are `createdAt` (default, descending), `updatedAt`, `title`, and `kind`; standard page/size/direction apply.

Each item is a **responsibility**, with its own `id` and `kind`. Fields include workflow identity/name, pinned `versionId`, `responsibilityLabel`, safe title, timestamps, availability and reason, `allowedActions`, `inherited`, and authorized Letter/revision/delivery IDs. Drafts expose `draftVersion`. The `id` of a human row is the shared `taskId`; the `id` of an acknowledgement row is that recipient's `ackId`. Several rows can refer to the same Letter. A derived human task has `inherited=true`, without granting the source creator access to that child.

Availability codes are `AVAILABLE`, `WORKFLOW_SUSPENDED`, `VERSION_SUSPENDED`, `ADMISSION_CLOSED`, `COVERAGE_UNAVAILABLE`, `CAPABILITY_UNAVAILABLE`, `SOURCE_UNAVAILABLE`, and `WORKFLOW_TERMINATED`. An unavailable retained draft or task remains visible while its relationship is authorized. Draft save/delete actions may remain possible even when submission is blocked. Acknowledging an already delivered personal obligation is independent of workflow execution suspension.

A metadata-only acknowledgement omits `letterId`, `title`, `deliveryId`, `visibleRevisionId`, and `detailUrl`; the label/workflow and acknowledgement ID are sufficient to complete it. Informational receipts are not queue tasks. Notification read status does not complete an acknowledgement.

`GET /me/work-queue/counts` requires `workflowId` and accepts the same `kind`, `availability`, and `search` filters. It returns `{total,drafts,humanTasks,acknowledgements}` over exactly the same authorized population. Do not sum counts from independently paged branches or collapse responsibilities by Letter ID.

## Authorized Letter collection and history

`GET /letters` requires `workflowId`. Filters are `relationship=created|reviewed|received`, `state=DRAFT|ACTIVE|APPROVED|REJECTED|NEUTRAL|TERMINATED`, `from` (inclusive creation timestamp), `to` (exclusive creation timestamp), and `search`. Sort keys are `createdAt` (default descending), `updatedAt`, `title`, and `state`; standard page/size/direction apply.

Each row contains its stable `id`, workflow identity/name, authorized title and state, creation/update timestamps, `visibleRevisionId`, optional `draftVersion`, applicable relationships, `detailUrl`, and an own-receipt `deliveriesUrl` when relevant. `created` means an actual human-created draft or resubmission. A copied `author_user_id` on a system-derived Letter does not create that relationship.

The visible revision is selected **before search, sort, state filtering, and counts**. An actor with only a fixed receipt cannot discover a later private title by searching it. A limited prior participant can read received/committed revisions; full committed history requires the version's historical policy and a qualifying relationship. There is no automatic parent/child/family visibility. Temporary suspension does not revoke authorized history, while account/read-authority loss does.

`GET /letters/{letterId}` returns visible content, allowed actions and the Letter's fixed `workflowId`. Use the authorized returned workflow identity rather than an arbitrary navigation query parameter. `/revisions` returns bounded authorized revision summaries; `/revisions/{revisionId}` returns immutable content and attachment metadata. `/history` returns a paged collection using `page`, `size`, `search` over event type, and `direction`. Events include permitted decisions with continuing checkpoint IDs, terminal outcome, and the caller's delivery/acknowledgement events. Hidden decisions, arbitrary audit JSON and another recipient's acknowledgement details are not exposed.

## Delivery context

`GET /letters/{letterId}/deliveries` lists the caller's authorized received references with standard pagination, `search` over responsibility label, and `sort=deliveredAt|label`. Each receipt preserves `deliveredRevisionId`, `deliveredState`, `deliveredAt`, reference/acknowledgement modes, version, own acknowledgement state, and current allowed `visibleRevisionId`/`visibleState`.

`GET /letters/{letterId}/deliveries/{deliveryId}` returns `{delivery,content}`. `content` has the immutable revision-detail shape. **SNAPSHOT always opens the delivered revision**, even when another relationship separately permits a newer revision. LIVE follows the current committed revision of the same Letter while preserving original delivered metadata. Use the returned revision ID for attachments. A generic `/letters/{id}` link may intentionally show a newer independently authorized revision; it is not interchangeable with a fixed receipt link.

## Commands and concurrency

| Method and path | Request/behavior |
|---|---|
| `POST /letters` | `{workflowId,title?,body?}`; creates an owned draft with a fixed workflow identity. |
| `PUT /letters/{letterId}/draft` | `{expectedVersion,title,body,attachmentIds}`; saves a complete draft snapshot. |
| `DELETE /letters/{letterId}?expectedVersion=...` | Deletes an owned unsubmitted draft; requires `letter.delete_draft`. |
| `POST /letters/{letterId}/submit` | `{expectedVersion,entryId?,reason?}`; supply an Entry when several purposes are eligible. |
| `POST /letters/{letterId}/actions` | `{taskId,expectedRevisionId,action,content?,reason?}`; action is `SUBMIT`, `VERIFY`, `APPROVE`, or `REJECT` as allowed at that task. Optional `content` is a complete `{title,body,attachmentIds}` snapshot. |
| `POST /letters/{letterId}/resubmissions` | `{sourceRevisionId}`; creates a new draft from an authorized finalized Letter according to its current/source version policy. |
| `POST /delivery-acknowledgements/{ackId}/complete` | Optional `{reason}`; completes only the caller's personal obligation. |

Letter bodies are strings of at most 100,000 characters. An unprefixed body is plain text. A body beginning with `oas-richtext-v1` followed by a newline contains restricted HTML. The server sanitizes this content on write and when returning stored content. Supported elements are paragraphs, line breaks, bold, italic, underline, strike, heading levels 2 and 3, lists, blockquotes, spans and marks. Formatting uses the fixed size, color, highlight and alignment classes offered by the Letter editor. Other attributes and embedded content are removed. Drafts may be empty, while submission requires a title and meaningful body text.
| `GET /me/delivery-acknowledgements` | Bounded own acknowledgement array; `completed=false|true`, `page`, `size`. |

Submission pins a published version. Each action applies all matching edges; the continuing edge retains the original Letter and additional human destinations create independent derived Letters. A continuing End records approval/rejection, or neutral completion for Submit/Verify. Durable delivery processing can finish after the Letter outcome is committed. A later LIVE revision does not regenerate an already completed personal acknowledgement.

Read `/me/runtime-metadata` for the current reason mode. `OFF` rejects nonblank text; `OPTIONAL` accepts absent text; `REQUIRED` needs a nonblank reason. Send no invented reason and do not automatically replay a rejected stale action. Refresh the task/revision and ask the user to confirm intent.

## Private attachments

Upload exactly one multipart part named `file` to `POST /letters/{letterId}/uploads`. Review editing supplies `taskId` and `expectedRevisionId` query parameters. `GET` or `DELETE /letters/{letterId}/uploads/{fileId}` previews/cancels an owned staged upload with the same context. Reservations become visible only when the draft/action snapshot commits.

Download committed media through `/letters/{letterId}/attachments/{fileId}` or `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` with bearer authentication. Authorization checks the Letter, exact revision and file association. Possessing a storage UUID does not grant access. For receipt navigation, prefer the receipt's exact visible revision path. Profile photographs have separate ownership and cannot reuse Letter media as a shortcut.

Responses use private/no-store caching and nosniff headers. Supported Letter formats, scan policy, byte limits and retention are documented in [Media](../development/MEDIA.md). Scanner-enabled upload failure returns `503 SCANNER_UNAVAILABLE`; invalid files and limits have structured errors.

Draft submission options are available at `GET /letters/{letterId}/submission-options`. The response uses the draft?s applicable workflow version and current eligibility. Letter detail includes `canEditForDecision`, which describes the current authorized task and checkpoint; writes still validate current authority and revision.
