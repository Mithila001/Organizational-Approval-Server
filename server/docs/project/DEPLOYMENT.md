# OAS deployment

Demo and Prod use the same Spring Boot and Nginx images. Nginx serves compiled React, supports history navigation and proxies the entire `/api/v1` URI on the same origin. The backend and PostgreSQL have no host port. Only the frontend is published, on host loopback. Compose isolates projects, networks, database identity and named database, media and log volumes by environment. See the [lifecycle guide](../../../docs/GETTING_STARTED.md) for prerequisites, the Demo walkthrough and command help.

## Production setup and update

Use a private configuration on a host with a trusted HTTPS reverse proxy and a certificate for the frontend hostname. Forward all paths to **http://127.0.0.1:5175** and preserve the public Host header. Keep the direct Compose listener private and size the external proxy's request limit for the configured multipart limit (26 MiB by default). Set the exact public HTTPS origin, with no final slash. The browser must use the HTTPS entry point for login and cookie checks. Nginx forwards the complete API path and overwrites untrusted forwarding headers. Spring issues Secure refresh and CSRF cookies in Prod.

To set an origin for the current shell (replace the example hostname with yours):

```powershell
$env:OAS_ALLOWED_ORIGINS = 'https://oas.example.com'
```

```bash
export OAS_ALLOWED_ORIGINS=https://oas.example.com
```

Put the same setting in `.env.prod` or the mounted configuration for future shells. Ensure the selected configuration supplies distinct Prod credentials and keys. Then run these commands from the root. On Ubuntu, substitute `python3`.

```text
python oas.py setup --env prod
python oas.py validate --env prod
python oas.py build --env prod
python oas.py start --env prod --service database
python oas.py initialize --env prod
python oas.py start --env prod
python oas.py status --env prod
```

After a healthy start, use `curl.exe --fail https://oas.example.com/api/v1/health` (Ubuntu `curl --fail`). Open your HTTPS site, sign in with the temporary protected password, change it, then sign in again. Confirm the organization starts in initial setup and no demo accounts are present. Reload a direct application route and verify sign-out and sign-in. The temporary bootstrap password only goes to the one-shot initializer. Remove it from the private configuration once the first password change has succeeded.

To confirm independent status and persistent restart:

```text
python oas.py stop --env prod
python oas.py status --env prod
python oas.py start --env prod
python oas.py restart --env prod --service backend
python oas.py status --env prod
python oas.py stop --env prod
```

The stopped stack should report an unknown current core state and no healthy backend. A subsequent start reuses the database, media and log volumes, including the changed password. Stop also leaves built images available. For a new application revision, run `python oas.py build --env prod` and `python oas.py restart --env prod`. Compose recreates affected containers from the current images; starting with existing artifacts does not rebuild them. The same commands with `--env demo` serve the isolated demo. Expect the backend to validate and apply compatible Flyway migrations. An incompatibility requires operator review. Preserve applied migrations and storage.

On a disposable Prod verification deployment, you can defer live scanner acceptance by setting `$env:OAS_SCANNER_ENABLED = 'false'` in PowerShell or `export OAS_SCANNER_ENABLED=false` in Bash before starting the stack. Check that status reports disabled and there is no newly started ClamAV service. Check that `python oas.py populate --env prod --scenario Demo-CeylonAxisEngineering-Full` fails before population. Creation and upload checks need an organization and ordinary permissions configured through the UI.

### Build one or both images

Run these commands from the repository root. Use `python3` on Ubuntu if needed and substitute `--env prod` for Production.

```text
python oas.py build --env demo
python oas.py build --env demo --service backend
python oas.py build --env demo --service frontend
python oas.py build --env demo --refresh
```

Routine builds use BuildKit's local layer and package caches. Source-only edits reuse downloaded Maven artifacts and the pinned Maven Wrapper, or the installed frontend dependencies when the npm lockfile is unchanged. A new or cleaned builder may need to download dependencies or base images again. Routine builds use Docker's normal base-image resolution.

`--refresh` checks for newer base images, rebuilds the selected layers, and clears the selected OAS package caches before downloading dependencies again. Combine it with `--service backend` or `--service frontend` to refresh only one image. Dependency versions still come from the Maven configuration and npm lockfile. The refresh also respects any pinned base-image digests.

Builds leave existing containers running on their previous images. To deploy a selective rebuild, run `python oas.py restart --env demo --service backend` or `python oas.py restart --env demo --service frontend`. The database, media and log volumes are preserved.

