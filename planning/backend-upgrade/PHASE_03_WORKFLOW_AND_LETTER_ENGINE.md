# Phase 03 — Workflow graph and Letter engine

**Execution model:** high-intelligence implementation model. Complete this phase only, write the compact handoff in `STATUS.md`, and stop. Phase 04 requires a separate user instruction.

**Prerequisite:** Phase 02 has passed its required foundation checkpoint. Use the authority services, prospective-change interface, error conventions and migration choice recorded by Phase 01. Do not redesign those contracts independently or continue through a failed foundation gate.

**Result:** an executable, bounded DAG workflow with immutable versions, shared human responsibilities, atomic Letter actions, independent derivation, durable read-only delivery, safe administration and consistent resource access. Phase 04 will build workspace/list projections and remaining organization features over these contracts; it must not need to invent workflow semantics.

## 1. Read narrowly and preserve the final decisions

Read this folder's `README.md` and `STATUS.md`, then this file. Start with the code map below. The consolidated rules here deliberately avoid requiring another full architecture discussion review. Consult these exact source sections only when an implementation detail needs clarification:

- [Workflow architecture](../../docs/architecture-discussion/workflow-architecture.md): rounds 12–14, especially WA-26–52 and the consolidated execution contract. Earlier open registers are historical.
- [Workspace](../../docs/architecture-discussion/workflow-workspace.md): WS-01–06 and the historical-access projection guidance.
- [Final capability matrix](../../docs/architecture-discussion/capability-and-authorization-matrix.md): Letter/workflow capabilities, protected termination, scope, and contextual access.
- [Permanent architecture](../../docs/ARCHITECTURE.md): transaction and dependency boundaries.

The user has already started Docker. Check availability only when a permitted command needs it. If Docker is unavailable and required, ask the user to start it; do not spend this phase troubleshooting Docker installations. The root `helper.txt` may be read locally for temporary development connection settings; never print, copy into this plan, commit or upload its secret values.

### Verified implementation starting points

All paths below are relative to `server/src/main/java/com/oas/server/`, except where stated. Baseline inspected: `main` at `5cce6148e3a71e7229228b8cb1add57196dfe4e2`; Phase 01 changes take precedence over this inventory.

| Existing location | Reuse or replacement needed |
|---|---|
| `workflow/WorkflowTree.java` | Replace single-root/one-occupant/unique-user tree rules with typed DAG rules. Do not retain tree semantics as a second runtime. |
| `workflow/WorkflowConfigurationService.java` | Replace parent-based activation, structural mutation and unfinished-work restrictions with editable draft versions and atomic publication. Retain useful transaction/audit patterns. |
| `workflow/WorkflowStaffingService.java` | Replace current-node singleton and HR/unit-based authorization; support version-specific same-role pools and atomic bulk handover. Remove live `addLeaf`/leaf-retirement structural mutation. |
| `workflow/WorkflowQueries.java` | Remove `parent_version_node_id`, HR-based `VISIBLE/SCOPE`, root-dependent action rules and old role-only eligibility constants. Use Phase 01 current authority and explicit workflow scope. |
| `workflow/WorkflowMembershipReader.java` | Replace `routeToRoot` and current-version-only membership with pinned-version entries/assignments/reachability. Preserve sorted workflow locking where useful. |
| `workflow/execution/WorkflowExecution.java` | Replace pre-created linear steps, root decision rules, `AUTO_APPROVE`, global outcome acknowledgements and role-inherited acknowledgements. Separate task/instance/group completion from Letter outcome. |
| `workflow/execution/WorkflowExecutionReader.java` | Replace “first uncompleted sequence number” and precomputed remaining steps with explicit active tasks and graph reachability. |
| `orchestration/LetterLifecycle.java` | Keep orchestration ownership of the atomic business operation. Replace submit-to-root, immediate rejection termination, rejection-edit prohibition and blanket remaining-route blocking. |
| `letter/LetterService.java` | Split oversized read/access/content responsibilities as needed. Replace latest-revision-for-every-viewer `VISIBLE`, root actions, unscoped revision history and author/origin-only correction. Reuse immutable revision and attachment-link helpers. |
| `orchestration/LetterUploads.java`, `media/MediaStaging.java`, `media/MediaFiles.java` | Preserve scanner/validation/staging mechanisms; bind editable upload reservations to task and expected revision, and enforce visible-revision access on download. |
| `notification/NotificationService.java` | Existing `afterCommit` is best-effort and swallows failures. It cannot be the durable success mechanism for a required workflow delivery/notification checkpoint. |
| `letter/LetterController.java`, `workflow/WorkflowController.java`, `workflow/execution/AcknowledgementController.java` | Thin DTO/controller updates; remove obsolete contracts instead of duplicating incompatible engines behind old/new endpoints. |
| `common/AuthorizationGuard.java` | Reuse the shared/exclusive transaction guard established by Phase 01; do not invent a second authorization snapshot/cache. |
| `server/src/main/resources/db/migration/V1__baseline.sql` | Existing singleton/root/linear-step/state constraints conflict with the new model. V1–V3 stay immutable; V4 belongs to Phase 01. |
| `server/src/test/java/com/oas/server/letter/LetterMediaIT.java` | Preserve useful real-PostgreSQL media, rollback and access protections while replacing old tree/outcome expectations. |

