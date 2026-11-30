# Organization setup, configuration governance and System Overview

**Status:** Round 17 — organizational readiness, irreversible ordinary setup finalization, no employee provisioning before setup, separate demo deployment, protected factory reset including production, development repeatable initialization direction and System Overview scope established. Round 18 confirms protected identity and deployment configuration retention; exact reset/import contracts remain.

## Initial configuration

The owner wants more configuration flexibility during the initial setup and fewer potentially destructive changes after the system is in use. Current bootstrap creates an initial protected Super User and units; there is no complete guided organization setup.

Agreed round 17 setup sequence: bootstrap protected Super User -> organization information -> units -> roles/capabilities and delegation -> custom profile fields and operational policies -> review/activation. Employee provisioning and workflow creation occur after organization activation. Use existing domain services and validation rather than duplicate business logic in a wizard. The backend owns setup state and readiness checks; a frontend wizard is implemented later.

Organizational readiness does not require employee accounts, a published workflow or eligible staffing. No ordinary account provisioning or authentication before finalization. Existing installation migration to operational state is an implementation planning concern. Employee provisioning, account activation and workflow publication follow normal domain rules afterward.

Round 2 identity decision: the protected Super User is a dedicated system identity outside normal organizational accounts and workflows. Initial role definitions and delegation restrictions are configured by Super User; HR is not a privileged unit category. Administrative roles may be delegated authority to provision specified other roles, including administrative roles. Exact scope and delegation rules remain in [identity and authorization](identity-and-authorization.md). Setup must not assume a mandatory HR unit.

Round 3 identity discussion: role configuration must be validated for unsafe authority combinations; a restricted set of fixed security boundaries cannot be bypassed through setup. Operation-specific target-role restrictions and explicit permission delegation are agreed. Round 5 confirms one organizational membership plus independent administrative scope defaulting to own unit; explicitly authorized roles/accounts may assign employees to permitted units. Exact scope-extension and transfer rules remain open. New accounts inherit assigned-role defaults, not the provisioning actor's individual exceptions. See [identity and authorization](identity-and-authorization.md) for proposals and remaining decisions.

Round 4: the exact capability catalogue, delegation and fixed authorization rules will be reviewed after all backend domain topics are clarified, before implementation. The setup process must reuse those rules rather than bypass security invariants. Reassignment to a different role resets role-related individual permission/restriction exceptions and extended administrative scope to own unit.

## Safe configuration after setup

