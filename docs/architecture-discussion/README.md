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
| Listing API conventions | [Backend list conventions](backend-list-conventions.md) | Round 15: shared list behavior agreed; per-endpoint contract details delegated |
| Reasons and runtime metadata | [Operational policies](operational-policies.md) | Round 16: global three-mode policy and Super User ownership agreed; operation contracts delegated |
| Units, roles, permissions, administrative authority | [Identity and authorization](identity-and-authorization.md) | Round 18: conceptual and capability/security review complete; implementation contracts/migration remain |
| Workflow routing, capabilities, versions and multiple occupants | [Workflow architecture](workflow-architecture.md) | Round 14: conceptual design complete (WA-01–52); cross-domain contracts and implementation planning remain |
| Active workflow workspace, queue and drafts | [Workflow workspace](workflow-workspace.md) | Round 15: workspace and access direction agreed; exact authorization and contracts deferred |
| Configurable employee profiles | [Employee profiles](employee-profiles.md) | Round 16: profile product requirements agreed; schema and authorization contracts deferred |
| Initial setup, change governance and system overview | [Organization setup and system overview](organization-setup-and-system-overview.md) | Round 17: setup and overview product direction agreed; protected reset/import safeguards and exact contracts deferred |
| Final capability/security contract | [Capability and authorization matrix](capability-and-authorization-matrix.md) | Round 18: approved boundaries, selected operation catalogue and verification cases |
| Backend implementation sequence | [Backend implementation plan](backend-implementation-plan.md) | Proposed phased plan; owner approval and phase 0 concrete contracts required |
| Frontend-only refinement handover | [Frontend refinements](frontend-refinements.md) | Deferred until backend is complete |

## Decisions already established

