# Hierarchical Approval System — Final Business Requirements and Conceptual Design Handover

**Consolidated:** 29 November 2026  
**Status:** Business requirements and conceptual domain design finalized for logical data design  
**Next stage:** Logical data model and entity relationship diagrams (ERDs), followed by technical architecture and implementation planning  
**Authority:** This document supersedes all earlier handovers, including `hierarchical-approval-system-finalization-handover(1).md`.

This is the consolidated baseline of the original discovery discussions (through Q52 in the previous handover), the five finalization rounds (Q1–Q38), and the final clarification about rejection. It is not a transcript. It records the resulting business rules, domain ownership, consistency requirements, and decisions still intentionally deferred. It does not authorize coding, repository changes, stack selection or a physical database schema.

## 1. Project objective and scope

Build a practical hierarchical document verification and approval application inspired by DAD News Manager. The working term **Letter** means a document travelling through an organization's verification and approval process; it need not be a formal letter.

The application serves **one organization per deployment**, with configurable organizational units, users, roles, permissions and multiple independent workflows. It should be reusable for different organizations through configuration, not through multi-tenancy. Initial scope includes document drafting, sequential verification, approval/rejection, staffing administration, workflow configuration, responsibility handover, content history, auditability and personal work queues.

The system is not a complete HR system, an employment reporting system, a public news platform or a general-purpose programmable workflow engine. There is no public publication lifecycle, multilingual news-content model, parallel approval, voting, or arbitrary conditional routing in initial scope.

The project owner acts as planner, architect, coordinator and decision-maker. AI coding agents will implement later. `Mithila001/dad-news-manager`, previously identified development branch `feature-a`, is a read-only reference for useful concepts; the repository has not been freshly inspected for this report. Do not assume the same technology stack, technical architecture or role names.

### How to use this specification

- **Confirmed rules:** Statements of intended business behavior unless explicitly marked otherwise.
- **Agreed direction:** Accepted design principles or working approaches whose technical representation is deferred.
- **Deferred:** Details not decided; do not silently turn them into requirements.
- **Design check:** A narrow consequence or ambiguity to verify during logical/technical design, not a reason to restart general discovery.

Later decisions override earlier conflicting statements. The owner occasionally uses the word news when referring to a Letter or mixes up question numbers; interpret the described behavior, not the accidental wording. Flag real contradictions rather than inventing requirements.

### Changes that must supersede the old handover

| Earlier position | Final baseline |
|---|---|
| Possible multiple executions of one Letter | Zero instances for a draft; exactly one after submission. |
| Primary workflow plus additional memberships | No primary workflow. All memberships are equal; choose an eligible workflow at submission. |
| Rejected Letter might be corrected in place | Rejected Letter is immutable. A new independent draft references it; multiple corrections are allowed. |
| Creator-only rejection acknowledgement | All actually participating node responsibilities acknowledge rejection and final approval by default; two independent Super User switches. |
| Separate mandatory rejection follow-up | Acknowledgement is the mandatory task when enabled. Correction is optional. |
| Reviewer may save independently | Verify/Approve is one combined operation with meaningful content changes; Reject ignores unsaved edits. |
| Creator and reviewer historical reading unclear | Authorship, current assignment, outstanding outcome tasks, specific replacement correction access and optional historical participation are distinct reading bases. |
| Draft disposition unresolved | Drafts remain with original creators; no automatic transfer. |
| Retired-node tasks unresolved | Outstanding acknowledgements become no longer required, with history preserved. |
| Workflow pause/drain interaction unclear | Open/Draining/Closed mode, separate pause and derived path restrictions. |
| Safe leaf changes vs structural history unclear | Keep structural version for safe extensions/retirement; record changes and preserve resolved routes. |
| HR shared-role authority unclear | Specifically authorized organization-wide HR can configure role-level historical reading; scoped HR only individual grants in scope. |

## 2. Core design principles

These principles are established and should govern logical data design and later implementation:

| Principle | Application meaning |
|---|---|
| High cohesion | Keep related business facts, decisions and operations together. |
| Loose coupling | Avoid unnecessary knowledge of another domain's internal rules or structures. |
| Practical domain autonomy | Aim for meaningful independence, not artificial fragmentation or total isolation. |
| Information ownership vs. referencing | Domains may reference other domains' identities without owning or duplicating authoritative information. |
| Clear relationship ownership | Assign an authoritative owner to each business relationship and decision. |
| Application orchestration | Coordinate cross-domain operations without centralizing all business rules in a single controller or orchestrator. |
| Fixed safeguards vs. configurable choices | Allow organizational configuration while keeping integrity, security and historical accountability non-bypassable. |
| Controlled transitions | Permit safe operational changes while restricting structural changes that can disrupt active work. |
| Simplicity before exhaustive flexibility | Prefer the fewest useful concepts and mechanisms. Avoid generic engines, unnecessary inheritance, hypothetical exceptions and speculative abstractions. |

Keep three kinds of knowledge distinct: **domain knowledge** (how a business area works), **orchestration knowledge** (how several areas cooperate in an operation), and **presentation/query knowledge** (how facts are combined into a useful view). The existence of multiple concepts does not mean each needs its own module, service or bounded context. Cross-domain consistency remains essential.

## 3. Vocabulary and conceptual relationships

| Concept | Meaning |
|---|---|
| Organization | The single institution using this deployment. |
| Organizational unit | A flat administrative grouping, e.g. Finance, ICT, Executive or HR. |
| User | An individual person with an account. |
| Role | A reusable user category identified by a stable key and configurable display name. |
| Permission | A fixed application-defined capability granted through authorized configuration. |
| Administrative scope | Organizational units an HR employee may administer; separate from what actions they may perform. |
| Workflow definition | An identifiable approval process, e.g. Finance approval. |
| Structural workflow version | A major structural revision of a definition; safe operational changes can occur within it. |
| Workflow node | A role-qualified responsibility in an approval tree; not a person or an organizational unit. |
| Node occupant | The individual currently assigned to that node. |
| Workflow instance | The one execution of a submitted Letter through a resolved workflow route. |
| Review assignment | Responsibility for a particular review step in an instance. |
| Letter | An independent document with its own identity, author, content and attachments. |
| Letter revision | A preserved meaningful version of submitted content and attachment references. |
| Acknowledgement | A required outcome-related task when configured; not another approval decision. |
| Clean workflow | A workflow with no unfinished instances; pending acknowledgements do not prevent cleanliness. |

```text
User
  |-- exactly one organizational unit
  |-- exactly one role (initial scope)
  |-- zero or more allowlisted individual grants
  |-- zero or more workflow memberships (at most one node per workflow)
  `-- individual administrative scope if an HR employee

Workflow definition
  |-- role-qualified tree of nodes with one root
  |-- current structural version and configuration history
  `-- eligible node occupants

Letter
  |-- original author, title, body, attachments
  |-- no workflow instance while a draft; one after submission
  |-- meaningful submitted/reviewed revisions
  `-- optional reference to a source Letter (required for rejection correction)
