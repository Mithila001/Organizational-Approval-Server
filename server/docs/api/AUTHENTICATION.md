# Authentication and security

## Configuration

Set `OAS_JWT_ENABLED=true`, `OAS_JWT_ISSUER`, `OAS_JWT_AUDIENCE`, `OAS_JWT_PRIVATE_KEY`, and `OAS_JWT_PUBLIC_KEY` in the server process environment. Key values are absolute PEM file paths. Use an RSA PKCS#8 private key and its matching X.509 public key; keep the private key outside source control and inject it as a mounted secret in deployed environments. For local development, create a pair with:

```powershell
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out jwt-private.pem
openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
```

Access tokens use RS256, a fixed configured issuer and audience, a 10-minute lifetime, subject, token ID, expiry, issue time, and credential version. The refresh idle lifetime defaults to 7 days and the session family has a 30-day absolute expiry. The database stores only a SHA-256 hash of each 256-bit random refresh token. Refresh rotates the token atomically under the authorization guard and session/token locks. Reuse of a previously used token revokes the family and commits that revocation before returning the generic authentication failure. A scheduled cleanup removes token history in batches of 1,000 only after the session's absolute expiry.

Configure `OAS_ALLOWED_ORIGINS` as a comma-separated list of exact origins, including scheme and port when needed. Wildcards are rejected. An empty value disables cross-origin access. Credentialed CORS allows the configured origins, API methods, and only `Authorization`, `Content-Type`, and `X-XSRF-TOKEN` request headers. Remote deployments require HTTPS; production requires malware scanning. Demo may use validation-only uploads for trusted files. The refresh cookie uses `HttpOnly`, `SameSite=Lax`, path `/api/v1/auth`, and `Secure` on HTTPS and deployed profiles. An explicitly enabled, loopback-only HTTP demo uses local cookie behavior.

## First account bootstrap

Bootstrap is an explicit one-time operator action, never an HTTP endpoint. Set `OAS_BOOTSTRAP_ENABLED=true`, `OAS_BOOTSTRAP_USERNAME`, `OAS_BOOTSTRAP_DISPLAY_NAME`, and a unique `OAS_BOOTSTRAP_PASSWORD` of 12–128 characters. Optional `OAS_BOOTSTRAP_HR_UNIT` and `OAS_BOOTSTRAP_SU_UNIT` set initial unit labels. Start the server once against the intended initialized database, then turn bootstrap off and remove the password from the process environment. It takes the exclusive authorization guard, refuses if any user exists, creates one HR unit, an ordinary Super User unit, the protected `SUPER_USER` role, and one forced-change Super User account. It never resets credentials on restart. No role grants or default credentials are seeded.

## Client flow

1. Request `GET /api/v1/auth/csrf`; retain the CSRF cookie and returned token.
2. Send the token in `X-XSRF-TOKEN` and cookies enabled on login, refresh, and logout requests.
3. Keep `accessToken` in memory and send it as `Authorization: Bearer …` for protected requests. Do not store refresh tokens in JSON, local storage, or application logs.
4. Serialize refresh calls across requests and browser tabs. Concurrent use of one refresh token is treated as replay and revokes the family.
5. A forced-change account may call `/auth/me` and `/auth/change-password` only. After password change, sign in again; existing access and refresh credentials are invalidated.

Normal logout revokes the refresh family and clears the cookie. The access token can remain valid until its short expiry unless the account's credential version changes. Password reset, password change, disable, and re-enable bump that version. Every authenticated request checks current account status and credential version; permission and scope facts are resolved live and are never trusted from JWT claims.

The `/auth/me` response includes `memberships`, an array of objects containing `workflowId`, `nodeId`, and `requiredRole`. These identify active workflow responsibilities. The separate `/me/eligible-workflows` endpoint reports whether a membership can currently be used for submission.

## Password and rate limits

Password hashes use Argon2id from Spring Security's `defaultsForSpringSecurity_v5_8` configuration: 16 MiB memory, two iterations, one lane, 16-byte salt, and 32-byte output. Login failures are generic; unknown usernames also incur an Argon2id verification. Login throttling permits ten failed requests per IP/normalized username per rolling 60-second window. Refresh throttling permits ten failed requests per IP in that window. The synchronized in-process limiter retains at most 5,000 keys and is suitable for one server process; use a shared limiter before horizontal scaling. The framework does not trust forwarded client IP headers by default.

## Authorization and errors

Super User authority comes from the protected `SUPER_USER` role classification and is not an assignable permission. HR authority requires the designated HR unit, an explicit delegated capability, and a separate `ALL_UNITS` or `SELECTED_UNITS` scope. HR cannot manage HR or Super User accounts, change protected grants, or extend scope. General individual grants are `letter.edit_review` and `letter.read_history`; Super Users use the individual-permissions endpoint to set protected HR delegations on HR accounts. HR can only replace ordinary grantable permissions on regular users inside scope. Role changes are checked against occupied workflow nodes under the global authorization guard and sorted workflow locks.

Errors use RFC 9457 Problem Details and stable codes. Login and refresh failure return `401 AUTH_REQUIRED`; throttling returns `429 RATE_LIMITED`; authorization failure returns `403 FORBIDDEN`; validation returns `400 INVALID_REQUEST`; stale versions return `409 STALE_VERSION`. Responses and auth token endpoints use `Cache-Control: no-store`. No password, token, or document body is written to audit context.
