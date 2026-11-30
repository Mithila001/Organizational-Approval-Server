# Organization setup, configuration governance and System Overview

**Status:** Direction agreed; operational details open.

## Initial configuration

The owner wants more configuration flexibility during the initial setup and fewer potentially destructive changes after the system is in use. Current bootstrap creates an initial protected Super User and units; there is no complete guided organization setup.

Proposed persisted, resumable setup sequence: organization information -> units -> roles/capabilities -> custom profile fields -> employee accounts and administrative scopes -> workflow configuration -> review/activation. Use existing domain services and validation rather than duplicate business logic in a wizard. The backend owns setup state and readiness checks; a frontend wizard is implemented later.

Existing workflow staffing requires eligible occupants who have changed temporary passwords; account provisioning and workflow planning may need separate draft/publication stages. Decide what is required for initial activation, what employees can do before completion, and how existing installations are migrated into an already-operational state.

Round 2 identity decision: the protected Super User is a dedicated system identity outside normal organizational accounts and workflows. Initial role definitions and delegation restrictions are configured by Super User; HR is not a privileged unit category. Administrative roles may be delegated authority to provision specified other roles, including administrative roles. Exact scope and delegation rules remain in [identity and authorization](identity-and-authorization.md). Setup must not assume a mandatory HR unit.

Round 3 identity discussion: role configuration must be validated for unsafe authority combinations; a restricted set of fixed security boundaries cannot be bypassed through setup. Operation-specific target-role restrictions and explicit permission delegation are agreed. Round 5 confirms one organizational membership plus independent administrative scope defaulting to own unit; explicitly authorized roles/accounts may assign employees to permitted units. Exact scope-extension and transfer rules remain open. New accounts inherit assigned-role defaults, not the provisioning actor's individual exceptions. See [identity and authorization](identity-and-authorization.md) for proposals and remaining decisions.

Round 4: the exact capability catalogue, delegation and fixed authorization rules will be reviewed after all backend domain topics are clarified, before implementation. The setup process must reuse those rules rather than bypass security invariants. Reassignment to a different role resets role-related individual permission/restriction exceptions and extended administrative scope to own unit.

## Safe configuration after setup

Agreed project-wide principle: prevent ordinary configuration changes that invalidate system flow or data integrity; preserve necessary flexibility without unnecessary settings or automated second-guessing of authorized decisions. See the [permanent architecture principles](../ARCHITECTURE.md#configuration-and-operational-integrity-principles).

The owner reiterates a need for separate training/practice and controlled cleanup options to support preparation or reconfiguration without weakening normal operational restrictions. Earlier discussions also raised draining and emergency termination. Treat these as distinct lifecycle operations; exact availability, authority, retained history, recovery and data-cleanup scope are not finalized here. Reconcile with the workflow architecture discussion. Do not assume a production-data reset or a bypass is approved.

Do not allow administrators to reopen initial setup to bypass operational restrictions. Restrict destructive structural changes, not all future growth. Preserve non-negotiable system fields, protected authority and retained data. Allow safe additions and retirement, controlled staffing changes, and workflow version updates under agreed rules.

Proposed resource lifecycle: draft (editable) -> published/active (protected structural meaning) -> retired (history retained). Do not make every resource implement a universal state machine if its existing lifecycle already meets the need. Specific policy/field/workflow rules belong to their respective topic notes.

Open: exact setup lock/finalization conditions, who can finalize, allowed post-setup changes, whether some business-level configuration is immutable forever, and explicit migration/recovery procedure.

## System Overview (Super User)

The owner wants a business-readable, read-only page explaining effective configuration and system capabilities, not a developer diagnostics screen. Show the actual deployment environment prominently: **Development, Demo, Production**. This is a backend-derived runtime fact, not a frontend toggle. Deployment environment is distinct from organization setup state. Warn when dev/demo is in use; do not claim production mode alone guarantees operational security.

| Area | Proposed information |
|---|---|
| Environment | Actual dev/demo/prod, setup status, application version |
| Operational condition | Application availability, database connectivity, document storage availability/capacity, malware scanner configured/ready |
| File limits | Supported formats, image/PDF size, count and aggregate limits, relevant validation limits |
| Account/session policy | Password requirements, first-login password change, access-token lifetime, refresh idle and absolute session lifetime |
| Organization statistics | Total/active/disabled users, units, roles, workflows by mode, letters by relevant status |
| Storage statistics | Database size where permissions permit, media usage and available space |
| Optional operational history | Startup time; last successful backup only if a trustworthy reporting mechanism exists |

Existing /api/v1/health returns overall UP/DOWN. FoundationHealth internally checks database, storage and scanner; the runtime requires exactly one dev/demo/prod profile and scanner in prod. Attachment defaults previously reviewed: JPEG/PNG/PDF; 10 MiB images, 25 MiB PDF, 10 attachments per snapshot, 50 MiB aggregate. Session defaults previously reviewed: 10-minute access token, 7-day refresh idle, 30-day absolute lifetime. These are existing defaults, not values to hardcode in the UI.

Proposed protected overview endpoint reports effective settings and individually meaningful status. Database size may use pg_database_size(current_database()) if permitted. Report unknown/unavailable distinctly from healthy; if DB is down, authenticated access itself may fail. Avoid heavy metrics on every request, expose no secrets, private paths, credentials, token values or signing keys. Keep infrastructure configuration outside business UI. Separate editable System Policies from read-only System Overview.

## Open decisions

- Minimal initial setup and readiness gates; later safe changes.
- Which operational metrics to include in first version and how to obtain/cache them.
- Whether configuration policies are editable after setup and under which authority.
- Whether development sample-data presence can be reliably determined and displayed separately from deployment mode.