```

Organizational membership, role membership and workflow membership are separate relationships. Units describe where people belong and the scope of HR administration. Roles describe categories and standard capabilities. Workflows determine actual approval routes and responsibilities. None of these structures is a substitute for another. The above is conceptual cardinality, not an ERD or table specification.

## 4. Users, roles and permissions

### 4.1 Identity and roles

Each user has exactly one role initially; many users can share a role. A role grants a set of permissions, and the same permission may belong to several roles. Permission definitions are fixed by the application; authorized administrators configure grants. No separate permission-group concept is needed.

Roles have no inherent parent, rank or level. A Manager may be an intermediate reviewer in one workflow and final authority in another. The workflow tree and its assignments determine approval authority. There is no separate general-purpose Position concept. A workflow node represents the specific approval responsibility.

Workflow participation is optional. HR employees administer staffing and configuration rather than participate in Letter approval. There is no separate employee reporting hierarchy or supervisor model.

### 4.2 Permission configuration and safeguards

The standard model is role permissions plus a limited set of individually grantable additional permissions. The application defines that allowlist. Do not introduce general individual allow/deny overrides, complex permission precedence, or arbitrary protected-permission exceptions. Editing Letters and optional historical reading are agreed examples of individually grantable capabilities. Creating and exporting were discussed as possible examples; the complete catalogue is deferred.

Protect mandatory workflow capabilities (such as viewing and verifying/approving/rejecting current assignments). Role, grant and account changes must not strand operational responsibilities, apart from the explicit emergency deactivation path. Optional privileges do not automatically transfer with a node occupant replacement. A replacement must independently meet eligibility and mandatory capability requirements.

A permission alone is never blanket authorization: approval requires a valid current assignment; HR operations require applicable permission and administrative scope; document reading requires a valid reading basis. Backend authorization is authoritative. UI visibility is not a security boundary.

Super User controls role definitions and general role permissions, HR account creation and delegated authority, and protected administrative capabilities within fixed safeguards. HR may assign existing eligible roles to regular users and manage allowlisted regular individual grants within scope and granted authority. Historical reading is a narrowly delegated exception to general HR role-management restrictions (Section 10).

HR cannot grant Super User privileges, create/manage other HR accounts generally, expand its own scope, or configure protected administrative privileges. Super User can manage privileged authority subject to fixed safeguards; the last active Super User cannot be disabled. Neither administrator can bypass workflow integrity, eligibility checks, historical actor attribution or assignment-specific approval authorization.

**Deferred:** Full permission catalogue, role-key lifecycle, mandatory capabilities per node responsibility, precise handling of individual grants on account/role changes, privileged-account lifecycle and authentication mechanisms. No per-user denial of an inherited role grant has been approved.

## 5. Organization Management and HR

### 5.1 Organizational structure

One organization per deployment. Multiple flat organizational units are supported, without subdivisions. Each employee belongs to exactly one unit. HR is one unit, not a hierarchy of HR departments. Several HR employees may share a role but have different individual scopes.

A workflow may contain users from several units. A unit may contain people participating in multiple workflows or none. A workflow is not automatically tied to one unit. An Executive Director can participate in different workflows while belonging to one unit.

```text
Organization: Finance | ICT | Executive | HR

Finance workflow: Finance Officer -> Finance Reviewer -> Director (Executive)
ICT workflow:     ICT Officer     -> ICT Reviewer     -> same Director
```

The workflows remain independent despite shared participants.

### 5.2 HR scope and authority

Super User creates/administers HR users and individually assigns administrative scope and special delegated capabilities. There is no reusable HR scope-group entity. Scope may cover one unit, several units or the entire organization. **Organization Management owns where an HR employee may act; Access Management owns what they may do.** Both must be checked by the backend.

- A Finance-only HR employee may administer Finance employees within granted capabilities, but cannot transfer or swap them into ICT without scope over ICT.
- Cross-unit transfer requires a dedicated transfer permission and scope covering both source and destination units.
- Employee replacement/swap requires authority over every directly affected employee/unit, including old and new occupants, and validation of both destinations for swaps. A valid scope does not make an otherwise ineligible swap possible.
- Adding a safe leaf requires scope over both the new employee's unit and the directly affected parent node's occupant. A Finance-only HR employee cannot add a new subordinate to an Executive reviewer outside their scope. Document this and explain the actual restriction clearly in the UI.
- Workflow-wide controls require scope covering all affected units, including those represented in unfinished responsibilities. This applies to specifically delegated HR pause/resume. Draining, emergency termination and major structural changes remain Super User-only.
- HR cannot indirectly administer unrelated units through a shared workflow or shared role. Role-level historical reading delegation is restricted as described in Section 10.

**Design check:** The exact calculation of affected units and handling of vacant nodes must be made precise in logical/authorization design. Apply the same no-cross-scope principle to safe leaf retirement; its detailed scope calculation was not separately specified. Do not invent unit-specific role variants.

### 5.3 Organizational transfers versus approval responsibility transfers

Changing an employee's organizational unit does not automatically change their role or workflow memberships. A user who remains eligible may continue existing workflow responsibilities after a unit transfer.

Changing approval responsibility is explicit: replace a node occupant, swap occupants, or assign/retire an eligible membership. Planned departure from an operational node requires an eligible replacement unless the node is legitimately retired. Emergency deactivation is the security exception. A workflow node's required role and routing identity remain intact during ordinary occupant replacement.

Show existing workflow responsibilities when administering transfers where useful so the administrator does not accidentally overlook a necessary handover. This is an agreed usability direction, not a prescribed screen.

## 6. Workflow definition, nodes and routing

### 6.1 Approval tree

A workflow is a tree with exactly one root/final authority. Branches converge upward. Each Letter follows one sequential upward path, starting at its creator's eligible node. There are no parallel approvals, voting, scripts or arbitrary conditional routes.

Each node has a stable identity, required role, parent relationship (except root), and one eligible occupant when operational. Several nodes may require the same role. Required role and mandatory capabilities must match the occupant.

```text
Director (root, Employee A)
  |-- Reviewer (Employee B)
  |     |-- Officer (Employee D)
  |     `-- Officer (Employee E)
  `-- Reviewer (Employee C)
        |-- Officer (Employee F)
        `-- Officer (Employee G)

Letter by D: D -> B -> A
```

Employee C cannot review D's Letter just because C and B have the same role. The route and active assignment determine the responsible person.

### 6.2 Equal workflow memberships and entry points

A user can occupy at most one node in a particular workflow and may occupy nodes in several independent workflows. **There is no primary or secondary workflow.** All memberships have equal standing. An eligible user may originate Letters through any workflow in which they have the required creation/submission permissions and an eligible node, including intermediate nodes. Lower nodes do not participate when an intermediate node originates a Letter.