## 2. Non-negotiable domain contract

| Concern | Required behavior |
|---|---|
| Identity | Stable workflow identity, immutable published version, Letter identity, version-pinned instance, concrete task and execution group are distinct. |
| Checkpoints | Exactly five initial types: `ENTRY`, `HUMAN`, `PASSIVE_DELIVERY`, `WORKFLOW_NOTIFICATION`, `END`. These enum spellings are the selected implementation default. |
| Human actions | `SUBMIT`, `VERIFY`, `APPROVE`, `REJECT`; internal trusted signals `SUBMITTED`, `VERIFIED`, `APPROVED`, `REJECTED`. No arbitrary signal injection endpoint. |
| Entries | Multiple entries allowed. New submissions start at an eligible entry; auto-select if exactly one, otherwise require a meaningful purpose choice. Active correction and derivation cannot enter an `ENTRY`. |
| Shared responsibility | One pending task, multiple same-role eligible occupants, first valid committed action wins. Each occupant must individually possess the entire checkpoint capability set; never pool partial permissions. |
| Routing | Match every applicable configured edge for the trusted signal. Exactly one actionable-or-END destination retains the existing Letter; additional actionable destinations create independent derived Letters. Passive destinations do not create Letters. |
| Primary route | Designer explicitly selects the continuing edge for each supported signal. Ordinary occupants cannot select it, change routes or exploit database row order. |
| Termination | Every actionable path has explicit `END`. Passive/notification checkpoints are self-completing leaves. Missing connections never imply completion or approval. |
| Final outcome | An authorized Approve/Reject action whose continuing destination is END finalizes that Letter immediately. A terminating Submit/Verify gives neutral completion, even if an earlier decision was Approve/Reject. END itself performs no business decision. |
| Mixed split | Original may go to END while new derived Letters continue. Ending the original does not end siblings or the execution group. |
| Editing | Creator alone saves a server draft before initial submission. Active content edits, including on rejection, require editable responsibility plus current capability and commit only with the action. No reviewer draft or standalone active-content-save endpoint. |
| Rejection | Nonfinal rejection may route the same active Letter forward to a correction/review task. Finalized content/outcome never reopens. |
| Derivation | New Letter + new instance in the same pinned version at the configured destination; independent history and no inherited final outcome. Store immediate parent and source revision, not an obligatory root-Letter ID or copied ancestor lists. |
| Resubmission | Authorized source reader with `letter.resubmit` and new-draft/entry capabilities creates a fresh Letter, instance and group. Source/current policy stays within the same workflow. Unavailable configured destination fails without fallback. |
| Passive references | `SNAPSHOT` fixes revision and delivery-time status; `LIVE` follows committed authorized content of that specific Letter, with original revision/status retained. Neither follows a derived/resubmitted Letter automatically. |
| Acknowledgement | `INFORMATIONAL` or `PERSONAL` non-blocking modes only. Personal acknowledgement belongs to a specific recipient/delivery; new live revisions do not recreate it. No mandatory blocking acknowledgement in this version. |
| Audience | Available eligible recipients receive delivery; record unavailable/skipped recipients. Zero eligible audience gives an explicit diagnostic. Infrastructure failure is not an eligibility skip. |
| History | Current resource/read authority is always required. Former participants retain policy-permitted history; staffing removal is not automatic history revocation. No family-wide, workflow-wide or Super User document bypass. |
| Versions | New publication may coexist with unfinished older-version work. Ordinary users choose workflow identity; old instances use their pinned configuration and current version-specific staffing. |
| Operations | Separate lifecycle/admission from reversible identity/version suspension. Exceptional termination of identity/version is Super User-only; no group-level termination feature. |

## 3. Establish the data model before rewriting runtime services

Use the Phase 01 migration decision. **Default: an additive V5 migration, with V1–V4 untouched.** The table/column names below are concrete engineering defaults, not additional product choices. Keep an equivalent already-established name if Phase 01 introduced it; avoid parallel representations of the same concept.

### 3.1 Definition, staffing and lifecycle