Agreed project-wide principle: prevent ordinary configuration changes that invalidate system flow or data integrity; preserve necessary flexibility without unnecessary settings or automated second-guessing of authorized decisions. See the [permanent architecture principles](../ARCHITECTURE.md#configuration-and-operational-integrity-principles).

The owner reiterates a need for separate training/practice and controlled cleanup options to support preparation or reconfiguration without weakening normal operational restrictions. Earlier discussions also raised draining and emergency termination. Treat these as distinct lifecycle operations; exact availability, authority, retained history, recovery and data-cleanup scope are not finalized here. Reconcile with the workflow architecture discussion. Round 17 explicitly approves a protected full factory reset in production as an exceptional destructive maintenance operation, not an ordinary configuration bypass. See the round 17 decision and safeguards below.

Do not allow administrators to reopen initial setup to bypass operational restrictions. Restrict destructive structural changes, not all future growth. Preserve non-negotiable system fields, protected authority and retained data. Allow safe additions and retirement, controlled staffing changes, and workflow version updates under agreed rules.

Proposed resource lifecycle: draft (editable) -> published/active (protected structural meaning) -> retired (history retained). Do not make every resource implement a universal state machine if its existing lifecycle already meets the need. Specific policy/field/workflow rules belong to their respective topic notes.

Only Super User finalizes initial setup; it is not reversible by an ordinary configuration action. Factory reset is a separately protected operation. Domain-specific safe changes remain available after finalization. Exact readiness and migration/recovery contracts remain implementation decisions.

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

## Round 17 — Organization setup and governance closure (2026-11-30)

| ID | Agreed decision |
|---|---|
| OS-01 | Initial setup requires organizational readiness rather than full workflow readiness. The protected Super User initializes organization information, units, roles/delegation, profile definitions and operational policies, then finalizes. Do not require a staffed or published workflow or ordinary employee accounts to finish setup. |
| OS-02 | Provide a backend compatible with a future polished step-by-step React setup wizard; persist/resume setup progress, support per-step validation and final readiness. Reuse existing domain services, do not build a separate rule implementation or choose frontend libraries prematurely. |
| OS-03 | Only Super User finalizes initialization. Ordinary UI/configuration actions cannot return an operational organization to initial setup to bypass integrity rules. A separately authorized factory reset is the deliberate exception (OS-06). |
| OS-04 | No ordinary employee accounts may be provisioned during initialization, hence no ordinary employee authentication or operational workflow activity before finalization. Provision employees, activate accounts and design/publish workflows after setup. Supersedes the earlier proposed employee preparation during setup. |
| OS-05 | Use a separate demo deployment for training, not a shared production database with practice execution mode. Owner requests a demo designation checkbox in setup and discoverable demo factory reset. Deployment environment is an actual server runtime property; recommended demo designation is organizational metadata/presentation only, never a security switch or a grant to bypass environment controls. |
| OS-06 | Support convenient command-line destructive reset for development and demo. Also support a deliberate, full factory reset by Super User in production, with strong explicit confirmation. This is an exceptional protected maintenance operation, not workflow termination or ordinary configuration. The owner accepts operator responsibility for intentional reset. It clears the organization and allows initialization again. |
| OS-07 | System Overview scope agreed: read-only Super User page with actual deployment environment, application version/startup and setup state, infrastructure readiness, effective security/file policy, organization/workflow/execution statistics and storage usage where trustworthy. Do not expose secrets or fabricate unavailable data. |

### Repeatable initialization — owner proposal and recommended engineering direction

The owner requests a configuration-file-based way to avoid manually stepping through initialization after each development reset, while still being able to experience and test the wizard. Recommended: bounded declarative YAML (or equivalent structured file), with development helper commands that use the same initialization services, domain validators and finalization readiness gates as the manual path. Optionally provision development sample accounts/workflows only after successful finalization, through normal provisioning/validation. No generic configuration DSL, arbitrary SQL execution, hardcoded production credentials, direct insertion bypass, or second domain-rule implementation. Treat file input as untrusted validated data. Scope automation primarily to development (demo tooling may reuse it); no production import capability is required at this stage. Exact file format, command syntax, failure/idempotency and fixture behavior follow implementation planning. Owner's idea is a direction to support, not an approved detailed import specification.

### Factory reset — selected safeguards and remaining security contract

- The owner explicitly requests production reset; do not mark it forbidden or silently restrict it to development/demo. It must remain separate from workflow/version termination (which retains history), ordinary account/role changes, profile retirement and reason configuration. Restrict the UI operation to the protected Super User; never expose it as a grantable ordinary permission. Demo designation may affect discoverability but does not affect authorization or reset scope. Development/demo CLI tools must verify actual target and deployment context and refuse unsafe accidental production targeting.
- Recommended safeguards: display actual environment and organization, scope and irreversible consequences; require fresh Super User reauthentication and an explicit typed confirmation; maintenance/exclusive write gate; invalidate all ordinary sessions and safely coordinate database and managed-media cleanup. Ensure failure can be detected and recovered without leaving the installation in a falsely initialized state. Preserve deployment configuration and protected bootstrap Super User identity to prevent lockout; return organization to initial setup. Clear organization data, ordinary accounts, units, roles, workflows, Letters, business audit/notification/profile data and policy overrides as part of full reset; do not silently delete external backups, deployment configuration or external/technical maintenance evidence. These exact scope, reauthentication, backup/retention and recovery details are recommended, not individually confirmed by the owner; finalize under IA-16 and implementation planning. No reset is authorized by this document.
- Require the operation to respect applicable retention obligations. Recommend documenting backup/restore prerequisites, making reset effects visible before confirmation, and recording reset attempt/result outside the data being cleared. Do not conflate optional configurable reason text with mandatory destructive-action confirmation. Keep ordinary integrity checks in normal operations.

### Selected implementation direction

Use actual server deployment profiles independent of setup state and demo designation; no frontend toggle may make production run in demo security mode. Reuse existing domain validation and authority checks, allow purposeful configuration evolution after activation, and gate ordinary accounts and workflow runtime while initializing. Backend reports effective state and typed validation diagnostics; frontend wizard renders step controls after backend implementation/verification. System Overview returns bounded meaningful read-only status with unknown/unavailable distinct from healthy; avoid heavy unrestricted diagnostics. Exact readiness fields, metrics/cache/query implementation, initialization and reset transactional/recovery behavior are implementation-plan decisions. Proceed to mandatory capability/security review (IA-16).

## Round 18 — Factory reset authority closure

Owner confirms full factory reset preserves the protected Super User identity and deployment configuration while clearing organization data (IA-30). The selected reauthentication, explicit confirmation, maintenance gate, session invalidation, external evidence and recovery safeguards are in the [final capability matrix](capability-and-authorization-matrix.md). System Overview, setup finalization and factory reset remain Super User-only. Concrete reset/retention, import and migration contracts follow implementation planning. No actual reset authorized.

## Historical open decisions (round 17 supersedes resolved product choices)

- Minimal initial setup and readiness gates; later safe changes.
- Which operational metrics to include in first version and how to obtain/cache them.
- Whether configuration policies are editable after setup and under which authority.
- Whether development sample-data presence can be reliably determined and displayed separately from deployment mode.
