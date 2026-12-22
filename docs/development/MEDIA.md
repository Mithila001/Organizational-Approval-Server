# Private Letter and profile media

The server stores JPEG, PNG, and PDF Letter attachments on one private filesystem. Each ordinary account may also have one current profile photograph, restricted to JPEG or PNG. The Letter domain owns ordered draft and revision associations; the profile domain owns the current-photo association. The media domain owns validation, file state and bytes. Files carry separate Letter or profile ownership, and the API never accepts an arbitrary media ID as a profile photograph.

## Limits and configuration

| Setting | Default |
|---|---|
| `OAS_IMAGE_BYTES` | 10,485,760 bytes (10 MiB) |
| `OAS_PDF_BYTES` | 26,214,400 bytes (25 MiB) |
| `OAS_ATTACHMENT_COUNT` | 10 per content snapshot |
| `OAS_ATTACHMENT_BYTES` | 52,428,800 bytes (50 MiB) per content snapshot |
| `OAS_MULTIPART_MAX_FILE`, `OAS_MULTIPART_MAX_REQUEST` | 25 MiB per part and 26 MiB across the request, including framing |
| `OAS_MINIMUM_FREE_BYTES` | 104,857,600 bytes (100 MiB) of free space on the media volume |
| `OAS_MEDIA_STAGING_SECONDS` | 86,400 seconds (24 hours) to preview or attach a staged upload |
| `OAS_MEDIA_GRACE_SECONDS` | 3,600 seconds (1 hour) for a failed reservation or an attachment with no remaining references |
| `OAS_MEDIA_CLEANUP_DELAY` | 5 minutes between scheduled runs, up to 100 candidates per run |
| `OAS_SCAN_TIMEOUT` | 20 seconds for a scan, configurable from 1 ms to 30 s. Readiness PING uses 2 seconds |

The API requires one multipart part named `file`. Tomcat limits a multipart request to four parsed parts before application validation. One upload per user and two across the process may be in flight. Letter and photo uploads share the process limit of six uploads per user and 60 total in a fixed 60-second window. Admission guards body parsing as well as validation and scanning. The media volume needs space for the largest allowed upload plus the free-space floor; photos reserve against the image limit. The servlet multipart spool and PDFBox scratch space also need private, writable temporary storage. Coordinate servlet, proxy and ClamAV limits when changing the application limits.

The server uses signature and structure to select a type. An explicit multipart type must match the bytes. An omitted type or `application/octet-stream` is accepted if the bytes pass detection and validation. The original filename is display metadata, reduced to its basename and restricted to 120 ASCII letters, digits, spaces, underscores, dots and hyphens. The server chooses all paths and download names.

