# Identity and authorization

**Status:** Round 2 — identity structure, general administrative roles, inheritance/individual exceptions, protected Super User, configurable role-assignment delegation and workflow-impact validation agreed. Delegation boundaries, administrative unit scope, change governance details and migration remain open.

## Domain distinctions

| Concept | Responsibility |
|---|---|
| User account | Individual login identity, credentials and account state |
| Organizational unit | Business grouping of ordinary accounts |
| Role | Reusable application capability set |
| Permission | A defined application action/capability |
| Permission override | User-specific departure from role defaults |
| Administrative scope | Which units/resources an administrator may manage |
| Delegation restriction | Which target roles or authority an administrator may assign/manage |
| Workflow membership | Where an individual account participates in a configured process |
| Profile | Personal/organizational employee information, independent of security authority |

Authentication establishes identity. Authorization determines allowed actions. Units are not permission sets or workflow hierarchies. Roles do not inherently establish rank, reporting relationships or routing.

## Agreed decisions (round 2, 2026-11-30)

| ID | Decision |
|---|---|
| IA-01 | Each ordinary account has exactly one role. Many accounts may share one role. |
| IA-02 | Each ordinary account belongs to exactly one unit. A person needing genuinely independent roles/responsibilities uses separate accounts, rather than multiple roles or units on one account. No person-to-multiple-account data model has been agreed. |
| IA-03 | Remove the special HR authorization category. HR may remain an ordinary organizational unit or organization-defined role name. |
| IA-04 | An ordinary role can combine letter-related and administrative capabilities, or contain either category. Administrative participation does not itself disqualify an otherwise eligible workflow occupant. |
| IA-05 | Super User is a dedicated, protected system identity outside ordinary organizational accounts and workflow participation. It initializes and controls protected authority and role configuration. |
| IA-06 | Roles have configurable permission sets; accounts inherit role defaults automatically. Authorized individual exceptions can add or remove inherited capabilities without modifying the shared role. Exceptions cannot bypass contextual resource restrictions. |
| IA-07 | Administrative capability and authority over specific resources are distinct. Exact administrative unit scope and its configuration are still open. |
| IA-08 | Super User creates/configures roles and controls the initial delegation of administrative authority; a deliberately restricted set of protected system operations is reserved to Super User. Delegation to create other administrative users is permitted when explicitly authorized, not exclusively a Super User action. |
| IA-09 | User management is granular (e.g. create, edit, transfer) and supports restrictions on the roles an administrator may assign. Super User can configure role defaults and grant a specific individual broader role-assignment authority without changing the role for others. |
| IA-10 | Before applying ordinary authorization changes, backend validation must check actor authority and the effect on workflow configuration, pending work and work not yet reached by the affected participant. Do not allow an invalidating change simply because there is no task currently in that user's queue. Prefer bounded, understandable configuration over unlimited configurability. |

## Existing constraints (baseline implementation, not future requirements)

The current backend has a protected Super User, a special organizational unit marked is_hr, role grants and additive individual grants, and HR scopes ALL_UNITS/SELECTED_UNITS. Administrative permissions are specially delegated; ordinary role grants cannot include the protected HR capability set. HR and Super User accounts are excluded from workflow occupancy. Workflow occupants must have review and acknowledgement capabilities. Current authorization also checks account/role/unit state, current resource relationship and workflow state.

Relevant source: `db/migration/V1__baseline.sql`, `user/IdentityAdminService.java`, `workflow/WorkflowStaffingService.java`, `workflow/WorkflowQueries.java`, `common/AuthorizationGuard.java`.

## Permission inheritance and exceptions

Agreed behavior is automatic inheritance plus individual additions and removals. Proposed representation: one override per user and permission, INHERIT (no override), ALLOW or DENY. Effective permissions are (role permissions union explicit allows) minus explicit denies. Use the application's defined action vocabulary; organizations configure the grants, not arbitrary executable permission rules. The exact keys, override persistence on role change and the delegation rules for modifying overrides are open.

The owner wants authorized user managers, as well as Super User, to be able to modify permissions where authorized. This is a delegation direction, not blanket authority for every user manager. The precise grantable/revocable capabilities and protections are open.

## Administrative delegation

User example: Super User defines HR with ordinary user-management capabilities but no authority to assign HR itself. User A inherits that restriction. User B has the same HR role but receives an individually authorized exception allowing assignment of HR to new users. A new account assigned HR receives the default HR permissions/restrictions, not B's individual exception.

Another example: HR2 may create accounts with Employee or Employee Assistant roles only. HR1 may be explicitly allowed to assign HR1 or HR2, as configured by Super User. These names are examples, not built-in role categories.

