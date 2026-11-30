# Requirements that this implementation must preserve

This is a compact execution reference, not a new product-design round. Read it once when starting the plan, then consult relevant rows. Source paths below are repository-relative from this file. The individual phase files turn these requirements into concrete implementation work.

## 1. Authority and interpretation

1. The owner's current request controls phase count, model switching, testing budget, local helper access and temporary progress recording.
2. Final decisions in the November 30 discussion documents control product behavior: the [capability contract](../../docs/architecture-discussion/capability-and-authorization-matrix.md), workflow WA-01–52 (especially rounds 12–14), workspace WS-01–06, operational policy OP-01–03, employee profile EP-01–05 and organization setup OS-01–07.
3. This five-phase plan selects practical implementation contracts where the owner delegated engineering choices. Names of new Java classes, tables, DTOs, indexes and numeric bounds are engineering defaults, not claims that the owner chose those exact spellings.
4. Existing code and `server/docs/` show the old implementation. The November 29 `planning/baseline/` and seven-phase `planning/backend/` are historical. They cannot restore HR-only authority, tree-only workflow, a single workflow per account, blocking acknowledgements, blanket history grants, or old testing cadence.
5. Historical “open decisions” inside discussion documents are superseded where later rounds explicitly settled them. The current request authorizes preparing and pushing this plan; actual backend work starts when the owner explicitly assigns a phase to their local coding agent. Historical notes do not require repeating the product-design discussion or asking again for the already assigned phase.

Resolve ordinary engineering details using this plan. Reopen a product question only if actual evidence reveals a material contradiction that changes behavior or data preservation; provide the exact competing requirements rather than asking a broad design question again.

## 2. Requirement-to-phase map

“Implementation” identifies the main owner; other phases integrate the same contract. Phases 02 and 05 execute the necessary checks rather than implementing a second interpretation.

