# Backend development

The backend owns domain integrity and transactional business operations. It is a Java 25 / Spring MVC modular monolith under `com.oas.server`. Controllers validate transport inputs and call services. Services own SQL persistence and business invariants; orchestration joins Letter, workflow, media and audit writes. Flyway owns PostgreSQL schema changes. JPA schema validation remains enabled, open-in-view and SQL logging remain disabled, and stored timestamps use UTC.

## Schema and migration boundaries

Applied migrations are immutable. V1–V3 retain the original schema and private-media reservations. V4 introduces protected principals, effective capabilities, independent administrative scopes, organization setup and reason policies. V5 introduces the versioned workflow DAG and Letter engine. V6 adds employee profile definitions, values and photo ownership. V7 adds durable reset authorization, recovery state and development initialization fingerprints. V8 indexes the workspace/audit query paths. V9 records explicit development fixture stages; V10 adds the personal default-workflow preference; V11 permits incomplete draft checkpoint roles while preserving publication validation; V12 normalizes valid role keys and refuses invalid or colliding keys before changing them.

Legacy workflow definitions and operational rows remain retained. They are marked as legacy and cannot become a current DAG admission target merely by setting the current-version pointer. Create and publish a validated DAG definition through the current services. This is not an automatic migration of an in-flight legacy Letter into a different execution model. `SchemaIT` verifies a populated V3 upgrade and preserves its existing credentials, audit and migration checksums. Never use Flyway repair or delete existing data to conceal migration failure.

## Accounts and authority

An ordinary account has one role and one organizational unit. The single protected Super User is represented by `principal_kind=SUPER_USER`, without an ordinary role or unit. Protected operations are explicit policy checks. Super User status supplies organization administration authority; it does not supply an ordinary Letter-content grant or workflow staffing eligibility.

Effective ordinary capabilities combine role grants and explicit user ALLOW/DENY overrides. Delegated account administration separately checks permitted target roles and independent unit/workflow scopes. Privileged-target classification includes inherited administrative authority even when a DENY currently masks it. Role reassignment clears account exceptions and extended scopes under the documented account contract; unit transfer resets its extended unit scope. A normal administrative change cannot silently remove required operational coverage. Emergency suspension is a distinct operation with prompt credential invalidation.

`live_accounts` incorporates account, role, unit and organization availability. Each authenticated HTTP request checks the live credential version and forced-password-change state. Sensitive service transactions recheck current authority under the shared authorization guard. Existing JWTs therefore lose access when current credentials or capability state change. During reset, ordinary accounts are unavailable; normal Super User operations are also gated. Only its own authentication/password flow and explicit reset status/recovery operations remain usable.

## Workflow and Letter invariants

A workflow identity can have a current published DAG, immutable earlier published versions with draining work, and editable drafts. Ordinary new admission uses its current version. Existing instances remain pinned. Source-version resubmission requires explicit admission; suspension, retirement, admission closure and termination have different meanings.

Every assigned acting occupant must independently satisfy the checkpoint role and complete required capability set. Capabilities are never combined across several people. Publication, simulation and prospective coverage validation reuse deterministic bounded graph rules. Graph limits bound checkpoints, outgoing actionable routes, derived instances and recipient records.

Only creators save drafts. Review edits are committed with the decision, immutable revision, dispatches, lineage and audit in one transaction. Competing decisions yield one winner and a conflict for the loser. A configured primary actionable/END destination retains the original Letter; other actionable destinations receive independent derived Letters pinned to the source revision. Passive delivery does not duplicate a Letter. Final approval/rejection is immediate and independent of personal acknowledgement. An END without a final decision produces neutral completion.

SNAPSHOT delivery pins a revision and its media. LIVE delivery follows currently authorized committed content. Notification-only delivery supplies no Letter-content grant. Personal acknowledgement is recipient-owned, idempotent and non-blocking. Reading a notification and completing an acknowledgement are separate operations.

`LetterAccessPolicy` supplies the common revision-grant query used by detail, revisions, collections, workspace projections and notification masking. SQL applies visibility before search, count, ordering and pagination. An actor with a fixed delivery cannot infer a later hidden title or state through list sorting or totals. A derived Letter's copied creator provenance is not an automatic content grant.

## Transaction ordering and reset coordination

Authorization uses transaction-scoped advisory key `5711202501`: shared for ordinary guarded operations and exclusive for identity/configuration changes and reset transitions. The guard requires a real transaction and sets a three-second local lock timeout. Acquire it before protected reads, then lock workflow/version/group/Letter/task and media rows in the domain's stable order. Avoid network calls while holding those database locks. Refresh rotation locks its session/token family under the same guard.

