# Identity and authorization

**Status:** Round 18 — conceptual identity and final capability/security boundaries agreed (IA-01–30); see final capability matrix. Exact implementation contracts and migration remain.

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

## Agreed decisions (rounds 2–5, 2026-11-30)

| ID | Decision |
|---|---|
| IA-01 | Each ordinary account has exactly one role. Many accounts may share one role. |
| IA-02 | Option B confirmed in round 5: each ordinary account belongs to exactly one organizational unit. Independent administrative scope and workflow memberships may span units. Multiple organizational memberships are not required or supported in this design. |
| IA-03 | Remove the special HR authorization category. HR may remain an ordinary organizational unit or organization-defined role name. |
| IA-04 | An ordinary role can combine letter-related and administrative capabilities, or contain either category. Administrative participation does not itself disqualify an otherwise eligible workflow occupant. |
| IA-05 | Super User is a dedicated, protected system identity outside ordinary organizational accounts and workflow participation. It initializes and controls protected authority and role configuration. |
| IA-06 | Roles have configurable permission sets; accounts inherit role defaults automatically. Authorized individual exceptions can add or remove inherited capabilities without modifying the shared role. Exceptions cannot bypass contextual resource restrictions. |
| IA-07 | Administrative capability and authority over specific resources are distinct. Administrative unit scope defaults to the account's own unit and can be explicitly extended to additional units. Scope alone does not grant administrative capabilities; workflow participation is independent. Exact scope modes and delegation boundaries remain open. |
| IA-08 | Super User creates/configures roles and controls the initial delegation of administrative authority; a deliberately restricted set of protected system operations is reserved to Super User. Delegation to create other administrative users is permitted when explicitly authorized, not exclusively a Super User action. |
| IA-09 | User management is granular (e.g. create, edit, transfer) and supports target-role restrictions. Role assignment and existing-account management are separate concerns; target-role restrictions may differ by supported operation. Super User configures role defaults and can grant authorized individual exceptions without modifying the role for others. Exact operations and sensitive-operation boundaries remain open. |
| IA-10 | Before applying ordinary authorization changes, backend validation must check actor authority and the effect on workflow configuration, pending work and work not yet reached by the affected participant. Do not allow an invalidating change simply because there is no task currently in that user's queue. Prefer bounded, understandable configuration over unlimited configurability. |
| IA-11 | Separate accounts are independent system identities even if used by the same physical person. Do not model, detect or require a person-to-account association. |
| IA-12 | A created account inherits the assigned role defaults, never the creator's individual permission/delegation exceptions. |
| IA-13 | Delegation to modify individual permission overrides must be explicitly bounded by Super User (option C); having a permission does not automatically authorize granting it. Some operations and security restrictions must be fixed/protected, not arbitrarily configurable. Exact grant/revoke allowlists and protected keys remain open. |
| IA-14 | Validate role configuration and combinations for unsafe authority paths, with explicit backend rules. Configuration validation does not replace runtime authorization checks. The exact safeguards and implementation remain to be finalized. |
| IA-15 | Changing an account to a different role resets all existing individual role-related permission and restriction exceptions (both additions and removals); the new role's default permissions and restrictions apply. No automatic preservation or selective retention in the role-change operation. Separate subsequent grants are subject to authorization and validation. Round 5 confirms that administrative scope also resets to the account's own unit; previously extended scope is removed. |
| IA-16 | After the other backend domain topics are clarified, conduct a mandatory capability-by-capability authorization and security review before implementation. Define the supported operations, configurable grants/restrictions, fixed protected rules, delegation limits, unsafe combinations, and verification cases. Do not prematurely finalize the entire permission catalogue during the identity discussion. |
| IA-17 | Super User may delegate organizational unit assignment to ordinary roles/accounts. Authorized administrators can assign employees to permitted units, rather than requiring Super User to perform every assignment. Distinguish organizational membership assignment from modifying extended administrative scope. Exact operation keys, source/destination unit checks and protections remain for final review. |
| IA-18 | An authorized reassignment intentionally replaces the old authority with the new role defaults and own-unit scope. Do not reject merely because a permission increases or because a former DENY is removed; no individual review/retention of old exceptions is required. The actor's authorization, fixed security boundaries and previously agreed workflow-integrity validation are separate requirements. Owner subsequently explicitly confirmed this distinction: ordinary configuration changes must not damage or block system flow. Workflow-impact checks remain required (IA-10). |

## Existing constraints (baseline implementation, not future requirements)