| Requirement | Non-negotiable behavior | Implementation / evaluation |
|---|---|---|
| IA identity model | One ordinary account, one role, one unit; role/unit names confer no authority. Protected Super User is a separate principal kind outside ordinary staffing. | 01 / 02, 05 |
| Permission inheritance | Role defaults plus individual ALLOW/DENY; no row means inherit. Shared role edits retain exceptions. A role reassignment clears role-related exceptions. | 01 / 02 |
| Delegation | A capability is not delegation authority. Explicit Super User-controlled allowlist controls both granting and removing overrides; clearing DENY can increase authority. | 01 / 02 |
| Administrative scope | Own unit, own plus selected, or all units; all includes future units. Independent selected/all workflow-management scope. Scope does not grant participation or Letter access. | 01, 03 / 02, 05 |
| Role/transfer changes | Role change clears role exceptions and extended unit/workflow scope; all operational assignments must first be removed/replaced. Unit-only transfer clears unit extensions and retains independent workflow scope/role exceptions. | 01, 03 / 02, 05 |
| Protected targets | Existing effective or inherited administrative/delegation authority makes sensitive security changes Super User-only, even if DENY temporarily masks a role grant. Explicitly allowed provisioning/reassignment into administrative roles remains possible. | 01 / 02 |
| Protected operations | Role definitions, delegation/scope configuration, global policies/profile definitions, setup/finalize/reset, overview, protected identity and exceptional workflow termination are not ordinary grantable permissions. | 01, 03, 04 / 02, 05 |
| Account lifecycle | Ordinary disable/enable with retained attribution; no destructive employee deletion. Emergency suspension bypasses coverage veto only, not target authorization; authenticated access is denied promptly. | 01, 03 / 02, 05 |
| Workflow identity | Stable workflow identity; immutable published graph versions; instances pinned to a version. One current ordinary-admission version, previous versions may drain concurrently. | 03 / 05 |
| Workflow graph | Directed acyclic graph, multiple entries, five types: ENTRY, HUMAN, PASSIVE_DELIVERY, WORKFLOW_NOTIFICATION, END. No generic scripts/expressions or cross-version edges. | 03 / 05 |
| Checkpoint actions | Submit, Verify, Approve, Reject. Contextual editable flag plus effective capability; no role-name inference. | 03 / 05 |
| Staffing | Multiple individually eligible same-role occupants may share a responsibility. Staffing changes independently of structure and affects pending/future work; retain actor history. | 03 / 05 |
| Prospective validity | Ordinary changes must preserve required reachable eligible coverage across current/draining versions, including alternatives/derived paths. Shared validator/simulation and commit-time recheck. | 01 port, 03 implementation / 05 |
| Emergency availability | Shared task continues if an eligible occupant remains. Otherwise only affected responsibilities/routes wait. Affected entries cannot admit fresh work; unaffected entries/work continue. | 03 / 05 |
| Creator drafts | Only creator stores server drafts. Ordinary draft binds immutably to workflow identity. New submission validates current eligible entry and pins current version. No guess for legacy unassigned drafts. | 03 / 05 |
| Atomic actions | Review content, revision, decision, trusted signal, dispatch intent and audit commit together. First valid committed action wins; stale/duplicate attempts cannot overwrite or dispatch again. | 03 / 05 |
| Active correction | Nonfinal correction moves forward on the same Letter/instance. It is not a new creator draft, a backward edge or finalized-Letter resubmission. | 03 / 05 |
| Derivation | One configured destination retains the original Letter. Other actionable destinations get independent Letters/instances at same-version destinations; immediate parent link, no implicit content access or merge. | 03 / 05 |
| Finality | Authorized final outcome freezes content immediately. Explicit END terminates actionable paths; neutral completion is allowed. Pending delivery and personal acknowledgement do not reopen content. | 03 / 05 |
| Mixed END dispatch | Original Letter may finish at END while independently derived Letters continue. Letter outcome, instance/group completion and personal acknowledgement are distinct. | 03 / 05 |
| Fresh resubmission | Authorized source viewer plus resubmit/create/entry capabilities creates a fresh Letter/draft/execution. Source version policy chooses CURRENT or SOURCE of same workflow; unavailable destination rejects with no fallback. | 03 / 05 |
| Delivery | Fixed snapshot or live read-only reference to a specific Letter; never an editable derived Letter merely because it was delivered. Available eligible audience, recorded skips; no false receipt. | 03 / 05 |
| Notifications | Context recipients: creator, actual participants, selected accounts/roles. Notification-only confers no Letter access; explicit fixed/live grant remains live-authorized. User's own collection is global across workflows. | 03 writes, 04 reads / 05 |
| Acknowledgement | Informational or personal non-blocking. Own delivery/notification responsibility only; read-notification is separate. Notification-only personal work needs no Letter-body grant or global letter.read prerequisite. Later live revision does not recreate acknowledgement. | 03, 04 / 05 |
| Historical visibility | Small pinned-version policy; limited received/committed revisions or full history of that particular Letter. Current read/account authority remains required. No family/ancestor or administrator blanket access. | 03 predicates, 04 queries / 05 |
| Workspaces | Stable workflow identities across current/draining/history relationships. Review-only users and authorized history-only users are included. Management scope alone is not personal membership. | 04 / 05 |
| Unified Work Queue | Outstanding draft, human-task and personal-ack rows, each with stable responsibility identity. Optional kind filter. Suspended/blocked authorized work remains visible with reason. Informational receipts are not unfinished tasks. | 04 / 05 |
| Letters and lists | One authorized Letter collection with relationship filters; retain distinct delivery revision references. Search/order/count only authorized projections. One search input, purposeful filters/sorts, stable pagination. | 01 helpers, 04 rollout / 05 |
| Reasons | Organization-wide REQUIRED/OPTIONAL/OFF, managed only by Super User; every supported operation permits all modes. OFF rejects unexpected nonblank reason. Audit, authorization and destructive confirmation remain independent. | 01 service, 03 actions, 04 metadata/admin / 02, 05 |
| Employee profiles | Fixed identity/security separate; dynamic fields only for ordinary employee profiles; all/selected roles; bounded typed values, stable meaning, lifecycle retention/reactivation. | 04 / 05 |
| Profile requiredness | Existing gaps are allowed after new required fields or role change; enforce on relevant authorized profile edits/creation, never unrelated workflow activity or inaccessible employee fields. | 04 / 05 |
| Profile privacy/photo | Visibility separate from self-editability; editing requires visibility. Scoped admin/private default. One optional current validated image with separate ownership/access from Letter attachments. | 04 / 05 |
| Setup | Persist/resume organization setup; no ordinary provisioning/login/workflows until activation. Only Super User finalizes. Readiness does not require employees/workflows; no ordinary reopening. | 01 gate, 04 complete / 02, 05 |
| Demo/deployment | Actual dev/demo/prod comes from server runtime; organization demo designation is metadata. Separate demo deployment, no production training bypass. | 04 / 05 |
| Reset | Production reset remains a deliberately protected Super User operation. Fresh reauthentication, typed confirmation, exclusive gate, recoverable DB/media cleanup and external evidence; preserve Super User/deployment configuration. Never exercise against working data for tests. | 04 / 05 isolated only |
| Overview | Read-only Super User business overview of effective settings/state/readiness/counts; truthful unavailable values, bounded metrics, no secrets/paths/body access. | 04 / 05 |
| Audit | Durable attributed business audit in DB, technical logs separate. Assignable contextual audit reading, no ordinary audit write/delete. Counts/search follow redaction and full event scope. | 01 writer, 04 reader / 02, 05 |
| Deletable plans | Durable docs and verification do not rely on temporary plans or architecture-discussion files. One temporary progress record. | All, finish 04 / 05 |

