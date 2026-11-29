# Implementation status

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
