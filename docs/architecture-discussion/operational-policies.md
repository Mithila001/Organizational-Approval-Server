# Operational policies and application metadata

**Status:** Reason modes and backend ownership agreed; detailed policy architecture open.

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

## Open decisions

- Which operation keys belong in the configurable catalogue?
- Can every listed action use all three modes, or are some requirements protected (e.g. termination or rejection)? No protected minimum has been accepted yet.
- In OFF mode, reject unexpected reasons or ignore them? Recommended: document one consistent rule.
- Global versus per-workflow policy. Start with organization-wide defaults unless a concrete requirement needs workflow-specific configuration.
- Where policy configuration belongs within the initial setup and normal operation lifecycle; how metadata refresh occurs after a change.

Relevant code: `letter/LetterController.java`, `orchestration/LetterLifecycle.java`, `user/IdentityAdminController.java`, `workflow/WorkflowController.java`, `workflow/execution/AcknowledgementController.java`, `db/migration/V1__baseline.sql`.