| Data | Minimum persisted fields and constraints |
|---|---|
| `workflows` | Stable identity/name, one nullable `current_version_id`, identity-level suspension, optimistic row version. Current pointer must reference a version of this workflow. |
| `workflow_versions` | Workflow/version number, lifecycle `DRAFT/PUBLISHED/RETIRED/TERMINATED`, publication time, suspension state, historical policy `PARTICIPANT_REVISIONS/FULL_COMMITTED_HISTORY`, resubmission policy `CURRENT/SOURCE`, separate source-resubmission admission flag, draft optimistic version. Current versus draining is derived from the current pointer; do not duplicate contradictory current flags. |
| `workflow_checkpoints` | Version ID, stable client key within version, type, meaningful label/purpose, required role where applicable, editing-enabled flag for human work, typed delivery settings. Composite uniqueness supports same-version foreign keys. Layout metadata, if retained, cannot affect execution. |
| `workflow_checkpoint_actions` | Checkpoint + allowed action; Entry has Submit only, Human has a nonempty supported set. Pure automatic types have no human actions. |
| `workflow_edges` + signal membership | Version/source/destination, supported signal set, stable edge ID. FK/checks reject cross-version/self edges and duplicate equivalent edges; validation rejects cycles. |
| `workflow_primary_routes` | Unique source-checkpoint + signal -> one edge from that checkpoint matching that signal, targeting Human or END. This avoids per-edge booleans that allow two primaries. |
| `workflow_staffing` | Version/checkpoint/user, started/ended timestamps, assigning actor and attribution. At most one active row per checkpoint/user; many users per checkpoint and many checkpoints per user are valid. Required role is checkpoint-local. |
| Operational changes | Reuse `workflow_changes` with version target where applicable, before/after metadata, actor and policy-controlled reason. Suspension/termination records remain attributable. |

Use FK constraints to enforce same-version references, nullable-field/checkpoint-type compatibility and supported enum values where practical. Application validation still checks graph-wide invariants. Avoid a general JSON rule language; small typed JSON metadata is acceptable for fixed recipient selector configuration if validated before persistence.

### 3.2 Letter, task, lineage and required work

| Data | Minimum persisted fields and constraints |
|---|---|
| `letters` | Immutable stable workflow association; creation kind `HUMAN_DRAFT/SYSTEM_DERIVED` and human actor/provenance; current committed revision; nullable final outcome `APPROVED/REJECTED/NEUTRAL` with finalization time; immediate source Letter/revision and relationship `DERIVED/RESUBMISSION` where applicable. Draft versus active versus exceptional termination is derived from draft/instance state, not invented final approval. |
| `letter_drafts` | Creator-only unsubmitted content, attachments and optimistic draft version. Resubmission stores source/policy context; no change-workflow operation. |
| `letter_revisions`, `revision_files` | Reuse full immutable logical revision + ordered immutable attachment associations. Unique revision number per Letter. Referenced immutable file bytes may be shared safely. |
| `execution_groups` | One originating submission/resubmission group, workflow and pinned version, started/completed/terminated metadata and bounded work counters or equivalent transactional accounting. Group ID is independent of ancestry. |
| `workflow_instances` | Exactly one per submitted Letter, pinned version and group, execution state separate from Letter outcome, current actionable task reference where present. Derived instances join the source group; resubmission creates a new group. |
| `workflow_tasks` | Instance/version/checkpoint, `PENDING/COMPLETED/TERMINATED`, input revision, completion action, created/resolved metadata, optimistic version. A partial unique constraint enforces at most one pending actionable task per instance. Unavailability is derived from account coverage/suspension, not forged completion. |
| `review_actions` | One winning action per task, actor snapshot, action, input and committed revision, reason and timestamp. Optional command UUID + payload hash supports safe replay. Separate action history from content revision count. |
| `workflow_dispatches` | One action/destination effect key, pinned definition/source revision, type, state, retry metadata and source status-at-dispatch for passive work. Unique source action + destination prevents duplicate derived or delivered work. |
| `letter_participation` | Actual actor/Letter/task with received and committed revision references. Supports bounded historical access independently of current staffing. Do not grant history to every unused candidate occupant. |

Updating a Letter's current revision pointer does not mutate any historic revision. If content and attachment order are unchanged, keep the same revision and still record the new action. Initial derivation has an independent first revision or equivalent immutable content snapshot for the new Letter, with a source-revision reference. A copied human author/origin/trigger actor on a system-derived Letter is attribution, not an automatic creator read grant: the originating creator must not gain every child's content through an inherited `author_user_id`. Actual child participation or explicit authorized delivery establishes child access. Human resubmission has its own new creator and ordinary creator access.

### 3.3 Delivery and personal acknowledgement records

Persist a delivery event keyed to one source dispatch, plus per-recipient outcomes. At minimum record Letter, instance/version/checkpoint, delivered revision/status/time, mode, acknowledgement mode, recipient, resolved selector context and outcome (`DELIVERED` or a specific eligibility skip). A notification-only event may have no Letter read grant.

Represent actual access grants separately from mere notification existence, either as a grant table or clearly typed delivery records consumed by the access policy. `SNAPSHOT` always has an immutable revision reference. `LIVE` retains the initial revision while resolving subsequent authorized committed content. Personal acknowledgement has a unique delivery-event/recipient key and `OUTSTANDING/COMPLETED` state; it is never assigned to the current node occupant or inherited through staffing replacement.

