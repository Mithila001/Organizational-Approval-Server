# Deployment, maintenance and verification

This guide describes an isolated demo or production-oriented runtime for the alpha backend. Project-owned software is licensed under PolyForm Noncommercial 1.0.0; a runtime profile does not grant additional usage rights. Complete deployment acceptance remains outstanding. Use Java 25 and PostgreSQL 18, one application process, and its own private media filesystem. The database authorization fence coordinates business writes and maintenance; media upload quiescence is tracked in the single writer process. Multiple JVMs sharing one media root are not supported by this reset/upload coordination.

## Native development

Use the root setup, startup and seed scripts in [Development](DEVELOPMENT.md). Local development uses only oas_dev and root .env.dev; the launchers configure Spring Boot automatically. Normal startup preserves records; either explicit seed replaces the local development database.

Development scanning defaults off. Uploads fail closed with SCANNER_UNAVAILABLE. Start docker compose --env-file .env.dev --profile scanning up -d clamav and set OAS_SCANNER_ENABLED=true in root .env.dev when needed.

## Isolated demo and production

For the local seeded Ceylon Axis demo, run ` .\scripts\start-demo.ps1 -Seed Full` once from the repository root, then ` .\scripts\start-demo.ps1` on later sessions. The UI defaults to `http://127.0.0.1:5174`; the API diagnostic port is loopback at 8081. Stop without deleting data using `docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml -f compose.demo.yaml --profile demo down`. To intentionally replace only `oas_demo`, run ` .\scripts\start-demo.ps1 -Seed Full -Reset`. This reset retains the named database, media and log volumes and downloaded images. The shared fixture password is in ignored `.env.demo`. Scanning is off by default, so uploads fail closed. This shared-password demo is intended for local loopback use.

Copy the single root `.env.example` template to `.env.demo` or `.env.prod`. Set `OAS_PROFILE` to match the filename, use a separate `OAS_DB_NAME` and `OAS_DB_USER` (for example oas_demo or oas_prod), unique database and bootstrap passwords, distinct JWT issuer/audience and the actual PEM paths. Production must set `OAS_SCANNER_ENABLED=true`. Use the two root Compose files with a distinct project name and the matching explicit `--env-file` argument. The deployment overlay removes host database/scanner bindings and uses an internal backend network. Choose exactly one actual runtime profile, `demo` or `prod`, and use the same value in `OAS_PROFILE` and the Compose `--profile` argument. An organization's editable demo designation never changes runtime protections or authorizes development initialization.

Example validation/start commands for a deliberately isolated demo:

```bash
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo config --quiet
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo up -d postgres
```

For production, use the same commands with `-p oas-prod --env-file .env.prod --profile prod` in place of the corresponding demo arguments. Never use the dev Compose project or `.env.dev` for deployment.

Use PostgreSQL administration to create a non-superuser login with a privately supplied password and a separate application database owned by that user. Verify the authorized migration target and provide its credentials and signing-key paths to Compose. Never share a production database or volume with a demonstration deployment.

Build the Java 25 server image from the intended revision and record its digest. For a first isolated demo, after database provisioning and valid signing-key configuration, use the same Compose arguments:

```bash
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo build server
# First initialization only: set OAS_BOOTSTRAP_ENABLED=true and a unique
# OAS_BOOTSTRAP_PASSWORD in .env.demo before starting a new organization.
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo up -d --no-build server
```

The protected account must complete its initial password change and setup through the served frontend. After successful bootstrap, set OAS_BOOTSTRAP_ENABLED=false and remove the temporary password; recreate the server container with the same Compose command to apply those settings. Promote verified images via `OAS_SERVER_IMAGE`. Pin verified JDK/JRE and scanner image digests for repeatable production promotion. Production requires a real scanner; the application refuses a production configuration with scanning disabled and readiness remains down if the configured scanner is unavailable. Demo may leave scanning disabled and therefore cannot accept uploads until a real scanner is configured.

Compose waits for PostgreSQL. For production, start ClamAV, set `OAS_SCANNER_ENABLED=true`, and wait for its health/definitions before allowing traffic. Provision adequate memory for PostgreSQL, the JVM and ClamAV and measure actual usage. The application runs as UID/GID 10001. Named volumes persist media and logs; provision private ownership/permissions before substituting host mounts. Keep signing keys, logs and backups outside the managed media areas.

Use a reverse proxy to terminate TLS and keep the application port private. Route the browser and API through the same site when possible, otherwise configure exact allowed origins. Forward sanitized client/HTTPS metadata only from the trusted edge. The default forwarded-header strategy is `none`. If enabling native forwarding, restrict network access to the proxy, configure Tomcat's trusted proxy pattern, and overwrite incoming forwarding headers at the edge. Keep authenticated responses/cookies out of caches. Use `OAS_DEMO_LOCAL_HTTP=true` only for an explicitly isolated loopback HTTP demo. Production always uses secure refresh cookies and disables Springdoc endpoints.