The current backend has a protected Super User, a special organizational unit marked is_hr, role grants and additive individual grants, and HR scopes ALL_UNITS/SELECTED_UNITS. Administrative permissions are specially delegated; ordinary role grants cannot include the protected HR capability set. HR and Super User accounts are excluded from workflow occupancy. Workflow occupants must have review and acknowledgement capabilities. Current authorization also checks account/role/unit state, current resource relationship and workflow state.

Relevant source: `db/migration/V1__baseline.sql`, `user/IdentityAdminService.java`, `workflow/WorkflowStaffingService.java`, `workflow/WorkflowQueries.java`, `common/AuthorizationGuard.java`.

## Permission inheritance and exceptions

Agreed behavior is automatic inheritance plus individual additions and removals. Proposed representation: one override per user and permission, INHERIT (no override), ALLOW or DENY. Effective permissions are (role permissions union explicit allows) minus explicit denies. Use the application's defined action vocabulary; organizations configure the grants, not arbitrary executable permission rules. The exact keys and detailed delegation rules for modifying overrides are deferred to the final capability review. Override persistence on role change is settled: reset all role-related individual permission and restriction exceptions.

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

## Organizational membership and administrative unit scope (agreed)

Option B confirmed in round 5: each ordinary account belongs to exactly one unit. A unit is a business grouping, not an automatic permission grant. Administrative scope is independent, defaults to the account's own unit, and can be explicitly extended. Unit boundaries and effective administrative capabilities both constrain user management. An ordinary employee without administrative capabilities cannot manage users merely by belonging to a unit. Cross-unit management authority does not imply membership.

Senior employees/directors must receive and act on letters routed from multiple organizational units. They need neither multiple memberships nor cross-unit user-management authority merely to participate in workflows. A Director in Executive may participate in workflows originating in Finance, ICT and Operations when assigned and authorized. Administrative scope controls administration, not letter routing or global letter visibility.

Super User can delegate employee unit assignment to selected roles/accounts, subject to permitted units and target-role/operation restrictions. This allows authorized managers to provision employees and assign their units. Distinguish changing an employee's single organizational membership (including transfer) from changing the employee's extended administrative scope; the former is explicitly delegable, the latter's delegation rules remain open.

Proposed representation for discussion: OWN_UNIT default, explicit additional unit IDs, and possibly an ALL_UNITS mode if required. On role reassignment clear all scope extensions and revert to own unit. Open: exact scope representation, who may modify extensions, handling of future units, source/destination authorization for transfers, scope behavior on unit-only transfer, and protection against indirect expansion through transfers. Do not implement a general policy engine.

## Configuration validation and fixed security boundaries

The owner wants role-configuration validation to detect unsafe permission combinations, with bounded configuration and a small set of non-configurable safeguards. The following are proposals for discussion, not finalized policy:

- Reserve role definitions, protected system capabilities, delegation allowlists, individual delegation-scope exceptions and administrative scope configuration to Super User initially. A delegated manager may modify only explicitly delegable ordinary permissions. Decide any exceptions explicitly.
- Deny direct modification of one's own security authority. Protect against equivalent indirect changes via role reassignment, credential reset, alternate accounts, delegation changes and unit/scope changes. Explicitly authorized creation of an administrative role is not itself an invalid combination.
- Separate account-profile editing from security-sensitive operations (credentials, role change, individual permission override, disable/enable, scope changes). Define protected targets using actual effective authority, not role name alone. Consider reserving sensitive changes to accounts with administrative/delegation authority for Super User as a simple baseline.
- Validate configurations for structural contradictions, forbidden grants, missing prerequisites and explicit known escalation paths, including role-level changes affecting all assigned accounts. The owner wants validation of combinations; do not promise an exhaustive static proof of security.
- Recheck effective authority, target role/unit, target account's individual exceptions and protected rules for every security-sensitive operation, and perform relevant checks atomically. A role can be valid at configuration time but unsafe for a particular target or sequence of operations at runtime.

## Role reassignment (agreed)

Round 4 selects option B: on changing to a different role, discard all individual permission and role-related restriction exceptions (ALLOW/DENY, individual target-role additions/removals and analogous role-derived delegation exceptions). Effective authority comes from the new role defaults. Do not copy old exceptions, including restrictive overrides. An authorized later change may add exceptions anew; it is not part of automatic reassignment.

Round 5 additionally confirms that extended administrative scope is removed and reset to the account's own unit. The account's organizational membership itself is unchanged by role-only reassignment. Do not treat intentional permission increases from the destination role defaults (including removal of old DENY overrides) as a separate error or require the actor to review/reapply each individual permission. The authorized actor chooses the new role and may subsequently make authorized individual adjustments.

