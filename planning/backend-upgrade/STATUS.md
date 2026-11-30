# Temporary backend-upgrade handoff

## Current state

- Phase 02 **PASSED** on the staged Phase 01 working tree plus the Phase 02 changes, based on HEAD `b30409147951b299a0de0220da1a3a215032db37`.
- Phase 03 is next, with the higher-intelligence implementation model, after the owner explicitly starts it.

## Foundation evaluation

- C2 passed with `spotless:check verify` using unit selectors `ArchitectureTest,FoundationTest,IdentityAdminControllerTest,LoginThrottleTest,AuthorizationPolicyTest` and integration selectors `SchemaIT,IdentityAdministrationIT,IdentityAuthorizationIT,RefreshReplayIT`. Report verification found 5 unit classes with 11 tests and 4 integration classes with 4 tests, no failures, errors or skips. Log: `runtime/backend-upgrade-checks/phase-02-final.log`.
- Expanded `IdentityAuthorizationIT` for scope modes and transfer resets, privileged and system-target denial, delegation removal, stale-write rollback, existing JWT revocation, and advisory-lock ordering. Expanded `SchemaIT` for retained audit references and legacy grants/scopes. Targeted runs of the affected integration classes passed. The final authorization rerun, including capability rollback checks, passed. Log: `runtime/backend-upgrade-checks/phase-02-prerequisite.log`.
- A first concurrency assertion using PostgreSQL activity snapshots failed to observe the waiter. The corrected test observes an ungranted advisory lock through `pg_locks`; its targeted rerun passed. Log: `runtime/backend-upgrade-checks/phase-02-auth.log`.
- Fixed a missing identity invariant in `AuthorizationPolicy`, `AccountLifecycleService` and `IdentityConfigurationService`. Letter edit, submit, verify, approve, reject and resubmit require effective `letter.read`. Role updates validate affected accounts and override changes validate the resulting account inside the transaction. Acknowledgement stays independent. The unit and PostgreSQL checks pass, and `server/docs/api/ADMINISTRATION.md` records the contract.
- Java 25 and Docker engine 28.1.1 were used. Docker and Maven required network-enabled execution because sandbox access was denied. Testcontainers used isolated PostgreSQL databases. No production database was modified.

## Carry forward

- V4 retains legacy data and starts the organization in INITIALIZING. Incompatible legacy workflows remain gated. Phase 03 replaces the conservative legacy workflow integrity adapter and implements the graph and Letter engine.
- Workflow, Letter/media, queue, acknowledgement, notification and audit routes remain gated pending their replacement phases. The unregistered legacy identity service remains for old LetterMediaIT fixtures.
- Graph coverage, full workspace and Letter/media privacy acceptance remain scheduled for Phase 05. No full backend suite or frontend checks ran.