ImageIO checks dimensions before decoding. JPEG and PNG are limited to 8,192 pixels per dimension and 16 million pixels total. PNG also requires valid chunk CRCs and a terminal IEND, with at most 10,000 chunks. Animated PNG and compressed PNG profile/text metadata are rejected. PDFBox 3.0.8 parses in strict mode. The PDF policy accepts a single cross-reference table or stream and bounded object streams. It accepts 1 to 200 pages, at most 20,000 indexed objects and 100,000 inspected graph entries. Structural streams share an 8 MiB decoded size budget. Incremental and hybrid cross-references, encryption, forms, embedded files, and active actions such as scripts, automatic actions and chained actions remain excluded. Direct HTTP and HTTPS links in page Link annotations are allowed for user-initiated navigation. The parser uses a 2 MiB in-memory and 32 MiB total scratch budget. PDF validation inspects the structure without rendering pages or decoding embedded page content. Structural checks and scanner verdicts are defense in depth. Treat retained attachments as untrusted. For rejected uploads, operators can search private backend logs for the request reference and the server-defined validation reason. The response keeps the existing public error code and detail. [Apache PDFBox releases](https://pdfbox.apache.org/download)

## Scanning and storage

`OAS_SCANNER_ENABLED=false` allows otherwise valid Letter attachments and profile photos without a malware scan.
The backend logs a warning and reports the scanner as disabled. Files still pass structural validation, authorization,
private storage and cleanup controls. They carry residual malware risk, especially on a public deployment.

With scanning enabled, ClamAV receives the staged file over TCP INSTREAM at `OAS_SCANNER_HOST:OAS_SCANNER_PORT`
(default `127.0.0.1:3310`). An exact clean verdict is required for promotion. Malware, connection errors, timeouts
and unrecognized replies reject the upload. Scanner availability is required for readiness while it is enabled.
Prod enables scanning by default. Real scanner acceptance requires a deployed ClamAV instance.

Media roots default to `server/storage/media` for native runs from `server/`. Set `OAS_MEDIA_ROOT` to a private absolute mount in deployment. `incoming/<UUID>.part` and `ready/images/<UUID>` or `ready/documents/<UUID>` are on the same filesystem. Secure the mount and temporary storage with service-account-only permissions or ACLs and use a non-executable mount where available. New POSIX directories use mode 0700. The server checks directory identity and rejects symlink redirection. Keep the volume outside static-serving roots, and restrict other processes from writing to it.

## Transactions, retention and recovery

1. Take the shared authorization guard and the domain resource lock to verify the live account, editor authority and version. Register the in-flight upload under the same guard, requiring organization state `ACTIVE`, before any media filesystem operation. A short transaction reserves a `STAGING` row with a deterministic UUID path and reconciliation deadline. Letter reservations bind their Letter; photo reservations bind their target ordinary account.
2. Stream and hash the file in private storage. Validate its format and scan it outside the database transaction. In a final short transaction, recheck the editor and file state under the guard and locks. Draft uploads use the expected draft version. Review uploads also recheck their workflow editor context, task/revision, assignment, pause and remaining route. Photos use the account's current `users.version`, credentials and current scoped profile-edit permission. Move the file atomically and then commit `READY`, SHA-256, size and dimensions. A failed atomic move fails the upload. A move followed by rollback leaves inaccessible bytes tracked by the reservation.
3. Draft saves and revision snapshots take the Letter lock, then relevant file rows in PostgreSQL UUID order. They can retain authorized current Letter attachments or add an unexpired READY upload from the same editor and Letter. Profile-owned media is excluded from Letter association. Associating an upload clears its staging deadline. Removal schedules cleanup only after all draft, historical revision and current-photo references disappear. Appending a revision uses the exact ordered file IDs and the caller's actor and action time. A matching title, body and ordered file IDs reuse the latest revision.
4. Cleanup takes the shared maintenance guard and each file lock, requires organization state `ACTIVE`, and checks all three association tables again. It marks the file `DELETING`, unlinks temporary and ready bytes, and removes the unreferenced row in that guarded transaction. Failed deletions retain a retry deadline. A cancelled upload becomes inaccessible immediately and is eligible for the next cleanup. Active local reservations are skipped. Keep one server writer and scheduler for this volume. Reset publishes its maintenance fence before waiting for in-flight uploads to finish; cleanup and failure bookkeeping do not mutate media while reset is fenced.
5. Delivery opens the file while the contextual association or staged ownership is valid. An in-flight response can finish after a later authorization change. Missing or unreadable referenced bytes produce a generic 404 and an operational log by file UUID. Historical associations remain intact.

## Profile photograph API

Use `/api/v1/me/profile/photo` for the authenticated ordinary account and `/api/v1/users/{userId}/profile/photo` for a scoped administrative target. Both support:

- `GET`: private image response with `Cache-Control: private, no-store`, `X-Content-Type-Options: nosniff` and a server-generated inline filename. A missing image returns 404.
- `POST ?expectedVersion=<users.version>`: exactly one multipart `file`; publishes a new current photograph. Returns `{userId, version, present}`. It accepts JPEG or PNG only, with the same decoded-image size, signature, structure, path and scanner checks used for Letter images.
- `DELETE ?expectedVersion=<users.version>`: removes the current association and schedules unreferenced bytes for cleanup. Removing an already absent photograph is an idempotent response at the existing version.

Self access is inherent for an active ordinary account that has completed its password change. Administrative reading requires `user.read`; replacement/removal requires `user.profile_edit`. Both administrative operations apply their own target-role restriction and unit scope. Letter access, a visible image URL, a known storage UUID and workflow participation do not grant profile access. Protected identity, credentials, roles and scope cannot be changed through this API.

Replacement commits the new association, account version increment and metadata-only audit event together after validation and a clean verdict when scanning is enabled. It then schedules the prior image for cleanup if unreferenced. A malformed file, PDF, scanner error, credential/scope change, stale account version or transaction failure leaves the previous photograph and account version intact. The database enforces one current image per account and binds the image's media ownership to that same account. There is no profile endpoint for reading a guessed file ID or attaching a previously uploaded Letter file.

Back up PostgreSQL and the media volume from a consistent point, for example by quiescing writes and cleanup while capturing both snapshots. Restore them together. A metadata rollback can leave inaccessible bytes that the scheduler reconciles. Files copied outside the application's reservation protocol require operational reconciliation during restore.

[API workflow and errors](../api/LETTERS.md)