Distinguish this from validating the operation itself: actor authority to reassign the target and assign the destination role, fixed protected rules, and existing IA-10 workflow integrity checks still apply. Owner subsequently confirmed the distinction. Do not second-guess an authorized valid role selection or require extra validation solely because permissions increase; reject changes that violate explicit authorization or integrity rules. Proposed implementation safeguards: calculate destination role defaults, clear individual exceptions and scope extensions, validate resulting workflow compatibility, and commit the change atomically with audit history. Merely editing a shared role is not account role reassignment; behavior of existing exceptions during shared-role edits remains a separate decision.

## Deferred final capability and authorization review (agreed process)

Conduct this review after workflow, workspace, operational policies, employee profiles and setup/governance decisions are clarified, and before backend implementation. Enumerate the complete application operation/capability catalogue using the finalized business rules. For each operation record its capability key, assignability/protected status, role defaults, allowed individual overrides, explicit delegation/grant/revoke limits, target-role and unit/resource restrictions, prerequisites and fixed prohibitions, domain validation, relevant audit requirements, and positive/negative verification cases. Examine known direct and indirect escalation paths (including combined operations, credentials, existing privileged targets, reassignment and scope changes) and conflict cases. Define configuration-time and runtime checks; do not rely on configuration validation alone or attempt an unrestricted rule engine. Consolidate security rules with backend contracts, migrations and tests before any implementation.

The illustrative protected-operation proposals above are not yet approved as a complete permission matrix. Q5 and detailed operation-specific policies are deferred to this review.

## Authorization and business validation (recommended conceptual separation)

- Capability: does the account have effective permission for the requested operation?
- Context: does administrative unit/role scope or a letter/workflow relationship permit this particular target?
- Business validity: would the proposed change preserve the relevant domain invariants and current execution state?

The first two concern authorization; business validation is a separate domain concern. This applies across the application, not only to user roles and not only to workflows. For administrative actions evaluate relevant units/roles and protected authority; for workflow actions evaluate effective capabilities, assignment, configured action and instance state. Letter read access still requires an authorized resource relationship; read-only is not global visibility. Exact historical/recipient rules belong in workflow/workspace discussion.

## Authorization-change impact validation

Agreed principle: validate proposed changes before committing, using explicit backend rules. Owner example: revoking approval capability from C in A -> B -> C -> D can make the route impossible; even at an end node, a letter may be en route to C rather than already assigned. A terminal position is not by itself proof that revocation is safe. Round 3 explicitly confirms that published workflow validity and ability of unfinished executions to complete, not node position, are the governing conditions. If the change requires workflow adjustments, those need their own authorization and valid workflow change process.

Proposed implementation direction for later design (no code authorized): a dedicated domain-aware impact-validation service/rule set, coordinated by application orchestration rather than hidden in UI or scattered through controllers. Calculate affected accounts' prospective effective authority, identify impacted published workflows and unfinished executions (including future reachable responsibilities), evaluate node eligibility and coverage, then reject invalid changes with actionable reasons. Role-level edits may affect many accounts; account role changes, overrides, transfer and disabling may have similar effects. Validate and commit consistently with concurrent workflow execution/staffing changes; do not make a read-only precheck the sole safeguard.

Recommended normal-operation policy: reject an invalid change until a valid handover/reconfiguration is performed. Do not silently remove an approval step or keep using revoked permissions. Immediate security suspension is a separate possible exception requiring explicit blocked-task/recovery semantics; do not decide this yet. Exact validation depends on final node actions, occupancy, routing and version rules in [workflow architecture](workflow-architecture.md).

## Project-wide configuration principle (confirmed after round 5)