Add indexes for pending tasks by version/checkpoint, unfinished instances by version/group, active staffing by user/checkpoint, participation by user/Letter, deliveries/acknowledgements by recipient/time, and pending dispatch retry time. Phase 04 adds list-specific indexes only after final query shapes are known.

### 3.4 Existing development data

Do not rewrite applied migrations or silently convert old `AUTO_APPROVE`, mandatory acknowledgement or tree behavior into new published semantics. Mark legacy configurations non-admitting until explicitly reconfigured and published. Keep existing rows/history intact on the additive path; document which old configurations/data cannot execute under the new contract.

Inspect and explicitly replace conflicting reused-table constraints in V5: `workflow_one_current` currently makes every `ended_at IS NULL` version current and prevents multiple draft/draining definitions; version `activated_at` currently defaults immediately; `workflow_instances` couples final approval and acknowledgement flags to execution state; `review_actions.step_id` currently requires a linear step and a hard-coded rejection reason. Use the current pointer and new explicit task/state fields for graph rows, with a `definition_format`/legacy discriminator or equivalent conditional legacy-preservation checks where needed. Do not insert fake tree steps, fake root roles or acknowledgement flags to satisfy obsolete constraints. The new graph/staffing tables do not use singleton `occupancy_current_node`, `occupancy_current_user` or `workflow_one_root`; preserve legacy tables as historical data only until their reviewed removal. Resolve new constraints coherently rather than disabling foreign-key checking.

If incompatible active legacy data is present, complete code/verification fixtures against an empty isolated database and record the precise local initialization requirement. A separate development database is preferable to destroying the existing one. Replacement of known disposable development data is allowed only for the verified intended target under the recorded authorization; do not assume every reachable database is disposable. Never use an unqualified `docker compose down -v`, drop a database selected by guesses, or promise automatic production migration in this phase.

## 4. Implement shared deterministic workflow rules

Create a small domain model and reusable evaluators, for example `workflow.definition.WorkflowDefinition`, `WorkflowGraphValidator`, `WorkflowEligibility` and `WorkflowTransitionPlanner`. Names are defaults; responsibilities are required. Keep Spring/database calls out of the pure graph/transition rules.

The engine consumes typed execution references and trusted signals. It returns a transition/dispatch plan; Letter code owns content, authorized actions and final outcome. Workflow execution, media, audit and notification packages must not depend on `orchestration`. Do not move all logic into a new giant engine class or introduce a generic payload/plugin system.

### Definition validation order

1. Validate bounded input sizes, unique node/edge keys, valid types/configuration and all references before graph traversal.
2. Require at least one Entry. Entry has no incoming edge; only Entry/Human sources may route action-result edges. Passive delivery, workflow notification and END are terminal destinations with no outgoing action routing.
3. Reject cycles using topological sorting. Reject executable checkpoints unreachable from all entries and inappropriate automatic/human settings.
4. Validate every allowed action's fixed signal. Every supported signal has a defined primary route to Human or END; every matching additional actionable edge produces a derived Letter. Additional END destinations are invalid because they would have no distinct Letter to terminate.
5. Check every possible actionable continuation reaches explicit END. Do not test only one sample route or select edges by order. Passive-only routing cannot replace an actionable path's END.
6. Check each assigned ordinary account's role, active status and full effective capability set. Human requires `letter.read` plus every configured action capability, and `letter.edit` when editing is enabled. Entry requires read/create/submit; separately require `letter.edit` for an actual draft-save mutation. Use the same entry predicate in metadata and admission. Super User cannot be assigned. A nonempty fully eligible pool must cover required responsibilities.
7. Treat passive recipient unavailability as audience diagnostics, not missing required human coverage. Same-role passive pools and dynamic notification selectors are distinct.
8. Compute worst-case generated Letter and delivery workload from the DAG across all supported outcomes with saturating arithmetic. Include derived paths and nested forks. Enforce limits before publication and at runtime.
9. Return diagnostics with stable code/severity, permitted version/node/edge/account references and actionable explanation. Unknown/incomplete analysis is never `valid=true` for publication or an ordinary operational change.

### Selected initial technical limits

Use one typed configuration object, with these conservative defaults unless Phase 01 already established equivalent values: 100 checkpoints/version; 400 edges/version; 8 actionable destinations per signal (including the continuing destination); 100 Letter instances per execution group; 1,000 per-recipient delivery records per group; 100 selected accounts in one selector. These are engineering limits for this implementation, not organization-editable workflow options.

Validate counts before allocating/traversing; use `cap + 1` saturation rather than enumerating every path combination. Count delivery workload as delivery events multiplied by resolved recipients, not only distinct people. Set an explicit bounded analysis budget and return a diagnostic if analysis cannot establish safety. The values may be changed once for a documented concrete fixture or operational need; do not run a tuning experiment. Revalidate affected admission/published coverage if a deployment lowers limits.

### Preview and prospective integrity

