# Authentication and security

## Configuration

Set `OAS_JWT_ENABLED=true`, `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE`, `OAS_JWT_PRIVATE_KEY`, and `OAS_JWT_PUBLIC_KEY` in the server process environment. Key values are absolute PEM file paths. Use an RSA PKCS#8 private key and its matching X.509 public key; keep the private key outside source control and inject it as a mounted secret in deployed environments. For local development, create a pair with:

```powershell
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out jwt-private.pem
openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
```

Access tokens use RS256, a fixed configured issuer and audience, a 10-minute lifetime, subject, token ID, expiry, issue time, and credential version. The refresh idle lifetime defaults to 7 days and the session family has a 30-day absolute expiry. The database stores only a SHA-256 hash of each 256-bit random refresh token. Refresh rotates the token atomically under the authorization guard and session/token locks. Reuse of a previously used token revokes the family and commits that revocation before returning the generic authentication failure. A scheduled cleanup removes token history in batches of 1,000 only after the session's absolute expiry.

Configure `OAS_ALLOWED_ORIGINS` as a comma-separated list of exact origins, including scheme and port when needed. Wildcards are rejected. An empty value disables cross-origin access. Credentialed CORS allows the configured origins, API methods, and only `Authorization`, `Content-Type`, and `X-XSRF-TOKEN` request headers. Remote deployments require HTTPS. Scanning defaults to enabled in Prod and disabled in Dev and Demo; operators may explicitly disable it. Disabled scanning permits otherwise valid uploads without a malware verdict. Enabled but unavailable scanning rejects uploads. The refresh cookie uses `HttpOnly`, `SameSite=Lax`, path `/api/v1/auth`, and `Secure` on HTTPS and deployed profiles. An explicitly enabled, loopback-only HTTP demo uses local cookie behavior.

## First account bootstrap

Bootstrap is an explicit operator action. Set `OAS_BOOTSTRAP_ENABLED=true`, `OAS_BOOTSTRAP_USERNAME`, `OAS_BOOTSTRAP_DISPLAY_NAME`, and a unique `OAS_BOOTSTRAP_PASSWORD` of 12–128 characters. Start the server against the intended database, then disable bootstrap and remove the password from its environment. Bootstrap creates a single protected `SUPER_USER` principal with forced password change. Re-running it preserves the existing identity and credentials. V4 initializes organization setup independently.

New bootstrap usernames follow the provisioning contract: 1–128 ASCII letters/digits, beginning with a letter; they are stored lowercase. Existing usernames that do not match the new provisioning format remain valid for case-insensitive sign-in and require explicit remediation before changing their names.

## Client flow

1. Request `GET /api/v1/auth/csrf`; retain the CSRF cookie and returned token.
2. Send the token in `X-XSRF-TOKEN` and cookies enabled on login, refresh, and logout requests.
3. Keep `accessToken` in memory and send it as `Authorization: Bearer …` for protected requests. Do not store refresh tokens in JSON, local storage, or application logs.
4. Serialize refresh calls across requests and browser tabs. Concurrent use of one refresh token is treated as replay and revokes the family.
5. A forced-change account may call `/auth/me` and `/auth/change-password` only. After password change, sign in again; existing access and refresh credentials are invalidated.

Normal logout revokes the refresh family and clears the cookie. The access token can remain valid until its short expiry unless the account's credential version changes. Password reset, password change, disable, and re-enable bump that version. Every authenticated request checks current account status and credential version; permission and scope facts are resolved live and are never trusted from JWT claims.

The `/auth/me` response contains current identity, `principalKind`, `setupState`, `administrativeScope` and effective capability keys. The legacy `memberships` field is an empty array; it is not the workspace catalogue. Use `GET /me/workspaces` for current/draining/history participation and `/me/workspaces/{workflowId}/entries` for eligible submission purposes. Workflow management scope alone never creates personal participation.

## Password and rate limits

Password hashes use Argon2id from Spring Security's `defaultsForSpringSecurity_v5_8` configuration: 16 MiB memory, two iterations, one lane, 16-byte salt, and 32-byte output. Login failures are generic; unknown usernames also incur an Argon2id verification. Login throttling permits ten failed requests per IP/normalized username per rolling 60-second window. Refresh throttling permits ten failed requests per IP in that window. The synchronized in-process limiter retains at most 5,000 keys and is suitable for one server process; use a shared limiter before horizontal scaling. The framework does not trust forwarded client IP headers by default.

## Authorization and errors

Super User is a protected principal kind outside business membership. Ordinary accounts require an active role and unit and an `ACTIVE` organization for login, refresh, and bearer access. The profile exposes `principalKind`, `setupState`, current business capabilities, and ordinary administrative scope. Super User has no ordinary role/unit or administrative scope, its capability list is empty, and `memberships` is an empty array. Temporary credentials can start one session per credential generation. Keep that session until the forced password change succeeds.

Errors use RFC 9457 Problem Details and stable codes. Login and refresh failure return `401 AUTH_REQUIRED`; throttling returns `429 RATE_LIMITED`; authorization failure returns `403 FORBIDDEN`; validation returns `400 INVALID_REQUEST`; stale versions return `409 STALE_VERSION`. Responses and auth token endpoints use `Cache-Control: no-store`. No password, token, or document body is written to audit context.



## Setup and protected recovery

A new organization starts `INITIALIZING`. Only the protected principal can authenticate/use its setup path until readiness succeeds and `POST /system/setup/finalize` commits `ACTIVE`. New ordinary users have a forced password change; they cannot be used as workflow coverage before that change succeeds. Ordinary profiles may become incomplete after field/role evolution, but profile completeness does not itself block login or Letter work.

During `RESETTING` or `RESET_FAILED`, ordinary login/refresh and business operations remain gated. The protected actor can obtain a fresh recovery session and use the restricted reset status/resume path even after the old access and refresh credentials were invalidated. Reset preparation reauthenticates the current password; confirmation uses a short-lived one-use token bound to the actor, session and organization version. See [Administration](ADMINISTRATION.md) for exact reset requests and recovery flow.

Every protected service checks current authority under the authorization guard. JWTs carry identity and credential version, not trusted permission/scope snapshots. Temporary workflow suspension preserves authorized historical document reads; disabling the account, invalidating its credential version, or removing its read authority does not. Super User can inspect protected administrative metadata without gaining a Letter-content grant.

## API documentation access

`GET /v3/api-docs` and the development API documentation routes are outside `/api/v1` and require authenticated access in dev/demo. Springdoc is disabled in production. The disposable OpenAPI exporter uses ordinary bootstrap/login/security behavior rather than a documentation-only authentication bypass. The public `/api/v1/health` continues to expose only general status.