## Configuration and keys

For an external configuration, mount a directory of one-value files named after the settings listed in the [configuration table](../../../docs/GETTING_STARTED.md#configuration-resolution). Include the two database credentials, exact HTTPS origin, absolute paths to both mounted PEM keys and the temporary password for initial bootstrap. Select this directory with `$env:OAS_CONFIG_DIR = 'C:\path\to\prod-config'` on Windows or `export OAS_CONFIG_DIR=/path/to/prod-config` on Ubuntu. Then run `python oas.py validate --env prod`. A valid external configuration works without `.env.prod`. The directory must be readable by the operator. PEM keys for Docker must also be readable by the container user (UID 10001 on Linux). Place them outside the repository build contexts. For locally managed deployment keys on Linux, the CLI uses an operator-only directory and read-only explicit mounts. For Windows, keep the private settings and keys under trusted user access controls.

A direct Spring launch can use `SPRING_PROFILES_ACTIVE`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `OAS_JWT_ENABLED=true`, the issuer/audience and `OAS_JWT_PRIVATE_KEY` / `OAS_JWT_PUBLIC_KEY` (paths on the server). For mounted Spring configuration use `SPRING_CONFIG_IMPORT=configtree:/absolute/config-directory/` and name files after the corresponding canonical Spring properties, such as `spring.datasource.password` and `oas.jwt.private-key`. The uppercase `OAS_*` placeholders in application.yaml can also be supplied as config-tree filenames. Spring's environment variables have higher precedence than config data for the same setting. Choose either the canonical name or its documented alias for a given setting. The CLI explicitly translates its PostgreSQL and PEM settings to their runtime counterparts. Public frontend settings never carry backend credentials into deployment bundles.

Rotate credentials only during authorized maintenance. Stop backend writers. For PostgreSQL, connect to the verified environment's PostgreSQL container as the administrator using interactive `psql -h 127.0.0.1 -U postgres -d postgres -W`. Use the interactive `\password oas_prod` command for the Prod application role and update the external or private database password to match before restarting. For JWT rotation, generate a fresh separate private/public RSA pair with OpenSSL, validate the paths, deploy both keys together and require users to sign in again. Preserve the old keys securely under the operator's recovery policy. Normal setup never rotates retained storage credentials.

## Scanner

With `OAS_SCANNER_ENABLED=true`, start the scanner with `python oas.py start --env dev --service scanner` before the native backend. Docker backend startup through the CLI starts ClamAV when enabled. Allow time and memory to load virus definitions. With scanning enabled and unavailable, uploads requiring a verdict fail closed and readiness becomes degraded. Deliberately disabling scanning removes that readiness requirement and accepts otherwise valid uploads without a malware verdict. Consider the residual risk of storing unscanned content before allowing public uploads. [Media validation and storage](MEDIA.md#scanning-and-storage)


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

Use the [operational maintenance guide](MAINTENANCE.md) for backups, staged restores, external scheduling, retention and operational reset scopes. Keep signing keys, deployment credentials and technical logs on their own preservation policy.

Docker Compose configures the JSON console log driver with three files of up to 10 MB each for PostgreSQL, ClamAV, backend and frontend containers. Existing containers need recreation to adopt the logging settings. Backend application files use their separate Logback rolling policy.

The protected System Overview presents the current process's API counts, warning and error totals, heap and CPU usage. These counters reset when the backend restarts. Storage capacity describes the filesystem containing private media. A small read-only backup status file under the environment's runtime directory reports the last CLI backup operation and completed backup timestamps. The backend does not need access to snapshot contents. A scheduler is external to OAS, so the automatic backup overdue state is unknown. The overview is unavailable when the backend is down; use `python oas.py status --env demo` and Docker logs for independent diagnostics.

The CLI writes `runtime/<env>/status/backup.json` and the deployment container reads that environment-specific directory through a read-only mount. A direct Spring launch can set `OAS_BACKUP_STATUS_FILE` to the corresponding file path. If the file is missing, unreadable, invalid or belongs to another environment, backup status is unavailable. The status directory must be readable by the backend user. It contains operation state and timestamps, not backup contents or credentials. A status-write failure produces a CLI warning and the backup continues.

To verify the overview on an initialized Demo, run `python oas.py build --env demo`, `python oas.py restart --env demo` and `python oas.py status --env demo`, then open `http://127.0.0.1:5174/api/v1/health` and expect an UP response. Sign in as the protected Super User, open System Overview, and refresh it after navigating the application. API request counts should increase. A disabled scanner is displayed as DISABLED. Use `python oas.py backup --env demo`, return to the overview, and refresh to see the completed backup. A failed backup operation appears as failed while retaining the prior successful timestamp. Restart the backend with `python oas.py restart --env demo --service backend` and confirm that in-process counters begin again. Stop the backend with `python oas.py stop --env demo --service backend` and run `python oas.py status --env demo` to check independent service status. Restart it when finished.

Test controlled failures on disposable data. Run `curl.exe -i http://127.0.0.1:5174/api/v1/observability-check` in PowerShell, or `curl -i http://127.0.0.1:5174/api/v1/observability-check` on Ubuntu. Expect a 4xx response. Refresh System Overview and confirm the client-error count increased without increasing the server-error count. Review private logs for diagnosis rather than adding secrets or file contents to the overview. Check the interface in both light and dark themes. On Ubuntu use `python3` for the Python commands.

For a controlled 5xx check, use a disposable Demo with an ordinary account allowed to upload a Letter attachment. Set `$env:OAS_SCANNER_ENABLED = 'true'` in PowerShell, or `export OAS_SCANNER_ENABLED=true` in Bash, then run `python oas.py restart --env demo`. Allow ClamAV to finish starting. Confirm a valid PNG upload succeeds, then run `python oas.py stop --env demo --service scanner` and retry an upload. Expect a visible scanner-unavailable error and an increased 5xx count in the protected overview. Restore the previous scanner setting in the same terminal and run `python oas.py restart --env demo`. The enabled scanner check downloads definitions and uses significant memory.

For a controlled failed-backup check, set `$env:OAS_BACKUP_ROOT = (Join-Path (Get-Location) 'missing-observability-test')` in PowerShell, or `export OAS_BACKUP_ROOT="$PWD/missing-observability-test"` in Bash, then run `python oas.py backup --env demo`. Expect an error and a FAILED backup status while the previous successful timestamp remains visible. Restore the original environment setting with `Remove-Item Env:OAS_BACKUP_ROOT` or `unset OAS_BACKUP_ROOT` if the value came from the private profile file.

## Verification commands

From `server/`, use `./mvnw -B -ntp -DskipTests test-compile` and `./mvnw -B -ntp spotless:check` for an implementation checkpoint (`.\mvnw.cmd` on Windows). From the repository root, `python3 server/scripts/verify_routes.py` checks controller mappings against the permanent route manifest. Compose `config --quiet` validates configuration without starting containers.

The acceptance run is `./mvnw -B -ntp spotless:check verify` from `server/`. Surefire discovers `*Test`; Failsafe discovers `*IT` with Testcontainers PostgreSQL. Run the report verifier to detect missing/skipped required integration classes. Keep databases, media and credentials isolated; passing compilation is not acceptance.

The durable runtime OpenAPI interface is `python3 server/scripts/check_openapi.py` (compare only) or `python3 server/scripts/check_openapi.py --refresh` (refresh a reviewed intentional API change). Windows uses `python`. It creates a unique disposable Docker PostgreSQL target, ephemeral media/keys/credentials, waits for startup with a deadline, exports once, verifies the independent route/schema contract, then compares or writes the same validated export. It cleans up its own resources and never reads the working `helper.txt` or accepts a credential-bearing working database URL. `bash server/scripts/check-openapi-ci.sh` is a wrapper for the same interface. CI runs validation without deploying the application.

For an intentional overview contract change, from the repository root in PowerShell run:

```powershell
Push-Location server
.\mvnw.cmd -DskipTests package
if ($LASTEXITCODE -ne 0) { throw 'Backend package failed.' }
Pop-Location
python server/scripts/check_openapi.py --refresh
if ($LASTEXITCODE -ne 0) { throw 'OpenAPI refresh failed.' }
python server/scripts/verify_routes.py server/docs/api/openapi.json
```

On Ubuntu, run `cd server && sh ./mvnw -DskipTests package && cd ..`, followed by `python3 server/scripts/check_openapi.py --refresh` and `python3 server/scripts/verify_routes.py server/docs/api/openapi.json`. Review the generated contract diff. Packaging with skipped tests prepares the runtime export and does not establish backend acceptance.
