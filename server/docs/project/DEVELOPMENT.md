# Backend development and initialization

For first installation and everyday commands, start with the [installation guide](../../../docs/GETTING_STARTED.md). This guide covers backend-specific initialization, fixture behavior and verification. Development uses one application database, oas_dev, owned by the non-superuser oas_dev role. Root .env.dev is the local configuration source. The root Windows scripts inject Spring Boot configuration automatically.

## Normal startup

```powershell
.\scripts\setup.ps1
```

```powershell
.\scripts\start-backend.ps1
```

Setup prepares PostgreSQL, JWT keys and frontend dependencies without deleting database records. Normal startup never reseeds or replaces passwords. Spring Boot runs pending Flyway migrations automatically before serving requests; after pulling changes to the API or migrations, stop and restart the backend as well as the frontend. Do not reseed to resolve an incompatible staffing response. Migration V11 permits incomplete draft checkpoint roles without altering existing assignments. Java 25 and PostgreSQL 18 are required. The API binds to loopback. Start the frontend in another terminal with scripts/start-frontend.ps1.

Development scanning defaults off. Uploads fail closed with SCANNER_UNAVAILABLE when scanning is disabled. Set OAS_SCANNER_ENABLED=true in root .env.dev and start docker compose --env-file .env.dev --profile scanning up -d clamav when testing uploads.

## Initialization seed

```powershell
.\scripts\seed-dev.ps1 -Mode Initialization
```

Stop the running backend and disconnect database clients before any seed. This command destroys and recreates oas_dev and creates only the protected Super User. Sign in using OAS_BOOTSTRAP_USERNAME and OAS_BOOTSTRAP_PASSWORD from root .env.dev. Complete the mandatory password change, sign in again, configure the organization in the setup UI, and finalize. The state remains INITIALIZING until finalization.

## Ceylon Axis local fixture

```powershell
.\scripts\seed-dev.ps1 -Mode Full
```


The root seed command is destructive **only to the disposable local `oas_dev` database**. Stop the backend and database clients first. The organization contains 31 ordinary employees across eight units and six roles, plus the protected account. The shared disposable fixture password is read from root `.env.dev` as `OAS_DEV_SEED_PASSWORD` (default `CaeDemo2026A`); keep the temporary bootstrap credential distinct. Do not reuse these passwords anywhere else.

| Command mode | Data |
| --- | --- |
| Initialization | Protected bootstrap only (existing behavior) |
| Organization | Ceylon Axis identity, roles, profiles and scopes |
| Configured | Organization plus six published workflows and seven published versions, including Orion V2, with eligible default preferences and no Letters |
| Full | Configured plus 60 initial Letters, two linked resubmissions, six derived Letters, real revisions, deliveries, notifications and audit (68 Letter records) |
| Extended | Full plus a 100-checkpoint unpublished draft and suspension of reviewer 026 after activity; reviewer 025 remains on shared Orion site review |

Run `.\scripts\seed-dev.ps1 -Mode Full` from the root. Start the frontend separately using `.\scripts\start-frontend.ps1`. The local Vite development login picker reads the organization fixture and shared password directly from the local root environment; the roster and secret are excluded from deployment builds. Every Full account is active. Extended suspends reviewer 026 through the account lifecycle service. The optional attachment cases require an enabled scanner. No profile photographs are seeded.

`server/config/dev-organization.seed.json` owns the roster and profiles; `dev-workflows.seed.json` owns the six graphs, role-based staffing and Orion Variation V2; `dev-activity.seed.json` owns the 60 distinct Letter scenarios. Employee references in workflow fixtures are the numeric suffix of CAE employee numbers. The activity runner requires explicit shared local development initialization and verifies original state counts through real domain actions. It records completed stages transactionally and uses the ordinary delivery processor; it never backdates history or inserts fake business state. If a stage fails, inspect the diagnostics before explicitly retrying or resetting the disposable database. Never use this runner in demo or production.

Subsequent normal starts preserve existing accounts and password changes. All seed modes target the fixed local Compose project and database, check ownership and refuse connected development sessions. The obsolete oas_dev_seed database is removed during the first explicit reseed if present. Existing files on disk are not deleted by reseeding.

```powershell
.\scripts\check.ps1 -Frontend -SeedAccounts
```

This verifies protected credentials and ACTIVE setup. The seed integration test exercises the exact roster and role counts, real action paths and outcomes, version pinning, resubmission provenance, derived Letters, receipt acknowledgements, retry behavior, and ordinary-user staffing denial.

## Bounded JSON development initialization

`server/config/dev-organization.example.json` is a non-secret schema-version-1 example. It describes organization metadata, stable unit/role keys, role capabilities/delegation, profile fields, optional reason-policy overrides and optional employee fixtures. It contains environment variable *names* for fixture passwords, never passwords. Unknown JSON properties, unsupported schema versions, unknown references and oversize input are refused. The file is limited to 256 KiB and its collections have explicit limits.

