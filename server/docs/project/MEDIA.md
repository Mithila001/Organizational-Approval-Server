# Letter media

The server stores JPEG, PNG, and PDF attachments on one private filesystem. The Letter domain owns ordered draft and revision associations. The media domain owns validation, the file state and the bytes. The upload use case coordinates both domains.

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

The API requires one multipart part named `file`. Tomcat limits a multipart request to four parsed parts before application validation. One upload per user and two across the process may be in flight. The process admits six uploads per user and 60 total in a fixed 60-second window. Admission guards body parsing as well as validation and scanning. The media volume needs space for the largest allowed upload plus the free-space floor. The servlet multipart spool and PDFBox scratch space also need private, writable temporary storage. Coordinate servlet, proxy and ClamAV limits when changing the application limits.

The server uses signature and structure to select a type. An explicit multipart type must match the bytes. An omitted type or `application/octet-stream` is accepted if the bytes pass detection and validation. The original filename is display metadata, reduced to its basename and restricted to 120 ASCII letters, digits, spaces, underscores, dots and hyphens. The server chooses all paths and download names.

ImageIO checks dimensions before decoding. JPEG and PNG are limited to 8,192 pixels per dimension and 16 million pixels total. PNG also requires valid chunk CRCs and a terminal IEND, with at most 10,000 chunks. Animated PNG and compressed PNG profile/text metadata are rejected. PDFBox 3.0.8 parses in strict mode. The initial PDF policy accepts single-table, non-incremental PDFs with 1 to 200 pages, at most 20,000 cross-reference entries and 100,000 inspected graph entries. It excludes compressed cross-reference and object streams, encryption, forms, embedded files, and detected active actions including scripts and external links. The parser uses a 2 MiB in-memory and 32 MiB total scratch budget. PDF validation inspects the structure without rendering pages or decoding embedded page content. Structural checks and scanner verdicts are defense in depth. Treat retained attachments as untrusted. [Apache PDFBox releases](https://pdfbox.apache.org/download)

## Scanning and storage

Local `dev` defaults to `OAS_SCANNER_ENABLED=false`. Authorized upload requests then return HTTP 503 `SCANNER_UNAVAILABLE`, and health skips the scanner probe. Demo and prod require scanning and use scanner readiness. The adapter sends the entire staged file to ClamAV over its TCP INSTREAM protocol at `OAS_SCANNER_HOST:OAS_SCANNER_PORT` (default `127.0.0.1:3310`). Only the exact clean reply advances the upload. Detection rejects the file. Connection errors, timeouts, size-limit errors and unrecognized replies fail closed. Configure ClamAV's stream and scan limits for the largest supported file, maintain signature updates, and keep the scanner port on a trusted private network. Real scanner verification is scheduled for Phase 07.

Media roots default to `server/storage/media` for native runs from `server/`. Set `OAS_MEDIA_ROOT` to a private absolute mount in deployment. `incoming/<UUID>.part` and `ready/images/<UUID>` or `ready/documents/<UUID>` are on the same filesystem. Secure the mount and temporary storage with service-account-only permissions or ACLs and use a non-executable mount where available. New POSIX directories use mode 0700. The server checks directory identity and rejects symlink redirection. Keep the volume outside static-serving roots, and restrict other processes from writing to it.

## Transactions, retention and recovery

1. Take the shared authorization guard and lock the Letter to verify the live account, draft ownership, edit capability and version. A short transaction reserves a `STAGING` row with a deterministic UUID path and reconciliation deadline. V3 allows hash and size to be populated during promotion and requires validated metadata for `READY`. The six baseline tables stay in place.
2. Stream and hash the file in private storage. Validate its format and scan it outside the database transaction. In a final short transaction, recheck the editor and file state under the guard and locks. Draft uploads use the expected draft version. Review uploads also lock the workflow and recheck the step, revision, assignment, edit capability, pause, and remaining route. Move the file atomically and then commit `READY`, SHA-256, size and available dimensions. A failed atomic move fails the upload. A move followed by rollback leaves inaccessible bytes tracked by the reservation.
3. Draft saves and revision snapshots take the Letter lock, then relevant file rows in PostgreSQL UUID order. They can retain authorized current attachments or add an unexpired READY upload from the same editor and Letter. Associating a staged upload clears its staging deadline. Removal schedules cleanup only after both current and historical references disappear. Appending a revision uses the exact ordered file IDs and the caller's actor and action time. A matching title, body and ordered file IDs reuse the latest revision.
4. Cleanup takes file locks only. It checks both association tables after acquiring each lock, commits `DELETING`, unlinks temporary and ready bytes outside the transaction, then removes the row when both paths are absent. Failures retry after a delay. A cancelled upload becomes inaccessible immediately and is eligible for the next cleanup. An active local reservation is skipped. Keep one server writer and scheduler for this volume.
5. Delivery opens the file while the contextual association or staged ownership is valid. An in-flight response can finish after a later authorization change. Missing or unreadable referenced bytes produce a generic 404 and an operational log by file UUID. Historical associations remain intact.

Back up PostgreSQL and the media volume from a consistent point, for example by quiescing writes and cleanup while capturing both snapshots. Restore them together. A metadata rollback can leave inaccessible bytes that the scheduler reconciles. Files copied outside the application's reservation protocol require operational reconciliation during restore.

[API workflow and errors](../api/LETTERS.md)
