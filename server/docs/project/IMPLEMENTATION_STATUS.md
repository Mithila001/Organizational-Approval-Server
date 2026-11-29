# Implementation status

## Phase 07 ? accepted for frontend integration

The owner confirmed the latest Backend verification workflow passed. Its jobs cover Maven formatting, unit and PostgreSQL integration tests, and the live OpenAPI export. Prior isolated verification applied Flyway V1?V3, exercised core business and security scenarios, and verified native dev and demo behavior. Closeout made the user mutation version precondition explicit and corrected the client documentation for individual grants.

Production verification is still open. Docker image deployment, container restart persistence and real ClamAV verification are deferred with owner approval. Production still requires a real scanner and fails closed when scanning is unavailable. See the [acceptance report](PHASE_07_ACCEPTANCE.md) and [frontend handover](FRONTEND_HANDOVER.md).

## Phase 01 — Foundation: complete

Flyway V1 was applied once to the owner-confirmed empty `oas_dev` database on PostgreSQL 18.4. The migration created the 32 baseline tables and singleton acknowledgement policy. Native dev health returned HTTP 200 `{"status":"UP"}` with `Cache-Control: no-store`; the server was stopped after the permitted smoke. Scanner probing was skipped with scanning disabled and has not been tested. No test suite ran. Phase 01 static checks and Compose configuration validation passed. See [Foundation](FOUNDATION.md).

## Phase 02 ? Identity, access and authentication

The focused review converted all refresh JDBC timestamp writes to JDBC-compatible Timestamp values. Role and grant changes preserve review and acknowledgement eligibility for current occupants without requiring an active Letter. Role changes also check continuing instance roles. Scoped HR cannot manage protected Super User or HR accounts, and ordinary individual-grant replacement preserves protected delegation grants. The extra role historical-reading GET was removed to retain the 31 approved method/path pairs. Adding a dedicated GET would require approval of a contract change.

V2 seeds the fixed 14-permission catalogue without grants or user credentials. The opt-in bootstrap takes the exclusive authorization guard, refuses a populated identity table, creates initial HR and Super User units, the protected role and one forced-change Super User account, and records a system audit event. It does not reset credentials on restart.

The 31 Phase 02 route pairs cover CSRF, login, refresh, logout, profile, password change, units, roles, permissions, user administration, individual grants, historical reading, and HR scopes. Authentication uses Argon2id, asymmetric RS256 JWTs, live account/credential-version validation, hashed rotating refresh tokens, replay-family revocation, CSRF protection on cookie-authenticated operations, strict configured CORS, bounded login/refresh throttling, and scheduled bounded refresh-history cleanup.

Identity administration uses the exclusive authorization guard and sorted workflow locks for eligibility-changing account and role operations. Role changes check active workflow instance memberships and required review capability. HR reads and user mutations are limited by delegated capability and administrative scope; Super User alone controls HR accounts, scope and protected HR delegations. Role and individual grant changes prevent removal of mandatory review capability from current occupants. Administrative audit entries include actor snapshots, reasons where applicable, and affected unit snapshots.

Focused deferred verification sources cover the bounded login throttle, refresh replay revocation commit, one-time bootstrap/no-reset behavior, last active Super User protection, HR scope enforcement, and protected-grant isolation. They were compiled but not executed as required by the phase gate. No test, integration-test, runtime, database migration, server startup, or API request was run for Phase 02.

### Phase 02 configuration

Set `OAS_JWT_ENABLED=true`, `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE`, and absolute paths for `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY`. Provide matching RSA PEM files outside source control. Set `OAS_ALLOWED_ORIGINS` to comma-separated exact origins when cross-origin browser access is required. To bootstrap the first account, separately enable `OAS_BOOTSTRAP_ENABLED` and provide its username, display name, and one-time password, then disable bootstrap and remove that secret after the intended operator run. See [Authentication and security](../api/AUTHENTICATION.md) and [API routes](../api/README.md).

### Deferred verification

The compile and test-source compile do not validate PostgreSQL runtime SQL, Spring Security filter behavior, cookie/CSRF interaction, or real JWT key configuration. Phase 02 intentionally leaves those integration and runtime checks for the permitted later verification phase.

## Phase 03 ? Workflow configuration

The 16 assigned routes cover workflow creation, reads, version and change history, rename, safe leaf addition, replacement, swaps, drain, independent pauses, reactivation and own eligible memberships. Staffing and controls take the shared authorization guard and sorted row locks, check current preconditions and write history and audit in the same transaction. Workflow configuration uses the existing baseline tables. Execution owns the unfinished instance and remaining node queries. Safe leaf additions preserve the structural version and show their addition timestamps in version history.