The owner explicitly confirmed that the application must reject ordinary configuration changes which damage, block or disrupt established system flow. Keep configurability bounded and fixed rules clear. Authorized users retain responsibility for selecting valid business configurations; do not add unnecessary checks to second-guess those choices. See [permanent architecture principles](../ARCHITECTURE.md#configuration-and-operational-integrity-principles). Separate training, cleanup and exceptional termination mechanisms are to be discussed in the relevant domains, not used to bypass ordinary validation.

## Round 13 — Workflow-related account lifecycle refinement

- Agreed (WA-39): changing an ordinary account's role requires first removing/replacing its operational workflow assignments, even where other eligible occupants could cover the node. Keep history intact. This overrides the prior proposal to retain a wrong-role operational assignment after reassignment. For other permission/eligibility losses, WA-08 remains: report unavailable assignments, allow changes only where complete eligible coverage and all integrity checks remain valid. Role reassignment still resets role-related exceptions and administrative scope according to IA-15/18.
- Agreed (WA-42): protected emergency account suspension can override ordinary workflow-coverage integrity prevention to deny a compromised account immediately, including session/action invalidation. Affected work waits only where no eligible coverage remains; unaffected work continues. Do not silently grant revoked authority or suspend unrelated convergent routes. Ordinary disablement/reassignment remains subject to normal prospective integrity validation. Exact emergency authority, recovery/reauthorization, audit and verification cases remain for IA-16.
- Versioning impact validation must consider current and draining pinned versions, pending tasks and future reachable responsibilities. Staffing changes are separately authorized and do not rewrite historical actions. Explicit bulk handover is the recommended operational mechanism. See round 13 in [workflow architecture](workflow-architecture.md).

## Round 14 — Shared validation and emergency impact assessment

WA-52 confirms one reusable prospective validation approach for workflow design/publication, staffing, user-management/role/permission changes and emergency-suspension impact assessment. Ordinary unsafe changes are rejected; emergency security suspension must promptly deny the account and cannot be vetoed or delayed by workflow coverage or preview failure. Report/recompute actual affected work and recovery requirements. WA-51 rejects fresh admissions through entries with possibly blocked required routes; unaffected existing work continues. Detailed capability, delegation, emergency authority and diagnostic disclosure rules remain for IA-16. No separate duplicate simulation engine or general policy language.

## Round 16 — Policy and employee profile authority

OP-03 reserves organization-wide operational policy changes to Super User. All supported reason modes remain configurable; reason configuration must not weaken fixed authorization, business integrity, confirmation or audit. Employee profiles support common/selected-role fields, configurable self-service visibility/editability, temporary incompleteness and optional photographs. Profile metadata never determines effective security authority or workflow eligibility. Scoped admin profile editing and own-profile actions must be separate from identity/credential/role/security mutations. Exact profile field/photograph access, definition management and lifecycle capabilities follow IA-16. Role changes retain previously stored values and recompute applicability; newly missing profile values alone must not interrupt unrelated workflow activity. See operational-policies.md and employee-profiles.md, round 16.

## Round 17 — Initialization and exceptional maintenance authority

OS-01–07: only protected Super User initializes/finalizes organization before any ordinary account creation/authentication. Setup cannot be reopened ordinarily; protected factory reset (including production) is an explicitly approved exceptional operation. Recommend fresh Super User reauthentication, explicit typed confirmation, exclusive maintenance gate, coordinated database/media/session cleanup, protected bootstrap identity and deployment config preservation, external maintenance evidence and retention safeguards; exact scope/recovery contracts remain for IA-16. Never expose reset as a grantable role permission. Read-only System Overview is Super User-only. Development declarative setup and dev/demo CLI reset must reuse domain rules and safe environment targeting, not create a bypass. Demo designation is not an authorization or infrastructure-mode switch.

## Round 18 — Final capability and security review (2026-11-30)

Owner accepted Q48–Q60. See [Final capability and authorization contract](capability-and-authorization-matrix.md) for IA-19–30, fixed protected operations, selected complete ordinary capability catalogue, delegation and target/scope rules, escalation prevention, runtime authorization and verification matrix. IA-16 conceptual review complete. Older proposals/open registers are historical; use the final matrix for current decisions. Super User-only protected operations include exceptional workflow termination and factory reset; no automatic Letter content access. Unit transfer resets extended unit scope; all-unit and independent selected/all workflow management scopes supported. Shared role edits preserve individual exceptions. Security-sensitive privileged-target modifications protected; scoped delegated emergency suspension, audit reading and expressly allowed administrative provisioning supported. No ordinary destructive account deletion. No application implementation authorized yet.

## Historical remaining decisions and discussion sequence

1. Conceptual membership, own-unit scope default and scope reset on role change are settled. Finalize scope-extension authority, unit assignment/transfer restrictions, scope behavior on unit-only transfers, and any required all-unit mode in the final capability review.
2. Resolve account lifecycle at business-rule level: disabling/emergency suspension/recovery, responsibility handover, shared-role edits and their effects. Exact operation permissions are deferred.
3. Proceed to workflow architecture and workspace: recipient/viewer relationship, historical visibility, cross-unit routing and effects of changes to workflow responsibilities. Cross-unit letter routing is a product requirement, not a reason for multiple memberships.
4. Mandatory final capability and authorization review (IA-16): protected operations, granular target-role restrictions, delegation/override limits, account/credential security, Super User business-resource access, and fixed configuration/runtime checks. Whether roles may be empty remains open.
5. Migration from special HR status, scopes and additive grants: preserve legitimate effective access, prevent accidental escalation, and document verification cases. Consolidate after other architecture topics and capability review.

Resolve the remaining decisions before choosing database/API changes. Centralize effective capability evaluation and reuse existing transactional authorization protection; do not introduce parallel authorization systems.