## 3. Common API and domain choices

Keep `/api/v1`, camelCase JSON, UUID IDs, ISO-8601 instants, the existing `items/page/size/totalItems/totalPages` page shape and RFC 9457 problem responses. Source-of-truth semantics change where explicitly required; no compatibility period for the old frontend is required. Describe breaking changes and replacement routes once in the durable frontend handover.

- Permission keys are the exact catalogue in the [final capability contract, section 3](../../docs/architecture-discussion/capability-and-authorization-matrix.md#3-ordinary-capability-catalogue). Protected system operations are checked through a dedicated system-principal policy, never seeded as ordinary permissions.
- Identity and configuration writes use explicit `expectedVersion` or an equivalent documented precondition. Human task commands include task identity and expected task/Letter revision. Do not auto-retry stale human decisions with a refreshed version.
- Shared authorization is evaluated live in a transaction. A client-supplied role, capability list, simulation result, workflow ID or displayed action list cannot authorize a write. Shared pure policy/coverage rules may accept explicit trusted context; controllers never inject permission bypasses.
- Return 401 for absent/invalid live authentication, 403 for authenticated but forbidden operations, 404 for an unavailable/invisible resource where existence is private, 409 for stale/completed/conflicting state, and a structured 400/422 for invalid values/design as documented. Preserve request IDs. An unavailable dependency is not a validation success.
- Choose domain error codes once in owning services. Include enough authorized diagnostic information to fix an action; never expose hidden titles, private account fields, credentials or route contents to explain a denial.
- List defaults: page 0, size 20, max 100, one trimmed search with a selected shared bound of 250 characters, validated resource filters and allowlisted sort expressions with ID tie-breaker. Scope and visible revision are resolved before text search, sorting or count.
- Keep source-read authority and resulting copy access separate. A workflow manager or Super User can inspect execution metadata without receiving Letter bodies or attachments. Hidden related Letter IDs/titles must not leak via lineage links or counts.

## 4. Representative journeys to preserve

These are the final acceptance fixtures' intended stories, not additional phases. Reuse fixtures across integration test classes.

1. A protected Super User completes organization configuration without employees/workflows, finalizes once, then creates an explicitly permitted scoped manager. That manager can provision an allowed role in scope but cannot mutate their own authority or a protected peer.
2. A creator saves a workflow-bound draft, selects a meaningful entry if multiple entries are eligible, and submits. Two eligible reviewers see one shared responsibility. One commits authorized edits and Verify; the stale competitor receives conflict and creates no revision/dispatch.
3. A nonfinal rejection goes to a forward editable Submit responsibility on the same Letter; final approval/rejection at a configured terminal path freezes content immediately. A fork creates distinct child Letters. Mixed END plus derived work leaves the original final while the group still has work.
4. A fixed recipient sees the delivered revision; a live recipient sees permitted later committed content. Private later title text cannot appear in the fixed recipient's search/sort/count. Personal acknowledgement does not block dispatch or reopen on a new live revision.
5. A new workflow version becomes current while old tasks remain actionable under their original definition. A source-policy resubmission fails clearly when its configured version is unavailable. Historical participants retain only their authorized history-only workspace.
6. Ordinary coverage-breaking edits are rejected prospectively. Emergency account suspension denies access even when it removes last coverage, blocks only affected entries/tasks, and permits validated staffing recovery. Exceptional workflow termination remains Super User-only and does not overwrite finalized outcomes.
7. New required profile fields create visible completeness gaps without blocking Letters. Field retirement/reactivation preserves values. All reason modes work without disabling audit/confirmation. A protected reset in a disposable fixture preserves Super User and deployment configuration and returns to initialization, including controlled failure/retry behavior.

## 5. Source links for a specific unresolved detail

- [Identity and authorization](../../docs/architecture-discussion/identity-and-authorization.md), final IA decisions and role/transfer refinements.
- [Workflow architecture](../../docs/architecture-discussion/workflow-architecture.md), especially rounds 12–14 and their consolidated execution direction.
- [Workspace closure](../../docs/architecture-discussion/workflow-workspace.md), round 15.
- [List conventions](../../docs/architecture-discussion/backend-list-conventions.md), round 15.
- [Reason policies](../../docs/architecture-discussion/operational-policies.md), round 16.
- [Employee profiles](../../docs/architecture-discussion/employee-profiles.md), round 16.
- [Setup and overview](../../docs/architecture-discussion/organization-setup-and-system-overview.md), rounds 17–18.
- [Final capability/authorization matrix](../../docs/architecture-discussion/capability-and-authorization-matrix.md), round 18; this is the final security contract.

Use these links to settle a specific detail, not as an instruction to repeat hours of product evaluation. Phase 04 copies enduring contracts into permanent docs so these working notes can later be deleted.
