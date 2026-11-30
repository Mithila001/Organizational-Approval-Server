# Operational policies and application metadata

**Status:** Round 16 — organization-wide configurable reason policy, Super User ownership and backend runtime metadata direction agreed. Exact operation keys, defaults and contracts follow final capability review.

## Existing behavior

Reasons are presently hardcoded per action in request validation and services, and sometimes in database constraints. For example, rejection requires a nonblank reason in `LetterController`, `LetterLifecycle`, and the review_actions check constraint. Administrative operations such as transfer, role change, password reset, workflow rename, replacement, pause and termination also require reasons. Verify/approve and some ordinary creation/edit operations do not. The existing acknowledgement policy is already configurable for future outcomes.

## Agreed requirement

| Mode | Frontend | Backend |
|---|---|---|
| REQUIRED | Show reason field/dialog; mandatory | Require a nonblank valid reason |
| OPTIONAL | Show reason field/dialog; may be omitted | Accept valid reason or absence |
| OFF | No reason field/dialog | Reason is not part of normal action |

The backend owns the policy and the frontend retrieves effective metadata on authenticated startup. Audit recording is a separate concern and continues irrespective of the configured mode. Do not redesign the audit subsystem as part of this feature. A destructive action may still need a separate confirmation even when reasons are OFF.

## Proposed architecture

Use a server-owned catalogue of known operation keys and defaults rather than arbitrary organization-created action identifiers. Store overrides in a small policy table (or equivalent typed configuration), with a version or revision. Expose a read-only authenticated effective metadata response; restrict policy changes to authorized administration. Route validation through a reusable policy service at the business-operation boundary. Request DTOs and database constraints must be compatible with all permitted modes; preserve data integrity without hardcoding contradictory reason requirements.

Illustrative metadata (not a finalized contract):

```json
{
  "reasonPolicies": {
    "user.transfer": "OPTIONAL",
    "workflow.rename": "OFF",
    "letter.reject": "REQUIRED"
  }
}
```

The frontend uses metadata to render reason inputs; the backend checks the latest policy on every action. Handle stale configuration gracefully (refresh metadata and retry only with user intent). Do not accept a client-provided policy as authority. Retain bounded text validation; normalize blank optional values to absence.

## Round 16 — Operational policy closure (2026-11-30)

| ID | Agreed decision |
|---|---|
| OP-01 | Every supported reason-policy operation can use REQUIRED, OPTIONAL or OFF. No permanently REQUIRED reason policy, including disruptive operations. Default selected disruptive operations to REQUIRED. A reason policy controls explanation only; protected authority, confirmation, audit and business validation are independent. |
| OP-02 | Reason policies are organization-wide, not per workflow/version or employee. No layered override hierarchy. |
| OP-03 | Super User exclusively manages organization-wide operational policies. Authenticated users receive applicable read-only metadata; ordinary admins cannot change reason policy. |

Selected defaults (illustrative operation vocabulary; finalize full catalogue in capability review): submit/acknowledge/rename OFF; verify/approve/publish OPTIONAL; reject/role change/occupant replacement/workflow suspension/termination REQUIRED. Other supported administrative operations use purposeful defaults, particularly disruptive changes. Emergency account suspension must not depend on simulation; recommend OPTIONAL reason by default to avoid delay. All supported reason modes remain configurable per OP-01. Exact reason catalogue does not need to include every trivial/read-only operation.

Selected engineering direction: server-owned fixed operation keys, defaults and typed policy overrides; validate effective current policy at authorized action boundary, never accept client policy as authority. In OFF mode, consistently reject nonblank unexpected reason input with a structured validation response so stale metadata can be refreshed and user intent reconfirmed; blank optional input normalizes to absence. Keep reason text bounded; remove contradictory unconditional DTO/database reason requirements for configurable actions. Record the reason when applicable, but record required business audit regardless of mode. Do not build a separate audit system. Effective metadata fetched on authenticated startup and refreshed after changes or stale-policy response; include supported capabilities/configuration metadata where relevant and authorized, with per-resource action availability determined by the backend. No secret or protected configuration disclosure. The exact API shape, metadata refresh mechanism, consistency/concurrency and test contract are delegated.

## Historical open decisions (round 16 supersedes resolved product choices)

- Which operation keys belong in the configurable catalogue?
- Can every listed action use all three modes, or are some requirements protected (e.g. termination or rejection)? No protected minimum has been accepted yet.
- In OFF mode, reject unexpected reasons or ignore them? Recommended: document one consistent rule.
- Global versus per-workflow policy. Start with organization-wide defaults unless a concrete requirement needs workflow-specific configuration.
- Where policy configuration belongs within the initial setup and normal operation lifecycle; how metadata refresh occurs after a change.

Relevant code: `letter/LetterController.java`, `orchestration/LetterLifecycle.java`, `user/IdentityAdminController.java`, `workflow/WorkflowController.java`, `workflow/execution/AcknowledgementController.java`, `db/migration/V1__baseline.sql`.