At submission, select an eligible workflow. If only one is eligible, the UI may select it automatically. The backend validates the selected membership, entry node, permissions, current configuration and route availability. Drafts are independent of a reserved workflow route. The chosen workflow becomes relevant to the instance on submission.

If the creator occupies the root of the selected workflow, submission automatically produces final approval with a recorded actor, revision and outcome. This is an explicit root-originated rule, not general self-approval permission. Outcome acknowledgement configuration applies as normal.

Leaving one workflow ends that employee's operational responsibilities there after valid handover or retirement. Other memberships are unchanged. Original authorship and historical decisions remain, with reading access governed separately. Do not conflate switching an interface between memberships with transferring a node or changing organizational units.

### 6.3 Definitions, versions and instances

Letter and Workflow Instance remain independent concepts with separate ownership. A draft has no instance. Every successful submission creates exactly one instance for that Letter. No resubmission, reopening or second instance of the same submitted Letter in initial scope. The new Letter created to correct rejection has its own instance only when submitted.

An instance preserves applicable workflow definition and structural version, the resolved route (including origin node), review assignments and decisions. Changes to unfinished responsibilities are audited; completed historical actors and route meaning are preserved after structural changes, role changes, account deactivation or node retirement.

Use the applicable current configuration at submission, never a stale route merely because a draft existed earlier. Do not skip invalid or unavailable steps. Independent workflows remain operationally independent even when they share users.

## 7. Structural changes, safe extensions and versioning

### 7.1 Clean-workflow safeguard

Activating a replacement structural version requires the affected workflow to be clean: no unfinished instances. Approved, rejected and irreversibly terminated instances are terminal. Pending acknowledgements do not make a workflow unclean. No administrator, including Super User, may bypass this safeguard.

Drain existing work before a structural transition, or exceptionally use emergency termination. A workflow that is merely paused or blocked is not clean if unfinished instances remain. Other independent workflows need not stop. Do not migrate active instances to a different structural version or support normal concurrent structural-version activation.

### 7.2 Allowed changes

| Change | While unfinished instances exist? | New structural version? |
|---|---|---|
| Replace eligible node occupant / hand over assignments | Yes | No |
| Add a safe leaf under an existing eligible parent | Yes | No |
| Add a child to a former leaf | Yes, if parent is eligible to review and existing routes unchanged | No |
| Retire a leaf | Only when no unfinished instance depends on it | No |
| Change existing required role | No; clean workflow required | Yes |
| Reparent existing node, reorder or insert reviewer in established route | No; clean workflow required | Yes |
| Remove a parent node or retire a branch containing parent nodes | No; clean workflow required | Yes |
| Activate replacement structural version | No; clean workflow required | Yes |
| Rewrite completed decisions or historical actors | Never | Not applicable |

All changes must preserve tree integrity, eligibility, valid scope and existing resolved routes. Safe extension must not change an existing node's approval path or required role. A new leaf can originate future Letters without affecting old routes. Retiring an entire branch may be necessary when a group is removed, but removal of parent nodes always requires a clean workflow; descendants cannot become invalid orphan routes. Retired nodes remain historically identifiable.

### 7.3 Configuration history

**Confirmed:** Keep the same structural version for safe operational extensions, leaf retirement and occupant changes. Record all changes in configuration history, and preserve each submitted instance's resolved route. Major structural changes create a new structural version. A structural version therefore does not mean every detail of the tree is a permanently immutable snapshot.

```text
Version 1: Director <- Reviewer <- Officer A
Safe extension: add Officer B under Reviewer
Still Version 1; configuration history records addition.
Existing Letter from A retains its resolved path.

Change Officer A's established reviewer: clean workflow required -> Version 2.
```

Logical design must preserve historically meaningful configuration, node identities, roles and routes. The exact record representation, snapshot/event strategy and version identity mechanism remain deferred; do not introduce a generic versioning subsystem.

## 8. Employee replacement, account availability and responsibility handover

### 8.1 Replacement and swaps

A replacement is an operational change, not a structural change. A replacement must match the node's required role and mandatory capabilities. Validate all affected assignments and administrative scopes before applying changes. A swap must validate both destinations together. Planned departure from an operational node requires an eligible replacement or valid retirement.

**Transfer unfinished responsibilities, not historical identity.**

| Transfers with the relevant node | Remains historically attributed to original actor |
|---|---|
| Current unfinished review assignments | Letter authorship and submission |
| Future/waiting review assignments in existing instances | Completed verification, rejection and approval decisions |
| Outstanding rejection and approval acknowledgement tasks | Completed acknowledgements |
| Responsibility for outcome tasks generated later for the affected participating node | Earlier revisions, actions, timestamps and historical actor identities |

When an original creator leaves before a Letter is rejected, the current occupant of its originating node receives the applicable rejection responsibility, not the former occupant. The same node-based rule applies to other actually participating nodes for configured terminal outcome acknowledgements. The UI/work queue should identify inherited responsibilities, e.g. a rejection of a Letter submitted by a predecessor. Preserve original attribution.

A replacement inherits required reading access for current and outstanding tasks, not the predecessor's account, unrelated memberships, optional individual grants or arbitrary historical documents. The specific originating-node correction access in Section 10 is not conditional on mandatory acknowledgements being enabled.

Unsubmitted drafts stay with their original creator. They do not transfer automatically. No explicit administrative draft transfer feature is required initially. There is no separate mandatory correction-follow-up task; correction is optional once the acknowledgement is handled, if required.

Replacement of one node affects only its responsibilities, not the user's unrelated workflow memberships. Account removal/role changes must check all affected assignments. Multiple successive replacements transfer still-outstanding tasks to the current eligible occupant without rewriting completed history. Essential changes and handover history succeed or fail together. Record old/new occupant, administrator, time, reason and affected scope.

### 8.2 Emergency unavailability

Normally a node has one eligible accountable occupant. Do not automatically select substitutes, introduce shared accounts or model acting appointments. Unforeseen resignation, suspension or security deactivation must remain possible immediately even without a replacement. The assignment record may remain while the affected dependencies are unavailable. Never keep a compromised account active merely to maintain workflow operation.

Block only new submissions and unfinished instances still requiring an unavailable reviewer. Sibling routes continue. A Letter that has already passed that stage can proceed if no remaining step depends on that reviewer. A required stage cannot be skipped.

```text
Director (available)
  |-- Reviewer A (unavailable)
  |     |-- Officer A1: new submissions blocked
  |     `-- Officer A2: new submissions blocked
  `-- Reviewer B (available)
        `-- Officer B1: can continue