- Growing list APIs use a shared pagination/search/sort/filter convention with justified bounded exceptions. Round 15: one search field per list across selected meaningful authorized fields; sortable columns and filters are selected for actual utility, not required for every column. Per-endpoint mappings delegated.
- Round 16: organization-wide reason policies have REQUIRED, OPTIONAL, OFF; all supported reason policies are configurable, disruptive operations default to REQUIRED, none permanently required. Super User exclusively manages policies. Backend provides effective authenticated runtime metadata and validates current policy. Audit, authorization and disruptive-operation confirmation remain independent.
- Each ordinary account has exactly one role; distinct accounts are independent identities, without a physical-person association. HR is an ordinary unit/role name, not an authorization category. Super User is a protected system identity outside organizational workflow participation. Each ordinary account belongs to exactly one unit (confirmed option B). Administrative scope defaults to own unit and may extend to others; workflow participation and cross-unit letter routing are independent of administrative authority.
- Roles may combine letter and administrative capabilities. Role permissions are inherited; individual additions/removals do not modify role defaults or bypass contextual resource access.
- Super User controls role definitions and initial delegation. User-management operations may have different target-role restrictions. Specifically authorized administrators may create administrative accounts, but new accounts inherit assigned-role defaults, never the creator's individual exceptions. Individual permission delegation is explicitly bounded by Super User; exact protected operations and grant/revoke limits remain open.
- Organizational unit assignment is delegable to authorized roles/accounts within permitted units and applicable target restrictions; exact transfer rules remain open.
- Changing an account's assigned role resets individual role-related permissions and restriction exceptions and extended administrative scope. Apply destination role defaults and own-unit scope. A deliberate increase in authority under an authorized role assignment is not itself invalid; actor authorization and previously agreed workflow-integrity checks remain separate.
- Validate role configuration and unsafe authority combinations in the backend, with fixed security boundaries and runtime authorization checks; avoid unlimited configurability.
- After the backend domain topics are clarified, conduct a mandatory capability-by-capability authorization and security review: define the exact permission catalogue, delegation, protected restrictions, unsafe combinations and verification cases before implementation.
- All ordinary configuration changes, including authority changes, must preserve system integrity, published workflow validity and unfinished execution completion, including letters not yet at the affected node; node position alone is not decisive. Authorized role changes may intentionally increase authority. Exact exceptional-operation and recovery rules remain open.
- Distinct named workflows are distinct stable identities; versions are revisions of one workflow. Users can participate in multiple workflows; do not impose seniority-based membership limits.
- Workflow foundations agreed through round 14 (WA-01–52): DAG; checkpoint, occupant, Letter-domain and trusted-signal separation; independent same-role eligible human pools; first valid atomic commit; creator-only drafts and contextual atomic edits; explicit END per actionable Letter path; one continuing Letter plus independently derived Letters, immediate-parent provenance, no merge; immutable final decision/neutral completion, independent group completion; passive fixed/live read-only delivery, available-audience skips, workflow-aware notification-only or with Letter access, informational or non-blocking personal acknowledgement (no new task for live revisions); fresh authorized resubmission, source/current version policy and clear rejection if configured destination unavailable (no inter-version transfer/fallback); pinned concurrent versions, stable workflow identity workspace, version-specific mutable staffing, removal of operational assignments before role change, workflow/version suspension and termination, emergency account suspension with affected-flow blocking, rejection of new affected submissions; five building blocks (Entry, Human responsibility, Passive delivery, Workflow notification, END), multiple entries and Submit/Verify/Approve/Reject; shared prospective validation for designers, user managers and emergency impact diagnostics; bounded resource limits. See [workflow architecture, round 14](workflow-architecture.md#round-14--minimal-checkpoint-catalogue-and-conceptual-workflow-closure-2026-11-30) for decisions, selected engineering direction and residual cross-topic work. Earlier open alternatives are historical. Preserve visual canvas designer and backend-first sequence.
- Round 15 workspace: select stable workflow identity across relevant versions, retain authorized history-only access for former participants, show unavailable authorized tasks, separate outstanding Work Queue from unified accessible Letters with relationship filters, retain historical access after staffing removal subject to current permissions, fixed ordinary draft association (no reassignment), and global authorized notifications. Notification read and personal acknowledgement are distinct. See [workspace closure](workflow-workspace.md#round-15--workspace-and-work-queue-closure-2026-11-30).
- Round 16 profiles: fixed system fields plus common/selected-role custom fields; temporary incompleteness after adding required fields with scoped profile-update enforcement; configurable employee self-service, retained retired values and compatible reactivation; optional profile photograph. Use bounded typed validation and appropriate established storage. Exact capability/retention and schema contracts follow final review.
- Round 17 setup: Super User completes organizational readiness via resumable wizard-compatible backend before any ordinary account provisioning/authentication; no published workflow required. No ordinary reopening. Repeatable declarative development initialization requested; separate demo deployment with demo designation. Development/demo command-line reset and explicitly protected Super User production factory reset approved as exceptional maintenance; exact scope/safeguards/recovery remain for final review. System Overview read-only with actual deployment mode and bounded trustworthy operational information.
- Round 18 authorization: protected Super User operations; explicit own/selected/all unit scope, unit transfer resets extensions; role edit retains exceptions; same grant/revoke delegation allowlist; protected privileged-target mutations; independent selected/all workflow management scope; Super User-only termination and factory reset, no automatic Letter content; no ordinary account deletion, scoped delegated emergency suspension and audit reading. Reset preserves Super User identity and deployment configuration. See [final matrix](capability-and-authorization-matrix.md).
- Backend first, frontend afterward. No code changes are authorized by these discussion notes. Owner confirms early-development destructive refactoring and obsolete schema/development-data replacement are acceptable during approved implementation; no requirement to keep obsolete design solely for backward compatibility. This does not weaken runtime integrity or authorize deleting deployed operational data.

## Suggested discussion order

1. Identity and authorization: permission semantics, administrative scopes, mixed admin/letter roles, protected authority.
2. Workflow architecture: conceptual design complete through round 14. See [round 14](workflow-architecture.md#round-14--minimal-checkpoint-catalogue-and-conceptual-workflow-closure-2026-11-30).
3. Workspace and work queue plus shared list conventions: product direction agreed through round 15; remaining exact contracts and capability mapping deferred.
4. Operational policies: product direction complete through round 16; exact action catalogue and metadata contract follow final review.
5. Employee profiles: product direction complete through round 16; exact field/media authorization and migration contracts remain.
6. Setup and System Overview: product direction complete through round 17; reset/import contracts and safeguards follow final review.
7. Final capability and authorization review: conceptual review complete through round 18; see [matrix](capability-and-authorization-matrix.md).
8. **Next:** review and authorize [backend implementation plan](backend-implementation-plan.md), consolidate concrete contracts, migrations and tests, then implement backend before frontend.

## Remaining implementation contracts (not new product discussion rounds)

- Identity and authorization product decisions complete through round 18. Selected capability catalogue, target/scope rules, delegated authority and verification cases are in final matrix; exact API/schema and migration choices follow phase 0.
- Workflow and workspace conceptual design complete. Historical/recipient access and task availability product direction agreed; exact capability mappings, sensitive metadata/retention, reason/audit policies, administrative governance, API/data/migration contracts and bounded simulation limits remain. Do not reopen settled choices without significant conflict.
- Source-version resubmission is an explicit admission exception; unavailable configured destination blocks resubmission without automatic fallback. Version lifecycle and emergency admission rules agreed; close old resubmission admission before retirement. Exact operation permissions and recovery diagnostics follow final review.
- Drafts bind permanently to stable workflow identity; no ordinary reassignment. Ordinary submission binds to current version; source-version resubmission policy is separate. Legacy migration remains for consolidation.
- No supported reason policy is permanently REQUIRED; select defaults and exact operation catalogue in final capability review.
- Profile requiredness, applicability and reactivation product behavior agreed; finalize validation, scope, retention and schema contracts.
- Factory reset in production is expressly approved as a separate exceptional Super User operation. Preserve protected identity and deployment config; exact confirmation, retention, backup/recovery and maintenance evidence contracts follow implementation planning. Never infer authorization to execute a real reset.

No application code or database schema is changed by creating this directory.
