# Identity and authorization

**Status:** Round 3 — account identity, permission inheritance, operation-specific target-role restrictions, explicit permission delegation and security validation principles agreed. Unit membership cardinality reopened; exact scope model, protected operations, authority-change behavior and migration remain open.

## Domain distinctions

| Concept | Responsibility |
|---|---|
| User account | Individual login identity, credentials and account state |
| Organizational unit | Business grouping of ordinary accounts; membership is conceptually distinct from administrative management scope |
| Role | Reusable application capability set |
| Permission | A defined application action/capability |
| Permission override | User-specific departure from role defaults |
| Administrative scope | Which units/resources an administrator may manage |
| Delegation restriction | Which target roles or authority an administrator may assign/manage |
| Workflow membership | Where an individual account participates in a configured process |
| Profile | Personal/organizational employee information, independent of security authority |

Authentication establishes identity. Authorization determines allowed actions. Units are not permission sets or workflow hierarchies. Roles do not inherently establish rank, reporting relationships or routing.

## Agreed decisions and reopened questions (rounds 2–3, 2026-11-30)

| ID | Decision |
|---|---|
| IA-01 | Each ordinary account has exactly one role. Many accounts may share one role. |
| IA-02 | **Reopened in round 3:** round 2 agreed exactly one unit per account. Owner now suggests multiple unit memberships to permit cross-unit administration, after describing single membership plus additional administrative scope. Both alternatives remain open; do not implement a change to membership cardinality yet. |
| IA-03 | Remove the special HR authorization category. HR may remain an ordinary organizational unit or organization-defined role name. |
| IA-04 | An ordinary role can combine letter-related and administrative capabilities, or contain either category. Administrative participation does not itself disqualify an otherwise eligible workflow occupant. |
| IA-05 | Super User is a dedicated, protected system identity outside ordinary organizational accounts and workflow participation. It initializes and controls protected authority and role configuration. |
| IA-06 | Roles have configurable permission sets; accounts inherit role defaults automatically. Authorized individual exceptions can add or remove inherited capabilities without modifying the shared role. Exceptions cannot bypass contextual resource restrictions. |
| IA-07 | Administrative capability and authority over specific resources are distinct. Exact administrative unit scope and its configuration are still open. |
| IA-08 | Super User creates/configures roles and controls the initial delegation of administrative authority; a deliberately restricted set of protected system operations is reserved to Super User. Delegation to create other administrative users is permitted when explicitly authorized, not exclusively a Super User action. |
| IA-09 | User management is granular (e.g. create, edit, transfer) and supports target-role restrictions. Role assignment and existing-account management are separate concerns; target-role restrictions may differ by supported operation. Super User configures role defaults and can grant authorized individual exceptions without modifying the role for others. Exact operations and sensitive-operation boundaries remain open. |
| IA-10 | Before applying ordinary authorization changes, backend validation must check actor authority and the effect on workflow configuration, pending work and work not yet reached by the affected participant. Do not allow an invalidating change simply because there is no task currently in that user's queue. Prefer bounded, understandable configuration over unlimited configurability. |
| IA-11 | Separate accounts are independent system identities even if used by the same physical person. Do not model, detect or require a person-to-account association. |
| IA-12 | A created account inherits the assigned role defaults, never the creator's individual permission/delegation exceptions. |
| IA-13 | Delegation to modify individual permission overrides must be explicitly bounded by Super User (option C); having a permission does not automatically authorize granting it. Some operations and security restrictions must be fixed/protected, not arbitrarily configurable. Exact grant/revoke allowlists and protected keys remain open. |
| IA-14 | Validate role configuration and combinations for unsafe authority paths, with explicit backend rules. Configuration validation does not replace runtime authorization checks. The exact safeguards and implementation remain to be finalized. |

## Existing constraints (baseline implementation, not future requirements)

The current backend has a protected Super User, a special organizational unit marked is_hr, role grants and additive individual grants, and HR scopes ALL_UNITS/SELECTED_UNITS. Administrative permissions are specially delegated; ordinary role grants cannot include the protected HR capability set. HR and Super User accounts are excluded from workflow occupancy. Workflow occupants must have review and acknowledgement capabilities. Current authorization also checks account/role/unit state, current resource relationship and workflow state.

Relevant source: `db/migration/V1__baseline.sql`, `user/IdentityAdminService.java`, `workflow/WorkflowStaffingService.java`, `workflow/WorkflowQueries.java`, `common/AuthorizationGuard.java`.