Provide a read-only preview accepting an unsaved definition and proposed staffing. Reuse graph/eligibility/dispatch rules for publication, the Phase 01 `WorkflowIntegrityValidator` contract, staffing changes and account/role/permission impact. Supply account capability snapshots to the workflow boundary; do not import user-administration internals into the pure evaluator.

For ordinary changes evaluate current versions, versions still accepting source resubmissions, and reachable required nodes from unfinished pinned instances. Loss of the last fully eligible coverage is an error even when the affected node has no current task. Other unavailable assignments may remain with warnings if coverage survives; role reassignment is stricter and requires operational assignment removal first.

Preview never writes Letters, tasks, audit events, notifications, media or configuration. A successful preview token/result is not authorization to commit against stale state; commit-time checks use a consistent current snapshot and the same rules. Keep diagnostic disclosure within management scope.

## 5. Implement one atomic Letter action path

Preserve orchestration as the transaction boundary. Introduce a single internal command model used by initial submission and active actions where appropriate; keep distinct public DTOs when draft and task preconditions differ. Do not accept a client-supplied trusted signal or continuing destination.

### Initial submission

1. Take the shared Phase 01 authorization guard, resolve current actor authority and lock the relevant workflow/version/draft in the documented order.
2. Enforce `letter.read/create/submit`, creator ownership, draft version, immutable workflow association and valid body/media. For resubmission also enforce `letter.resubmit`, authorized source context and the source version's destination policy.
3. Resolve the current version for an ordinary draft at actual submission. Resolve CURRENT/SOURCE policy for a resubmission at submission; fail unavailable policy destinations without silently changing the draft.
4. Require eligible Entry and admission availability. Exactly one eligible entry may be auto-selected; zero returns a clear reason, multiple require a valid purpose choice. Recheck all reachable required actionable alternatives, including derived branches.
5. Commit the initial revision, instance/group, submitted action and complete dispatch plan together, then remove only the creator draft row/links. No automatic root approval.
6. Return a stable receipt containing Letter/instance/group/current revision, resulting business state, task where applicable and authorized responsibility metadata. A final response need not expose graph topology.

### Active Submit/Verify/Approve/Reject

1. Lock shared authorization guard -> workflow identity/version -> execution group -> Letter -> instance/task -> associated media rows. Lock multiple objects of the same kind in UUID order. Configuration/security changes take the exclusive guard before workflow locks; never invert the order. Keep the transaction short and do no scanner/file/network work while holding it.
2. Re-resolve the pinned task/version and current authority, active account, same-role assignment, full individual checkpoint eligibility, suspension and expected task/revision tokens. A forged task from another instance/version is rejected.
3. Require the chosen configured action capability. If content is present, require editable checkpoint and `letter.edit`; a read-only task rejects attempted edits, including title-only or attachment-only changes. Rejection may include authorized edits.
4. Validate the current configured reason policy. Do not retain a hard-coded rejection-reason rule that defeats policy `OFF/OPTIONAL`.
5. Validate staged/retained attachments against the actor, Letter, task and expected revision. Staged content stays invisible to LIVE deliveries until this transaction commits.
6. Build the trusted signal and deterministic dispatch plan from the pinned definition. If content changed, write one immutable revision. Insert exactly one action and resolve exactly one pending task with a database constraint/compare-and-set.
7. Apply continuing Human or END destination. Additional Human destinations get independent Letters/instances/source revisions in the same group. Insert all required passive/notification dispatch intents. Enforce group-wide limits atomically; no partial fork or silently dropped destination.
8. If the continuing destination is END, Letter code records final Approve/Reject or neutral outcome immediately. This is immutable even when passive processing or siblings remain unfinished. Record group completion only when all required instances/dispatches are resolved.
9. Record business audit in the same transaction. Optional wake-up hints may happen after commit; correctness cannot depend on an in-memory callback.
10. Return an action receipt. Later competing/stale commands return a clear 409 such as `TASK_ALREADY_COMPLETED`/`STALE_REVISION`; no losing content, revision, child, audit action or notification is committed.

For same-command retries, either return the original non-sensitive receipt using a unique actor/command ID and matching payload hash, or return a documented already-completed conflict. Never execute twice. Reject reuse of a command ID with different input. Recheck current account/access before returning any replayed content or metadata.

Do not preserve the old `requireActionable` behavior that blocks an earlier task merely because any future node is unavailable after an emergency. Existing unaffected work may progress until the unavailable required responsibility; that task remains pending/unavailable. New admissions must still validate all reachable alternatives. An unrelated arrival at a convergent node remains independent.

## 6. Finish delivery, history and acknowledgement semantics here

### Durable internal dispatch