Reset first acquires the exclusive guard, validates a fresh password-derived one-use authorization tied to actor/session/credential/organization versions, and publishes maintenance state. It then waits outside the database lock for local uploads to drain. Upload reservation and the in-flight counter are registered under the shared guard before file I/O; promotion revalidates current authorization after scanning. Media cleanup and delivery workers also take the shared guard and require ACTIVE state.

Reset records its durable step and failure state, invalidates sessions and credential versions, preserves the protected identity and deployment configuration, and clears the explicit organization data inventory. Filesystem cleanup only operates under the managed private media root. A cleanup failure leaves maintenance active and requires fresh authentication to resume the recorded operation. See [Deployment](../operations/DEPLOYMENT.md) for recovery and the single-application-instance boundary. A reset is not a database migration or a substitute for a backup.

## Audit and operational diagnostics

Use Spring Problem Details for application-controlled HTTP failures. Select deliberate codes and safe details at the owning boundary, retain protocol headers, and include the server-generated request ID for correlation. Validation issues identify fields without rejected values. Concealed resources keep their existing responses. Technical logs must omit exception messages, SQL parameters, credentials, private content and paths. Required audit remains transactional and separate from technical logging. Never infer that a failed or timed-out mutation rolled back, and do not replay it automatically. Report database contention as temporary only for recognized lock, deadlock, or serialization failures; unknown concurrency failures remain internal errors.

`AuditWriter` appends in the domain transaction with explicit actor/system attribution and event-time unit/actor snapshots. Rollback removes its event. Do not store document/profile values, passwords, JWTs, refresh cookies or file bytes in audit context. Scoped reads require the audit capability and applicable role/unit/workflow scope; output uses typed allowlisted metadata. Audit access does not grant Letter reading.

Technical logs remain separate from business audit. Public health is a minimal no-store UP/DOWN response. Protected System Overview exposes bounded aggregate counts and availability diagnostics, caches expensive measurements for thirty seconds, and rechecks authority on every request. Missing backup telemetry is reported as unavailable. It never exposes credentials, filesystem paths, database URLs or Letter text.

### Adding an application error

Add or reuse an immutable `ErrorDefinition` beside its owning domain rule, with a stable code, intended status, `EXPECTED` or `TECHNICAL` classification, and safe default detail. `ContractProblem`, `InvalidInput`, `ForbiddenOperation`, and `MediaProblem` accept typed definitions; do not restore raw status/code/detail or message-only constructors. Throw the typed definition from the owning boundary; attach typed field issues or allowlisted extensions only when their values are safe and authorized. The HTTP boundary validates extension names and value shapes before serialization. Keep hidden-resource failures grouped, and map a database constraint to a client conflict only where the owning write identifies that exact constraint. Preserve technical causes for operator logs, but never put cause messages in the response. Use `SafeFailureSummary` at technical boundaries that need bounded cause/stack context; it excludes exception messages. Add a focused test for status, code, safe detail and any issue/extension, plus a regression for the privacy or transaction invariant touched by the change. Update API documentation and generated OpenAPI when the wire contract changes.

## Runtime configuration

Select exactly one `dev`, `demo` or `prod` Spring profile. Organization demo designation is separate metadata and cannot relax the selected environment's security. Set the native JVM datasource variables explicitly; root Compose `.env` is not automatically loaded by Java. Use an application database owner with the required schema rights, rather than the PostgreSQL administrative account.

JWT authentication uses RSA PEM keys (PKCS#8 private and X.509 public), configured issuer/audience and live credential checks. Defaults are ten-minute access tokens, seven-day refresh idle and thirty-day absolute session lifetime. Cookies carry refresh tokens only; business requests require bearer tokens. Exact configured CORS origins are permitted; wildcard origins are rejected.

Dev and Demo disable scanning by default. Prod enables it by default and permits deliberate disabling. With scanning enabled, availability failures reject uploads with `SCANNER_UNAVAILABLE`. With scanning disabled, otherwise valid uploads are accepted unscanned. Existing authorized downloads remain available. [Media](MEDIA.md)

Private media and technical log roots are configured with `OAS_MEDIA_ROOT` and `OAS_LOG_ROOT`. Media subdirectories must share one filesystem. Health requires writable storage and the configured free-space floor. Logs rotate with bounded retention. Bootstrap is explicitly enabled with an initial username, display name and temporary password; it creates the protected identity if absent and never resets an existing account. The initial password must be changed before setup administration.

Permanent entry points: [API](../api/README.md), [Deployment](../operations/DEPLOYMENT.md), [Verification](../verification/VERIFICATION.md), [Client API integration](../api/CLIENT_INTEGRATION.md). Build, migration, runtime and verification tooling do not read temporary planning records.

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