Letter X still needs A -> blocked.
Letter Y already passed A; awaits Director -> continues.
Letter Z uses B -> continues.
```

An unavailable root affects every unfinished instance still needing it. Drafts remain preparable. Preserve unfinished assignments and completed decisions; resume affected paths only after eligibility/availability is restored. Acknowledgements for already terminal Letters follow their own task rules rather than approval-path progression.

### 8.3 Permanent retirement versus replacement

Permanent retirement removes a responsibility from the active tree while preserving its identity and historical records. Safe leaf retirement requires no unfinished instance to depend on it; retirement of parent nodes requires a clean workflow. Acknowledgements do not themselves prevent cleanliness.

Pending acknowledgements associated with a legitimately retired node become **no longer required**, with an explicit reason, not completed and not deleted. If a retired node would otherwise receive an acknowledgement upon a later terminal outcome, no actionable acknowledgement is required for it; preserve the reason when recording the outcome's required responsibilities. Existing completed acknowledgements remain unchanged. A temporarily unavailable node is not retired: its outstanding tasks stay until an eligible replacement or valid retirement.

## 9. Workflow operational controls and states

### 9.1 Main mode and independent restrictions

Workflow Management owns operational mode and availability restrictions. Paused/blocked are not Letter lifecycle statuses.

| Main mode | New submissions | Existing unfinished approval work |
|---|---|---|
| Open | Allowed if route and user eligible | Allowed subject to restrictions |
| Draining | Blocked | Continues subject to restrictions |
| Closed | Blocked until appropriate administrative reactivation/reconfiguration | No new progression after emergency termination; termination leaves no unfinished instances |

A separate temporary pause freezes progression workflow-wide without erasing the main mode. A derived unavailable-path restriction affects only instances still depending on an unavailable node and new submissions using that route. Restrictions combine rather than accidentally overriding each other. Resuming a paused draining workflow returns to draining, not Open. Resuming a pause does not remove unavailable-node restrictions. The exact representation of modes, restrictions and administrative transition commands is a logical/technical design concern.

### 9.2 Draining

Super User only. Stop new submissions in the selected workflow while existing instances may reach terminal outcomes. Draining is reversible, applies to a single workflow, and is used to reach a clean state for major structural transitions. Draft preparation continues. Other workflows do not stop merely because they share a participant.

### 9.3 Temporary pause

Super User may pause/resume. HR may receive specifically delegated pause/resume authority, disabled by default, and must have scope covering the affected units. Pause freezes editing/verification/approval/rejection of active instances; it does not reject, terminate, reset or modify their stored content or decisions. Normal authorized reads and independent drafts continue.

Only Super User can remove a Super User-imposed restriction. Authorized HR can resume HR-imposed pauses within scope. Super User can override HR-imposed restrictions and revoke HR delegated authority. Revocation must not silently remove a Super User restriction; exact multi-administrator pause representation and effect of revocation on an existing pause should preserve this authority ordering.

### 9.4 Emergency termination

Super User alone may irreversibly terminate all unfinished instances of a selected workflow. Use only as exceptional last resort. Preserve Letters, revisions, prior decisions, assignments and audit history. Previously approved/rejected instances stay unchanged. Terminated instances cannot resume, reopen or be restored. Termination closes the workflow, prevents new submissions until administrative reactivation/reconfiguration, and makes it clean. Authorized users may copy eligible content into a new independent draft.

Impact preview, explicit reason, deliberate confirmation, strong authorization and audit records are recommended safeguards; exact interaction design is deferred. Acknowledgement defaults cover rejection and final approval, not emergency termination; optional termination notifications may be considered.

### 9.5 Actions under restrictions

| Action | Draining | Paused | Affected unavailable path |
|---|---|---|---|
| Prepare/edit authorized draft | Allowed | Allowed | Allowed |
| New submission through affected workflow/path | Blocked | Blocked | Blocked |
| Verify/approve/reject active affected Letter | Allowed if otherwise eligible | Blocked | Blocked if remaining dependency unavailable |
| Progress Letter already past unavailable stage | Ordinary restrictions | Blocked by pause | Allowed if no remaining dependency |
| Read existing records | Normal authorization | Normal authorization | Normal authorization |
| Acknowledge an existing approved/rejected outcome | Allowed | Allowed | Allowed for eligible responsible user |

Acknowledging a terminal outcome is also allowed when the workflow is Closed. It does not progress an instance or change its terminal outcome. Draft preparation remains independent of workflow restrictions. A paused or blocked workflow is not automatically clean.

## 10. Letter visibility and historical access

### 10.1 Authorized reading bases

Reading access is not blanket workflow, role or unit membership. Distinguish each valid basis:

| Person / situation | Reading access |
|---|---|
| Original creator | Own draft and submitted Letter, including active, approved, rejected and terminated outcomes, subject to account status and ordinary authorization |
| Current assigned reviewer | Letter needed to fulfill active responsibility, including authorized reads while blocked/paused |
| Future/waiting assignee | No access solely through a waiting assignment until it becomes current |
| Prior reviewer who already completed their step | No access solely from previous participation unless historical reading is enabled or another reading basis applies |
| User with outstanding mandatory outcome acknowledgement | Access needed for that specific task, including inherited tasks |
| Replacement responsible for an inherited rejected Letter at its originating node | Specific reading/correction access while occupying that originating node, including after acknowledgement and even if acknowledgement disabled |
| Employee sharing the role, unit or workflow but with no relevant basis | No automatic access |
| HR or Super User solely because of administration | No automatic document content access |

Authorship is an independent reading basis, not an editing, withdrawal or reopening right. Current reviewer editing and decisions additionally require the relevant permissions and an actionable assignment. Waiting assignees do not gain access merely because their name is on the route. After acknowledgement, ordinary reviewers return to their normal access rules; original creators retain authorship access and the specific originating replacement retains correction access. The latter is not blanket access to all documents of a predecessor.

A Letter's authorized reading access includes its retained content revisions, associated historical attachments and business approval history. No separate revision-reading permission is needed initially. Administrative/security audit details remain separately protected. Reading a Letter does not automatically authorize reading an independently linked source or descendant Letter; evaluate its own access rules before serving it. This follows the confirmed independent-identity and no-blanket-access principles.

### 10.2 Optional historical reading

Previous participation alone does not grant access by default. Super User may enable optional historical reading by role or individual. It permits an eligible actual historical participant to read the relevant Letter/history, not unrelated documents, future-only assignments, editing or decisions. Current account status and ordinary security restrictions still apply.

A narrowly delegated HR capability may configure historical reading:

| Administrator | Permitted configuration |
|---|---|
| Super User | Role or individual |
| Specifically authorized organization-wide HR | Role or individual |
| Specifically authorized scoped HR | Individual grants for users within scope only |
| HR without delegated historical-access authority | Neither |

Roles are shared system-wide, so scoped HR cannot edit a role-level grant even if current members happen to be in scope. No unit-specific roles or per-user denial overrides have been approved. The general restriction on HR role-management remains intact.

### 10.3 Administrative access and design boundary

HR and Super User need authorized administrative metadata to manage accounts, workflows and staffing, but neither automatically receives all Letter content or reviewer rights. A deliberately granted wider document-reading capability may be supported; its exact catalogue/scope is deferred. Super User cannot bypass assignment rules to approve. HR audit access is limited to authorized scope, with only the workflow metadata needed for duties; do not expose contents or attachments through administrative views without a separate legitimate reading basis.

**Design check:** Represent the specific inherited rejected-Letter correction entitlement separately from acknowledgement task completion; it must work if acknowledgement is disabled. Avoid broadening it into permanent predecessor-document access. The rules for a later successor inheriting a correction opportunity after a prior replacement already completed acknowledgement, and the exact historical-participant identity representation, are narrow logical design checks rather than a new task subsystem.

## 11. Letter Management and lifecycle

### 11.1 Independent document

Letter owns its identity, original creator reference, one title, one content body, attachment associations and meaningful revisions. It does not own workflow definitions, nodes, routing, reviewer assignments or approval configuration. The creator can write in supported languages, but there are no parallel multilingual versions of a single document or news publication/expiry functionality.

The business model resembles a simple document or email editor with optional media/attachments. Exact formatting capabilities and file formats are technical/product details still deferred.

### 11.2 Lifecycle

```text
Draft (no instance)
  -> Submit (create instance and initial revision)
      -> Under approval
          -> Verify and forward -> next reviewer (repeat)
          -> Approve at root -> Approved (terminal)
          -> Reject -> Rejected (terminal)
          -> Emergency termination -> Terminated (terminal)