Use the persisted `workflow_dispatches` table as a small internal work queue for automatic passive/notification destinations. A bounded scheduled worker claims pending rows in short transactions, reuses the same authorization/workflow locking order, and atomically records recipient results, access grants, notifications and optional personal acknowledgements. Read candidate IDs first, then take the shared guard and workflow/group locks before claiming/rechecking the dispatch row; do not reverse the command lock order. Honor identity/version suspension and recheck termination under those locks so delayed jobs cannot create new required work after termination. A transactionally complete synchronous implementation is acceptable only if it preserves the same durable pending/retry contract and immediate Letter finality.

No broker is needed. Add unique dispatch/recipient/grant keys so retry does not duplicate work. Persistence failure leaves work retryable with bounded backoff and an inspectable failure reason; it never becomes “no recipients.” A process restart must recover pending work. Pending automatic work keeps required execution/group completion open; it does not unfinalize an already-final Letter. Successful completion of access creation proves delivery, not actual reading.

The source revision/status is captured with the action. Resolve and record the audience consistently during delivery; a rolled-back attempt may retry resolution, but a committed delivery cannot silently retarget recipients. Do not let notification preference suppress required access or acknowledgement creation. Optional notification display preferences must not make the workflow checkpoint falsely report an undelivered required event as completed.

### Fixed recipient selectors

- **Originating human creator:** follow DERIVED ancestry to the originating human submission; a RESUBMISSION starts a new origin and must not walk into its previous source's creator.
- **Actual participants:** actors who actually participated in this specific Letter instance, not all staffing candidates, other family instances or former occupants who never acted.
- **Selected accounts:** bounded, deduplicated explicit IDs, checked against selector/management authority and recipient eligibility.
- **Selected workflow roles:** matching current assignments within this pinned version, not everyone in the organization holding that role.

Passive checkpoint occupants share one required role. Dynamic notification recipients may span roles. Deduplicate recipients across selectors for the same event; separate intentional delivery events remain distinct. Notification-only returns authorized metadata and must not reveal an ungranted title/body/file or imply `letter.read`. Explicit with-reference mode creates the appropriate fixed/live grant only for eligible accounts.

### One resource/revision authorization policy

Implement a reusable `LetterAccessPolicy`/reader contract now; Phase 04 must use it for lists, search, counts and previews. Return allowed revision IDs/ranges or equivalent SQL predicates and projected metadata, not just a boolean “can read Letter.”

| Relationship | Visible content boundary |
|---|---|
| Human creator | Own human-created Letter history under current active-account/read authority; copied derivation attribution is not ownership. |
| Current eligible reviewer | Current responsibility's committed revision and policy-permitted relevant history; editing/action availability is a separate check. |
| Former actual participant, limited policy | Revisions received and committed in that person's task, plus permitted outcome metadata. No later revision/title/body/attachment leakage. |
| Former actual participant, full policy | All committed revisions of this same Letter under the pinned policy and live read checks. |
| Snapshot recipient | Exactly delivered revision and delivery-time status; do not replace with current content. |
| Live recipient | Latest authorized committed revision of this Letter plus original delivery metadata/revision; no uncommitted draft or automatic full-history grant. |
| Notification-only recipient | Authorized notification metadata only. |
| Workflow administrator/Super User | Operational metadata allowed by authority; no implicit Letter content access. |

Apply the same policy to `get`, `revisions`, `revision`, `history`, current attachment downloads and revision-specific attachment downloads. Matching a file ID to any revision of a readable Letter is insufficient: the requested revision itself must be visible. Source/parent/group IDs never authorize another Letter. Suppress restricted ancestor labels/details while retaining safe authorized lineage indicators.

Personal acknowledgement checks recipient ownership, current active account, `letter.acknowledge`, the authorized delivery/notification context and outstanding state. A notification-only PERSONAL item can be acknowledged without `letter.read`; return only its authorized metadata and do not grant content. Its future queue row uses safe responsibility/event text and may omit Letter title/content links entirely; do not exclude it because a Letter-read join returns no row. For a with-reference item, enforce its appropriate resource context separately from the acknowledgement capability. Completing one recipient's item does not complete another's, revoke read access, change outcome, reopen/close execution or depend on current node staffing. Notification-read state is independent. Repeat acknowledgement should be harmless or return a documented already-completed response.

## 7. Complete version/staffing operational behavior

