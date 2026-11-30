# Architecture discussion — next version

**Status:** Working notes, not an implementation specification  
**Last updated:** 2026-11-30  
**Baseline:** `main` at `7ee523f267fd43ae73cb5a959ec418c01edd1be5`

## Purpose

This temporary directory preserves the product and architecture discussions for the next version of the Organizational Approval System (OAS). It allows discussion to continue across chat sessions without relying on conversation history. The existing application is functional; this initiative clarifies and improves its backend before changing the frontend.

The product should be usable by different organizations, rather than encode one organization's department structure or approval hierarchy. Configuration should be powerful during setup, but constrained where changes would invalidate existing users, approvals or retained data.

## Working method

- **Agreed:** explicitly accepted requirement or principle.
- **Proposed:** a design under discussion, including assistant recommendations and user ideas not yet finalized.
- **Open:** decision still required. Do not implement a proposed design simply because it appears here.
- **Existing:** verified or previously reviewed behavior of the current implementation, not a new requirement.

Discuss one major topic at a time. Update the relevant document and this index when decisions are made. Do not overwrite existing official architecture/API documentation with unapproved designs. Before implementation, consolidate approved decisions, resolve conflicts with earlier specifications, and agree the migration and verification plan.

**Delivery order:** 1. Finalize backend architecture. 2. Implement and verify backend changes, migrations, tests and API contracts. 3. Update the frontend against the stable backend, including the deferred frontend refinements. Do not develop the frontend and backend changes simultaneously. 4. Update permanent documentation and remove this temporary discussion directory after the work has been incorporated and verified.

## Topic index

| Topic | File | Status |
|---|---|---|
| Listing API conventions | [Backend list conventions](backend-list-conventions.md) | Principle agreed; contract details proposed |
| Reasons and runtime metadata | [Operational policies](operational-policies.md) | Three modes and backend ownership agreed; design open |
| Units, roles, permissions, administrative authority | [Identity and authorization](identity-and-authorization.md) | Round 3: operation-specific delegation and validation agreed; unit membership reopened, protected rules open |
| Workflow routing, capabilities, versions and multiple occupants | [Workflow architecture](workflow-architecture.md) | Major redesign under discussion |
| Active workflow workspace, queue and drafts | [Workflow workspace](workflow-workspace.md) | Product direction established; data association and access open |
| Configurable employee profiles | [Employee profiles](employee-profiles.md) | Scope and retention direction agreed; storage/validation proposed |
| Initial setup, change governance and system overview | [Organization setup and system overview](organization-setup-and-system-overview.md) | Direction agreed; precise rules open |
| Frontend-only refinement handover | [Frontend refinements](frontend-refinements.md) | Deferred until backend is complete |

## Decisions already established

- Growing list APIs should default to pagination, search, sort and relevant filters; justified exceptions are allowed. Reuse a shared setup.
- Reasons have three configured modes: REQUIRED, OPTIONAL, OFF. Backend provides effective metadata on authenticated startup and enforces current policy. Audit logging is a separate existing concern, not the focus of reason configuration.
- Each ordinary account has exactly one role; distinct accounts are independent identities, without a physical-person association. HR is an ordinary unit/role name, not an authorization category. Super User is a protected system identity outside organizational workflow participation. Previously agreed single unit per account is reopened: cross-unit administration is required, but multiple memberships versus one membership plus administrative scope is unresolved.
- Roles may combine letter and administrative capabilities. Role permissions are inherited; individual additions/removals do not modify role defaults or bypass contextual resource access.
- Super User controls role definitions and initial delegation. User-management operations may have different target-role restrictions. Specifically authorized administrators may create administrative accounts, but new accounts inherit assigned-role defaults, never the creator's individual exceptions. Individual permission delegation is explicitly bounded by Super User; exact protected operations and grant/revoke limits remain open.
- Validate role configuration and unsafe authority combinations in the backend, with fixed security boundaries and runtime authorization checks; avoid unlimited configurability.
- Ordinary authority changes must preserve published workflow validity and unfinished execution completion, including letters not yet at the affected node; node position alone is not decisive. Exact coverage and recovery rules remain open.
- Distinct named workflows are distinct stable identities; versions are revisions of one workflow. Users can participate in multiple workflows; do not impose seniority-based membership limits.
- The product must support outcome delivery to people outside the approval chain; receiving does not imply approval or rejection authority. The latest routing proposal goes beyond the existing tree; the precise graph model is not settled.
- Custom fields start with employee profiles only. Preserve fixed system fields. Adding fields and retiring fields without erasing retained values are desirable. Use an appropriate established storage approach.
- Initial setup should allow broader configuration than normal operation. Show the actual development, demo or production mode in the Super User system overview.
- Backend first, frontend afterward. No code changes are authorized by these discussion notes.

## Suggested discussion order

1. Identity and authorization: permission semantics, administrative scopes, mixed admin/letter roles, protected authority.
2. Workflow architecture: node actions vs permission checks, transitions, terminal outcomes, branching and multiple assignees.
3. Workspace and work queue: selected workflow, drafts, historical access, recipients and list contracts.
4. Operational policies: reason catalogue and startup metadata.
5. Employee profiles: field lifecycle, role applicability, required-field migration and access.
6. Setup and System Overview: lifecycle, initialization restrictions and safe reporting.
7. Consolidate backend contracts, migrations and test plan. Only then begin implementation.

## Open issues with cross-topic impact

- Reopened unit-membership cardinality vs independent administrative scope; own-unit default, cross-unit scope and transfer authority. Finalize operation-specific target-role restrictions, protected accounts/operations, individual delegation limits and direct/indirect escalation safeguards. Role defaults plus individual exceptions are agreed.
- Whether a directed workflow uses one active task, parallel deliveries, or true parallel approval tasks; cycles, joins and terminal outcome semantics.
- How workflow version activation interacts with running instances, staffing changes, and outstanding deliveries.
- Whether drafts are bound to workflows at creation and how legacy drafts are migrated.
- Which actions require non-configurable reasons, if any.
- How to maintain valid profiles when roles, field definitions and requiredness change.

No application code or database schema is changed by creating this directory.