Root-originated eligible submission -> Approved directly (with instance/history).
Rejected -> create new linked Draft (separate Letter identity, not a transition).
```

The main business lifecycle is Draft, Under approval, Approved, Rejected, Terminated. Approval progression/outcome belongs to Workflow Execution; Letter owns content and draft state. Avoid competing authoritative copies of approval state. Pausing/draining/path blocking belong to Workflow Management and do not add Letter states. A terminal Letter remains immutable. No reopening, withdrawal or second execution.

### 11.3 Draft and submission

Authorized creators may prepare and save drafts independently of workflow restrictions. No automatic draft transfer or arbitrary collaboration. Ordinary draft saves need not produce preserved submitted revisions. At submission, validate permissions, document readiness, chosen eligible workflow, entry node and current route availability. Capture the initial meaningful content revision and resolved route, and start the instance as one consistent operation. Root-originated submission is automatically approved.

After submission, original creator cannot edit, withdraw or otherwise control the active Letter merely through authorship. A reviewer who forwards a Letter releases that responsibility and cannot edit it or rewrite the completed decision. A different valid current assignment is required for review actions.

### 11.4 Progressive verification, approval and edits

An eligible current reviewer with editing permission may prepare corrections to the content and attachments. There is **no separate persistent Save action for a reviewer**. The Verify action saves meaningful changes and forwards to the next reviewer as one operation. At the root, Approve follows the same principle and produces final approval. The reviewer may also verify/approve without editing; do not create a duplicate content revision.

| Action | Content revision behavior | Workflow behavior |
|---|---|---|
| Save draft | Ordinary draft update; no required submitted revision yet | No instance |
| Submit | Preserve initial revision | Create instance / route; auto approve at eligible root |
| Verify with meaningful edits | Preserve new revision | Record decision against that revision and forward |
| Verify without edits | Reuse current revision | Record decision and forward |
| Approve with meaningful edits | Preserve new revision | Record final approval against that revision |
| Approve without edits | Reuse current revision | Record final approval |
| Reject (even with unsaved editor changes) | **Ignore unsaved edits; preserve and reference currently saved revision** | Record rejection/reason, end instance |

No temporary reviewer keystrokes or unsaved changes become permanent content history. A rejection must not apply pending edits. The UI may allow rejection with unsaved edits and make clear they will be discarded. The backend must reject the persisted revision rather than treating submitted editor data as changes to be saved.

```text
Letter #101, one workflow instance
  Creator submits revision 1
  Reviewer A edits + verifies -> revision 2
  Reviewer B verifies unchanged -> revision 2
  Director edits + approves -> revision 3
  Approved content is immutable
```

Earlier decisions reference the revision actually reviewed, not the later final version. Progressive editing intentionally does not restart earlier approvals. Final authority is responsible for final approved content. Save, revision capture, verification/approval, assignment advancement/outcome and essential history must succeed or fail together.

### 11.5 Rejection and correction

Reject is terminal for the instance and Letter. Preserve currently saved content/revision, rejection reason, actor and prior decisions. Unsaved changes are ignored. No correction in place or restoration to draft.

An authorized user can create a new corrected Letter from a rejected Letter. Prefill title, body and eligible attachments; the new Letter explicitly references its rejected predecessor. Multiple independently corrected Letters can reference the same rejected Letter. Each starts as a new editable draft and has its own instance on submission using an eligible currently applicable workflow. It inherits no approvals, historical actors, statuses or steps.

```text
Letter #101 (Rejected, immutable)
  |-- Letter #102 (new correction draft)
  `-- Letter #103 (another correction draft)
```

Acknowledgement, when configured, is the mandatory responsibility. Correction is optional, not a separate mandatory tracked follow-up task. The original creator or authorized current originating-node replacement can correct subject to creation/read authorization. Correcting does not change or acknowledge the old outcome automatically unless explicitly designed as a separate action; no such automatic acknowledgement rule was approved.

### 11.6 Final approval, termination and ordinary copy

A finally approved Letter is immutable; no reopening or editing. A terminated instance is irreversibly terminal. An authorized user with appropriate reading and creation permissions may copy a Letter from any status (including draft or active) into a new independent draft, copying content and eligible attachments only. No previous decisions, outcomes, responsibility or actors carry over. The source remains unchanged. Correction requires a rejected-predecessor reference; ordinary copy provenance is a deferred design detail. New drafts use a valid selected workflow at submission and do not inherit the source route.

## 12. Revision history and media/attachments

### 12.1 Meaningful revisions

Retain full content and attachment references for initial submission and each Verify/Approve that makes meaningful content or attachment changes. Do not retain every keystroke, duplicate unchanged revisions, or apply unsaved changes during rejection. Ordinary draft saves do not require a preserved submission/review revision. Every decision identifies the exact revision reviewed; rejection refers to the current persisted revision. Preserve actors, timestamps and historical content, including media changes.

The revision representation (full snapshots versus another representation preserving the same meaning), exact meaningful-change comparison, revision numbering and history UI remain technical design details. Do not weaken the requirement that historical content is accurately reproducible.

### 12.2 Attachments

