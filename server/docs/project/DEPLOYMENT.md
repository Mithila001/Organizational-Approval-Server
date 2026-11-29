# Deployment and verification

## Native development

Use Java 25, the Maven Wrapper in `server/`, and a non-superuser PostgreSQL 18 application role that owns its database. Root `docker compose up -d postgres` is the DB-only development setup and binds PostgreSQL at `127.0.0.1:5433`. Create the database and application role if missing, set the role password interactively, and verify the database, role and existing schema before starting the JVM. Keep owner data and credentials in place.

Set `SPRING_PROFILES_ACTIVE=dev`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` and [JWT settings](../api/AUTHENTICATION.md) in the Java process environment. Native Java does not load Compose's `.env`. Dev scanning defaults off; uploads are validated but not checked for malware. With memory available and owner authorization, start `docker compose --profile scanning up -d clamav` and configure `OAS_SCANNER_ENABLED=true` and `OAS_SCANNER_HOST=127.0.0.1` in the JVM. ClamAV is bound to loopback at port 3310 in the development file.

## Isolated demo and production

Use the two root Compose files together with a distinct project name and an ignored environment file based on `.env.example`. The overlay removes host PostgreSQL and ClamAV bindings. Its backend network is internal. Demo defaults to validation-only uploads and does not start ClamAV; use trusted test files only. Production needs a real scanner and sufficient memory; reserve about 5 GiB for the full stack and measure its actual usage. ClamAV has an egress network for definitions. The application binds to a host loopback port for the TLS edge.

Choose one profile and use the same value in `OAS_DEPLOYMENT_PROFILE` and `--profile`. The following example is for a fresh, isolated demo and is for Phase 07 or a later authorized deployment.

```bash
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo config --quiet
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo up -d postgres
```

Use the postgres administrative console to create a non-superuser login with an interactive password and an isolated application database owned by that user. Verify the connection and the authorized migration target. Provide the application credentials and signing-key paths to Compose. Never point the demo at a mounted production volume or production credentials.

Build the Java 25 server image once from the intended revision and record its digest. Promote that image to both environments via `OAS_SERVER_IMAGE` and start the server with `up -d --no-build server` using the same project, env, file and profile arguments. The Dockerfile's base tags and the scanner tag can move. Pin verified base image digests for repeatable rebuilds and a verified scanner digest for deployment promotion. Compose waits for PostgreSQL. For production, set `OAS_SCANNER_ENABLED=true`, start ClamAV and wait for its health and definitions before allowing traffic; readiness stays DOWN until it is available. The server uses UID/GID 10001. Named volumes persist media and logs. If substituting host mounts, provision ownership and private permissions before startup. Use one server process with its mounted private media filesystem.

Use a reverse proxy to terminate TLS on a remote demo or production host and keep the app port private. Route the API and any browser application through the same site when possible. Set exact allowed origins where needed. Forward only sanitized client/HTTPS metadata from the trusted edge. The app's default forwarded-header strategy is `none`. If enabling native forwarding for real client IP rate limiting, restrict the backend to the proxy, configure the Tomcat trusted proxy pattern to match only that edge, and have the proxy overwrite inbound forwarding headers. Keep authenticated routes and cookies out of proxy caches. Use `OAS_DEMO_LOCAL_HTTP=true` only for the isolated loopback HTTP demo, with the default false everywhere else. Production always uses secure refresh cookies and disables Springdoc endpoints.

Inject secrets from the environment or the deployment's secret store. Keep the PEM private key outside the repository and readable by the container's UID. Bootstrap the first account only against the intended empty users table. Disable bootstrap and remove its password from the process environment immediately afterward. See [Authentication and bootstrap](../api/AUTHENTICATION.md). Rotate the signing pair together. Existing access tokens signed by the old key then fail verification. Valid refresh families can mint new access tokens unless separately revoked. Keep issuer/audience stable for routine key rotation.

## Readiness, backup and recovery

Poll public `GET /api/v1/health` for aggregate readiness. It returns 200/UP or 503/DOWN with no dependency details. Use process or isolated liveness probes for restarts. Read private structured logs and inspect container health for PostgreSQL, storage, and definition failures. Do not reopen traffic when dependencies are down. A scanner failure makes uploads fail closed. Keep ClamAV definitions current even if no uploads have arrived recently. Logback rotates files at 10 MB with 14-day history and a 200 MB cap. Configure a separate host or runtime policy for container console logs.

Take a consistent database and media backup pair. Quiesce the application and scheduled cleanup, verify requests have drained, then export PostgreSQL and snapshot the private media volume at the same recovery point. Record the schema migration version, image digest and volume identity. Protect backup material and signing keys. Restore into isolated volumes and a separate database first. Verify checksums and a sample of authorized historical attachment reads before switching traffic. For a media root move, stop writes and cleanup during the copy, preserve relative storage keys and permissions, configure the new root, and verify referenced files and capacity before resuming. Signatures and database references identify a file independently of its mount path. Preserve logs separately under the operator's retention policy.

## Verification commands

During the static gate, from `server/` use `./mvnw -DskipTests test-compile` and `./mvnw spotless:check` (use `.\mvnw.cmd` on Windows). From the repository root run `python server/scripts/verify_routes.py` for the static controller-to-baseline comparison. Compose `config --quiet` validates the configuration without starting containers.

Run `./mvnw spotless:check verify` from `server/`. Surefire runs `*Test` including ArchUnit. Failsafe runs `*IT` with Testcontainers PostgreSQL 18. Use only disposable databases and private temporary media/log directories. For the OpenAPI check, `bash scripts/check-openapi-ci.sh` expects a separate disposable PostgreSQL 18 service with an empty `oas_openapi` database, administrative `PGPASSWORD`, and `OAS_CI_PG_PORT`. It launches the packaged jar with ephemeral keys and bootstrap credentials, fetches the protected runtime spec, verifies all route pairs and diffs sorted JSON after dropping only the environment-specific `servers` field. Pass `--export` to replace the baseline after reviewing changes. The GitHub workflow runs on relevant pushes and pull requests and has no deployment step. See the [Phase 07 acceptance report](PHASE_07_ACCEPTANCE.md) for CI and deployment verification status.
