# Identity and authorization

**Status:** Core concepts and contextual permission restriction agreed. General administration and permission overrides under discussion.

## Domain distinctions

| Concept | Responsibility |
|---|---|
| User | Individual identity, credentials and account state |
| Organizational unit | Business grouping of users; one unit per user in current model |
| Role | Reusable application capability set; one role per user in current model |
| Permission | A defined application action/capability |
| Permission override | User-specific departure from role defaults |
| Administrative scope | Which units/resources an administrator may manage |
| Workflow membership | Where an individual participates in a configured process |
| Profile | Personal/organizational employee information, independent of security authority |

Authentication establishes identity. Authorization determines allowed actions. A unit is not a permission set or a workflow hierarchy; the same role can exist in different units. Roles do not inherently establish rank, reporting relationships or routing. An organization may choose a role name that corresponds to a job, but the application should not infer business hierarchy from that name.

## Existing constraints

The current backend has a protected Super User, a special organizational unit marked is_hr, role grants and additive individual grants, and HR scopes ALL_UNITS/SELECTED_UNITS. Administrative permissions are specially delegated; ordinary role grants cannot include the protected HR capability set. HR and Super User accounts are excluded from workflow occupancy. Workflow occupants must have review and acknowledgement capabilities. Current authorization also checks account/role/unit state, current resource relationship and workflow state.

Relevant source: `db/migration/V1__baseline.sql`, `user/IdentityAdminService.java`, `workflow/WorkflowStaffingService.java`, `workflow/WorkflowQueries.java`, `common/AuthorizationGuard.java`.

## Proposed permission overrides

Instead of additive individual grants only, consider one override per user and permission: INHERIT (no override), ALLOW or DENY. Effective permissions are (role permissions union explicit allows) minus explicit denies.

The owner agreed that overrides must not bypass contextual restrictions. A user with review permission cannot review every letter. A permission authorizes a kind of action; scope, assignment and resource state determine where it can actually be used. Do not permit overrides to circumvent protected authority or invalidate required active responsibilities.

Open: which permission keys can be overridden, who can grant/deny them, what happens to overrides when the user's role changes, and how to handle revocation that conflicts with current assignments.

## Latest proposal: general administrative roles

The organization should not be forced to designate one special HR department. HR is a business unit name, not an application authorization category. The application has letter-related work, administration and a protected Super User. A viewer may simply be a role with read capabilities instead of a special account class.

The owner proposes allowing organization-defined roles to combine ordinary letter and user-management capabilities, or contain only one category. In practice an employee may manage users and also handle letters. Avoid fixed role categories where permissions and scope can express the distinction. This is a proposal, not an accepted migration.

Example:

| User | Unit | Role | Scope | Workflow duties |
|---|---|---|---|---|
| A | HR | Administrator | All units | None |
| B | ICT | Coordinator | ICT only | Submit and review |
| C | Finance | Officer | None | Submit |
| D | Executive | Viewer | None | Read assigned material |

A user may have administrative permission without automatically having scope to manage all users. Scope is independent of the administrator's own unit. Letter reading still needs an authorized resource relationship; read-only must not mean unrestricted global visibility.

## Recommended authorization model (for discussion)

```mermaid
flowchart LR
    U[User] --> R[Role defaults]
    U --> O[Individual overrides]
    R --> E[Effective permissions]
    O --> E
    E --> C[Context checks]
    S[Administrative scope] --> C
    W[Workflow assignment and state] --> C
    C --> A[Allow or deny action]
```

For administrative actions, evaluate the effective capability and scope covering every affected unit/resource. For workflow actions, evaluate capability, assignment, configured action and current instance state. Separate protected Super User authority from ordinary assignable permissions; prevent self-escalation and privilege laundering through role changes. Do not automatically grant administrative access because a user belongs to a unit named HR.

At workflow configuration/publication, verify that selected occupants have the capabilities required for their particular configured responsibilities. Do not require everyone to create and submit: reviewers and delivery-only recipients can be valid participants. Check again at runtime. Coordinate changes to user permissions, roles, scopes and occupancy so invalid assignments cannot silently persist.

## Decisions still needed

1. Can administrative and letter capabilities coexist in a normal role? Owner proposes yes; determine exceptions and how a privileged administrator can be safely assigned to workflows.
2. Should administrative permissions be role defaults with scoped user authority, individually delegated, or both? Who can grant administrative roles, scopes and overrides?
3. Keep one role and one unit per user? Current model does; no change requested.
4. How to distinguish read-only recipients/viewers from ordinary review permissions and what access relation permits reading?
5. Which capabilities are protected and which are configurable? Can an administrator manage peers, privileged accounts, or their own access?
6. How to migrate special HR units, delegated grants and HR scopes while preserving effective access and preventing accidental escalation?

Resolve before designing database and API changes. Centralize effective capability evaluation and reuse existing transactional authorization protection; do not implement parallel authorization systems.
