# Workflow architecture — routing and execution

**Status:** Round 2 — directed acyclic graph, repeated account assignment to distinct nodes, and one required role per shared-responsibility node agreed. Configurable node/edge controls, action semantics, pool eligibility, branching and completion rules remain under discussion.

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

## Directed node connections — initial proposal and round 2 decisions

The user proposes a simple directed route: from one node, specify which node(s) may follow. A node with no outgoing connection can be an intentional end. Edges may select a destination according to the action/result (e.g. approved -> D; rejected -> C), or potentially route to more than one destination. The workflow determines route; user/role permissions determine the actions a person is capable of performing.

```mermaid
flowchart LR
    A[Node A] -->|Submit| B[Node B]
    B -->|Approve| D[Node D: Receive]
    B -->|Reject| C[Node C: Receive]
```

The user also raised conditional multi-destination paths. Round 2 selects a directed acyclic graph (DAG): no circular connections to existing nodes. A participant may be assigned to several distinct nodes, including a later node for return/delivery or a finite repeated review. Node identity is distinct from occupant identity. Larger explicit graphs are an accepted trade-off; the branching/dispatch model remains open.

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

Round 2 confirms that a shared node has one required role, even though its occupants may have different effective permissions because of individual overrides. The same account may occupy multiple distinct nodes within a workflow. The owner's shared-responsibility idea is an any-one pool, with the first successful action resolving a shared task; exact eligibility and action-coverage semantics remain open. Recipient-pool semantics (one recipient or each), assignment changes, loss of permission, disabling and handover remain open.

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

## Round 2 — topology, controls and shared responsibility (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-01 | Adopt a directed acyclic graph rather than a mandatory tree. No circular edges/repeated visits to the same node through a loop. |
| WA-02 | The same account may occupy multiple distinct nodes in one workflow, including a later node reached by forward routing. Nodes are responsibilities, not accounts. Accept a larger graph for explicitly bounded repeated steps. |
| WA-03 | Shared responsibility is supported within a single required role per node. Occupants may have different effective capabilities due to individual overrides. Individual action authorization must still use the actor's actual effective permissions. |
| WA-04 | The application is still early development. Destructive refactoring and replacing obsolete schema/development data are acceptable during the later approved implementation; do not retain legacy architecture solely for compatibility. This does not authorize application changes in discussion or weaken operational integrity for a deployed system. |

### Owner's routing/control proposal (not a finalized execution specification)

The graph establishes available destinations and the node/edge controls. The owner describes nodes as houses, edges as tunnels, and configurable gates/controllers as the controls for opening/selecting paths. A node may expose presets for what can happen or how many paths can be selected; an edge can be triggered by a fixed enum such as APPROVED or REJECTED. Independently, the account's effective capability determines whether the occupant can perform the business action that triggers routing. Neither an available edge nor account permission alone authorizes an action.

The owner wants generic, reusable rules rather than hard-coded complete workflow patterns. Distinguish (1) application-defined business action semantics, (2) node configuration of responsibilities/available routing actions, (3) configured edge trigger and destination selection, and (4) execution progress/outcome. Fixed, bounded behavior is compatible with configurable connections. Exact actions, presets, triggering/dispatch modes and whether more than one active review task is needed remain open.

The owner suggests an approval at an endpoint naturally finishes because no route remains, and observes that a terminal verification/submit action without a destination would be a configuration mistake. This raises an integrity boundary to clarify: an unusual but complete business configuration is the authorized operator's responsibility; structurally incomplete configurations that can strand work should be rejected under the previously agreed rules. Decide explicit termination versus implicit endpoints, valid terminal actions, business finality versus routing completion, and which actions may follow an outcome. Do not infer approval from a missing edge or assume the earlier recommendation on finality was accepted.

### Shared responsibility and effective-permission impact (proposal)

For a same-role pool, evaluate the prospective effective permissions and active eligibility of all affected occupants together (including role-level edits, individual overrides, role changes, staffing removal and disabling). A change affecting one occupant need not invalidate a responsibility when other eligible occupants can still complete it. Removing the last required coverage must be prevented under IA-10 and the agreed integrity principle. Validate all impacted published workflows and unfinished executions, including future reachable tasks, atomically with the configuration change.

Open: require every assigned occupant to have every required node action, or permit partial action eligibility so long as the pool collectively covers all required actions? Distinguish mandatory available decision alternatives (e.g. approve AND reject must remain available), required composite capabilities for one atomic action, and optional actions. Never combine different actors' permissions to authorize one actor's action. Decide whether an occupant with no actionable capability may remain assigned, and whether all configured actions must remain covered. The first valid committed decision and one shared pending task remain the recommended any-one semantics, not a parallel vote.

## Questions for the next dedicated discussion

1. DAG and repeated-account assignment are agreed. Clarify node presets and edge trigger/dispatch controls, and the supported fixed action vocabulary later.
2. Should transitions be keyed by action (SUBMIT, VERIFY, APPROVE, REJECT, RECEIVE) or a separate explicit outcome? What exactly is a terminal node and how is final business outcome set?
3. Can rejection route to an information-only recipient? Is rejection reversible or terminal for approval? Can a nonfinal reviewer perform an APPROVE action?
4. Do we support one active decision, delivery fan-out or true parallel reviews? If branching, what is the dispatch and completion rule? Cycles are excluded; use distinct forward nodes for bounded returns.
5. For a same-role any-one pool, settle per-occupant versus collective action coverage, eligibility, and replacement rules that preserve pending work.
6. How do approval finality, passive delivery, explicit acknowledgement, document editing and historical reading relate?
7. What does a version change do to in-flight approvals and outstanding delivery tasks?

Resolve these before choosing tables, API endpoints or migrations. Existing workflow code can be retained where behavior is still appropriate, but the current tree-to-root algorithm cannot represent arbitrary transitions.
