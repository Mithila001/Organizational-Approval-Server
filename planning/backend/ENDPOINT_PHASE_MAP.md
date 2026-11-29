# Endpoint phase map — baseline coverage

All 82 method/path pairs from `../baseline/API_CONTRACT.md` are listed exactly once under their initial implementation phase. Prefix every path with `/api/v1`. The contract contains payloads, response and access requirements; this is an assignment checklist, not a replacement API reference. Phase 07 tests and verifies every assigned group.

Phase 04 implements draft-context list/detail and contextual media routes; Phase 05 completes their submitted-context permissions, revision/media history and actionable reviewer staging. Do not expose unimplemented capabilities as successful responses. Phase 03 defers structural activation, retirement and termination until Phase 06.

| Phase | Initial route count |
|---|---:|
| 01 — Foundation | 1 |
| 02 — Identity and security | 31 |
| 03 — Workflow configuration | 16 |
| 04 — Letters and media | 9 |
| 05 — Execution and acknowledgements | 13 |
| 06 — Administrative lifecycle and readiness | 12 |
| **Total** | **82** |

## Phase 01 — Foundation

| Method | Path |
|---|---|
| GET | `/health` |

## Phase 02 — Identity and security

| Method | Path |
|---|---|
| GET | `/auth/csrf` |
| POST | `/auth/login` |
| POST | `/auth/refresh` |
| POST | `/auth/logout` |
| GET | `/auth/me` |
| POST | `/auth/change-password` |
| GET | `/units` |
| POST | `/units` |
| PATCH | `/units/{unitId}` |
| GET | `/roles` |
| POST | `/roles` |
| PATCH | `/roles/{roleId}` |
| GET | `/permissions` |
| GET | `/roles/{roleId}/permissions` |
| PUT | `/roles/{roleId}/permissions` |
| PUT | `/roles/{roleId}/historical-reading` |
| GET | `/users` |
| POST | `/users` |
| GET | `/users/{userId}` |
| PATCH | `/users/{userId}` |
| POST | `/users/{userId}/change-role` |
| POST | `/users/{userId}/transfer-unit` |
| POST | `/users/{userId}/disable` |
| POST | `/users/{userId}/enable` |
| POST | `/users/{userId}/reset-password` |
| GET | `/users/{userId}/individual-permissions` |
| PUT | `/users/{userId}/individual-permissions` |
| PUT | `/users/{userId}/historical-reading` |
| GET | `/users/{userId}/hr-scope` |
| PUT | `/users/{userId}/hr-scope` |
| DELETE | `/users/{userId}/hr-scope` |

## Phase 03 — Workflow configuration

| Method | Path |
|---|---|
| GET | `/workflows` |
| POST | `/workflows` |
| GET | `/workflows/{workflowId}` |
| PATCH | `/workflows/{workflowId}` |
| GET | `/workflows/{workflowId}/versions` |
| GET | `/workflows/{workflowId}/versions/{versionId}` |
| GET | `/workflows/{workflowId}/changes` |
| POST | `/workflows/{workflowId}/nodes` |
| POST | `/workflows/{workflowId}/nodes/{nodeId}/replace-occupant` |
| POST | `/workflow-occupant-swaps` |
| POST | `/workflows/{workflowId}/drain` |
| POST | `/workflows/{workflowId}/end-draining` |
| POST | `/workflows/{workflowId}/pauses` |
| POST | `/workflows/{workflowId}/pauses/{pauseId}/lift` |
| POST | `/workflows/{workflowId}/reactivate` |
| GET | `/me/eligible-workflows` |

## Phase 04 — Letters and media

| Method | Path |
|---|---|
| GET | `/letters` |
| POST | `/letters` |
| GET | `/letters/{letterId}` |
| PUT | `/letters/{letterId}/draft` |
| POST | `/letters/{letterId}/uploads` |
| DELETE | `/letters/{letterId}/uploads/{fileId}` |
| GET | `/letters/{letterId}/attachments/{fileId}` |
| GET | `/letters/{letterId}/revisions/{revisionId}/attachments/{fileId}` |
| GET | `/letters/{letterId}/uploads/{fileId}` |

## Phase 05 — Execution and acknowledgements

| Method | Path |
|---|---|
| POST | `/letters/{letterId}/submit` |
| POST | `/letters/{letterId}/verify` |
| POST | `/letters/{letterId}/approve` |
| POST | `/letters/{letterId}/reject` |
| POST | `/letters/{letterId}/correct` |
| POST | `/letters/{letterId}/copy` |
| GET | `/letters/{letterId}/revisions` |
| GET | `/letters/{letterId}/revisions/{revisionId}` |
| GET | `/letters/{letterId}/history` |
| GET | `/me/acknowledgements` |
| POST | `/acknowledgements/{ackId}/complete` |
| GET | `/settings/acknowledgement-policy` |
| PUT | `/settings/acknowledgement-policy` |

## Phase 06 — Administrative lifecycle and readiness

| Method | Path |
|---|---|
| POST | `/workflows/{workflowId}/activate-version` |
| POST | `/workflows/{workflowId}/nodes/{nodeId}/retire` |
| GET | `/workflows/{workflowId}/termination-impact` |
| POST | `/workflows/{workflowId}/terminate` |
| GET | `/me/work-queue` |
| GET | `/me/work-queue/counts` |
| GET | `/me/notification-preferences` |
| PUT | `/me/notification-preferences` |
| GET | `/me/notifications` |
| POST | `/me/notifications/{notificationId}/read` |
| GET | `/audit-events` |
| GET | `/audit-events/{eventId}` |

