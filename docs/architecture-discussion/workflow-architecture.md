# Workflow architecture — routing and execution

**Status:** Major architectural discussion. The latest user proposal is broader than the earlier approval-tree-plus-delivery recommendation. No graph model or execution algorithm is finalized.

## Current behavior (verified source)

- A workflow is a single-root tree. Each node has one parent (except root), a required role and one current occupant. A user can occupy one node per workflow, but can participate in multiple distinct workflows.
- Submission follows the author's node to the root. Non-root reviewers verify or reject; root approves or rejects. Root-origin submission may auto-approve. Final approval/rejection ends the instance; existing acknowledgements are for participating steps, not arbitrary recipients.
- Workflow identity, version, stable node, node occupancy and execution instance are distinct. Structural changes are restricted while unfinished work exists; staffing changes and outcomes are separately recorded.
- Current schema has one workflow instance per letter, and a correction creates a new draft/letter linked to the rejected source.

Sources: `workflow/WorkflowTree.java`, `workflow/WorkflowMembershipReader.java`, `orchestration/LetterLifecycle.java`, `workflow/execution/WorkflowExecution.java`, `db/migration/V1__baseline.sql`.

## Product intent

The application is a configurable approval and document-routing tool, not restricted to an organization's hierarchy. A workflow can represent a hierarchical approval chain, a linear route, or a mixture. The organization defines where the letter goes. A final approved letter may be routed to an employee who simply receives it; that employee's subsequent business work is outside application scope.

Example: Employee A submits paperwork -> Manager verifies -> Director approves -> Employee B receives approved letter. Employee B does not need approval/rejection authority.

Round 4 identity discussion clarifies a requirement: senior employees may receive and act on letters originating in multiple organizational units. Workflow participation and routing must support cross-unit assignments independently of ordinary unit membership and user-management scope. For example, a Director belonging to Executive may approve letters routed from Finance, ICT and Operations when assigned and authorized. This does not grant unrestricted cross-unit letter visibility, employee-management authority or a specific graph topology.

## Latest proposal: directed node connections

The user proposes a simple directed route: from one node, specify which node(s) may follow. A node with no outgoing connection can be an intentional end. Edges may select a destination according to the action/result (e.g. approved -> D; rejected -> C), or potentially route to more than one destination. The workflow determines route; user/role permissions determine the actions a person is capable of performing.

```mermaid
flowchart LR
    A[Node A] -->|Submit| B[Node B]
    B -->|Approve| D[Node D: Receive]
    B -->|Reject| C[Node C: Receive]
```

The user also raised conditional multi-destination paths and paths that may return to a prior node. These are ideas, not accepted requirements. A literal linked list models only one next node; a directed graph is the more accurate representation once branches exist.

### Separation of concerns to resolve

| Layer | Responsibility |
|---|---|
| Effective user permission | What action the user may perform anywhere, subject to context |
| Workflow node | What responsibilities/actions are permitted at this step |
| Workflow edge | Where a successful action or outcome routes next |
| Execution state | Current task, document revision, decisions and completion |
| Document content | The letter and immutable submitted/review revisions |

Recommended rule for discussion: authorized action = effective capability AND membership/assignment AND action allowed by current node AND valid instance state. A node does not grant a permission the occupant lacks; a role permission does not add a routing path or allow an action incompatible with the node. At design time, validate compatibility. At execution time, recheck before committing.

Illustrative configuration:

| Node | Permitted responsibility | Transition |
|---|---|---|
| A | Submit | B |
| B | Approve or reject | Approve -> D; reject -> C |
| C | Receive | End |
| D | Receive | End |

Prefer a fixed action vocabulary over arbitrary administrator-defined scripts or expressions. Use explicit transition keys rather than relying on role names. If no outgoing edge is an intentional end, define whether each available action terminates the route or whether a missing transition is an invalid configuration. Do not confuse completion of routing with final approval status. A rejected or approved decision may be followed by read-only delivery without changing that outcome.

## Branching options

Distinguish conditional routing (exactly one destination), fan-out for delivery (multiple independent recipients), and true parallel approvals (multiple active review tasks, with aggregation/join rules). The latest proposal mentions all as possibilities; their semantics are not finalized. Start with the smallest model that satisfies real organizational use cases.

Recommendation to discuss: one active decision task per instance, action-keyed transitions, terminal nodes and optional fan-out delivery. Defer arbitrary cycles, return/rework loops, conditional expressions, parallel approvals and joins until their required business behavior is explicit. If cycles are accepted, define bounds, repeated visits, history, stale tasks and termination semantics. Do not silently choose first-path or last-path behavior.

## Multiple users on a node

The owner proposes allowing more than one person to perform the same responsibility, with the first successful action determining the result. This may improve coverage for shared duties. It changes the current single-occupant schema and authorization checks.