Inject secrets through the process environment or deployment secret store. The PEM private key stays outside Git and readable only by the intended runtime identity. Bootstrap creates a single protected Super User with a mandatory first-password change; it never replaces an existing protected identity. Disable bootstrap and remove its temporary password after first setup. Rotate the signing pair together; old access JWTs then fail signature validation, while valid refresh families can mint new access tokens unless separately revoked. Keep issuer/audience stable for ordinary key rotation.

### Serve the frontend

The Compose deployment overlay does not include a frontend service. Build from the client directory after preparing the matching root environment file and public VITE_API_BASE_URL. Use `npm ci` followed by `npm run build -- --mode demo` for demo, or `npm run build` for production. Serve the generated client/dist assets with an appropriate web server, configure SPA history fallback, and proxy /api/v1 to the private backend (or configure the authorized API origin). Vite's development or preview server is not the deployment web server. Configure TLS and cookie behavior as described above; verify the deployed login and authenticated API requests before claiming readiness.

## Migrations and initialization

Flyway applies the current committed migrations on startup (through V12 in this baseline). V1–V5 are unchanged by the operations/profile completion: V6 adds employee fields/values/photo ownership, V7 adds durable reset authorizations/progress/technical events and the development initialization fingerprint, and V8 adds read-model indexes. V9 records development fixture stages; V10 adds personal default-workflow preference; V11 permits incomplete draft checkpoint roles; V12 normalizes valid role keys and refuses invalid or colliding keys. Do not delete Flyway history or modify applied migrations. V5 deliberately retains legacy workflow definitions as non-admitting; it does not invent a conversion of active tree instances into DAG instances.

A new organization remains `INITIALIZING` until protected setup readiness succeeds and finalization commits. Only the protected identity can use the necessary authentication/setup/configuration routes in that state. Ordinary provisioning, authentication and workflow business operations require `ACTIVE`. Units and roles/capability/delegation configuration must be valid, draft profile definitions must be published/retired, and the protected first-password change must be complete. Employees, workflows and tasks are not prerequisites for activation.

The JSON development runner is explicitly enabled, refuses production, and calls the same setup/configuration/provisioning services. It does not contain SQL or credential material in its example. An identical completed configuration is idempotent; a changed configuration does not reset or rewrite an active organization. Disable the runner after local initialization.

## Protected overview and ordinary readiness

Public `GET /api/v1/health` remains an aggregate 200/UP or 503/DOWN response with no dependency details. Use process/container probes separately for liveness. Protected `GET /api/v1/system/overview` reports actual deployment profile, setup state/demo designation, process start time, available build version, individual database/media/scanner readiness, effective limits and authorized aggregate counts.

The overview caches diagnostics for up to 30 seconds, rechecks current protected authority on every request, uses fixed timeout-bound database queries and filesystem capacity checks, and does not walk the media tree. Missing metrics are null with a status/reason code. Backup time is unavailable unless a trustworthy provider is implemented; no successful-backup claim is fabricated. The overview returns no absolute private paths, signing keys, credentials, tokens, employee private values or Letter content.

Read private structured logs/container health to diagnose dependency failures. Do not reopen traffic while required dependencies are down. Keep ClamAV definitions current. Logback rotates files at 10 MB with 14-day history and a 200 MB cap; apply a separate host/runtime policy to console logs.

## Factory reset and recovery

Factory reset deliberately clears organization operational data. It is a separately protected API, including in production, and is never invoked by ordinary startup, JSON initialization, smoke checks or test tooling against the configured working database. Tests use a disposable database and private temporary media root.

The protected operator first calls `POST /api/v1/system/factory-reset/prepare` with `{ "password": "<current protected password>" }`. Fresh password reauthentication is rate-limited. The response contains the actual deployment environment, organization name, current `expectedVersion`, exact confirmation phrase, expiry and a cryptographically random token. The server stores only its hash; it is bound to the principal, current access JWT identifier/credential version, organization version and RESET purpose. It expires in five minutes. Preparing again invalidates the previous outstanding authorization.

`POST /api/v1/system/factory-reset` accepts `token`, `confirmation`, `expectedVersion` and `reason`. The typed phrase must match exactly and the reason must satisfy current `system.factory_reset` policy. Policy OFF does not waive password reauthentication, the confirmation phrase, one-use token, maintenance fencing or technical evidence. A changed/expired/used authorization is refused; obtain new operator intent rather than automatically retrying an old action.

The coordinator:

1. Acquires the exclusive authorization guard, waits for guarded in-flight transactions, rechecks the current protected identity/version/policy/token and atomically consumes authorization while publishing `RESETTING`.
2. Waits up to ten seconds outside the database lock for locally registered upload/scanner work to finish. New admissions and unrelated mutations/background cleanup are fenced. A timeout leaves a recoverable failure rather than racing uploads.
3. Clears an explicit table inventory in dependency order in one transaction, including accounts/roles/units, workflows/Letters, audit/notifications, profiles/photos, policy overrides and refresh chains. It retains the protected identity/password hash, permissions catalogue, schema/Flyway history, deployment files and maintenance evidence. The preserved identity's credential version increments, invalidating prior access JWTs as well as refresh sessions.
4. Deletes only managed content under `incoming`, `quarantine`, `ready/images` and `ready/documents` inside the validated media root. It retains the directories/root/parent and refuses symlinks or deployment key/log/backup paths within those deletion areas. Each attempt is bounded to 10,000 visited entries and 30 seconds; large or interrupted cleanup can resume without repeating database deletion.
5. Marks completion only after cleanup succeeds, then returns the organization to `INITIALIZING` with blank organization metadata and effective default policies. The protected operator signs in freshly and performs setup again. Bootstrap continues to recognize the preserved identity.

`GET /api/v1/system/factory-reset/status` returns only safe operation/state/step/failure codes, timestamps and organization version. A failed database transaction leaves the database step pending. A failed filesystem step leaves `RESET_FAILED` with database-cleared progress retained. A process interruption leaves the operation gated; after its 90-second execution lease expires, recovery can continue it. A changed media-root fingerprint is refused, so an operator must restore/verify the original configured root rather than redirect deletion to a new path. Reset preflight returns `503 RESET_MEDIA_UNSAFE` when the media root cannot be safely inspected; verify the configured root and filesystem permissions before retrying.

During `RESETTING` / `RESET_FAILED`, use only the narrow protected recovery surface: CSRF/login, own auth/profile/password operations required for current Super User authentication, reset status, `POST /system/factory-reset/resume-prepare` and `POST /system/factory-reset/resume`. Both reset recovery paths include `/api/v1`. Ordinary identities and unrelated configuration/business operations remain gated.

Resume preparation accepts `password` and the existing `operationId`, reauthenticates, and issues a new one-use RESUME token with a new exact phrase/current version. The resume endpoint accepts the same confirmation body shape as reset and continues that persisted operation. It never creates a second reset or silently returns to ACTIVE. If old access/refresh tokens were invalidated, sign in using the retained current protected password first. A still-running lease returns `RESET_BUSY`; do not bypass it with direct SQL. Technical reset events survive the business-audit wipe and retain authorization, database-cleared, failure, resumption and completion evidence.

## Backup and restoration

Take a consistent database/media backup pair. Quiesce the application and scheduled cleanup, verify requests have drained, then export PostgreSQL and snapshot private media at the same recovery point. Record schema version, image digest and volume identity. Protect backup material and signing keys; keep backups outside managed media directories. Factory reset is not a backup mechanism.

Restore first into isolated volumes and a separate database. Verify checksums and authorized historical attachment reads before switching traffic. For a media-root move, stop writes and cleanup during the copy, preserve relative storage keys/private permissions, configure the new root and verify referenced files/capacity before resuming. Do not change a media root during unfinished factory reset. Preserve deployment logs under the operator's separate retention policy.

## Verification commands

From `server/`, use `./mvnw -B -ntp -DskipTests test-compile` and `./mvnw -B -ntp spotless:check` for an implementation checkpoint (`.\mvnw.cmd` on Windows). From the repository root, `python3 server/scripts/verify_routes.py` checks controller mappings against the permanent route manifest. Compose `config --quiet` validates configuration without starting containers.

The acceptance run is `./mvnw -B -ntp spotless:check verify` from `server/`. Surefire discovers `*Test`; Failsafe discovers `*IT` with Testcontainers PostgreSQL. Run the report verifier to detect missing/skipped required integration classes. Keep databases, media and credentials isolated; passing compilation is not acceptance.

The durable runtime OpenAPI interface is `python3 server/scripts/check_openapi.py` (compare only) or `python3 server/scripts/check_openapi.py --refresh` (refresh a reviewed intentional API change). Windows uses `python`. It creates a unique disposable Docker PostgreSQL target, ephemeral media/keys/credentials, waits for startup with a deadline, exports once, verifies the independent route/schema contract, then compares or writes the same validated export. It cleans up its own resources and never reads the working `helper.txt` or accepts a credential-bearing working database URL. `bash server/scripts/check-openapi-ci.sh` is a wrapper for the same interface. CI runs validation without deploying the application.