1. **Draft/publication:** draft definitions may be incomplete and previewed; publishing requires authoritative graph/coverage/limit checks. Atomically switch the stable current pointer. Previous published versions remain pinned and draining; never redirect instances, notifications or source references.
2. **Staffing:** add/remove/replace multiple occupants without a structural version. Bulk replacement lists exact version/checkpoint assignments and applies all-or-nothing after current authority and future coverage checks. Default management tooling may select relevant versions, but backend scope checks each selected target. Preserve prior actors and historical staffing rows.
3. **Role changes:** replace/remove every operational assignment before changing the account's role. Historical rows alone do not block reassignment. Connect this enforcement to the Phase 01 prospective-change interface, not a duplicate SQL policy in the user service.
4. **Suspension:** support identity-wide and version-specific suspension independently of current/draining lifecycle. Pause affected execution and admissions; permit authorized history reads and personal acknowledgement of already delivered items because these do not advance the workflow. Resume validates the affected configuration/coverage and never resurrects terminated work.
5. **Emergency account suspension:** Phase 01's deny/session revocation is authoritative immediately. Replace its conservative legacy impact adapter with bounded diagnostic recomputation, including missing full coverage and affected entry admission. Do not delay/veto suspension for simulation. Recovery by replacement/enabling must be validated; unrelated tasks/entries continue.
6. **Source admission:** explicit open/close control for source-version resubmission. Opening requires published operational unsuspended version, valid entries and complete prospective coverage. Closing does not rewrite preserved drafts; subsequent submission fails with the configured destination-unavailable reason.
7. **Retirement:** no unfinished required instances/dispatches and no open source admission. Personal acknowledgement/history alone does not prevent retirement. Preserve versions and references. No silent reopening of retired versions.
8. **Exceptional termination:** Super User-only, target workflow identity or version, fresh confirmation/expected version and reason policy. Atomically bar admissions and terminate unfinished tasks/instances/required dispatches in the selected scope, preserving audit/revisions/existing grants and finalized Letter outcomes. Unfinalized work gets a terminated execution state, never an invented Reject. No individual group termination or content deletion endpoint.

## 8. Concrete API contract to implement

Use `/api/v1` consistently. Endpoint names below are selected implementation defaults; if Phase 01 established a semantically equivalent shared contract, adopt it and record the exact route once. Authorize every endpoint through current capability + contextual resource scope. Keep permanent API docs current as these routes are implemented.

| Method/path | Essential contract |
|---|---|
| `POST /workflows` | Create stable identity + draft; `workflow.create`, appropriate all-workflows creation scope; name. |
| `POST /workflows/{workflowId}/versions` | Create editable draft from empty or explicitly selected source definition; no silent staffing synchronization. |
| `PUT /workflows/{workflowId}/versions/{versionId}/definition` | Expected draft version; typed checkpoints/actions/edges/primary routes/policies. Published executable definition immutable. |
| `POST /workflows/{workflowId}/validate` | Unsaved candidate + staffing preview, no business writes; structured errors/warnings and bounded workload counts. |
| `POST /workflows/{workflowId}/versions/{versionId}/publish` | Expected versions; mandatory current-state validation and atomic current pointer switch. |
| `PUT /workflows/{workflowId}/versions/{versionId}/checkpoints/{checkpointId}/staffing` | Explicit account set + expected version; strict individual eligibility and full future coverage. |
| `POST /workflow-staffing/replacements` | Explicit assignment targets/replacement/removal + versions; atomic bulk operation, all targets authorized. |
| `POST /workflows/{workflowId}/suspension` and equivalent version route | Set/clear suspension with expected version and policy-controlled reason. |
| `PUT /workflows/{workflowId}/versions/{versionId}/resubmission-admission` | Explicit enabled flag + version; source policy/state validation. |
| `POST /workflows/{workflowId}/versions/{versionId}/retire` | No unfinished required work/open source admission. |
| `POST /workflows/{workflowId}/terminate` and version equivalent | Protected Super User operation, explicit target/confirmation/expected version; preview/impact returns metadata only. |
| `GET /me/workspaces/{workflowId}/entries` | Authorized entry purpose IDs/labels/availability for ordinary creation/submission, not full topology. Resubmission context resolves its own policy destination. |
| `POST /letters` | Fixed workflow ID + initial content, creator-only draft. Current create/read context required. |
| `PUT /letters/{letterId}/draft`, `DELETE /letters/{letterId}` | Own never-submitted draft only, current permission and expected draft version; deletion cleans only unreferenced media. |
| `POST /letters/{letterId}/submit` | Expected draft version, optional required entry choice and command ID. Resolve actual version server-side. |
| `POST /letters/{letterId}/actions` | Action, expected task/revision, optional edited content/attachments, reason and command ID. One atomic active decision endpoint, including active Submit. |
| `POST /letters/{letterId}/resubmissions` | Authorized finalized source and explicit source revision context; creates fresh fixed-workflow draft. Preserve source/current policy, never caller-selected cross-version routing. |
| `GET /letters/{letterId}` and revision/history/media routes | Resource-policy projection including allowed actions, task/version context and visible revision; no authorization through guessed IDs. |
| `POST /delivery-acknowledgements/{ackId}/complete` | Own outstanding personal acknowledgement only; independent notification-read operation retained. |
| Version definition/operational inspection GET routes | `workflow.read_config` / `workflow.execution_inspect` plus workflow scope; no document body/content embedded in diagnostics. |

Remove obsolete `activate-version` tree bodies, live leaf editing, root-only `/approve`, old `/correct` semantics and global acknowledgement-policy contracts once callers/tests/docs are migrated. If retaining a thin old route temporarily, it must delegate to the same new contract and must not preserve obsolete authorization/business semantics. Frontend adaptation is outside this phase; document intentional API breaks for its later work.