```mermaid
flowchart LR
    T[One pending task] --> A[Eligible user A]
    T --> B[Eligible user B]
    A --> C{Atomic decision}
    B --> C
    C -->|First valid commit| N[Next task or terminal]
    C -->|Later request| X[Already resolved]
```

First valid committed transaction, not fastest button click or request arrival, is the recommended definition. Lock/compare-and-set the active task and expected revision, validate assignment and allowed action, create any revision and transition atomically. Only one decision can succeed, even when A approves and B rejects simultaneously. Stale requests must not overwrite the winner's content, create a second transition or duplicate notifications. Unsaved edits and staged attachments need explicit conflict/cleanup behavior. Existing audit recording captures the winning actor and decision as usual.

Open: does a node represent a pool with any-one completion, assigned owner, or all members required? Can the same user occupy multiple distinct nodes within a workflow? Can a recipient pool be satisfied by one recipient or must each receive individually? What happens when one occupant loses permission, leaves, or is disabled? These choices affect assignment schema and queue semantics.

## Workflow identity and versioning

Distinct names such as News Approval Process and Farmer Management Workflow denote independent workflow identities, not versions. Each has its own version history and a current published configuration. Changing B -> C to B -> D is a structural change and should produce a new version. Existing executions must not accidentally follow new edges.

Current engine restricts structural changes while unfinished approvals exist. The previous recommendation was to keep this until a clear need for concurrently executing versions arises. The owner describes versioning during the running application; it remains open whether publication is allowed while instances are active. Separate application running state from active workflow instances. Consider pinned immutable version references, drain/activate behavior and controlled staffing handover. Define whether delivery recipients follow the pinned version or current occupancy.

## Cross-topic decision: authorization changes and workflow integrity

Round 2 identity discussion (2026-11-30): ordinary permission/role changes must be validated against workflow configuration and unfinished work before being committed. Check not only tasks currently assigned, but also letters still en route to the affected responsibility. End-node position is not sufficient evidence that a change is safe. A middle node losing a required capability may invalidate the entire route. The owner prefers explicit backend domain rules and bounded configuration, not a general-purpose rule engine.

Round 3 confirms the governing conditions: preserve published workflow validity and the ability of unfinished executions to complete, regardless of whether a participant is at a middle or terminal node. Round 5 confirms single organizational membership with independent own-unit-default administrative scope. Administrative cross-unit scope must not itself grant workflow or letter access. Rounds 4–5 agree that reassignment to a different role resets individual role-related permission/restriction exceptions and extended administrative scope (own unit becomes the default). Intentional increases in role-default authority are not by themselves grounds for rejection. The previously agreed workflow-integrity checks still apply to ordinary changes, independently of the actor's authorization.

Proposed validation details: assess prospective effective capabilities, required node actions, occupancy coverage, published configurations and reachable responsibilities in unfinished executions. Coordinate authorization changes with workflow execution/staffing transactions. Reject invalid ordinary changes until valid handover/reconfiguration; emergency suspension and recovery remain open. Do not silently rewrite routes or remove required actions. Multiple-occupant coverage and version-specific validation depend on the execution model still to be agreed. See [identity and authorization](identity-and-authorization.md).

## Configuration integrity and exceptional operations

The owner confirms a project-wide rule: ordinary configuration changes must not damage, block or disrupt valid system flow, including unfinished workflow executions. Apply explicit, bounded backend business rules even for authorized administrators. Avoid unnecessary configuration complexity and do not second-guess valid authorized business decisions. See [permanent architecture principles](../ARCHITECTURE.md#configuration-and-operational-integrity-principles).

The owner also reiterates the earlier training/practice and controlled cleanup options. Discuss these separately from ordinary changes, alongside previously raised drain and emergency termination mechanisms. Their exact authority, lifecycle, effect on unfinished instances, data retention and recovery semantics are not approved by this note. Do not assume a cleanup operation can erase live history or silently rewrite an active route.

## Questions for the next dedicated discussion

1. Do we adopt a directed graph of typed/action-constrained nodes? Which actions are globally supported, and which node actions must be configured?
2. Should transitions be keyed by action (SUBMIT, VERIFY, APPROVE, REJECT, RECEIVE) or a separate explicit outcome? What exactly is a terminal node and how is final business outcome set?
3. Can rejection route to an information-only recipient? Is rejection reversible or terminal for approval? Can a nonfinal reviewer perform an APPROVE action?
4. Do we support one active decision, delivery fan-out, true parallel reviews, loops/return paths? If branching, what is the completion rule?
5. Are multiple occupants an any-one pool? What eligibility and replacement rules preserve pending work?
6. How do approval finality, passive delivery, explicit acknowledgement, document editing and historical reading relate?
7. What does a version change do to in-flight approvals and outstanding delivery tasks?

Resolve these before choosing tables, API endpoints or migrations. Existing workflow code can be retained where behavior is still appropriate, but the current tree-to-root algorithm cannot represent arbitrary transitions.