Scope uses an occupant's current unit. A vacancy uses the most recent recorded assignment unit where available and otherwise requires Super User authority. Workflow-wide HR pauses cover current nodes and unfinished dependencies. Super Users can lift either pause class. Structural activation, retirement and termination remain Phase 06 work.

Deferred test sources cover tree validation, current-occupant grant protection, protected-account scope, creation and audit, route ancestry, stale rename, reactivation, drain, overlapping pauses, scoped leaf addition and swaps.

Verification is limited to clean Java and test-source compilation, Spotless, and static route and diff checks. Test execution, server startup, database migrations and scanner startup are deferred. No Phase 03 migration was required.

## Phase 04 — Letter drafts, revisions and private media

Implemented the nine assigned method/path pairs for draft creation, list, detail and complete versioned save, as well as staged upload, preview and cancellation and contextual current and historical attachment delivery. The historical attachment route returns 404 for Phase 04. Current Letter and attachment reads cover authored drafts only. Letter ownership, content and ordered file references are independent of workflow. Revision services write immutable snapshots inside an orchestration transaction and reuse the latest revision for unchanged content.

The six baseline Letter and media tables remain in use. V3 allows a STAGING reservation before file I/O, enforces complete READY metadata, and adds a reconciliation deadline and index. Draft/reference writes acquire the authorization guard, Letter lock and sorted file locks. Validation and ClamAV I/O run outside database transactions. READY publication requires a second live authorization/version check and successful atomic file promotion. Cleanup is bounded and preserves every draft or historical reference. See [technical media limits and failure handling](MEDIA.md) and the [Letter API workflow](../api/LETTERS.md).

Default limits are 10 MiB per JPEG/PNG, 25 MiB per PDF, 10 attachments, 50 MiB aggregate, a 26 MiB multipart cap and a 20-second scan deadline. The initial PDF policy accepts single-table, non-incremental PDFs within the documented structural and page bounds. Dev scanning defaults to disabled and actual uploads fail closed while it is disabled or unavailable. Demo and prod require scanning.

Deferred tests cover draft ownership, version and attachment scope, protected streaming, media validation limits, scanner rejection and protocol, cancellation, post-move database rollback/reconciliation, and historical retention. Java 25 main and test-source compilation, Spotless and static route/diff checks passed. No tests, migrations, service startup, scanner startup, scanner probe, actual scans or API smoke were run.

Phase 05 completed the submitted-Letter and reviewer-media paths described below. Phase 07 owns runtime verification and real scanner smoke.

## Phase 05 — Workflow execution, Letter visibility and outcomes (static gate complete)

Implemented the 13 assigned routes for submit, verify, approve, reject, copy, correction, revision list/detail, business history, acknowledgement list/completion, and policy read/update. The Phase 04 list, detail, staged-media, and attachment routes now support submitted Letters where authorized. The five existing execution tables retain the authoritative instance, exact structural route, decisions, policy, and acknowledgement records. No migration was required.

### Consistency and access

- Submission and decisions use a READ COMMITTED transaction with the shared authorization guard, workflow lock, Letter lock, existing instance/step rows as needed, and UUID-sorted file locks. Submission writes the initial immutable revision, route, Submit and any root Auto-approve, audit, and any outcome tasks together. A decision records the exact revision served or saved by that decision. Rejection only records the latest saved revision. Decision and policy audits preserve actor snapshots, and decision audit context includes the old and recorded revision IDs.
- One SQL visibility projection filters Letter lists before count and pagination and authorizes detail, revisions, business history, media associations, copy, and correction. The projection uses the execution reader's first uncompleted non-origin step, with assignment based on the open occupancy. Read authorization includes paused or blocked current assignments. Actionable reviews require live eligibility across the remaining route. Source links use a separate evaluation of the same visibility rule. Action hints reflect current facts and every command validates them again.
- Acknowledgements and rejected-origin responsibility resolve the historical step to a stable node and then the current eligible occupant. Outcome policy updates take the exclusive authorization guard and apply to future outcomes. Task creation uses actual actions to identify participating steps and records retired responsibility as no longer required. Completion takes the workflow, Letter, instance, and task locks and preserves the completer snapshot.
- Media validation and scanning stay outside the transaction. The reservation and final promotion recheck the editor under the applicable locks and check the original draft version or reviewer step and revision. Ordered revision associations retain historical bytes when later revisions remove them.

