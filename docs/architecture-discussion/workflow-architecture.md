# Workflow architecture — routing and execution

**Status:** Round 12 — Letter lifecycle direction substantially agreed. Active correction, contextual editing, immediate finality with separate passive delivery, explicit END on every actionable path, neutral completion, mixed dispatch, immediate-parent lineage, authorized fresh resubmission, configurable historical visibility and stable delivery acknowledgement established. Next: versioning, staffing and operational lifecycle; then checkpoint catalogue and validation. See round 12 for unresolved notification, version and access details.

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

Earlier recommendation (not agreed): one active decision task per instance, action-keyed transitions and optional fan-out delivery. Round 2 excludes cycles; explicit forward nodes may represent bounded repeated work. Round 3 reiterates the owner's preference for reusable configurable checkpoints and connections, potentially carrying multiple result types or dispatching to multiple destinations. Distinguish alternative result matching from concurrent tasks. Conditional expressions, parallel approvals and joins need explicit semantics; do not silently choose first-path or last-path behavior.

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

Round 2 confirms that a shared node has one required role, even though its occupants may have different effective permissions because of individual overrides. The same account may occupy multiple distinct nodes within a workflow. The owner's shared-responsibility idea is an any-one pool, with the first successful action resolving a shared task. Round 3 confirms strict individual eligibility: each eligible occupant must independently possess the complete required capability set; do not combine permissions from different occupants. The exact required action set is defined by the future checkpoint/action model. Recipient-pool semantics (one recipient or each), assignment changes, loss of permission, disabling and handover remain open.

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

Round 3 resolves strict individual eligibility: a complete decision responsibility cannot be split between multiple occupants. Distinguish required decision alternatives (e.g. both approve and reject if required), composite capabilities, and optional capabilities when the node action model is defined. A permission change affecting some occupants may proceed if at least one fully eligible occupant remains and all other affected responsibilities and unfinished executions remain valid. Round 4 confirms that the application detects and highlights ineligible assignments; authorized managers decide whether to keep or remove them when the remaining eligible coverage preserves integrity. Do not silently auto-reassign. Ineligible occupants cannot act. Exact retained/unavailable assignment representation (especially a role mismatch after reassignment), responsibility for resolution and restoration remain open. First valid committed decision and one shared pending task remain the any-one model, not a parallel vote.

## Round 3 — checkpoint building blocks, individual eligibility and simulation (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-05 | A shared responsibility is independently executable by each eligible occupant. Require a complete individual capability set; never combine multiple occupants' partial permissions or require them to collaborate to resolve the one shared task. Same-role assignment (WA-03) remains required. Changes affecting one or more occupants may be accepted if complete eligible coverage remains and all other integrity checks pass. |
| WA-06 | Use explicit intentional END behavior, rather than treating a missing outgoing connection as successful completion. The owner accepts an END building block in the eventual visual designer. Round 5 confirms normal END completes its branch; overall execution completes after all activated required responsibilities are resolved. Exact representation, cancellation and exceptional global termination remain open. |

### Checkpoint and configurable-building-block direction

The owner refines the house/tunnel analogy: a node is a checkpoint that receives execution context, evaluates its configured behavior and determines what must happen next. The checkpoint is distinct from the user assigned to human work. Nodes should not be dumb locations, but neither should each node contain custom executable scripts or a hard-coded complete business workflow. A small set of predictable building blocks and bounded controls is the direction for discussion.

Proposed conceptual split: definition (node type, configuration, connections); runtime checkpoint/task state; human staffing and effective authorization; business actions/results; transition matching and dispatch; execution completion. Human checkpoints await an authorized actor; automatic checkpoints may evaluate or terminate without an occupant. The owner welcomes multiple node types and configurable controls. Exact node catalogue, parameters, trigger vocabulary, optional actions, and validation rules are open. A default configurable human checkpoint and an explicit END block are examples, not the finalized catalogue.

The owner reiterates that a connection or checkpoint may handle multiple request/result types, including approval and rejection, and that different outgoing connections may be configured. Do not infer from this that one atomic business decision may simultaneously approve and reject the same Letter. Round 4 confirms the owner's intent to permit configured multi-destination and independent branch behavior rather than hard-code one active decision route. Open: exact signal matching and selection modes, task activation semantics, how independent results relate to a single Letter outcome, revisions, joins and completion. No hard-coded organization-specific workflow patterns. Distinguish node-level results from overall Letter outcome. Round 9 confirms the final authorized review decision leading to END establishes the Letter outcome in the current decision-bearing path; see round 9 for remaining edge cases.

### Lightweight simulation / prospective configuration validation (owner proposal)

The owner proposes a lightweight simulation before saving a change that may affect workflow execution (e.g. a role permission or user override), and a simulation/validation tool for workflow designers. The objective is to identify a damaged or blocked route using generic predictable checkpoint behavior instead of one custom rule for every administrative scenario.

Recommended design to discuss: use one shared deterministic domain model for real execution and read-only prospective validation. Apply candidate changes to an in-memory/read-only configuration snapshot, compute prospective eligibility, validate graph structure and legal action/trigger combinations, and analyze all required reachable branches or execution states. Check published workflows and unfinished executions from their actual current state, including future responsibilities, not just fresh submissions. For a simple sequential DAG with finite action alternatives, graph traversal/reachability and per-node coverage checks may suffice; branching/join state or data-dependent guards can require additional bounded state analysis. One successful sample run or random simulation is insufficient to establish safety. Rules still define checkpoint behavior, eligibility, fixed business invariants and valid outcomes; simulation reuses them, not replaces them.

A preview must not create real Letters, tasks, revisions, notifications, business audits or attachment mutations. Return actionable diagnostics (affected workflow/version, checkpoint, missing capability, broken route and possibly affected unfinished executions). The designer's manual validation/preview may diagnose incomplete draft definitions; publication and ordinary operational mutations must enforce the agreed invariants server-side. Preview success is not a substitute for validation at commit time: validate against a consistent prospective state with the configuration/execution concurrency safeguards and separately check actor authority. Do not persist invalid changes or treat an unsupported/unexplored path as proven safe. Simulation UI and exact analysis scope/limits remain proposals; do not promise full proof of business correctness or actual staff behavior.