- Attachments inherit the reading/editing restrictions of their associated Letter or authorized revision.
- Authorized editors may add, remove or replace attachments as part of permitted content editing. Reviewer changes only take effect through Verify/Approve; Reject ignores pending edits.
- Historical revisions retain original file references. An old revision must not silently point to modified or missing content.
- Files required by retained historical revisions cannot be permanently deleted.
- Copy/correction includes eligible attachments without inheriting workflow history or broadening access to the source.

Letter Management owns document-to-file and revision-to-file associations. Media Handling owns file lifecycle, validation, storage and retrieval. A file identifier alone must not bypass document authorization. The physical relationship between copied attachments and underlying files is deferred, subject to independent Letter access and historical integrity.

**Deferred:** Formats, size/count limits, rich text, inline/separate attachments, upload staging and discarded-unsaved-upload handling, file validation, malware scanning, storage/serving mechanisms, orphan cleanup and retention. Do not select a storage technology yet.

## 13. Notifications, acknowledgements and work queues

### 13.1 Optional notifications

Optional notification delivery is governed by individual preferences. Potential meaningful events include new active review, approval/rejection, inherited responsibility, handover and emergency termination. Exact events, recipients, delivery channels and defaults are deferred. When an employee inherits a task relating to a predecessor, communicate that distinction clearly (including a notification if applicable).

Notifications are not the actual approval assignment, acknowledgement or authorization. Disabling optional delivery cannot erase or hide required tasks. Notification failures must not undo successful business operations.

### 13.2 Mandatory acknowledgement policy (final, supersedes creator-only model)

Super User controls two independent system-level on/off settings, **both enabled by default**:

| Outcome | Default | When disabled |
|---|---|---|
| Rejected | Require acknowledgement from all actual participating node responsibilities | No mandatory tasks generated for new rejection outcomes |
| Finally approved | Require acknowledgement from all actual participating node responsibilities | No mandatory tasks generated for new final approvals |

Do not build a general per-role, per-event or user-selection acknowledgement engine. The agreed switches are simple and independent. A configuration change applies to future outcomes only; existing tasks remain under the policy applied when generated. Do not retroactively cancel outstanding tasks merely because a switch is disabled.

When the applicable switch is enabled, require acknowledgements from the originating node and all nodes whose occupants actually participated by submitting, editing as part of Verify/Approve, verifying, rejecting or finally approving. The person who made the terminal decision also participates. Future/waiting reviewers whose stages were never reached do not participate merely by being on the route. A root-originated automatic approval still has an originating participant.

Acknowledgement responsibility follows the participating workflow node and its current eligible occupant, preserving the original actors. If an occupant changes before the outcome, the replacement receives the task when generated; if replaced after generation, transfer unfinished tasks. Completed tasks and actor attribution never transfer or change. No actionable task is required for a permanently retired node. Temporarily unavailable nodes retain outstanding responsibilities for eligible replacement or valid retirement.

### 13.3 Acknowledgement lifecycle and effect

| Conceptual task state | Meaning |
|---|---|
| Outstanding | Required outcome acknowledgement not yet completed |
| Completed | Responsible authorized employee acknowledged; preserve actor/time |
| No longer required | Valid node retirement or equivalent confirmed retirement case; preserve reason and prior history, not a fabricated completion |

These are business meanings, not database enum names. Acknowledgement records awareness, not acceptance or reversal of the outcome. No approval progression, content modification, automatic correction or reopening occurs. Acknowledgement alone completes the mandatory outcome responsibility. Correction is optional; no separate correction-follow-up task.

Outstanding tasks do not block unrelated submissions or reviews and do not make a workflow unclean. Acknowledgements can be performed while a workflow is open, draining, paused, closed or path-blocked, as long as the user is the authorized available responsible person. Reading access necessary for the task is independent of optional historical access. See Section 10 for access after completion and replacement correction access.

### 13.4 Work queues and presentation

Work queues are authorized views combining authoritative facts from other domains; they do not maintain independent competing task ownership. Initial useful categories include personal drafts, current actionable reviews and outstanding approval/rejection acknowledgements (to-do items). Paused/blocked work should be distinguishable from actionable work. Future/waiting reviews must not appear as actionable tasks. Show inherited responsibilities clearly. Exact tabs, layout, filtering and count behavior are deferred.

Workflow Management (Execution) owns review assignments and outcome acknowledgements. Letter Management owns drafts. Notifications inform; work queues display. Disabling optional notifications does not remove actual to-do items. No separate generic Task Management domain is needed.

## 14. Audit and accountability

Retain meaningful business and administrative actions. For important events preserve actor, action, target, date/time, relevant before/after facts, relevant historical name/role/responsibility and reason where applicable. Record reasons for rejection, emergency termination and significant administrative changes. Historical records remain understandable after role renaming, account changes, transfers, node retirement or configuration updates.

Examples include Letter submission and meaningful revision, verification, approval, rejection, acknowledgement completion/cancellation, assignment handover, swaps, organizational transfer, role/permission changes, account status, HR scope/delegation, historical-reading changes, acknowledgement setting changes, structural transitions, safe extensions/retirements, draining, pause/resume and emergency termination.

| Authoritative facts | Owner |
|---|---|
| Letter content/media revision history | Letter Management (with file references) |
| Workflow configuration, structural versions, occupant changes | Workflow Management — Definition/configuration |
| Instance routes, assignments, decisions, outcomes and acknowledgement tasks | Workflow Management — Execution |
| User/account facts and changes | User Management |
| Role, permission and delegated-capability changes | Access Management |
| Organizational membership, unit and scope changes | Organization Management |
| Cross-cutting meaningful actor/action/target accountability records | Audit |
| System errors and technical diagnostics | Technical logging (not business state) |

Audit does not calculate the next reviewer or own current business state. Workflow history is authoritative business information, not merely a log. Preserve completed actors and decisions; never rewrite them to reflect current occupants. Essential business changes and required accountability records must succeed or fail together; optional notification delivery is outside that requirement.

HR may inspect administrative audit history for employee transfers, accounts, occupants and permissions within granted scope. Access to approval metadata is limited to what is necessary for authorized duties. No automatic access to Letter contents or attachments via audit. Normal Letter reading includes business history but not all administrative/security audit records. Super User's administrative role alone is not blanket Letter-reading authority.

**Deferred:** Exact audit event catalogue and record structure, identity snapshots, audit query boundaries, retention/privacy policy, technical logging and operational monitoring. Avoid unnecessary sensitive data in administrative audit views.

## 15. Administrative authority and fixed safeguards

This matrix consolidates business-level authority, not a finalized permission catalogue. Every allowed operation still requires applicable fixed checks, explicit capability and scope.