| Administrator | Assigned role | Create users | Assignable roles (illustrative) |
|---|---|---|---|
| A | HR | Yes | Employee, Employee Assistant |
| B | HR | Yes | Employee, Employee Assistant, HR (individual exception) |
| C | HR1 | Yes | Employee, Employee Assistant, HR1, HR2 |

Agreed intent: ability to perform an operation and authority over its target are different. A single CREATE_USER flag is insufficient to describe permitted role assignments. Super User may authorize an administrator to provision other administrators, including their own role.

Proposed representation, not a schema: use fixed granular permission keys plus a set of allowed target-role IDs, with role defaults and individually authorized additions/removals. Do not create a distinct permission key for every organization-defined role or implement a general expression engine. Keep scope by unit separate from target-role restrictions. Decide whether restrictions are shared across creation, reassignment, editing, disabling and credential reset or are operation-specific. Creating a role's default account does not delegate the creator's individual overrides.

Super User controls role definitions and protected security configuration. The exact set of reserved operations, whether and how administrators may delegate individual permissions, manage existing privileged peers, change roles, transfer accounts, reset credentials or modify administrative scope must be explicitly settled. Do not equate ability to create an account of a role with authority to manage all existing accounts of that role. A target may have more effective authority than its base role due to overrides or scope. Prevent self-escalation and indirect escalation through creating accounts, role changes, password resets, scope changes or combinations of permitted operations.

## Authorization and business validation (recommended conceptual separation)

- Capability: does the account have effective permission for the requested operation?
- Context: does administrative unit/role scope or a letter/workflow relationship permit this particular target?
- Business validity: would the proposed change preserve the relevant domain invariants and current execution state?

The first two concern authorization; business validation is a separate domain concern. This applies across the application, not only to user roles and not only to workflows. For administrative actions evaluate relevant units/roles and protected authority; for workflow actions evaluate effective capabilities, assignment, configured action and instance state. Letter read access still requires an authorized resource relationship; read-only is not global visibility. Exact historical/recipient rules belong in workflow/workspace discussion.

## Authorization-change impact validation

Agreed principle: validate proposed changes before committing, using explicit backend rules. Owner example: revoking approval capability from C in A -> B -> C -> D can make the route impossible; even at an end node, a letter may be en route to C rather than already assigned. A terminal position is not by itself proof that revocation is safe. If the change requires workflow adjustments, those need their own authorization and valid workflow change process.

Proposed implementation direction for later design (no code authorized): a dedicated domain-aware impact-validation service/rule set, coordinated by application orchestration rather than hidden in UI or scattered through controllers. Calculate affected accounts' prospective effective authority, identify impacted published workflows and unfinished executions (including future reachable responsibilities), evaluate node eligibility and coverage, then reject invalid changes with actionable reasons. Role-level edits may affect many accounts; account role changes, overrides, transfer and disabling may have similar effects. Validate and commit consistently with concurrent workflow execution/staffing changes; do not make a read-only precheck the sole safeguard.

Recommended normal-operation policy: reject an invalid change until a valid handover/reconfiguration is performed. Do not silently remove an approval step or keep using revoked permissions. Immediate security suspension is a separate possible exception requiring explicit blocked-task/recovery semantics; do not decide this yet. Exact validation depends on final node actions, occupancy, routing and version rules in [workflow architecture](workflow-architecture.md).

## Next discussion: delegation and scope

1. Unit scope: NONE, SELECTED_UNITS and ALL_UNITS? Assigned to each individual independently of their own unit, or inherited defaults with individual adjustments? Does transfer require authority over both units?
2. Target-role restrictions: does permission to create accounts of an allowed role also allow editing, disabling, transferring or resetting credentials for existing accounts of that role? Which operations need separate restrictions? How to protect accounts with extra effective authority?
3. Individual permission delegation: which permissions can a delegated manager add/remove, and under what explicit grant/deny limit? Can they modify delegation restrictions or scopes, or is that Super User-only? Prevent modification of own authority and indirect escalation.
4. Role changes: retain, reset or explicitly review existing overrides and scopes? Define bulk-role-edit and pending-work validation.
5. Protected authority: finalize reserved operations, Super User resource access and emergency suspension/recovery. Whether roles may be empty and exact permission catalogue also open.
6. Recipient/viewer relationship and historical visibility; coordinate with workflow/workspace.
7. Migration from special HR status, scopes and additive grants: preserve legitimate effective access, prevent accidental escalation, and document verification cases.

Resolve the remaining decisions before choosing database/API changes. Centralize effective capability evaluation and reuse existing transactional authorization protection; do not introduce parallel authorization systems.
