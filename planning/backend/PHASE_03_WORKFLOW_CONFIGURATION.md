# Phase 03 — Workflow definitions, memberships and operational controls

**Prerequisite:** Phase 02 complete. Read `MASTER_PLAN.md`, requirements §§5–9, 14–17, database §§2.3, 2.5, 3–4, API §5 and endpoint map. Static verification only.

## Objective

Implement reusable, consistent workflow tree and occupancy operations. Execution-dependent structural retirement, replacement-version activation and termination are deliberately finished in Phase 06. Phase 05 will use this phase's route/availability/authorization building blocks.

## 1. Model and invariants

Map workflow definition/configuration entities/repositories. Reuse the Phase 02 workflow-owned read path. Separate workflow, structural version, stable node ID and version-specific parent/required role. Current version by open interval; active node is current version membership not retired; current occupancy by open interval. Historical node rows, occupant intervals, version numbers, role labels and config history remain intact. No rank/role hierarchy or workflow-unit ownership. A user may hold one node per workflow, several workflows, no primary membership. HR cannot participate. Validate active user/unit/role, role match and mandatory capabilities, with special root and eligible origin/reviewer handling per requirements. One connected acyclic tree, exactly one root, unique local request keys, all parent references in same version, no self/cycle/orphans. Build route upward from entry to root. Never use arbitrary role order.

## 2. Configuration and staffing operations

- Create initial workflow as CLOSED with complete tree; explicit reactivation to OPEN after valid clean configuration. Metadata changes require expectedVersion. Version history/current tree and change history responses appropriate to caller; scope and redaction, no Letter contents. Create one version, stable node IDs, version-node rows, eligible occupancies and history/audit atomically. Historical version views must not imply safe later additions existed earlier; retain added/retirement/change times, reconstruct context with history.
- Safe leaf addition: same structural version; validate current parent eligibility to review, role-qualified new occupant, both directly affected scopes (including parent occupant's actual unit), no existing route change, no duplicate membership. Support parent that was previously leaf, preserve historical routes. Add history and audit. No root replacement via safe leaf operations.
- Occupant replacement/fill vacancy and same/cross-workflow swaps: shared authorization guard, lock both workflow rows sorted; validate roles, account status, grants and both destinations, all affected units, expected occupant/version. Close old intervals before opening new; atomic all-or-nothing, preserve node IDs and historical actors. Pending work derives current occupant, no assignment rewrite or grant copying. Snapshot actual old/new affected units and reason in history and audit. Keep previous occupancy if account disabled; safe planned departure requires eligible successor or legitimate retirement (Phase 06). No automatic substitutes.
- Eligible workflow query for current user: memberships independent of role/unit; creator and submit capability plus route eligibility/current availability and mode/pause. Return only own safe details and meaningful availability reason, no unrelated private user info. Provide reusable definition-domain route/availability functions to resolve exact version-node IDs for submission. Distinguish eligibility from currently available path.

## 3. Operational controls

- Implement open/draining/closed mode and independent SU/HR active pauses. Draining SU-only, stops new submission not progression; end-draining does not clear pauses. Pause authority-class records independent; HR only if delegated and all affected units covered, SU alone lifts SU-imposed pause, authorized HR may lift HR-class pause; revoking delegation does not silently clear existing restriction. SU may override HR pause. Check active/unfinished dependencies in affected-unit calculation; use current unit of occupant including unavailable accounts; reliable last known unit on true vacancy, otherwise SU required. Preserve prior modes/history and explicit reasons. No Letter statuses for pause/blocked.
- Path availability helpers check actual required remaining nodes (not completed stages), mandatory capability/account eligibility; block new submissions on affected routes, unfinished work needing unavailable stage only. Sibling paths can proceed. Drafts/reads independent. Terminal acknowledgement not blocked by pause/drain/closed. Do not require root available for independent draft creation.
- Lock/version/audit protocol shared with later execution. Clean-workflow and unfinished dependency queries belong to execution; implement minimal execution-owned query now over instance/step/action baseline tables and reuse in Phase 05/06. Do not invent a duplicate unfinished counter, status or generic dependency table. Activation/leaf retirement and emergency termination endpoints absent until Phase 06, not successful stubs. Reactivation of closed clean workflow may proceed only after validated tree, no automatic reopen of Letters; explicit pause lifts separate.

## 4. API and docs

Implement assigned Phase 03 routes (workflow create/read/history/metadata, safe add, replacement/swaps, drain/end, pause/lift, reactivation, eligible memberships). Defer `activate-version`, `nodes/{nodeId}/retire`, `termination-impact`, `terminate` to Phase 06. Reuse DTO/tree validators and lock methods later. Define scope/permission and state transition rules in project docs; API config/tree examples, expectedVersion/occupant conflicts and control semantics. Update annotations and status.

## 5. Tests to write, not run

Target tree validation/root/cycle and unique membership; scope on parent/new employee; replacement/swaps atomicity and role checks; overlapping pause + drain and authority; disabled node blocking route but not sibling; eligibility query; current/previous version identity. Tests relying on actual execution written once Phase 05/06 provides behavior. Unit tests only pure graph/eligibility decisions if useful, no getters.

## Completion gate

Workflow definition core and staffing/controls implemented; resolved route and current occupant queries available; no unsafe incomplete endpoints. Audit/config history in same transaction. Compile main/test sources, formatting and static checks only. Update docs/status and stop. No actual runtime testing or Phase 04 work.