See [Letter and acknowledgement API](../api/LETTERS.md) and [media operations](MEDIA.md).

### Verification

Java 25 main and test-source compilation passed with Maven `-DskipTests test-compile`. Spotless and `git diff --check` passed. Static route comparison matched all 13 Phase 05 method/path pairs and found 22 unique pairs across the Letter and acknowledgement controllers, including the nine Phase 04 routes. Maven used an offline copy of the existing local dependency cache after the sandbox blocked Central. No tests, server startup, database migrations, scanner work, API requests, or runtime OpenAPI export were performed.

The PostgreSQL fixtures exercise root and routed outcomes, exact revision and media history, contextual visibility and historical grants, pause and remaining-route restrictions, copy and successive correction handovers, outcome policy and task inheritance, and concurrent submissions and decisions. The concurrency scenarios wait for PostgreSQL to report the competing connection blocked before letting the winning transaction commit. MockMvc covers the rejection request with ignored editor fields.

Phase 06 owns retirement cancellation, structural activation, termination and its race fixture, work queues and counts, notifications, and administrative audit reads. Phase 07 owns runtime SQL, security, integration tests, and real scanner verification.

## Phase 06 ? Integration readiness

Implemented the 12 assigned operations: structural activation, safe leaf retirement, termination impact and execution, personal work and counts, personal notification preferences and messages, and scoped administrative audit. The backend implements all 82 baseline method/path pairs. Existing workflow URI variables now use the baseline names, which preserves literal URLs and aligns the documented parameters. The 32 baseline tables and V1?V3 migrations are sufficient. Phase 06 adds no migration.

### Cross-domain review

- Workflow activation, retirement, termination, submission, decisions, staffing, pauses and acknowledgement completion share the workflow row lock after the authorization guard. Structural activation checks for every unfinished instance under the lock and preserves continuing node IDs, occupancy where unchanged, independent controls and completed routes. Leaf retirement leaves the structural version in place and cancels only outstanding responsibilities. Termination records one configuration change and reason, closes the workflow and changes the remaining active instances together.
- A work item's owner derives from authorship, the currently eligible reviewer, or the current eligible occupant of a participating acknowledgement node. Authorization is in the SQL before count and pagination. Reviews expose pause and path restrictions, never waiting work. Review inheritance compares the current and preceding responsibility intervals with the recorded transition time. Acknowledgement inheritance uses actual action actors.
- Notification candidate reads use the authoritative execution and staffing facts under the workflow lock. A savepoint isolates optional lookup failures. Delivery uses the bounded application executor and a short separate transaction after commit. Delivery failures log a safe event key. Preferences and read state do not affect responsibility.
- Administrative audit reads require current Super User authority or live HR delegation and coverage of all recorded affected units. Empty or unclassifiable audit scope requires Super User. Audit and history remain transactional with writes. Review includes role and grant snapshots, unit/scope changes, Letter decisions, credential changes and workflow staffing. The shared guard now rechecks bearer credentials after it acquires the lock, including the forced-change password path.
- Phase 06 adds deferred PostgreSQL scenarios for activation versus submission, retirement with a previously participating origin, termination versus review, queue and notification ownership, scoped audit and rollback. Focused sources also cover public health redaction, request filters and ArchUnit dependency checks.

### Static verification and handoff

- Java 25 Maven wrapper main and test-source compilation and Spotless passed. The workspace used an offline copy of cached dependencies.
- The static route verifier matched all 82 exact method/path pairs against both the baseline contract and phase map. No missing, extra, duplicate, or wrong-version mapping was found.
- Compose `config --quiet` passed for DB-only development and for the demo and production overlays with placeholder settings. The OpenAPI CI shell script passed syntax validation. Git diff whitespace checks passed.
- [Consumer API](../api/README.md), [administrative API](../api/ADMINISTRATION.md), and [deployment instructions](DEPLOYMENT.md) describe the implemented behavior. The CI job is manual and disabled pending Phase 07. Surefire and Failsafe are configured for the authorized full verification lifecycle.
- Runtime verification remains pending. Phase 07 must exercise the compiled tests, PostgreSQL migrations and lock behavior, API security and generated OpenAPI export, the real ClamAV deployment, and CI activation. The documented Docker memory budget on the development machine is below the recommended budget for the full demo stack. Real scanner/demo verification needs a suitably resourced host. Production deployment acceptance remains pending.