## Permission inheritance and exceptions

Agreed behavior is automatic inheritance plus individual additions and removals. Proposed representation: one override per user and permission, INHERIT (no override), ALLOW or DENY. Effective permissions are (role permissions union explicit allows) minus explicit denies. Use the application's defined action vocabulary; organizations configure the grants, not arbitrary executable permission rules. The exact keys, override persistence on role change and the delegation rules for modifying overrides are open.

The owner confirmed explicit Super User-controlled permission delegation (option C). Authorized user managers may modify individual overrides only within explicitly allowed capabilities and applicable target restrictions; ordinary possession is not delegation authority. Which permissions are delegable, whether grant and revoke use a shared or separate allowlist, and the exact protected operations are open.

## Administrative delegation

User example: Super User defines HR with ordinary user-management capabilities but no authority to assign HR itself. User A inherits that restriction. User B has the same HR role but receives an individually authorized exception allowing assignment of HR to new users. A new account assigned HR receives the default HR permissions/restrictions, not B's individual exception.

Another example: HR2 may create accounts with Employee or Employee Assistant roles only. HR1 may be explicitly allowed to assign HR1 or HR2, as configured by Super User. These names are examples, not built-in role categories.

| Administrator | Assigned role | Create users | Assignable roles (illustrative) |
|---|---|---|---|
| A | HR | Yes | Employee, Employee Assistant |
| B | HR | Yes | Employee, Employee Assistant, HR (individual exception) |
| C | HR1 | Yes | Employee, Employee Assistant, HR1, HR2 |

Agreed intent: ability to perform an operation and authority over its target are different. A single CREATE_USER flag is insufficient to describe permitted role assignments. Super User may authorize an administrator to provision other administrators, including their own role.

Proposed representation, not a schema: use fixed granular permission keys plus a set of allowed target-role IDs, with role defaults and individually authorized additions/removals. Do not create a distinct permission key for every organization-defined role or implement a general expression engine. Keep scope by unit separate from target-role restrictions. Round 3 confirms that assignment and management of an existing account are separate, and that supported operations may have distinct target-role restrictions (create, edit, transfer were named). Proposed representation: fixed operation keys with explicit allowed role IDs for supported operations, not arbitrary organization-defined permission keys or per-role scripts. Avoid creating unnecessary fine-grained lists. Whether to share restrictions for particular operations and how to handle role reassignment, disabling and credentials remain open. Creating a role's default account does not delegate the creator's individual overrides (confirmed).

Super User controls role definitions and protected security configuration. The exact set of reserved operations, whether and how administrators may delegate individual permissions, manage existing privileged peers, change roles, transfer accounts, reset credentials or modify administrative scope must be explicitly settled. Do not equate ability to create an account of a role with authority to manage all existing accounts of that role. A target may have more effective authority than its base role due to overrides or scope. Prevent self-escalation and indirect escalation through creating accounts, role changes, password resets, scope changes or combinations of permitted operations.

## Organizational membership and administrative unit scope (reopened)

Agreed intent: a unit is a business grouping, not an automatic permission grant. Unit boundaries and effective administrative capabilities both constrain user management. Super User must be able to authorize cross-unit administration, e.g. an HR1 account in Finance may also manage ICT. The owner proposes a default boundary of the account's own unit and, at the end of round 3, suggests multiple unit memberships. The previous single-unit decision is therefore reopened, not silently discarded or treated as final.

Alternatives:
- A: multiple organizational memberships; administrative operations constrained to member units. Requires rules for employee profile/reporting, transfers, membership modification, and any workflow/letter unit semantics.
- B (recommended): one organizational membership and independent per-account administrative scope. OWN_UNIT, SELECTED_UNITS (explicit set), ALL_UNITS are proposed modes. A scope is not a capability; an ordinary employee cannot manage users merely by belonging to a unit. Cross-unit authority does not imply membership. NONE/no configured scope may be appropriate for accounts without administrative responsibility; exact defaults remain open.

Open: select A or B, decide who can change unit scope, whether all-units scope is needed, how new units affect scope, whether transfers require source and destination authority, and how to prevent unit/membership changes from expanding an administrator's own authority. Do not grant cross-unit workflow or letter visibility solely via administrative scope.

## Configuration validation and fixed security boundaries

The owner wants role-configuration validation to detect unsafe permission combinations, with bounded configuration and a small set of non-configurable safeguards. The following are proposals for discussion, not finalized policy:

- Reserve role definitions, protected system capabilities, delegation allowlists, individual delegation-scope exceptions and administrative scope configuration to Super User initially. A delegated manager may modify only explicitly delegable ordinary permissions. Decide any exceptions explicitly.
- Deny direct modification of one's own security authority. Protect against equivalent indirect changes via role reassignment, credential reset, alternate accounts, delegation changes and unit/scope changes. Explicitly authorized creation of an administrative role is not itself an invalid combination.
- Separate account-profile editing from security-sensitive operations (credentials, role change, individual permission override, disable/enable, scope changes). Define protected targets using actual effective authority, not role name alone. Consider reserving sensitive changes to accounts with administrative/delegation authority for Super User as a simple baseline.
- Validate configurations for structural contradictions, forbidden grants, missing prerequisites and explicit known escalation paths, including role-level changes affecting all assigned accounts. The owner wants validation of combinations; do not promise an exhaustive static proof of security.
- Recheck effective authority, target role/unit, target account's individual exceptions and protected rules for every security-sensitive operation, and perform relevant checks atomically. A role can be valid at configuration time but unsafe for a particular target or sequence of operations at runtime.

## Authorization and business validation (recommended conceptual separation)

- Capability: does the account have effective permission for the requested operation?
- Context: does administrative unit/role scope or a letter/workflow relationship permit this particular target?
- Business validity: would the proposed change preserve the relevant domain invariants and current execution state?

The first two concern authorization; business validation is a separate domain concern. This applies across the application, not only to user roles and not only to workflows. For administrative actions evaluate relevant units/roles and protected authority; for workflow actions evaluate effective capabilities, assignment, configured action and instance state. Letter read access still requires an authorized resource relationship; read-only is not global visibility. Exact historical/recipient rules belong in workflow/workspace discussion.

## Authorization-change impact validation

Agreed principle: validate proposed changes before committing, using explicit backend rules. Owner example: revoking approval capability from C in A -> B -> C -> D can make the route impossible; even at an end node, a letter may be en route to C rather than already assigned. A terminal position is not by itself proof that revocation is safe. Round 3 explicitly confirms that published workflow validity and ability of unfinished executions to complete, not node position, are the governing conditions. If the change requires workflow adjustments, those need their own authorization and valid workflow change process.

Proposed implementation direction for later design (no code authorized): a dedicated domain-aware impact-validation service/rule set, coordinated by application orchestration rather than hidden in UI or scattered through controllers. Calculate affected accounts' prospective effective authority, identify impacted published workflows and unfinished executions (including future reachable responsibilities), evaluate node eligibility and coverage, then reject invalid changes with actionable reasons. Role-level edits may affect many accounts; account role changes, overrides, transfer and disabling may have similar effects. Validate and commit consistently with concurrent workflow execution/staffing changes; do not make a read-only precheck the sole safeguard.

Recommended normal-operation policy: reject an invalid change until a valid handover/reconfiguration is performed. Do not silently remove an approval step or keep using revoked permissions. Immediate security suspension is a separate possible exception requiring explicit blocked-task/recovery semantics; do not decide this yet. Exact validation depends on final node actions, occupancy, routing and version rules in [workflow architecture](workflow-architecture.md).

## Next discussion

1. Confirm unit membership vs independent scope (IA-02 reopened). Decide own-unit default, explicit cross-unit scopes and transfers; ensure changes cannot indirectly expand administrative authority.
2. Finalize protected security configuration: which operations are Super User-only, which permissions can be individually delegated, and whether a delegated administrator can configure delegation/scope authority (proposed no initially).
3. Define target-role restrictions for a bounded set of management operations; separate profile changes from sensitive account/security changes. Decide how to handle accounts with individual elevated authority, peers, password reset and disabling. Explicitly authorized administrator creation remains supported.
4. Role changes: retain, reset or explicitly review existing overrides and scopes? Define bulk-role-edit and pending-work validation, including any scope changes due to unit transfer.
5. Protected Super User resource access and emergency suspension/recovery. Whether roles may be empty and exact permission catalogue also open.
6. Recipient/viewer relationship and historical visibility; coordinate with workflow/workspace.
7. Migration from special HR status, scopes and additive grants: preserve legitimate effective access, prevent accidental escalation, and document verification cases.

Resolve the remaining decisions before choosing database/API changes. Centralize effective capability evaluation and reuse existing transactional authorization protection; do not introduce parallel authorization systems.
