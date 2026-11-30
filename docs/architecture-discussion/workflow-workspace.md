# Workflow-centered workspace and work queue

**Status:** Product direction established; backend contract and migration under discussion. Frontend implementation deferred until backend is complete.

## Requirements

- The active workflow is selected in the navbar. The workspace presents one workflow at a time; switching changes the associated data, not merely the label.
- Different workflow identities, not versions, are selectable. Users can participate in multiple workflows, without artificial seniority limits.
- Dashboard has one Work Queue preview, not separate draft/review/acknowledgement sections.
- Dedicated Work Queue provides search, filtering, global sorting and pagination. Work types and availability are separate. Include additional delivery work only after its semantics are settled.
- Letter submission should not prompt for a workflow again when the intended workflow is already established.
- Round 5: ordinary users focus on Letter content, meaningful Letter status and their own actionable responsibilities, rather than the entire workflow graph or global execution progress. Detailed workflow internals are primarily a designer/manager concern; precise authorization remains open.
- Intentional independent Letter copies are supported in principle. Round 6 proposes one continuing Letter and independently identified derived Letters for additional routed destinations. Distinct IDs, original/derived indicators and authorized origin information should distinguish related Letters even when they reach the same checkpoint; the original need not be present. Do not group them into a single actionable row or expose related copies without a valid resource relationship. Exact lineage, revision and status semantics depend on finalized workflow architecture.
- Round 7: support configured passive delivery checkpoints with multiple same-role recipients. Ordinary occupants should see understandable contextual responsibility/action information (the checkpoint information-board analogy), without controlling routing or requiring the full graph. General edit/approval permission must not grant those actions on a read-only delivery. Round 8: designers select fixed snapshot or live reference to a specific Letter without creating a new independently editable Letter. Normal passive delivery does not wait for recipients' personal acknowledgements; a recipient acknowledges/clears their own outstanding item. Exact delivery record/revision retention, queue/history, audience eligibility and visibility lifetime remain open.
- Round 9: present the Letter's final business outcome from the authorized final review decision leading to END, and show the occupant's relevant final responsibility/result without requiring full graph inspection. Do not label a Letter final merely because an earlier local reviewer approved or a delivery checkpoint ended. Derived Letters retain distinct outcomes; exact status vocabulary and history/access rules remain open.
- Round 10: finalized Letters remain immutable. Corrections/resubmission create a new Letter and execution, with source provenance; show authorized source relationships distinctly from active workflow derivation. The resubmission must not reopen or alter the old Letter. Exact eligibility, draft creation and destination workflow rules remain open.
- Round 11: only the Letter creator has server-side drafts; reviewers submit authorized changes and decision together, with no separate backend save-draft action. Competing submissions for one task resolve on the first valid commit; stale requests receive a clear conflict/already-completed response and must not modify the Letter. Optional browser-local recovery is deferred and subject to confidentiality.
- Organization administration, account and system settings should remain global or administratively scoped rather than silently adopting the active workflow filter.

- Round 12: nonfinal correction stays on the same active Letter; automatic derivation and resubmission have distinct source relationships. Authorized source viewers with explicit resubmission capability may create a new Letter and start a fresh execution. New submission should target the currently published version; same-workflow default/alternate authorized workflow behavior remains to settle. Preserve immediate-parent lineage, not copied ancestor lists. Checkpoint configuration plus effective capability controls active editing. A final authorized outcome is immutable even while required delivery remains; neutral completion without approval is valid. Historical access is configurable with bounded policies; no access merely from ancestry or workflow membership. New committed live revisions do not reopen acknowledgement work. Workflow-aware notifications (creator, actual participants, selected accounts/roles) are proposed; delivery/access/eligibility and historical workspace visibility need final contracts.

## Existing behavior

The current eligible-workflows endpoint requires create and submit permissions; it is not a complete workspace membership catalogue. Review-only users can be missing. Current memberships have workflow ID/node ID/required role; My Workflows may show raw UUIDs because names are resolved from a paginated eligibility response. Drafts are workflow-independent until submission. Work queue SQL builds an internal union of draft/review/acknowledgement rows but requires a kind filter; each title is fetched separately through a detail request.

## Proposed backend direction

Expose an authorized workspace list with stable workflow identity, name, effective responsibilities and availability, covering applicable submitters, reviewers and recipients. Decide how former members with outstanding tasks or historical access are represented. An administrator who only manages global resources does not need a fake workflow membership.

Filter workflow-sensitive lists in the backend: work queue, letters, related history and workflow-specific notifications where meaningful. Supply workflow ID and letter title directly in queue summaries; optional kind, search, availability filters and deterministic sorting precede pagination. Counts must match authorized results. The selected workflow ID is not an authorization credential. Check resource visibility on every operation and detail request.

Recommended draft association: record intended workflow at draft creation and validate submission against it. Bind submitted instances to a version separately. Existing submitted records can derive identity from their instance/version; existing drafts require explicit assignment or an unassigned migration state rather than guessing. Copy/correction behavior needs a rule. Decide whether a draft can move between workflows before submission, and what happens after membership is lost.

## Frontend handover constraints

After backend finalization: use workflow ID in route/state and query cache keys; prevent stale results from one workflow appearing in another. Reset list state on workflow switch and handle unsaved edits deliberately. Show no-workflow and unavailable-workflow states. Use one queue table with type labels; retain restriction and inherited indicators. Keep notifications globally accessible when appropriate. See [frontend refinements](frontend-refinements.md) for independent UI work.

## Open decisions

- Workspace visibility rules for historical members, read-only recipients, admins and paused/closed workflows.
- Draft workflow association, reassignment and migration; new-Letter resubmission source visibility and target workflow/version (authority principle agreed in round 12).
- Work queue types, task row identity and availability for the new workflow engine; distinct Letter copies versus multiple tasks for the same Letter, business status versus task completion, and authorized access to lineage/graph inspection.
- Exact filter and list API contracts, including counts and notifications.
- Read-only delivery uses fixed/live references, not independent Letter identities. Personal acknowledgement clears an individual outstanding item without blocking ordinary delivery. Decide authorized historical access and retention, status/revision indicators, inbox versus queue/history, whether later live revisions show a non-task update indicator (they do not recreate acknowledgement work), per-recipient visibility and any explicitly blocking acknowledgement responsibility.