| Operation | Super User | HR |
|---|---|---|
| Manage regular user accounts | Yes | Granted capabilities and scope |
| Create/administer HR users, scope and delegation | Yes | No general authority |
| Assign existing eligible regular roles | Yes | Within scope and capability; protected roles excluded |
| Define roles and ordinary role grants | Yes | No |
| Manage allowlisted regular individual grants | Yes | Within scope and capability |
| Historical reading grant by individual | Yes | Specifically delegated, within scope |
| Historical reading grant by shared role | Yes | Specifically delegated AND organization-wide scope |
| Configure rejection/final approval acknowledgement switches | Yes | No |
| Design/activate major structural workflow changes | Yes, clean workflow required | No |
| Safe leaf addition | Yes | Within scope of new employee and affected parent occupant, with capability |
| Safe leaf retirement | Yes | Within applicable authorized scope; no unfinished dependency |
| Replace node occupant / swap | Yes | Scope over directly affected employees, all eligibility validated |
| Cross-unit employee transfer | Yes | Dedicated transfer capability, source and destination scope |
| Drain / end draining | Yes | No |
| Pause/resume HR-imposed pause | Yes | Specifically delegated, full affected-unit coverage |
| Remove Super User-imposed pause | Yes | No |
| Emergency termination / appropriate reactivation | Yes | No general authority |
| Grant Super User privileges / manage protected admin capability | Yes within fixed safeguards | No |
| Disable last active Super User | Never | Never |
| Read all Letters solely because of admin status | No | No |
| Perform decision without valid active assignment | Never | Never |

Neither administrator may bypass the clean-workflow rule, overwrite completed historical actors, silently skip a required approval or weaken required eligibility checks. Super User can revoke HR delegation and override HR restrictions. Scope, permissions, responsibility and document authorization are separate checks.

## 16. Final conceptual domain architecture and ownership

The grouping below was accepted in Q1–Q4. These are logical business boundaries, **not separate microservices, physical databases, code modules or deployment units**. Workflow Definition and Workflow Execution are related concerns inside Workflow Management. Avoid separate generic Task, Position or Version Management domains.

| Business area | Authoritative ownership | References / cooperation |
|---|---|---|
| User Management | Individual identity, profile, account status/lifecycle | Other areas reference user IDs and availability |
| Access Management | Roles, fixed permission definitions, user-role relation, role grants, allowlisted individual grants, delegated admin capabilities | User identities; organization scope checked when authorizing |
| Organization Management | Flat units, user-unit membership, transfers, individual HR administrative scope | User identities and affected scope; not workflow routing |
| Letter Management | Letter identity, author reference, drafts, title/body, copy/correction lineage, meaningful revisions and attachment associations | User/file references; Workflow Execution controls submission/review eligibility and outcomes |
| Workflow Management — Definition | Definitions, structural versions, node IDs/required roles, parent relations, occupant memberships, configuration changes and operational controls | User/role/organization references; account availability and eligibility |
| Workflow Management — Execution | Resolved routes, instances, review assignments, progression, decisions, terminal outcomes, handover and acknowledgement tasks/policy | Letter/revision references, nodes and users; authorizes current responsibility |
| Media Handling | File lifecycle, validation, storage/retrieval | Letter-owned attachment associations and authorization |
| Notifications | User preferences and optional delivery | Business events/recipients determined by authoritative owners |
| Audit / Accountability | Cross-cutting meaningful action records | Owner-provided actor, target, before/after, reason and time |
| Work Queues / Queries / Reporting | Authorized combined views, not underlying business facts | Drafts, assignments, tasks and historical metadata from owners |
| Application Orchestration | Coordination and consistency across owners, not duplicate domain rules | Calls/checks responsible areas for each operation |

### Conceptual cooperation map

```mermaid
flowchart TD
    U[User Management] --- C[Application Orchestration]
    A[Access Management] --- C
    O[Organization Management] --- C
    C --- L[Letter Management]
    C --- W[Workflow Management]
    W --- WD[Definition / Configuration]
    W --- WE[Execution / Acknowledgements]
    L --- M[Media Handling]
    C --- N[Notifications]
    C --- AU[Audit / Accountability]
    C --- Q[Authorized Work Queues / Queries]
```

Lines mean conceptual cooperation, not direct imports, request sequences or network calls. The orchestration area coordinates but does not centralize all business rules. Domain owners decide their own invariants; referencing an identity does not transfer ownership. Query composition must not create competing authoritative current state.

### Relationship ownership for the logical model

| Relationship | Owner |
|---|---|
| User -> role; role -> permission; user -> optional grant/delegation | Access |
| User -> organizational unit; HR user -> scope | Organization |
| Workflow -> structural version; node -> parent/required role/occupant | Workflow Definition |
| Instance -> workflow version/resolved route/origin node/Letter | Workflow Execution |
| Assignment -> instance/step/node/current responsible user; decision -> reviewed revision/historical actor | Workflow Execution |
| Acknowledgement -> terminal instance/participating node/responsible occupant/outcome policy | Workflow Execution |
| Letter -> original creator, predecessor/source, revisions | Letter |
| Letter/revision -> file association | Letter (Media owns physical file lifecycle) |
| User -> notification preferences | Notifications |
| Meaningful action -> actor/target/context | Audit; underlying business facts remain with original owner |

The instance relationship is conceptually zero-or-one from Letter and exactly one Letter per instance; logical design must enforce it without introducing duplicate ownership of status. The origin-node correction entitlement is a cross-domain access rule using workflow/Letter facts rather than a second task engine. Determine its exact representation during data design.

## 17. Cross-domain operations and consistency

The following are representative business operations to map into the logical model. They do not prescribe service classes or a transaction technology.

| Operation | Required cooperation and safeguards |
|---|---|
| Submit Letter | Validate active user, permissions, eligible draft and selected workflow membership; resolve current route/availability, capture revision, create the one instance and submission history; root auto-approval generates applicable outcome tasks. |
| Verify | Validate current actionable assignment, permission and revision; if meaningful changes, save through Letter; record decision against exact revision, advance assignment and preserve essential history together. |
| Finally approve | Same authorized combined edit/decision operation at root; end instance, preserve final revision and create configured outcome acknowledgement tasks. |
| Reject | Validate actionable assignment; ignore unsaved content, preserve current saved revision, record rejection/reason, end instance and create applicable acknowledgement tasks. |
| Acknowledge outcome | Validate current responsible eligible occupant and outstanding task; record completion and actor/time. Does not change Letter, route or outcome. |
| Create corrected Letter | Validate relevant reading/creation access; create independent prefilled draft linked to rejected predecessor, include eligible attachments only; no inherited approvals. |
| Replace or swap occupant | Validate all affected roles, accounts, capabilities and scope; transfer unfinished current/future reviews and pending acknowledgements; update occupancy and history together; preserve past actors. |
| Change organizational unit | Validate transfer permission, source/destination scope and employee eligibility; preserve workflow memberships unless explicitly changed. |
| Emergency account deactivation | Immediately enforce account security; retain dependencies and block only routes/instances still needing unavailable reviewer. |
| Safe leaf addition/retirement | Validate tree, affected scope, eligibility and dependency safety; preserve routes and history; cancel retired-node outstanding acknowledgements with reason. |
| Drain / pause / resume | Validate operation-specific authority/scope, preserve overlapping restrictions, keep drafts and terminal acknowledgements independent. |
| Structural transition | Enforce clean affected workflow, prevent submission race, activate validated new structural version, preserve history. |
| Emergency termination | Enforce Super User authority; terminate all unfinished instances of selected workflow, retain decisions/history, close workflow, record reason/impact. |
| Change role/grant/HR scope | Enforce delegation/scope and prevent privilege escalation or stranding active responsibilities; protect last active Super User. |
| Change acknowledgement policy | Super User-only; independent settings apply prospectively; preserve outstanding tasks. |