New fixture usernames follow the provisioning rule in the [identity specification](../../../docs/specs/identity-and-authorization.md): ASCII letters and digits, 1–128 characters, beginning with a letter; stored values are lowercase. Role keys in organization/workflow fixtures use lowercase snake_case, including `super_user` for the reserved role key. Existing login normalization remains case-insensitive; existing nonconforming account names must be remediated explicitly rather than silently rewritten.

Initialization is explicit and runs only in exactly one actual `dev` or `demo` profile. Setting a demo designation does not authorize this runner in production. Required environment:

| Variable | Meaning |
| --- | --- |
| `OAS_DEV_INIT_ENABLED=true` | Opt in for this startup only |
| `OAS_DEV_INIT_CONFIG` | Absolute path to the selected JSON file |
| `OAS_DEV_SUPER_USER_USERNAME` | Existing protected identity's username |
| `OAS_DEV_SUPER_USER_PASSWORD` | Its current password, supplied privately |
| `OAS_DEV_SUPER_USER_NEW_PASSWORD` | Required only when completing the bootstrap forced change; must differ from the current password |
| `OAS_DEV_EMPLOYEE_PASSWORD` | Private 12–128 character temporary credential referenced by the example employees |

Additional fixture password variables must use the `OAS_DEV_` prefix and are read only when referenced by an employee. Remove employee entries to initialize organization configuration without fixture accounts. Required profile values can be supplied per employee using stable profile-field keys.

The root full-seed script supplies this configuration automatically. The low-level contract remains available to explicitly managed dev/demo environments; it is not required for everyday Windows development.

The bootstrap runner runs first when explicitly enabled. Initialization authenticates the protected identity, performs any required password change through the authentication service, then applies setup/configuration/finalization and optional provisioning in one transaction using the same domain services as the API. A failed organization transaction rolls back its changes. A completed bootstrap password change remains completed and can be reused on retry.

A successful initialization stores only a configuration fingerprint. Repeating identical parsed input against the completed `ACTIVE` organization is a no-op. A changed file never rewrites an active organization. Existing partially configured units/roles are not adopted or silently overwritten: finish those through the APIs, or choose a separate disposable database. The file's `expectedSetupVersion` must match the open setup version; after a deliberately completed reset it will usually be greater than zero.

After low-level initialization, disable OAS_DEV_INIT_ENABLED and remove temporary secrets. Ordinary fixture accounts retain the forced first-password change unless the isolated local dev full-seed path explicitly enables reusable fixture logins.

## Predictable fixture scenario

The example creates `creator`, `reviewer1`, `reviewer2`, `recipient` and `manager`, plus the separately bootstrapped protected identity. The two reviewers have the same role. The manager has explicit ordinary administration targets, Main Office plus Records Office unit scope, and workflow configuration scope. The recipient belongs to Records Office. All fixture accounts inherit the role defaults through normal provisioning.

After each employee completes their first-password change, use the workflow APIs in [Administration](../api/ADMINISTRATION.md) and [Letters](../api/LETTERS.md) to create a small published DAG: a creator ENTRY, a reviewer checkpoint staffed by both reviewers, a forward correction checkpoint, a later review checkpoint and END. Configure explicit primary routes for every supported signal. A correction goes forward to a new checkpoint, never back around a cycle. Add a passive recipient delivery branch with personal acknowledgement to demonstrate the independent notification task.

Submit one Letter on version 1, then publish a compatible version 2. Keep version 1's instance draining while admitting new Letters through version 2; both should appear in the appropriate workspace with their distinct responsibilities. Competing same-role reviewer actions use task versions and permit only one commit. The dedicated workflow/runtime/acceptance tests construct these execution cases in disposable databases; the low-level JSON initializer intentionally does not manufacture completed Letter history or bypass forced password changes.

For low-level initialization, the smoke helper remains available at server/scripts/check-dev-seed.ps1. For local full seeding, use the root check script documented above.

## Verification and common failures

Use [Deployment](DEPLOYMENT.md) for the durable verification command interface. Compilation and focused tests belong to implementation checkpoints; run broad acceptance once against disposable targets.

- `SETUP_NOT_READY`: inspect readiness issues for missing metadata/units/roles, invalid capability prerequisites, draft profile fields or invalid delegation.
- `STALE_VERSION` or `STALE_POLICY`: refresh current metadata and confirm the intended change before retrying. Do not invent a reason or automatically replay business actions.
- `PASSWORD_CHANGE_REQUIRED`: complete the forced change and sign in again. Do not repeatedly log in with a one-use temporary credential.
- `SCANNER_UNAVAILABLE`: configure and ready ClamAV for upload tests. Disabling scanning does not enable unscanned uploads.
- `RESETTING` / `RESET_FAILED`: use the protected recovery sequence in [Deployment](DEPLOYMENT.md); do not toggle the organization state with SQL.
- Legacy workflows retained by V5 are non-admitting until explicitly reconfigured. No automatic conversion of active tree instances into DAG instances occurs.
