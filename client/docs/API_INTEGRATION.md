# Client API integration

The frontend consumes the backend's versioned REST API at `/api/v1`. This guide explains request ordering and navigation behavior that cannot be inferred from an endpoint list alone. The backend is authoritative for every business action and visibility decision. See [Development](../../server/docs/project/DEVELOPMENT.md) for Java 25/PostgreSQL 18 startup, explicit organization initialization and development fixtures. The client uses the current graph backend; former tree/HR APIs are not a compatibility contract. See [client architecture](ARCHITECTURE.md) for mounted source paths.

## Authenticate and establish organization state

1. Fetch `/auth/csrf` with cookies enabled; send the returned token in `X-XSRF-TOKEN` for login, refresh and logout. Keep the bearer access token in memory. Serialize refresh across tabs and concurrent requests.
2. Read `/auth/me`. Handle forced password change first, then sign in again after changing it. Identity/role/capabilities/scope are current server facts, not client claims.
3. Protected setup uses `/system/setup`, organization metadata, unit/role/delegation configuration, optional profile-field definitions and reason policies. Show `/system/setup/readiness` issues and finalize using the current organization version. Ordinary work is available only after `ACTIVE`.
4. Load `/me/runtime-metadata` for applicable reason modes. A policy mismatch requires a refresh and user decision before a retry.

Protected Super User screens are separate from ordinary business participation. Do not provide Letter shortcuts merely because someone can administer roles, staffing, audit or system operations.

## Personal navigation

Load `/me/workspaces` for the sidebar/context selector. One workspace is one stable workflow identity; current/draining tasks remain together while each task exposes its pinned version. Keep `historyOnly` entries visible for retained reading. Use the actual **`workflowId`** query parameter; `workspaceId` is not an API parameter.

For a selected workflow, request `/me/work-queue?workflowId=...` and `/me/work-queue/counts?workflowId=...` with the same search/kind/availability filters. Omit kind for the unified collection. Display DRAFT, HUMAN_TASK and ACKNOWLEDGEMENT as distinct responsibilities. Use returned titles/workflow labels directly. Pagination is over the full authorized union, so do not fetch each kind then concatenate pages or collapse several rows by Letter ID.

Use `id` as task ID for HUMAN_TASK and as acknowledgement ID for ACKNOWLEDGEMENT. Show availability separately from kind; unavailable work can still belong to the user. A metadata-only acknowledgement intentionally has no Letter/title/navigation fields. It remains completable through its acknowledgement ID.

The Letter tab uses `/letters?workflowId=...`, optional `relationship=created|reviewed|received`, state/date/search/sort, and the common page envelope. It is a document collection, not the unfinished queue. A copied author on a derived Letter does not create access. Administrative workflow scope does not change these personal results.

## Open the correct content context

Use a queue/collection `detailUrl` when provided. A received reference navigates through `/letters/{letterId}/deliveries/{deliveryId}`. Snapshot receipts remain on their original revision even if a separate relationship allows current content; LIVE receipts retain original delivery metadata while following current allowed content. Generic Letter detail and a fixed receipt detail are intentionally different navigation contexts.

Use the returned exact visible revision when requesting attachments. Fetch private bytes with the bearer header; do not expose raw storage IDs as public links. Keep snapshot/history titles, state, counts and search results supplied by the server instead of combining them with inaccessible current metadata.

## Mutations and refresh behavior

Draft writes/deletion/submission use `expectedVersion`. Human actions use both `taskId` and `expectedRevisionId`, and optional editing sends a complete content snapshot. Respect `allowedActions`; one successful shared-task action removes that task from all occupants. After mutation refresh the affected queue, count, document and receipt state. On stale/finished conflicts, reload before collecting renewed intent; do not silently resubmit with a new version or fabricated reason.

Global `/me/notifications` is independent of selected workspace unless the client deliberately passes `workflowId`. Marking a notification read does not acknowledge delivery. Optional notification preferences do not suppress required workflow receipts or personal obligations.

## Profiles and administration

Provision accounts with `profileValues` keyed by field UUID and applicable required values, obtaining the destination form from `/users/profile-fields?roleId=...&unitId=...`. Self `/me/profile` only exposes permitted fields; administration `/users/{id}/profile` uses separate read/edit capabilities, target restrictions and unit scope. Use its version for changes and photo replacement/removal. Missing required values after field/role changes are a profile workflow, not a reason to block business navigation. JPEG/PNG profile photos have dedicated private routes and cannot be assembled from Letter uploads.

The audit API returns safe typed operational metadata and scoped totals. Never expect raw audit context, credential material, private profile data or Letter content. Use `/system/overview` for protected operational health; unknown metrics carry status/reason and null value. Reset must display the prepared organization/environment and exact confirmation phrase, then handle credential invalidation and the restricted recovery path explicitly.

## Current references and errors

Use the [API index](../../server/docs/api/README.md), [Letters](../../server/docs/api/LETTERS.md), [Administration](../../server/docs/api/ADMINISTRATION.md) and [Authentication](../../server/docs/api/AUTHENTICATION.md). [route-manifest.json](../../server/docs/api/route-manifest.json) is the independent route inventory. Runtime `/v3/api-docs` requires bearer access in dev/demo; springdoc is disabled in production. Validate the generated [OpenAPI JSON](../../server/docs/api/openapi.json) with the documented disposable compare/refresh command before generating a client from it.

Handle RFC 9457 Problem Details by `code`, including validation, authentication, stale version/revision, already-completed task, scope denial and current-policy conflicts. Never use submitted secrets or server internals as UI error detail. Development scanning mode, limits and byte-access behavior are described in [Media](../../server/docs/project/MEDIA.md).
