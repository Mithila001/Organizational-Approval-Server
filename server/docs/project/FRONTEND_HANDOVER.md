# Frontend integration handover

## Start the backend

For the native Windows startup script and opt-in sample accounts, see [Native development on Windows](DEVELOPMENT.md).

1. Use Java 25 and PostgreSQL 18. For DB-only development run `docker compose up -d postgres` from the repository root. Confirm the intended development database and a non-superuser application role before startup.
2. In the backend PowerShell session set `SPRING_PROFILES_ACTIVE=dev`, `SPRING_DATASOURCE_URL` (for the root Compose setup, `jdbc:postgresql://127.0.0.1:5433/oas_dev`), `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Native Java uses the process environment. Generate a private RSA pair outside source control and set `OAS_JWT_ENABLED=true`, `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE`, `OAS_JWT_PRIVATE_KEY` and `OAS_JWT_PUBLIC_KEY` using absolute PEM paths for the keys.
3. Set `OAS_ALLOWED_ORIGINS` to the exact frontend origin for direct cross-origin requests. Use the same hostname for frontend and backend in local development, or route the API through the frontend's same-origin development proxy.
4. In `server/` run `.\mvnw.cmd spring-boot:run`. The default API base is `http://127.0.0.1:8080/api/v1`. Check `GET /api/v1/health` for HTTP 200 and `{"status":"UP"}`.

[Deployment and startup](DEPLOYMENT.md) · [JWT and bootstrap configuration](../api/AUTHENTICATION.md)

## Bootstrap and authenticate

- For a database with an empty users table, start once with `OAS_BOOTSTRAP_ENABLED=true`, `OAS_BOOTSTRAP_USERNAME`, `OAS_BOOTSTRAP_DISPLAY_NAME` and a unique 12–128-character `OAS_BOOTSTRAP_PASSWORD`. Disable bootstrap and remove the password from the process environment after account creation. The existing account persists.
- Fetch `GET /auth/csrf` with credentials enabled. Send its JSON `token` as `X-XSRF-TOKEN` and include cookies for login, refresh and logout. Login sends `{username,password}`. Keep the returned access token in memory and send it as a bearer token on protected requests. The browser holds the HttpOnly refresh cookie. Serialize refresh across concurrent requests and tabs.
- When `mustChangePassword` is true, use the bearer token on `POST /auth/change-password` with `{currentPassword,newPassword}`, then sign in again. Use the initial Super User to configure units, roles, users and a first workflow.

## API documentation and limits

- Use the checked-in [OpenAPI JSON](../api/openapi.json) and [consumer API guide](../api/README.md). The live `GET /v3/api-docs` is outside `/api/v1` and requires a valid bearer token in dev/demo. Springdoc is disabled in production.
- Use Problem Details `code` for error handling. Reload current state after stale version, step or revision conflicts. Fetch private attachment bytes with the bearer header.
- For dev/demo with scanning disabled, use trusted files only. The server validates file formats and active content. Production requires real malware scanning, and upload/readiness fail closed when an enabled scanner is unavailable. Image deployment, restart persistence and real scanner checks are deferred.

[Letters and media](../api/LETTERS.md) · [Administration, work queues and audit](../api/ADMINISTRATION.md) · [Acceptance and verification limits](PHASE_07_ACCEPTANCE.md)
