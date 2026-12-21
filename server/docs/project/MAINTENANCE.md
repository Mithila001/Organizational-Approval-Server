# Backup, restoration and operational resets

Use these commands from the repository root. Windows examples use PowerShell and `python`. On Ubuntu use `python3` in the same commands. Prerequisites are a working [OAS installation](../../../docs/GETTING_STARTED.md#prerequisites), a local Docker daemon with the PostgreSQL 18 image, and a private backup destination with room for the database and media. Restore and application-data reset also need the current backend code. For Demo and Prod, build and deploy the Phase 2 images before taking an acceptance run.

## Configuration and ownership

| Setting | Meaning |
| --- | --- |
| `OAS_BACKUP_ROOT` | Existing private directory; default `backups/` under the checkout. A custom location can be on another disk or a mounted share. It must be outside deployment secrets, media, logs and database storage. Within the checkout, use the ignored `backups/` tree. |
| `OAS_BACKUP_RETENTION` | Number of valid automatic snapshots to keep. Default 7. Minimum 1. |
| `--automatic` | Marks a new snapshot as eligible for automatic retention. Absent, a new backup is manual. |
| `--confirm <env>` | Required for restore and all reset scopes. Type the exact target environment again. |
| `--skip-backup` | Waives the recovery backup for a reset of verified disposable Dev or Demo data. Unavailable in Prod. |

Set values through the environment, mounted configuration or the private profile file as described in [configuration resolution](../../../docs/GETTING_STARTED.md#configuration-resolution). Use an account that already has access to Docker and the destination. The CLI tests actual file creation and cleanup before taking a snapshot. It refuses symlinks, junctions and overlapping paths. Pre-mount remote storage before scheduled invocation.

Each completed snapshot under `<root>/<env>/<id>/` contains `database.dump` (compressed PostgreSQL custom format), `media.tar.gz` (lossless private media), `manifest.json` and `checksums.sha256`. The manifest identifies the source, timestamps, revision, available server image ID, PostgreSQL major version, Flyway history and artifact sizes. Incomplete work directories are hidden from snapshot listing and retention.

Snapshots contain private records, media and application account password hashes. Restrict access and use trusted protected storage. SHA-256 detects corruption. Restore only snapshots from a trusted operator or from your own verified storage. Keep database connection credentials, bootstrap provisioning details, JWT signing keys and technical logs under separate backup and access policies. The snapshots do not contain deployment credentials, signing keys or logs. Retain any keys needed for the intended target and rotate separately if compromised.

## Commands

```text
python oas.py backup --env demo
python oas.py backup --env demo --list
python oas.py backup --env demo --verify --snapshot <id>
python oas.py backup --env demo --automatic
python oas.py backup --env demo --prune
python oas.py restore --env demo --snapshot <id> --confirm demo
```

Replace `<id>` with a printed snapshot ID and use the actual environment consistently. Listing checks manifests and sizes. Verification reads the complete dump and archive and verifies checksums. It can run with the database stopped if the PostgreSQL image is cached. It does not perform an application restore.

For a live Demo or Prod backup, the CLI stops the backend, confirms application database clients have disconnected, temporarily fences new application connections, and captures PostgreSQL and media together. It restarts the same backend container if it was running before. Dev runs Java natively. Stop it with Ctrl+C in its original terminal before any snapshot, restore or operational reset. Keep the database running. Disconnect open SQL clients. After a Dev operation, start the backend manually when ready.

Restore creates a recovery snapshot for the live database, then restores the requested dump into a separate database with the target application role. It compares the stored and restored Flyway history and runs the current backend against the staging database to validate checksums and apply compatible pending migrations. Unknown history, incompatible checksums and unsupported downgrades fail before cutover. This release supports same-major PostgreSQL restores. The media archive is checked for unsafe paths and reconstructed before extraction. Every READY database media reference must match the archived path, byte count and SHA-256 digest.

During cutover, the database names switch transactionally. The prior media and database are retained until the replacement has passed checks. A deployed backend that was running before a restore must regain readiness before the old pair is retired. Originally stopped services stay stopped. A restored environment requires fresh sign-in because refresh tokens are cleared and credential versions advance past both the source and the prior target. Account passwords return to the snapshot versions. A core-incomplete snapshot with no prior running application still requires normal initialization before the backend can serve it.

### Reset scopes

| Scope | Deletes | Retains |
| --- | --- | --- |
| `application-data` | Organization, ordinary users, workflows, Letters and managed private media. | Schema and Flyway history, reference catalogue, the protected account and password, infrastructure and deployment configuration. |
| `database` | The application database and managed media. Installs an empty database under the same role. | Deployment configuration, keys, role, other databases and Docker volumes. |
| `environment` | The identified OAS containers, networks and volumes. For Dev, also clears the four managed media areas. | Backup storage, environment files, generated and external secrets, images and native Dev logs. |

Every reset defaults to taking a recovery snapshot if recoverable application data exists. If a required backup fails, the reset stops. Database and environment resets require core initialization again. No reset automatically starts the backend or populates demo data. The user-facing [Super User factory reset](DEPLOYMENT.md#factory-reset-and-recovery) remains separately protected by password reauthentication, confirmation and the application lease. The operator application-data reset uses the same deletion, media cleanup and reset state machine through a local one-shot. There is no new reset HTTP route.

## Manual acceptance on disposable Demo

Use a disposable Demo. These steps intentionally replace data. If your current Demo contains work you need, use an isolated test host or Docker installation. Leave Dev and Prod untouched. Use a known-good small PNG for the media checks.

### Prepare and take a complete backup

From the repository root:

```powershell
New-Item -ItemType Directory -Force backups/phase2-acceptance
$env:OAS_BACKUP_ROOT = (Resolve-Path backups/phase2-acceptance).Path
python oas.py setup --env demo
python oas.py build --env demo
python oas.py start --env demo --service database
python oas.py initialize --env demo
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Full
python oas.py start --env demo
```

On Ubuntu, use `mkdir -p backups/phase2-acceptance` and `export OAS_BACKUP_ROOT="$(pwd)/backups/phase2-acceptance"`. Enter the protected bootstrap password when population asks for the current password. Open **http://127.0.0.1:5174**. Sign in as an ordinary user such as `maliths`, upload the PNG as a profile photo and download it once. Create a recognizable Letter draft if that user has creation authority.

```powershell
python oas.py backup --env demo
python oas.py backup --env demo --list
$original = Read-Host 'Enter the manual snapshot ID printed above'
python oas.py backup --env demo --verify --snapshot $original
python oas.py status --env demo
```

On Ubuntu set the variable with `read -r original` and use `"$original"`. Expect one completed manual snapshot, a verified dump and media archive, and the backend running again. If it was stopped before the backup it should remain stopped.

### Restore and verify real media

In the UI, replace or remove the photograph and change the draft title. Then run:

```powershell
python oas.py restore --env demo --snapshot $original --confirm demo
python oas.py status --env demo
python oas.py backup --env demo --list
```

Expect the manual snapshot and a new recovery snapshot. Sign in again and confirm the pre-change draft title and photograph. Download the photograph and compare it with the original. On Windows use `Get-FileHash -Algorithm SHA256 <path>` for each file. Ubuntu uses `sha256sum <path>`. The two hashes should match. This step demonstrates actual recoverability beyond artifact verification.

### Reject invalid or inaccessible backups

Use a copy under a separate backup root and leave the initial snapshot alone.

```powershell
$savedRoot = $env:OAS_BACKUP_ROOT
New-Item -ItemType Directory -Force backups/phase2-corrupt/demo
Copy-Item -LiteralPath (Join-Path $savedRoot "demo/$original") -Destination backups/phase2-corrupt/demo -Recurse
$env:OAS_BACKUP_ROOT = (Resolve-Path backups/phase2-corrupt).Path
Add-Content -LiteralPath "backups/phase2-corrupt/demo/$original/database.dump" -Value 'corrupt copy'
python oas.py backup --env demo --verify --snapshot $original
python oas.py restore --env demo --snapshot $original --confirm demo
$env:OAS_BACKUP_ROOT = Join-Path $savedRoot 'missing-test-directory'
python oas.py backup --env demo
$env:OAS_BACKUP_ROOT = $savedRoot
python oas.py status --env demo
```

On Ubuntu use `saved_root=$OAS_BACKUP_ROOT`, `mkdir -p backups/phase2-corrupt/demo`, `cp -a "$saved_root/demo/$original" backups/phase2-corrupt/demo/`, and `printf 'corrupt copy\n' >> "backups/phase2-corrupt/demo/$original/database.dump"`. Set the root using `export OAS_BACKUP_ROOT=...` and restore it with `export OAS_BACKUP_ROOT="$saved_root"`. Both operations on the corrupt copy should fail before stopping the backend. A missing destination should fail before creating a snapshot. To test access denial, select an existing private test directory on which your scheduled OS account cannot create a file and repeat the backup. Expect a permissions error. Use the same account you will schedule and keep its ordinary permissions.

### Verify retention

```powershell
$env:OAS_BACKUP_RETENTION = '1'
python oas.py backup --env demo --automatic
python oas.py backup --env demo --automatic
python oas.py backup --env demo --prune
python oas.py backup --env demo --list
Remove-Item Env:OAS_BACKUP_RETENTION
```

On Ubuntu use `export OAS_BACKUP_RETENTION=1` and `unset OAS_BACKUP_RETENTION`. Expect the newest valid automatic snapshot and all valid manual and recovery snapshots. The prune operation leaves invalid and unrelated files undisturbed. It keeps at least one valid automatic snapshot when any exist.

### Verify all three reset scopes

**Each command below is destructive to the named disposable Demo.** The first default reset takes a recovery snapshot. Subsequent resets also take one whenever a recoverable database exists.

```text
python oas.py reset --env demo --scope application-data --confirm demo
python oas.py start --env demo
```

Confirm the existing protected password still works, a new sign-in is required, the organization is back in initial setup, and ordinary accounts, Letters and prior private media are gone. Stop the backend, restore the original snapshot, then check the database reset:

```text
python oas.py stop --env demo --service backend
python oas.py restore --env demo --snapshot <original-id> --confirm demo
python oas.py reset --env demo --scope database --confirm demo
python oas.py status --env demo
python oas.py initialize --env demo
python oas.py start --env demo
```

Replace `<original-id>` with the printed snapshot ID. Expect an incomplete core before initialization. Use the configured or prompted temporary bootstrap password on first login after the new database is initialized. Then check environment reset:

```text
python oas.py reset --env demo --scope environment --confirm demo
python oas.py backup --env demo --list
python oas.py setup --env demo
python oas.py start --env demo --service database
python oas.py restore --env demo --snapshot <original-id> --confirm demo
python oas.py start --env demo
```

The reset removes Demo-owned Docker containers, networks and volumes. The backup list, environment file and deployment signing keys should remain. The final restore proves recovery into newly provisioned infrastructure. Confirm representative media access again.

For the separate business feature, perform the existing **Factory reset** action in the protected System Overview on disposable Demo. Confirm its password prompt and typed organization confirmation, then verify a fresh login with the same protected password, preserved infrastructure and an initializing organization. The operator command is not involved in this UI test. [Factory reset protocol and recovery](DEPLOYMENT.md#factory-reset-and-recovery)

When finished, stop Demo using `python oas.py stop --env demo`. Retain the acceptance snapshots under the test root until you are done with recovery testing.

## Schedule automatic snapshots

The schedule lives outside Spring. Use the same user and local Docker context as the manual command. Supply credentials and the destination through the scheduled account's private profile file or preconfigured mounted settings. Test the exact scheduled command manually first. Daily (24-hour) execution is the initial schedule. Change the scheduler interval if your recovery needs differ.

**Windows Task Scheduler**, from the repository root as the operator:

```powershell
$root = (Get-Location).Path
$python = (Get-Command python).Source
$action = New-ScheduledTaskAction -Execute $python -Argument ('"{0}\oas.py" backup --env demo --automatic' -f $root) -WorkingDirectory $root
$trigger = New-ScheduledTaskTrigger -Daily -At 2am
Register-ScheduledTask -TaskName 'OAS Demo daily backup' -Action $action -Trigger $trigger
Start-ScheduledTask -TaskName 'OAS Demo daily backup'
Get-ScheduledTaskInfo -TaskName 'OAS Demo daily backup'
```

Run the task while the selected user and Docker Desktop are available. Inspect task result and backup listing after it finishes. Use the correct environment and a distinct task name for each target. If the task cannot see the disk or Docker, check the scheduled account and its profile. Avoid mapped drives unavailable to that account.

**Ubuntu cron**, edit with `crontab -e` and use the absolute Python and checkout paths. Create a private log directory with `install -d -m 700 "$HOME/oas-task-logs"`.

```cron
0 2 * * * cd '/absolute/path/to/OAS' && /usr/bin/python3 oas.py backup --env demo --automatic >> "$HOME/oas-task-logs/demo-backup.log" 2>&1
```

An external runner or systemd timer can invoke the same command as an authorized user, in the repository directory. Confirm a scheduled run creates an automatic snapshot with `python3 oas.py backup --env demo --list`. Native Dev requires its backend to be stopped first. Schedule an explicit maintenance window if you schedule Dev.

## Failure handling

- **Other PostgreSQL sessions or native process present.** Close SQL consoles and use Ctrl+C in the Dev backend terminal. The CLI does not terminate foreign sessions or operating-system processes.
- **Backup fails or storage is too small.** Check the configured destination, mounts and available space. Incomplete folders are excluded from list and prune. The original backend is restarted when feasible. Check `status` and private Docker/backend logs before retrying.
- **Restore rejects schema, dump or media.** Keep the original live state. Use a snapshot for the same environment and PostgreSQL major and a backend version that supports its Flyway history. Restore validation estimates compressed dump expansion and checks media capacity separately. If the database expands beyond the estimate, staging can fail without replacing the live database.
- **Interrupted maintenance.** Keep `runtime/<env>/maintenance.json`, the backup folder and any staged database/media. Use `python oas.py restore --env demo --recover --confirm demo`. If recovering a backup or restore and PostgreSQL is stopped, first run `python oas.py start --env demo --service database`. Recovery rolls back an interrupted database/media switch or releases the backup fence. If an environment reset was already confirmed and partially executed, recovery completes that reset. Use the same configuration and local Docker daemon. Inspect status and start application services explicitly after recovery.
- **Application-data reset reports RESET_FAILED.** Keep the media root and credentials unchanged. Use the protected [factory reset recovery](DEPLOYMENT.md#factory-reset-and-recovery) to resume the committed operation. Fresh sign-in may be required.
- **Restore rejects during the required recovery snapshot.** Repair source connectivity or media/reference consistency before retrying. The command retains the active data if it cannot secure a required recovery point.
- **Restore fails before cutover.** The CLI cleans up the staging database and keeps the live database, private media and completed snapshots. It restarts any application containers it stopped. If no maintenance journal remains, check status and retry using the original snapshot ID.