### Consistency principles

Essential business changes and their required accountability records succeed or fail together. Optional notification delivery failures do not undo successful business operations. Avoid partially applied handovers, swaps, submission or revision/decision combinations.

The backend must revalidate sensitive requests against current state and authorization at completion and prevent conflicting simultaneous operations. If a review completed before replacement, preserve the original decision. If replacement completed first, the former reviewer must no longer be able to decide. Pause/termination completed first must prevent subsequent affected decisions. The same principles apply to submission versus draining/structural activation, role/permission changes versus active responsibilities, acknowledgement versus handover/retirement, simultaneous swaps and stale content/decision requests.

Identify atomic business invariants before selecting database transactions, locking, retries or other mechanisms. No external notification delivery or UI check may substitute for authoritative consistency. Preserve the reference revision on decisions even if a later reviewer changes content. Do not let a failure in mandatory history create an unaudited successful business transition.

## 18. Reference lessons from DAD News Manager

The earlier discussions used DAD News Manager as inspiration for progressive reviewer editing, creation from different hierarchy levels, root self-approval, role/permission safeguards, rejection correction through a new linked document, responsibility handover, work queues, individual rejection acknowledgements, media separation and historical accountability.

Earlier reference documents were [business rules](https://github.com/Mithila001/dad-news-manager/blob/feature-a/backend/docs/business-rules.md) and [backend architecture](https://github.com/Mithila001/dad-news-manager/blob/feature-a/backend/docs/architecture.md). The original handover reports that business rules were inspected earlier. No fresh repository review was performed for this final consolidation.

Do not automatically import the reference application's role keys, organization structure, Laravel/React architecture, publication lifecycle, multilingual news model, technical patterns or other unrelated features. Only the new application's confirmed requirements are authoritative.

## 19. Current status, remaining design work and next-session instructions

### 19.1 Five finalization tasks completed

| Task | Result |
|---|---|
| 1. Domain architecture | Accepted grouping, authoritative relationship ownership, scope/permission split, one instance per Letter |
| 2. Authorization and visibility | Reading bases, historical reading, HR scope/delegation, inherited outcome access and audit separation |
| 3. Lifecycle and states | Letter lifecycle, equal memberships, structural versions, workflow modes/restrictions, acknowledgements, node retirement |
| 4. Cross-domain operations | Handover, swaps, review consistency, atomic business changes, authority checks and audit |
| 5. Final requirements validation | Workflow selection, safe leaf scope, acknowledgement settings and restricted-mode behavior, historical reading and correction, combined Verify/Approve, rejection discards unsaved edits |

The final rejection clarification resolves the last explicitly raised interaction rule. Broad business discovery is complete for the initial scope. Logical data design can begin. This does not mean a schema, stack, API, UI or deployment design has been completed. Narrow decisions may still arise when translating the agreed model into precise entities and constraints.

### 19.2 Suggested design sequence

```text
Final requirements + conceptual ownership  [complete]
              |
              v
Logical data model + ER diagrams           [next]
              |
              v
Technical architecture + stack decisions
              |
              +-- Backend/API/security/data design
              +-- Frontend UX/screens/interactions
              +-- Infrastructure/storage/operations
              |
              v
Phased implementation plan + acceptance criteria
              |
              v
Implementation and testing by coding agents
```

Start with a conceptual entity inventory, ownership, cardinalities and invariants, then a logical ERD. Consider domain-sized ERD views as well as an overview to keep it readable. Validate the data model against submission, verification with/without edits, rejection with ignored edits, correction, replacement, retirement, optional acknowledgement policy, historical visibility and structural transition. Keep the domain map separate from the ERD: a domain may own many entities; a cross-domain reference does not mean shared ownership.

After logical data design, select technical architecture and technology with the owner. Derive API, backend security, frontend interaction and infrastructure designs from the agreed business rules. Do not import Laravel/React/MySQL or any existing reference project's implementation without an explicit technology decision. Do not implement before the owner authorizes the implementation stage.

### 19.3 Intentionally deferred details

| Area | Remaining design work |
|---|---|
| Logical data model | Entity identities, cardinalities, constraints, authoritative lifecycle representation, node/version and resolved-route history, task/assignment history, correction access representation |
| Authorization | Precise permission catalogue, mandatory capabilities, privileged-account lifecycle, scope computation for shared workflows/vacancies and safe retirement, optional wider document-reading capability |
| Historical information | Minimum identity snapshots/configuration records, meaningful-change comparison, retention/privacy, provenance of ordinary copies |
| Workflow controls | Exact transition commands, concurrent pause authority representation, revocation behavior, emergency confirmation and reactivation interaction |
| Media | Formatting, formats and limits, staging/discarded edits, file validation, storage/serving, cleanup, malware scanning and retention |
| Notifications/work queues | Event/recipient matrix, preferences and delivery, tabs/filters/display, inherited task presentation |
| Technical implementation | Stack, modules, schema/migrations, transaction and concurrency mechanisms, authentication, APIs, frontend design, infrastructure, monitoring, testing |

Narrow checks explicitly retained in Sections 5, 9 and 10 should be addressed when needed in logical or technical design. Do not reopen settled policies merely because implementation details are not yet specified. Do not introduce general task engines, multi-tenancy, primary workflows, separate reviewer Save, repeated execution, arbitrary workflow scripting or permission override hierarchies by default.

### 19.4 Suggested instruction for the next chat

> Treat this final consolidated handover as the authoritative business and conceptual architecture baseline. The five main planning tasks and final Q1–Q38 decisions are complete, including Reject ignoring unsaved edits. Start logical data design and ER diagrams next. First propose the entity inventory, relationship ownership, cardinalities, state ownership and important integrity constraints; then produce readable domain-focused ERDs and an overview. Use concise plain English and diagrams. Validate the design against the confirmed workflows, access rules, handovers and historical requirements. Flag actual contradictions or consequential missing details, recommend the simplest suitable answer, and ask only essential questions (fewer than ten per round). Do not restart broad discovery, choose a technology stack, modify repositories or start coding until I explicitly authorize it.

---

**End of final consolidated handover.** The requirements in this version supersede earlier conflicting decisions. Deferred design details remain deferred, not implicitly approved technical requirements.
