# Implementation status

## Phase 01 — Foundation: complete

Flyway V1 was applied once to the owner-confirmed empty `oas_dev` database on PostgreSQL 18.4. The migration created the 32 baseline tables and singleton acknowledgement policy. Native dev health returned HTTP 200 `{"status":"UP"}` with `Cache-Control: no-store`; the server was stopped after the permitted smoke. Scanner probing was skipped with scanning disabled and has not been tested. No test suite ran. Phase 01 static checks and Compose configuration validation passed. See [Foundation](FOUNDATION.md).

## Phase 02 — Identity, access and authentication: implemented

V2 seeds the fixed 14-permission catalogue without grants or user credentials. The opt-in bootstrap takes the exclusive authorization guard, refuses a populated identity table, creates initial HR and Super User units, the protected role and one forced-change Super User account, and records a system audit event. It does not reset credentials on restart.

The 31 Phase 02 route pairs cover CSRF, login, refresh, logout, profile, password change, units, roles, permissions, user administration, individual grants, historical reading, and HR scopes. Authentication uses Argon2id, asymmetric RS256 JWTs, live account/credential-version validation, hashed rotating refresh tokens, replay-family revocation, CSRF protection on cookie-authenticated operations, strict configured CORS, bounded login/refresh throttling, and scheduled bounded refresh-history cleanup.

Identity administration uses the shared authorization guard and sorted workflow locks for eligibility-changing account and role operations. Role changes check active workflow instance memberships and required review capability. HR reads and user mutations are limited by delegated capability and administrative scope; Super User alone controls HR accounts, scope and protected HR delegations. Role and individual grant changes prevent removal of mandatory review capability from current occupants. Administrative audit entries include actor snapshots, reasons where applicable, and affected unit snapshots.

Focused deferred verification sources cover the bounded login throttle, refresh replay revocation commit, one-time bootstrap/no-reset behavior, last active Super User protection, HR scope enforcement, and protected-grant isolation. They were compiled but not executed as required by the phase gate. No test, integration-test, runtime, database migration, server startup, or API request was run for Phase 02.

### Phase 02 configuration

Set `OAS_JWT_ENABLED=true`, `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE`, and absolute paths for `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY`. Provide matching RSA PEM files outside source control. Set `OAS_ALLOWED_ORIGINS` to comma-separated exact origins when cross-origin browser access is required. To bootstrap the first account, separately enable `OAS_BOOTSTRAP_ENABLED` and provide its username, display name, and one-time password, then disable bootstrap and remove that secret after the intended operator run. See [Authentication and security](../api/AUTHENTICATION.md) and [API routes](../api/README.md).

### Deferred verification

The compile and test-source compile do not validate PostgreSQL runtime SQL, Spring Security filter behavior, cookie/CSRF interaction, or real JWT key configuration. Phase 02 intentionally leaves those integration and runtime checks for the permitted later verification phase. Do not start Phase 03 until the owner explicitly instructs it.
