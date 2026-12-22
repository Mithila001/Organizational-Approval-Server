> Phase 2: consolidate this guide into BACKEND.md.

# Backend development

Use the [installation guide](../GETTING_STARTED.md) for first-time and routine commands. Dev uses Java 25 and the Maven Wrapper on the host and PostgreSQL 18 in Docker. Flyway applies compatible pending migrations on backend startup. Keep migration history intact.

## Core initialization and Ceylon Axis

Core initialization applies migrations, verifies system reference data and establishes the protected account if it is absent. The organization stays `INITIALIZING` until the protected administrator finishes setup or an authorized operator explicitly populates Ceylon Axis.

The three existing JSON fixtures in [server/config](../../server/config) supply the organization, staffed workflows and activity. Basic and Full share the same organization transaction. Full adds six workflow identities, seven published versions, 60 initial Letters, two resubmissions and six derived Letters. It commits workflow setup, Letter activity and delivery/acknowledgement stages separately for resumability. A matching completed population can be rerun safely. Full can extend Basic while workflows and Letters are still empty. Once operators add their own workflows or Letters, resolve that conflict through normal administration.

The runner requires the matching isolated Dev or Demo database and role, a protected credential and an untouched organization or a matching initialization fingerprint. An existing protected password persists unless the fixture run consumes its temporary first-login password. Fixture employees use the disposable shared credential. Both scenarios are blocked in Prod. The normal application does not execute either scenario.

For source-level tests, [dev-organization.example.json](../../server/config/dev-organization.example.json) remains a small example of the organization initializer's input contract. The public CLI accepts only the two fixed Ceylon Axis scenarios.

## Predictable fixture scenario

The example creates `creator`, `reviewer1`, `reviewer2`, `recipient` and `manager`, plus the separately bootstrapped protected identity. The two reviewers have the same role. The manager has explicit ordinary administration targets, Main Office plus Records Office unit scope, and workflow configuration scope. The recipient belongs to Records Office. All fixture accounts inherit the role defaults through normal provisioning.

After each employee completes their first-password change, use the workflow APIs in [Administration](../api/ADMINISTRATION.md) and [Letters](../api/LETTERS.md) to create a small published DAG: a creator ENTRY, a reviewer checkpoint staffed by both reviewers, a forward correction checkpoint, a later review checkpoint and END. Configure explicit primary routes for every supported signal. A correction goes forward to a new checkpoint, never back around a cycle. Add a passive recipient delivery branch with personal acknowledgement to demonstrate the independent notification task.

Submit one Letter on version 1, then publish a compatible version 2. Keep version 1's instance draining while admitting new Letters through version 2; both should appear in the appropriate workspace with their distinct responsibilities. Competing same-role reviewer actions use task versions and permit only one commit. The dedicated workflow/runtime/acceptance tests construct these execution cases in disposable databases; the low-level JSON initializer intentionally does not manufacture completed Letter history or bypass forced password changes.

The [protected sign-in smoke helper](../../server/scripts/check-dev-seed.ps1) can verify fixture accounts through HTTP. Run the public lifecycle commands through [oas.py](../../oas.py).

## Verification and common failures

Use [Deployment](../operations/DEPLOYMENT.md) for the durable verification command interface. Compilation and focused tests belong to implementation checkpoints; run broad acceptance once against disposable targets.

- `SETUP_NOT_READY`: inspect readiness issues for missing metadata/units/roles, invalid capability prerequisites, draft profile fields or invalid delegation.
- `STALE_VERSION` or `STALE_POLICY`: refresh current metadata and confirm the intended change before retrying. Do not invent a reason or automatically replay business actions.
- `PASSWORD_CHANGE_REQUIRED`: complete the forced change and sign in again. Do not repeatedly log in with a one-use temporary credential.
- `SCANNER_UNAVAILABLE`: configure and ready ClamAV for upload tests. See [media settings](MEDIA.md#scanning-and-storage) for the difference between disabled and unavailable scanning.
- `RESETTING` / `RESET_FAILED`: use the protected recovery sequence in [Deployment](../operations/DEPLOYMENT.md); do not toggle the organization state with SQL.
- Legacy workflows retained by V5 are non-admitting until explicitly reconfigured. No automatic conversion of active tree instances into DAG instances occurs.
