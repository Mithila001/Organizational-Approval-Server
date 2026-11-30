# Architecture discussion — next version

**Status:** Working notes, not an implementation specification  
**Last updated:** 2026-11-30  
**Baseline:** `main` at `7ee523f267fd43ae73cb5a959ec418c01edd1be5`

## Purpose

This temporary directory preserves the product and architecture discussions for the next version of the Organizational Approval System (OAS). It allows discussion to continue across chat sessions without relying on conversation history. The existing application is functional; this initiative clarifies and improves its backend before changing the frontend.

The product should be usable by different organizations, rather than encode one organization's department structure or approval hierarchy. Configuration should be powerful during setup, but constrained where changes would invalidate existing users, approvals or retained data.

## Permanent design principles (agreed)

The [permanent architecture guide](../ARCHITECTURE.md#configuration-and-operational-integrity-principles) records the project-wide rules: protect system flow and integrity; keep configuration purposeful and bounded; hold authorized operators responsible for valid business choices rather than over-automating them; and separate exceptional training/cleanup/termination mechanisms from ordinary configuration. Apply these principles across all domain discussions and future implementation, not only identity and authorization.

## Working method

- **Agreed:** explicitly accepted requirement or principle.
- **Proposed:** a design under discussion, including assistant recommendations and user ideas not yet finalized.
- **Open:** decision still required. Do not implement a proposed design simply because it appears here.
- **Existing:** verified or previously reviewed behavior of the current implementation, not a new requirement.

Discuss one major topic at a time. The owner reads and responds section by section: place related open questions within their explanatory sections rather than repeating a separate final questionnaire. Update the relevant document and this index when decisions are made. Do not overwrite existing official architecture/API documentation with unapproved designs. Before implementation, consolidate approved decisions, resolve conflicts with earlier specifications, and agree the migration and verification plan.

**Delivery order:** 1. Finalize backend architecture. 2. Implement and verify backend changes, migrations, tests and API contracts. 3. Update the frontend against the stable backend, including the deferred frontend refinements. Do not develop the frontend and backend changes simultaneously. 4. Update permanent documentation and remove this temporary discussion directory after the work has been incorporated and verified.

## Topic index

| Topic | File | Status |
|---|---|---|
| Listing API conventions | [Backend list conventions](backend-list-conventions.md) | Principle agreed; contract details proposed |
| Reasons and runtime metadata | [Operational policies](operational-policies.md) | Three modes and backend ownership agreed; design open |
| Units, roles, permissions, administrative authority | [Identity and authorization](identity-and-authorization.md) | Round 5: conceptual model agreed; lifecycle, detailed security review and migration deferred |
| Workflow routing, capabilities, versions and multiple occupants | [Workflow architecture](workflow-architecture.md) | Round 11: creator-only drafts and atomic reviewer submission agreed; remaining lifecycle, operations and minimal catalogue grouped for closure |
| Active workflow workspace, queue and drafts | [Workflow workspace](workflow-workspace.md) | Product direction established; data association and access open |
| Configurable employee profiles | [Employee profiles](employee-profiles.md) | Scope and retention direction agreed; storage/validation proposed |
| Initial setup, change governance and system overview | [Organization setup and system overview](organization-setup-and-system-overview.md) | Direction agreed; precise rules open |
| Frontend-only refinement handover | [Frontend refinements](frontend-refinements.md) | Deferred until backend is complete |

## Decisions already established

- Growing list APIs should default to pagination, search, sort and relevant filters; justified exceptions are allowed. Reuse a shared setup.
- Reasons have three configured modes: REQUIRED, OPTIONAL, OFF. Backend provides effective metadata on authenticated startup and enforces current policy. Audit logging is a separate existing concern, not the focus of reason configuration.
- Each ordinary account has exactly one role; distinct accounts are independent identities, without a physical-person association. HR is an ordinary unit/role name, not an authorization category. Super User is a protected system identity outside organizational workflow participation. Each ordinary account belongs to exactly one unit (confirmed option B). Administrative scope defaults to own unit and may extend to others; workflow participation and cross-unit letter routing are independent of administrative authority.
- Roles may combine letter and administrative capabilities. Role permissions are inherited; individual additions/removals do not modify role defaults or bypass contextual resource access.
- Super User controls role definitions and initial delegation. User-management operations may have different target-role restrictions. Specifically authorized administrators may create administrative accounts, but new accounts inherit assigned-role defaults, never the creator's individual exceptions. Individual permission delegation is explicitly bounded by Super User; exact protected operations and grant/revoke limits remain open.
- Organizational unit assignment is delegable to authorized roles/accounts within permitted units and applicable target restrictions; exact transfer rules remain open.
- Changing an account's assigned role resets individual role-related permissions and restriction exceptions and extended administrative scope. Apply destination role defaults and own-unit scope. A deliberate increase in authority under an authorized role assignment is not itself invalid; actor authorization and previously agreed workflow-integrity checks remain separate.
- Validate role configuration and unsafe authority combinations in the backend, with fixed security boundaries and runtime authorization checks; avoid unlimited configurability.
- After the backend domain topics are clarified, conduct a mandatory capability-by-capability authorization and security review: define the exact permission catalogue, delegation, protected restrictions, unsafe combinations and verification cases before implementation.
- All ordinary configuration changes, including authority changes, must preserve system integrity, published workflow validity and unfinished execution completion, including letters not yet at the affected node; node position alone is not decisive. Authorized role changes may intentionally increase authority. Exact exceptional-operation and recovery rules remain open.
- Distinct named workflows are distinct stable identities; versions are revisions of one workflow. Users can participate in multiple workflows; do not impose seniority-based membership limits.
- The product must support outcome delivery to people outside the approval chain; receiving does not imply approval or rejection authority. Round 2 confirms a directed acyclic graph (no cycles), with the same account allowed in distinct nodes, including a later return/delivery node. Shared node occupants must have the same required role; individual overrides may differ. Round 3 confirms that each eligible occupant must independently possess the full required capabilities; collective partial permissions are insufficient. Explicit END behavior is agreed. Round 4 confirms signal-driven checkpoint separation from occupants and Letter content, operator-owned correction of non-blocking ineligible assignments, on-demand simulation of unsaved designs, and preference for shared simulation/runtime rules. Round 5 confirms business-domain ownership of authorized action/signal production, normal branch-local END with overall required-work completion, Letter-centered ordinary-user experience, and support for intentional independent Letter copies with distinct identities. Shared deterministic rules with lightweight prospective graph/state analysis is the delegated simulation engineering direction. Round 6 proposes one continuing Letter plus N-1 independent derived Letters for N selected destinations, with lineage and independent arrival at a shared checkpoint even when the root is absent. This replaces the earlier two-mode routing recommendation as the active proposal. No automatic merge. Round 7 confirms designer-configured continuing destination (no occupant route selection), passive delivery checkpoints with same-role recipient groups and contextual read-only responsibilities, and hard technical resource limits in principle. Round 8 confirms configurable fixed-revision or live read-only delivery references (no new Letter identity), preservation of delivered content/history and non-blocking personal acknowledgements for ordinary passive delivery. Future payload-neutral workflow boundary is a design consideration only; current domain remains Letters. Round 9 confirms the final authorized review decision leading to END determines the Letter's outcome on the current decision-bearing path; earlier review decisions remain local history. Email, printing and other automatic integration checkpoints are future examples only, not current scope. Round 10 confirms finalized Letter immutability and new Letter identity/execution for corrections or resubmission, with source provenance. Distinguish resubmission from active workflow derivation. Round 11 confirms creator-only server drafts, atomic reviewer edit-plus-decision submission and first valid committed action wins. Optional browser-local recovery is deferred. Remaining workflow business decisions are grouped into Letter lifecycle edge cases, workflow versioning/staffing/operations, then minimal node/action catalogue and validation. Exact post-decision delivery, mixed/no-decision routes, historical access, recipient eligibility, action-specific editing, resubmission authority/destination, revision/group lifecycle, unavailable assignments and simulation contracts remain open. Defer the final node/action/control catalogue until fundamental behavior is clarified. Preserve the future visual canvas designer.
- Custom fields start with employee profiles only. Preserve fixed system fields. Adding fields and retiring fields without erasing retained values are desirable. Use an appropriate established storage approach.
- Initial setup should allow broader configuration than normal operation. Show the actual development, demo or production mode in the Super User system overview.
- Backend first, frontend afterward. No code changes are authorized by these discussion notes. Owner confirms early-development destructive refactoring and obsolete schema/development-data replacement are acceptable during approved implementation; no requirement to keep obsolete design solely for backward compatibility. This does not weaken runtime integrity or authorize deleting deployed operational data.

## Suggested discussion order

1. Identity and authorization: permission semantics, administrative scopes, mixed admin/letter roles, protected authority.
2. Workflow architecture: foundational decisions substantially established through round 11. Close three grouped topics: Letter lifecycle edge cases; versioning, staffing and operational lifecycle; minimal checkpoint/control catalogue and validation. See the [consolidated remaining discussion plan](workflow-architecture.md#consolidated-remaining-discussion-plan-proposed-not-implementation-authorization).
3. Workspace and work queue: selected workflow, drafts, historical access, recipients and list contracts.
4. Operational policies: reason catalogue and startup metadata.
5. Employee profiles: field lifecycle, role applicability, required-field migration and access.
6. Setup and System Overview: lifecycle, initialization restrictions and safe reporting.
7. Final capability and authorization review: enumerate every supported operation, settle assignability, overrides, delegation, fixed/configurable restrictions, configuration and runtime validation, and security verification cases.
8. Consolidate backend contracts, migrations and test plan. Only then begin implementation.

## Open issues with cross-topic impact

- Single membership, cross-unit administrative scope, delegated unit assignment and own-unit scope reset on role reassignment are agreed. Finalize scope-extension authority, unit-only transfer behavior, account lifecycle and shared-role edit effects; defer operation-specific target restrictions, protected accounts/operations, individual delegation limits and escalation safeguards to the mandatory final capability review. Role-change permission increases alone are not grounds for rejection; owner has explicitly confirmed that workflow-impact and other integrity checks still apply.
- DAG, strict individual eligibility within same-role pools, explicit END, signal-driven checkpoint separation, operator-owned staffing correction and unsaved simulation are agreed in principle; no cycles. Normal branch-local END and completion after all activated required work are agreed. Clarify checkpoint/edge controls, trusted action-result signals, the continuing/derived Letter split and lineage, independent convergence, fixed/live delivery access and historical retention, personal acknowledgement queue lifecycle, explicit blocking acknowledgement if needed, built-in terminal behavior versus separate END representation, recipient eligibility/access, final outcome edge cases (post-decision delivery, mixed dispatch, no-decision paths), action-specific editing permissions, resubmission authority/destination and revision/group lifecycle, cancellation/supersession, ineligible-assignment lifecycle and simulation/validation contracts. Designer-controlled primary route and system-protecting resource limits are agreed; exact limits are deferred. Do not assume a join engine or same-Letter parallel writes are needed under the active proposal. Defer the exact node catalogue; preserve visual workflow designer requirements for backend-first delivery.
- How workflow version activation interacts with running instances, staffing changes, and outstanding deliveries.
- Whether drafts are bound to workflows at creation and how legacy drafts are migrated.
- Which actions require non-configurable reasons, if any.
- How to maintain valid profiles when roles, field definitions and requiredness change.

No application code or database schema is changed by creating this directory.