Use the existing API error envelope. Distinguish malformed configuration (400/422), authenticated forbidden action (403), concealed inaccessible resource (404 where appropriate), stale task/version/conflicting state (409), and temporarily unavailable dependency (503). Return stable codes and actionable authorized messages; do not reveal unrelated account/Letter content through errors.

## 9. Author focused verification; defer broad execution

Implement meaningful tests alongside the changed invariants. Do not generate a test for every trivial DTO/getter or run randomized graph experiments. Prefer small shared fixtures and parameterized action/policy cases. Test names below are the handoff selectors for Phase 05; keep them or update `STATUS.md` with exact replacements.

| Proposed test class | Required behavior groups |
|---|---|
| `WorkflowGraphTest` | Valid multi-entry DAG; cycle/disconnected/missing END; invalid types/actions/signals; primary ambiguity; mixed END+derived route; graph/fan-out/group limits and saturated counting. |
| `WorkflowDispatchTest` | All matching edges; deterministic continuing route; no Letter for passive destinations; distinct derived identities; neutral termination; no merge by common checkpoint/ancestor. |
| `WorkflowEligibilityTest` | Same-role/full-set eligibility; no pooled partial permissions; editing capability; current/draining/reachable coverage; emergency unavailable entry versus unaffected entry. |
| `HistoricalAccessPolicyTest` | Bounded participant policy, snapshot/live differences, no history from unused staffing, no ancestor/Super User/notification-only bypass. |
| `WorkflowDefinitionIT` | PostgreSQL constraints, immutable publication, concurrent pinned versions, multi-occupancy/multi-node staffing, atomic bulk replacement and role-change integration. |
| `WorkflowRuntimeIT` | Initial entry choice; active correction; edit+Reject; unchanged content revision reuse; first valid concurrent commit and complete loser rollback; nested derivation/group accounting; immediate finality; final immutability; SOURCE/CURRENT resubmission failures without fallback. |
| `WorkflowDeliveryIT` | Durable pending/retry after failure/restart; exact snapshot and live source; available/skipped/empty audience; selector ancestry boundary; personal acknowledgement ownership/no recreation; notification-only access. |
| `WorkflowAdministrationIT` | Identity/version suspension; source admission; retirement; protected termination with finalized siblings preserved; emergency coverage diagnostics and unaffected work. |
| Adapted `LetterMediaIT` + architecture test | Revision-specific attachment denial, staged content isolation, stale upload/action rollback, preserved file references across forks/snapshots; controllers/pure engine dependency rules. |

Concurrency tests must use real separate PostgreSQL transactions coordinated by barriers/latches, not only mocked repository calls. Assert final row/action/revision/dispatch counts and both responses. A timeout is a failing test/diagnostic, not success. Keep one compact fixture per meaningful risk group.

### Allowed execution in this phase

Run **C1** from [COMMANDS.md](COMMANDS.md), using its PowerShell or Bash form from the repository root. Its `test-compile` target verifies production and test compilation without running unit/integration suites. Use the command's ignored log and report only the result/relevant errors. Resolve a concrete compilation error and rerun only this check as needed. Do not use `-Dmaven.test.skip=true`, which would skip compiling tests.

Only if a specific pure-rule ambiguity remains after implementation, run **one named small unit test/class** (for example `-Dtest=WorkflowGraphTest test`) and document why. Do not run `verify`, all tests, Testcontainers suites, load tests, repeated full repository reviews, repeated formatting passes or experiment loops here. Phase 05 owns execution of the prepared broader suite. If an unexpected issue requires a broader check, record the exact proposed command/risk and stop for model handoff instead of silently spending the implementation budget.

## 10. Exit and handoff

- All entry/definition/staffing/action/delivery/access/administration routes implemented here are internally consistent and use current authority. Enable only the completed route families from Phase 01's temporary guard; leave unfinished Phase 04 families explicitly unavailable.
- No old tree/root/AUTO_APPROVE/global acknowledgement path remains executable as an alternate engine. Legacy-data limitations are explicit; no unauthorized destructive reset has occurred.
- Additive migration is written, complete code/tests compile, and test execution is honestly labeled “not run in Phase 03” where deferred. Do not mark this phase complete if core runtime is stubbed or irreversible effects are only in memory.
- Permanent `server/docs/api/` contracts and `docs/ARCHITECTURE.md` explain the new routing, finality, revision/delivery boundaries and intended API changes. They do not depend on this temporary folder for essential behavior.
- In `STATUS.md`, record migration name, new/replaced entry points, exact endpoint/DTO names, test selectors, compile command/result, known blockers, legacy initialization needs and any selected default changed for a concrete reason. Keep the record compact; no separate implementation diary or updates to old phase-status documents.
- **Stop. Do not start Phase 04, run Phase 05 verification, change the frontend or claim the whole backend is finished.**