### Deferred visual workflow designer — backend-dependent handover

The owner explicitly wants to preserve the visual design intent for later: a canvas-based workflow builder with a palette of configurable checkpoint/node types, connection tools, per-node and per-edge controls, an explicit END tool, and workflow validation/simulation feedback. Larger graphs are acceptable; users construct processes from reusable blocks instead of selecting a fixed process template. An illustrative designer might expose checkpoint configuration, required role/eligible occupants, action/result triggers and destination-selection controls. Exact palette, interaction design and tool set are deferred until the backend contracts are finalized.

Backend requirements to consider: authoritative typed node/edge configuration, supported types and configuration metadata, versioned graph definitions, server validation with identifiable node/edge diagnostics, and a read-only simulation/preview contract that accepts unsaved candidate designs. Canvas position/layout metadata must not determine execution semantics. Keep UI editing state separate from published executable configuration. The frontend must not become a second workflow engine or an authorization authority. Backend implementation/verification first; frontend afterward. See [frontend refinements](frontend-refinements.md#deferred-visual-workflow-designer).

## Round 4 — signals, operator responsibility and unsaved simulation (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-07 | A checkpoint, its occupants, and the Letter/document content are distinct concepts. Checkpoints respond to configured controls/signals and manage their own execution behavior; they should not contain Letter-specific business logic or know the entire organization's process. The owner describes a button opening configured doors, analogous in routing aspect to a route table. Checkpoint types are supported in principle; exact catalogue deferred. |
| WA-08 | Detect and report assignments made ineligible by a candidate change. When a valid fully eligible pool remains and all other integrity checks pass, the authorized manager decides how to address the ineligible assignment; the system does not automatically remove or replace staff. No ineligible occupant may execute that responsibility. Reject a change that would break required coverage. Precise unavailable/retained assignment lifecycle remains open. |
| WA-09 | Provide workflow designers with on-demand simulation/validation of an unsaved design, so that they can repeatedly modify and validate without saving or publishing. This is distinct from mandatory authoritative validation when publishing or committing an operational change. |
| WA-10 | Prefer shared workflow domain rules for simulation and real execution rather than maintaining a duplicate independent engine. Simulation need not be a one-to-one execution replay. Round 5 delegates the technical choice to the assistant/implementation agent; shared deterministic rules with lightweight graph/state analysis selected as the engineering direction, exact algorithms and bounds to be refined after execution semantics. |
| WA-11 | Do not finalize the exact node types and action/control catalogue until the fundamental workflow behavior has been resolved. Preserve the building-block direction and backend-first delivery order. |

### Signal-based separation (conceptual design)

The owner emphasizes that occupants press conceptual buttons after making a decision; a configured checkpoint interprets the resulting signal to open one or more configured connections. Do not conflate account permissions, document content, node responsibilities and route matching. A checkpoint should work with a reference to execution context and typed signals rather than interpret Letter body text or perform identity administration.

Proposed design boundary: an authorized business operation produces a trusted typed result/signal (e.g. APPROVED); the workflow engine matches it against the checkpoint's supported controls and configured connections. A raw user-supplied signal must not bypass the required business action, eligibility, current task or revision checks. Application orchestration should coordinate business action, its signal, and resulting transition consistently. The signal is not itself a permission or proof of final business outcome. A signal may be checkpoint-local; the supported signal vocabulary, action-to-signal binding, typed data contract, valid checkpoint states and any automatic signals remain open. No need for a message broker or arbitrary scripts merely to represent a signal.

### Simulation, warnings and errors

The owner agrees that prospective validation should highlight assignment problems and preserve the manager's responsibility for correcting them. Proposed diagnostic distinction: warnings identify non-blocking ineligible assignments while errors indicate broken required coverage, impossible transitions or other invariant violations. Exact diagnostic severity/contract is open; runtime eligibility remains enforced independently. A role reassignment may leave a historical/unavailable assignment reference, but cannot count a different-role account as an eligible occupant of a same-role pool.

The owner explicitly requests a manual simulate-modify-simulate workflow before saving. Both manual preview and mandatory commit-time validation should use the same domain rules; no requirement to reproduce all runtime persistence, auditing, notifications or side effects. Recommended implementation direction: factor eligibility, checkpoint transitions and completion rules into deterministic evaluators; use lightweight graph checks where sufficient and bounded state exploration when the execution model requires it. A dry-run of core behavior is another possible reuse mechanism, not an approved implementation. A single happy-path trace is insufficient for an integrity decision; analyze required alternatives and affected unfinished work. A designer's preview of an unsaved graph is not publication and cannot substitute for consistent validation at commit time. Keep preview contracts read-only for business state.

### Configurable branch execution and outstanding outcome questions

The owner reiterates that independently configured checkpoints may produce different results, including approval and rejection, and regards configured routing as designer responsibility. This indicates a desired multi-branch execution model rather than an application that mandates a single decision route. Do not assume that different local decisions are inherently a conflict. Clarify the distinction between a checkpoint-local decision/result, the single canonical business status of a Letter (if required), and execution/branch completion. Example: parallel reviewers B and C return APPROVED and REJECTED respectively; both local results may be valid and route independently. The unresolved question is whether either changes the Letter's canonical status, or whether that status is established through a separate explicitly configured, authorized final decision. Do not allow two conflicting final writes or undefined last-writer-wins semantics.

Round 5 accepts branch-local END and overall completion after all activated required work is resolved. Round 9 agrees intermediate review decisions remain local and the final review decision leading to END establishes the Letter's business outcome for the current decision-bearing path. Alternative semantics (global termination, cancellation, optional tasks, no-outcome routing-only flows) require explicit rules. A designer need not use a particular aggregation block, but the supported execution semantics must define how simultaneous work, converging paths, conflicting content revisions and final outcomes behave. Simulations can validate configured semantics but cannot choose undefined business rules. Exact branch activation/selection, joins, editing and result finality remain open.

## Round 5 — business boundaries, branch identity and completion (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-12 | Business/application logic owns business-action authorization and validation and produces a trusted result signal. A checkpoint consumes expected signals and controls routing/execution; it must not duplicate Letter-specific approval, identity or revision rules. Workflow integrity checks (active activation, accepted signal, one-time completion, valid transition) remain in the workflow domain. Coordinate the business operation and transition consistently. |
| WA-13 | Support intentionally branching into independent Letters with separate identities and execution instances, initially derived from the same content. Round 6 proposes one continuing Letter and derived Letters for all additional selected destinations, rather than exposing two competing multi-destination execution models. See round 6 for the active proposal; primary-path selection, read-only delivery boundary and exact lineage/revision semantics remain open. |
| WA-14 | Normal END resolves the branch that reaches it. Overall execution/group completion waits until all activated required responsibilities are resolved. A user completing their own responsibility need not wait for or understand unrelated branches. Define cancellation/supersession and exceptional global termination separately. |
| WA-15 | Ordinary users primarily work with their Letters, content, meaningful business status and available responsibilities. Workflow topology and detailed execution internals are primarily a designer/manager concern; exact authorized inspection access is deferred to workspace and final capability review. Distinct forked Letters need distinguishable identity and an indication of shared origin where authorized. |

### Selected engineering direction — simulation (delegated decision)

The owner explicitly delegates the technical choice to the assistant and coding agent, prioritizing maintainability, future development and simplicity. Select shared deterministic domain rules with lightweight prospective graph analysis and, when necessary, bounded execution-state exploration. Use the same eligibility, signal matching, transition, activation and completion rules as runtime. Runtime persists real state and side effects; simulation evaluates candidate state and returns diagnostics. Do not maintain a second independent engine, run a full application clone, or introduce separate infrastructure solely for simulation. Use a reusable dry-run/state-transition evaluator only where analysis needs it; not every simulation needs to reproduce runtime I/O. No implementation is authorized here. Exact algorithms, complexity bounds, supported states and result contract must be determined after fork/convergence and outcome semantics. Never report incomplete or unsupported analysis as a proof of safety. Preserve read-only unsaved preview and authoritative transactional validation.

### Competing arrivals versus independent Letter copies

The owner raises a concrete convergence example: parallel reviewers B and C send the same Letter to the same next checkpoint; B approves and C rejects. The owner proposes first arrival winning, the later competing request receiving an error, and simulation reporting a warning about possible contention. Interpret this as a proposal for the same logical activation, not a global lock on a configured checkpoint and not a guarantee of FIFO request ordering. Recommended technical rule: first valid committed transaction wins when two requests compete for the same exclusive activation or business transition. Validate and resolve atomically; do not commit a losing decision/revision and then report failure as though nothing happened. Repeated delivery of the same command should be idempotent or produce a clear already-resolved response. Explicitly resolve or supersede any losing required branch if a first-wins convergence policy is supported, so execution cannot remain stranded. A warning can identify timing-dependent convergence; undefined completion/ownership is an error. Exact convergence policy remains open.

The owner also proposes that separate destinations may intentionally receive independent Letters, with identical starting content but distinct Letter and execution identities. This can avoid conflicting canonical outcomes when reviewers act on different copies. Recommended conceptual distinction: delivery/routing of the same Letter reference is not the same as an explicit fork creating independent Letters. Distinct copies can reach the same configured checkpoint independently; they do not contend solely because node identity matches. Do not implicitly merge separate Letters, overwrite one with another, or deduplicate by node ID. Preserve common origin/lineage and distinguish each copy's content/revisions, business outcome, audit, authorized visibility and execution. Exact fork identity and parent/group relationship, ordinary same-Letter branching versus copy dispatch, and convergence/join behavior remain open. Round 6 supersedes the two-mode recommendation with the owner's preferred one-continuing-Letter plus derived-Letters proposal. Do not automatically merge distinct Letter identities at convergence. Exact dispatch and read-only delivery boundary remain open.

### Letter outcome versus workflow progress (still open)

The owner clarified user-facing presentation: ordinary users need the Letter's own business status, content and responsibilities, rather than the graph's global execution state. This does not settle the underlying status semantics. For one Letter identity, two local decision results can coexist in history, but contradictory writes to one canonical final outcome need defined business rules. Independent Letter identities can have independent outcomes. Round 9 resolves the basic rule for the current decision-bearing path: intermediate decisions remain in history, while the final authorized decision at the review checkpoint leading to END determines the canonical Letter outcome. No separate final human task is required. Exact finality semantics for other route shapes and later delivery remain open. Separate Letter status, task completion and execution/group progress. A normal END does not implicitly approve a Letter. Clarify whether a routing-only Letter may finish without an approval outcome, approval/rejection finality, revision conflicts and recipient visibility. Do not infer approval of the proposal solely from agreement about the UI.

### Deferred frontend/workspace handover

Display distinct Letter IDs and meaningful status for each independent copy; indicate that a copy originates from a split, using textual labels or other clear visual treatment rather than relying solely on color. Avoid exposing related Letters without authorized resource access. The future designer canvas should show potential contention or ambiguous convergence in simulation, as warnings where execution remains well-defined and errors where integrity is not guaranteed. Ordinary work queues should focus on individual responsibilities and Letter content/status; do not make users interpret checkpoint graphs to complete ordinary work. Full topology and detailed execution inspection are subject to later authorization review. See [workflow workspace](workflow-workspace.md) and [frontend refinements](frontend-refinements.md#deferred-visual-workflow-designer).

## Round 6 — continuing Letter and derived Letter lineage (2026-11-30)

### Owner's preferred branching model (proposal; refine before implementation)

The owner questions the earlier proposal to expose shared mutable Letter routing and independent forking as two configurable behaviors. If the same Letter is sent to multiple actionable checkpoints, those occupants might independently edit it, and visualizing the original's position is ambiguous. The owner instead proposes that when one Letter is routed to multiple destinations, exactly one selected destination receives the existing Letter and each remaining selected destination receives an independent derived Letter referencing its origin. The existing Letter advances; it is not left waiting at the split. For one destination, no derived Letter is needed; for N selected destinations, create N-1 derived Letters. Each Letter can then follow its own active path, including further splits. This is the active proposal, replacing the earlier two-mode recommendation; do not treat every exact policy as approved yet.

A derived Letter is a separate Letter identity and independently executable work item, not merely a second mutable pointer to the same current document. Distinguish Letter identity, immutable Letter revision, workflow execution/activation, and lineage. Recommended conceptual lineage: root-original Letter reference, immediate parent Letter reference and immutable source revision reference at the moment of derivation. Nested forks retain the root and refer to their immediate source. No separate Letter-family entity is required unless execution/group tracking actually requires it. New Letter identity, initial content snapshot/reference, destination activation, lineage and the source Letter's continuation must be coordinated atomically and retry-safely. Avoid physically duplicating immutable file bytes/content unnecessarily; independent edit histories must not mutate shared historical revisions or attachment associations. Exact data representation is deferred.

### Independent convergence

The owner explicitly describes multiple related Letters arriving at the same configured checkpoint, possibly including the root original, possibly only derived Letters, including descendants of earlier derivations. The checkpoint must be capable of processing these as distinct arrivals, without expecting the original Letter to be present. It should not wait for an entire lineage family, deduplicate by root/parent ID, automatically merge revisions, or arbitrate between distinct Letters merely because they reach the same configured node. Each arrival retains its own Letter identity, execution/task and business status. Multiple unrelated Letters also naturally share the same configured checkpoint.

Under the proposed one-active-path-per-Letter model, ordinary branching and convergence of distinct Letters do not create the same-Letter race discussed in round 5. Retain atomic first-valid-commit protection for competing occupants/requests acting on the same actual task, stale revisions and duplicate commands. First-arrival convergence for same-Letter parallel branches is not needed under this proposal unless another explicitly supported behavior introduces shared activations. Do not add a join/merge engine solely because a graph has multiple incoming edges.

### Operator responsibility and validation

The owner accepts that branching can create many related Letters and that this may be inappropriate for some organizations. Workflow designers are responsible for deciding whether this is a sensible business arrangement. The application must keep identity, state and execution consistent, warn about potentially confusing or excessive branching, and reject actual invariant violations rather than prevent a valid design solely because it is complex. Recommended diagnostic direction: show possible Letter multiplication, downstream arrival counts/ranges where determinable, repeated responsibilities and lineage visibility implications. Use the agreed shared-rule simulation; avoid enumerating enormous path combinations unnecessarily and never report incomplete analysis as a safety proof. Exact graph/fork limits and diagnostic contracts remain open.

### Remaining decisions

- Resolved in round 7: the workflow designer configures the continuing destination. The occupant does not choose or modify the primary route; business actions produce signals and the checkpoint resolves the configured routing. Validate that the primary destination is applicable to the dispatch; exact per-signal configuration contract remains open.
- Resolved in round 8: passive delivery grants read-only access through a reference, not an independently editable Letter. The designer selects fixed-revision (snapshot) or live-current-revision reference. Normal passive delivery does not wait for recipient acknowledgements. Exact access/retention and terminal representation remain open. Do not reintroduce shared mutable parallel routing by accident.
- Confirm independent edit/revision lifecycle after a split, source revision provenance, whether business status is inherited or reset, who is considered author/creator of a derived Letter, visibility and resubmission. Do not let a parent edit automatically change a child. Normal END remains branch-local; decide how to track the completion of all descendants/activated required work consistently with WA-14. Exact group/instance identifiers are deferred.
- Confirm that ordinary convergence processes each Letter independently; merging/reconciliation or waiting for related arrivals is not assumed or required. No automatic merge of independent documents.

## Round 7 — designer-owned routing and passive delivery (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-16 | The authorized workflow designer configures which applicable connection retains the existing Letter when actionable routing splits. An ordinary occupant does not choose the continuing destination or design/alter the route during execution. The occupant performs business work and its resulting signal is interpreted by the configured checkpoint. This confirms option A and refines the continuing/derived Letter model; exact per-signal dispatch configuration is deferred. |
| WA-17 | Establish reasonable technical resource limits to prevent excessive branching and Letter multiplication. A structurally valid workflow is not invalid merely because the designer chose a complex process, but system-protecting hard limits must be enforced. Exact thresholds and enforcement details are deferred to the engineering plan. |
| WA-18 | Support a passive/read-only delivery checkpoint within the configurable graph. It can deliver information to multiple assigned recipients; all occupants of one checkpoint share one required role. To target two different roles, use separate checkpoints. A recipient's general edit/approval permission does not grant those actions within this read-only responsibility. The owner favors an explicit configured passive checkpoint responsibility; exact representation and complete node catalogue remain deferred. |
| WA-19 | The checkpoint's responsibility information (the owner's information-board analogy) is distinct from its occupants' permissions and the Letter's content. An authorized occupant can understand the work available in that context without seeing or controlling the entire workflow. Preserve business-domain authorization and contextual action enforcement; do not grant access merely because a checkpoint exposes a responsibility. |

### Continuing and derived Letter routing

The owner's original-and-derived Letter model remains the preferred design for multiple actionable routes: the configured continuing destination retains the incoming Letter, and additional actionable destinations receive independent derived Letters. The designer, not the acting occupant, selects the continuing destination in configuration. Validate the applicable primary route for each supported dispatch/signal scenario. Do not choose a route by arbitrary persistence ordering, fastest arrival or an ad hoc occupant-selected path. The precise selection/matching and terminal configuration contracts are deferred.

### Passive delivery versus shared actionable responsibility

Example: checkpoint 5 routes a Letter to checkpoint 6 for further work and to a passive delivery checkpoint occupied by ten same-role employees. If the audience spans two roles, use two passive checkpoints. Unlike a shared review task that one independently eligible occupant resolves, delivery is intended to make information available to the configured recipient audience, not have one recipient act on behalf of all. Distinguish receipt/access from an optional or required acknowledgement. Exact recipient snapshot, eligibility/coverage under permission or staffing changes and access lifetime remain open. Round 8 agrees that ordinary passive delivery does not wait for acknowledgement; a separate explicitly blocking acknowledgement responsibility remains a possible future/configurable behavior, not a mandatory delivery policy. One eligible recipient is not automatically evidence that a required audience has all received the Letter.

Round 8 confirms the designer may configure either a fixed immutable-revision reference or a live reference to the same Letter identity. Create authorized per-recipient delivery/access records rather than independently editable Letters. The earlier fixed-only recommendation is superseded. Multiple informational destinations do not multiply actionable Letter identities. An actionable split still uses one continuing Letter plus derived Letters for additional actionable paths. A passive checkpoint may expose its responsibility metadata, but it must not bypass the business domain's resource-level authorization. General permissions remain unchanged; effective actions depend on contextual responsibility and resource/task state. Do not determine read-only behavior solely by the absence of outgoing edges. Round 8 agrees ordinary passive delivery does not wait for acknowledgement. Recommended: resolve delivery after durable creation of required access/delivery records; represent terminal behavior explicitly in the execution contract, whether built into a terminal delivery type or via an END transition. Exact visual END requirement and explicit blocking acknowledgement responsibilities remain open. Do not assume users actually read a document simply because access was granted.

### Resource limits and simulation

The owner confirms the need to avoid extreme branching. Recommended engineering direction: compute bounded/saturating worst-case actionable Letter multiplication and delivery workload where feasible using the DAG and shared deterministic rules; cap analysis effort, distinguish warnings from hard-limit violations, and enforce publication and runtime limits consistently. Consider limits on graph size, fan-out, derived Letters/activated responsibilities per originating submission, and delivery recipient volume. Atomic dispatch should not partially create a set of derived Letters or silently drop required destinations when a limit is reached. Exact limits, administrative configuration boundaries and failure/recovery behavior are deferred. Do not introduce arbitrary numeric thresholds in the discussion notes.

## Round 8 — delivery references, personal acknowledgement and future payload boundary (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-20 | The workflow designer configures passive delivery to use either a fixed snapshot of the Letter as delivered or a live reference to that same Letter. Both are read-only contextual access, not a new independently editable Letter identity. Preserve the exact originally delivered content through revision history. Names SNAPSHOT and LIVE are illustrative, not a finalized enum or API contract. |
| WA-21 | Normal passive delivery is non-blocking with respect to recipient acknowledgement. The system records successful delivery/access creation; individual recipients may acknowledge or clear their personal queue item independently, without the branch waiting for all recipients to act. Explicitly required acknowledgement may be a separate configured responsibility later; not an absolute requirement of ordinary passive delivery. This does not decide every other acknowledgement policy. |

### Reference and revision model (recommended implementation direction)

For current Letters, distinguish the stable Letter identity from immutable committed content revisions. A fixed delivery stores a reference to the exact immutable revision delivered; there is no need to create a separate physical snapshot per recipient or independently editable Letter. A live delivery references the same specific Letter identity and resolves its latest authorized committed/published revision (not another branch's Letter, parent/root, or uncommitted edits). Record the revision at delivery time for both modes. Preserve historic content and associated immutable attachment references for as long as required by delivery provenance and retention rules. Do not delete content that must remain readable for an existing snapshot or retained history.

Recommended for current modest Letter/PDF/image domain: store immutable full logical content revisions at committed business-operation boundaries, reuse immutable attachment blobs where appropriate, and retain history rather than overwriting historical state. No revision for every keystroke; delta storage, external object versions and large or differently structured payload histories are future concerns, not current requirements. The owner expects previous Letter content to be preserved and asks about its accessibility; exact authorization, retention, status-at-delivery versus current status and which historical revisions recipients can see remain open. Live delivery is an intentional continuing visibility grant, not blanket authorization to the entire Letter family or revision history; check current resource/account authorization on access. Warn designers about future committed content becoming visible to a live audience. Distinguish original delivered revision and currently displayed revision in UI/audit. Do not silently change snapshot semantics or silently substitute an unavailable historical revision.

### Delivery completion and explicit termination

A passive checkpoint is analogous to sending a notification: successful delivery is making the intended information available, not proving every recipient read it. The owner wants personal acknowledgement to remove the recipient's outstanding queue item, independently of workflow progress. Recommended: resolve the delivery activation after required per-recipient access/delivery records are durably created; optional notification transport and reading/acknowledgement are separate. Mere activation before access creation is not success; failures must be detectable and retry-safe. Acknowledgement must not silently change the Letter's outcome, reopen an ended execution, revoke read access or claim a person read content they did not confirm. Exact queue/history behavior and whether new live revisions create new unread indicators remain open. Explicit blocking acknowledgements, if required by a business process, must be configured separately and have defined completion rules; do not presume all deliveries require them.

The owner questions whether every path needs a separate END node. Prior WA-06 and WA-14 remain: intentional terminal behavior must be explicit and branch-local, and all activated required responsibilities must resolve for overall completion. Proposed distinction: a node type/configuration explicitly declared terminal (e.g. passive delivery) can complete upon successful behavior without requiring a separate canvas END node, while a nonterminal action must have a valid configured continuation or explicit termination. A missing required connection must never silently complete a route. Whether to use a separate visual END block or built-in terminal behavior for particular node types is deferred to the final checkpoint catalogue discussion. Not every intermediate checkpoint needs an END connection.

### Future payload terminology and scope

The owner suggests the more general term payload for what passes through checkpoints because future organizations may need work items other than Letters, with different content/history characteristics. Record this as a future extensibility consideration, not a current requirement to rename the Letter entity, implement arbitrary document types, build a generic payload database or adopt a generic event-sourcing system. Keep the workflow core concerned with stable work-item/execution references, trusted signals and configured routing, not Letter body/attachment persistence or storage-specific revision rules. The current Letter domain owns content, revisions, access and business outcome; application orchestration integrates these with workflow transitions and delivery reference creation. Future payload types may define their own version/snapshot capability and retention strategy; only offer fixed delivery where a reproducible version can be guaranteed. Exact interfaces are implementation decisions once business requirements are settled.

### Deferred frontend/workspace handover

The designer selects fixed snapshot or live delivery and sees the difference in the checkpoint configuration/validation preview. Ordinary recipients see read-only content with a clear fixed-revision or live indicator, delivered revision/time and currently displayed revision when relevant, subject to authorization. A personal acknowledgement/clear action removes outstanding work independently of the overall execution, with historical access behavior to be finalized. Do not show a pending workflow merely because some recipients have not personally acknowledged passive delivery. See [workflow workspace](workflow-workspace.md) and [frontend refinements](frontend-refinements.md#deferred-visual-workflow-designer).

## Round 9 — final decision at the end of a review path (2026-11-30)

### Agreed decision

| ID | Decision |
|---|---|
| WA-22 | In the current decision-bearing Letter workflow, the review checkpoint whose decision leads to the explicit END is the final decision point for that Letter. Earlier positive/negative review decisions are local historical decisions, not automatically the canonical outcome. In the owner's example, reviewer A approves, reviewer B rejects, and B routes to END: the final Letter result is REJECTED. The final occupant sees the relevant final responsibility and result; normal users need not inspect the entire execution graph. |

### Business outcome versus termination

The agreed rule uses the configured route to identify the final review responsibility; the authorized business operation produces and records the decision, and the checkpoint consumes the signal and advances execution. END itself must not infer APPROVED from its existence or perform Letter-specific authorization or content mutation. The application orchestration/business domain determines and records final outcome consistently with the authorized decision and resolved configured transition, preserving prior review history. Each independent derived Letter has its own outcome; ending one does not finalize sibling Letters or cancel their required work. Normal branch-local completion and overall required-work completion (WA-14) remain distinct from Letter outcome. Passive/read-only delivery completion alone is not a new review decision and must not overwrite the existing outcome.

Open cases to clarify before implementing: a final decision routed through passive delivery before END; a decision that both ends one branch and starts another actionable route; a route with no authorized approval/rejection decision; nonfinal rejection and later correction/review; status inheritance on derivation; active editing and resubmission authority/destination. Round 10 confirms finalized Letters are not reopened or overwritten: corrections/resubmissions create a new Letter. Do not assume an arbitrary last node (including a future automatic node) is a reviewer, or infer a business outcome from a missing route, delivery acknowledgement or transport success. Recommended extension direction (not yet agreed): explicitly identify the final business decision in configuration when non-decision post-processing follows it, without requiring a separate human finalization task. Ensure no ambiguous or contradictory final writes to one Letter identity.

### Future automation checkpoints (out of current scope)

The owner mentions possible future email-sending, printing and other integration checkpoints as examples of how the same workflow foundation could be extended. Preserve the conceptual boundary: a checkpoint type has bounded predictable behavior, consumes execution context/signals and produces a result; domain-specific operations and external integrations remain separate. Do not implement these examples, generic scripting, a plugin marketplace, message broker or broad integration framework in the current version. Later external side effects may need explicit success/failure, retry/idempotency and completion rules, but do not change current Letter requirements or adopt infrastructure solely for hypothetical features. Defer exact node/action/control catalogue until the fundamental workflow and Letter lifecycle are settled.

## Round 10 — immutable finalized Letters and resubmission (2026-11-30)

### Agreed decision

| ID | Decision |
|---|---|
| WA-23 | Retain finalized Letters without modifying their finalized content, historical decisions or final business outcome. A correction/resubmission creates a new Letter identity and new execution, rather than reopening or resetting the finalized Letter. Retain a reference to the previous Letter for provenance. |

Resubmission and workflow-derived Letter creation are different operations. Recommended model: record the relationship kind and exact source revision, where appropriate, rather than confuse a corrected new submission with a child generated during an active split. The new submission must undergo its own authorized submission/decision lifecycle and does not inherit a previous finalized outcome as its own. A live delivery referring to the old Letter must not automatically follow the new Letter. Source relationships do not themselves grant access. The current existing copy-as-new behavior may be retained where compatible with the new architecture. Exact relationship representation, who can initiate resubmission, target workflow/version, draft creation timing, attachment copying/reference rules, and authorized historical access remain open. No code or migration changes are authorized during discussion.

### Active Letter editing (resolved in round 11)

Round 11 confirms creator-only server-side drafts and a single reviewer save-and-submit business action. An authorized occupant may edit only an active, editable responsibility where the business operation permits it. Local editing/staging must not change the committed Letter or live delivery until a successful committed operation. Commit edited content, immutable revision where changed, decision and workflow transition consistently; use expected revision/task state and first valid commit for shared responsibilities. An unsuccessful/stale submission must not alter content or routing. Which actions allow editing (including rejection), and whether a designer can configure a read-only decision task, remain open for the minimal action catalogue.

## Round 11 — creator drafts and atomic review submission (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-24 | Only the Letter creator may save a server-side draft before initial submission (including a new correction/resubmission draft where authorized). Reviewers of an active submitted Letter may edit if authorized, but cannot save a server-side review draft or commit content separately from their decision. Save and submit is one operation. |
| WA-25 | Multiple eligible occupants may independently open and edit the same active responsibility. The first valid committed submission wins; later/stale submissions are rejected with a clear already-completed/conflict response. Do not overwrite the winner's content, create duplicate revisions or dispatch again. Do not require collaborative editing, checkout or managerial coordination by the application. |

Optional frontend-local recovery of unsaved reviewer input is acceptable to consider, not a backend draft requirement. Reviewers may coordinate their work independently. If local recovery is implemented, scope it to the authenticated account, Letter/task and expected revision, prevent unauthorized reuse, and clear stale or confidential data appropriately; exact browser persistence policy is deferred. Backend authorization, expected revision and task-state validation, revision/decision/transition atomicity, idempotent retries and staged attachment cleanup are implementation safeguards. The agreed first valid committed action is not a promise of FIFO based on request arrival or button-click time.

### Consolidated remaining discussion plan (proposed, not implementation authorization)

The owner asks how much remains after many rounds. Do not reopen foundational choices (DAG, signal boundary, same-role pools, strict individual eligibility, designer-controlled continuing route, derived Letter direction, fixed/live delivery, non-blocking personal acknowledgement, explicit termination, final review outcome, immutable final Letters and atomic reviewer submission). Group remaining product decisions into a small number of focused discussions:

1. **Letter lifecycle closure:** resolve nonfinal rejection/correction, final decision followed by delivery, no-decision and mixed terminal/actionable paths, derived status inheritance and lineage/group completion; resubmission authority and destination, recipient/historical visibility and live/snapshot status. Recommend simple bounded defaults and defer hypothetical integrations/mandatory acknowledgement unless needed. Exact schemas, enums, storage layout and revision algorithms are engineering decisions after the business rules.
2. **Workflow operational lifecycle:** decide publication of new versions with unfinished work (pinned definitions versus drain first), draft/publish/pause/retire, staffing changes and eligibility/recipient coverage, handover and exceptional termination/recovery. This is the largest unresolved business topic because it affects live operational integrity and identity/account changes. Keep training/cleanup separate; don't silently migrate in-flight routes.
3. **Final minimal checkpoint/control catalogue and validation:** consolidate the actual supported actions, signals, typed checkpoint behavior, dispatch/primary routing and terminal representation; decide any remaining business-visible controls; select simple maintainable implementation defaults. Derive required simulation diagnostics, bounded validation and verification cases from those rules. Email/printing, arbitrary payload types, parallel mutable Letter branches/joins and generic scripting are not current implementation requirements.

After these topics, mark workflow conceptual design ready for consolidation; proceed to workspace/queue, reasons/runtime metadata, profiles and setup/governance, then mandatory capability/authorization review (IA-16), API/data/migration/test plan and backend implementation. Do not conflate conceptual completion with implementation readiness. Review the proposed defaults with the owner only when they change observable business behavior or authority; avoid asking the owner to choose technical algorithms, schema names or framework internals. No precise round count is guaranteed; combine related decisions and use in-section questions without repeating them.

## Round 12 — Letter lifecycle closure (2026-11-30)

### Agreed decisions

| ID | Decision |
|---|---|
| WA-26 | A nonfinal rejection may route the existing active Letter to a distinct forward correction/review checkpoint, retaining its identity and committed revision history. It is not a creator draft, a loop or a new submission. Copying/resubmitting a finalized Letter is a separate new Letter and fresh execution; automatic active derivation is a third operation. |
| WA-27 | Content editing during active human work requires both an editable checkpoint responsibility and the actor's effective capability. A reviewer may commit authorized content edits together with the decision (including rejection); a read-only decision responsibility must not accept edits. Retain checkpoint/occupant/Letter-domain separation (WA-07/12); the checkpoint declares responsibility and consumes trusted signals, not Letter mutation or permission internals. Exact supported actions are deferred to the catalogue. |
| WA-28 | A final authorized decision establishes the immutable Letter outcome immediately, even if passive delivery is outstanding. The owner's preferred graph attaches explicit END and passive delivery as separate destinations of the final decision signal. Every actionable Letter path must explicitly terminate at END, including each derived Letter's path. Passive delivery is a bounded, self-completing non-actionable responsibility; it need not connect to a separate END solely to finish delivery. Validate missing terminal paths. Letter finality does not mean all required execution work or personal acknowledgement is complete. |
| WA-29 | Allow neutral completion without an approval/rejection outcome. Never invent an approval when no authorized final decision exists. |
| WA-30 | Allow mixed terminal/actionable dispatch: the designer may designate END as the destination retaining the existing Letter identity while additional actionable destinations receive distinct derived Letters. The original can finalize while derived Letters remain active; each requires explicit END. No mutable same-Letter parallel action or automatic merge. |
| WA-31 | Preserve immediate parent references for derived Letters; do not duplicate complete ancestor history or require every child to store a separate root Letter reference. Resolve ancestry when needed. |
| WA-32 | Allow an authorized user with source access and explicit copy/resubmission capability to create a new correction/resubmission Letter; do not limit this to the original creator or administrators. A resubmission uses a fresh submission and execution, never a loop or reopening of the old execution. |
| WA-33 | Historical participant visibility is configurable using a small bounded policy set, with live authorization and contextual access checks. The owner selects configurable historical visibility rather than universally limited or universally full reviewer history. Exact policy contract and exceptional revocation/access handling remain for workspace and authorization review. |
| WA-34 | A new committed revision of a live-delivered Letter does not reopen or create another personal acknowledgement task. Acknowledgement resolves that delivery item, not continuing read access. An intentional new delivery can create new work. |

### Selected engineering direction and interpretation

- Distinguish relationship kinds for an active fork versus a fresh correction/resubmission. Record immediate source Letter and immutable source revision, with audit of the triggering action/actor. Derived Letters start with independent content history and no inherited final business outcome; a parent edit never modifies a child. Preserve human authorship/provenance, distinguish system-generated derivation from a human-created draft, and resolve the originating human submitter through fork ancestry as needed rather than copying all ancestor IDs. A new resubmission has its own creator and origin; provenance does not grant authority or implicit access. These are recommended implementation interpretations of WA-13/23/26/31/32, not finalized table or enum definitions.
- Track originating submission/group completion independently of ancestry and business outcomes; all activated required Letter paths and deliveries must resolve. A group identifier or equivalent bounded tracking mechanism is an engineering choice, not a second approval outcome. Do not join or aggregate sibling decisions. A resubmission belongs to a fresh execution group.
- Use fixed logical revision history at committed business-operation boundaries, immutable attachment associations and reusable immutable blobs where appropriate. Do not create unnecessary revisions when content is unchanged. Maintain transaction safety, retry safety, stale-task/revision checks and historical access authorization. Never-submitted creator drafts may be deleted with safe cleanup; submitted history is not ordinarily destructively deleted. These implementation directions are subject to the final security/retention review.
- Recommended historical policy choices: limited reviewer history (the revisions received and committed in their own responsibility, plus authorized outcome metadata) or full committed history of that particular Letter. Neither policy grants access to the whole workflow or related Letter family. The creator's access and recipient-specific fixed/live access remain contextual. Fixed delivery preserves revision and status at delivery; live delivery shows the latest authorized committed revision and current status while retaining original metadata. No automatic access inheritance.
- A final decision can fan out directly to END and passive delivery. Determine final outcome in the Letter domain from the authorized action and resolved terminal destination; END itself never manufactures an approval. Neutral completion applies when there is no final authorized approve/reject outcome. Required side work remains recorded until durably resolved.

### Workflow-aware notification / outcome delivery — owner proposal and recommended direction

The owner proposes a workflow-aware notification checkpoint capable of notifying the original creator, actual participants, specific selected users or selected workflow roles on rejection or other configured signals, optionally creating personal acknowledgement work. This is a bounded context-based recipient selection mechanism, not a return to the original creator's actionable node and not a loop. Recommended: reuse passive delivery/notification behavior and evaluate recipient selectors in the relevant execution context; deduplicate recipients and check current eligibility/access. Dynamic notification audiences are not the same thing as a staffed shared human review pool. Exact supported selectors, meaning of participant/origin for derived Letters, audience eligibility, no-eligible-recipient behavior, read-only grant versus notification-only behavior, acknowledgement options and whether this is a dedicated palette block or a delivery preset remain open for rounds 13–14. A notification by itself must not grant unauthorized content access.

### Versioning and resubmission — open operational decision

The owner wants a current active version per workflow and suggests either warning about lost old-version rejection notifications or supporting a transfer checkpoint between versions; the owner explicitly prefers avoiding unnecessary complexity. Recommended alternative: retain immutable pinned execution definitions, complete old-version work and notifications in that version's own context, and deliver valid notifications to accounts independently of the current active version. Do not discard valid notification work on version activation or introduce cross-version checkpoint links/transfers for resubmission. A resubmission creates a new draft and starts at a valid entry point of the currently published version of the selected workflow when submitted. Default to the source workflow identity if authorized/available; allowing another authorized workflow is recommended but not explicitly settled by the owner. Version activation, staffing, old-version accessibility and fallback for unavailable source workflow must be finalized in round 13/workspace. No new code is authorized.

### Remaining discussion order

Letter lifecycle business direction substantially agreed. The active open topics are versioning, staffing and operational lifecycle (including current/pinned versions, old-version notifications, unavailable assignments, handover, suspension and exceptional termination), followed by the minimal checkpoint/action/signal/control catalogue and validation. Historical policy and recipient access contracts and exact resubmission destination selection are carried to the relevant discussions. Afterward proceed to workspace, operational policies, profiles, organization setup and mandatory capability/security review. Preserve backend-first sequencing.

## Detailed outstanding decision register (reference; use consolidated plan for conversation order) — historical register; read round 12 for resolved items and remaining scope

1. DAG, repeated-account assignment and signal-driven checkpoint separation are agreed in principle. Clarify action-to-signal binding, dispatch, and checkpoint state; defer the final node/control/action catalogue until fundamental semantics are settled.
2. Explicit intentional END, branch-local completion, and the final review decision leading to END as the current decision-bearing Letter's outcome are agreed. Clarify post-decision delivery/automation, mixed terminal/actionable dispatch, no-decision routes, built-in terminal checkpoint behavior versus separate visual END (defer exact catalogue), cancellation/supersession and exceptional termination.
3. Intermediate approval is local and the final decision leading to END establishes the Letter outcome. Finalized Letter immutability and new Letter identity for resubmission are agreed (WA-23). Creator-only drafts and atomic reviewer edit-plus-decision submission are agreed (WA-24/25). Clarify nonfinal rejection/corrective routes, action-specific editing rights and resubmission authority, source provenance and destination.
4. Continuing destination is designer-configured (round 7). The active actionable-branch model is one continuing Letter plus N-1 derived Letters for N actionable destinations, independent convergence and no automatic merge. Passive delivery uses a configurable fixed or live reference, not a new Letter, and does not block on personal acknowledgement (round 8). Clarify parent/root/source revision lineage, branch/group tracking, derived Letter status inheritance, finality in mixed routing cases, revision/access lifecycle; retain concurrency protection for the same task. Cycles are excluded; use distinct forward nodes for bounded returns.
5. Strict individual eligibility for a same-role pool and operator-owned correction of ineligible assignments are agreed. Settle the unavailable assignment representation, exact required capabilities, replacement and recipient semantics.
6. Passive delivery checkpoints with same-role groups, contextual read-only fixed/live references and non-blocking personal acknowledgement are agreed. Clarify recipient eligibility/access lifetime, retention and history visibility, status-at-delivery versus current status, personal queue history, explicit blocking acknowledgement if needed, approval finality and editing.
7. What does a version change do to in-flight approvals and outstanding delivery tasks?
8. On-demand unsaved simulation and shared-rule deterministic analysis are selected. Resource limits are agreed in principle. Settle lightweight validation, branching/delivery workload bounds, supported state analysis, diagnostics and exact limits after execution semantics are clarified; preserve authoritative commit-time checks.

Resolve these before choosing tables, API endpoints or migrations. Existing workflow code can be retained where behavior is still appropriate, but the current tree-to-root algorithm cannot represent arbitrary transitions.
