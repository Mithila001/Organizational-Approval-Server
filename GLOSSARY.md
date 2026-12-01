# OAS glossary

Use these terms consistently in requirements, code, API names and UI. Definitions describe domain meaning, not every implementation detail. See [product specifications](docs/README.md#product-specifications) for rules.

## Identity and governance

| Term | Meaning |
| --- | --- |
| Ordinary account | Independent organizational identity with one role and one unit. Accounts are not linked by physical person. |
| Super User | Protected system principal outside ordinary role/unit membership and workflow participation; not a wildcard Letter reader. |
| Organizational unit | Account's organizational membership; not a workflow or permission bundle. |
| Role | Shared capability defaults; its name (including HR) has no inherent authority. |
| Capability | Assignable permission to attempt a kind of operation; contextual authorization is still required. |
| Permission override | Individual ALLOW or DENY of a capability; absence means inherit from role. |
| Delegation | Explicit authority to manage permitted targets or modify allowed capabilities; possession of a capability is not delegation. |
| Administrative scope | Allowed units or workflows for administration, independent of participation/content visibility. |
| Protected operation | System-principal-only operation, not an ordinary assignable capability. |
| Reason policy | Organization-wide REQUIRED, OPTIONAL or OFF reason setting for a supported operation; separate from audit and confirmation. |
| Business audit | Durable attributed operational/security event in the database; distinct from technical logs. |

## Workflow and content

| Term | Meaning |
| --- | --- |
| Workflow identity | Stable named process across its versions (not a version or an instance). |
| Workflow version | Graph definition; immutable after publication, apart from separate staffing/operational state. |
| Checkpoint | Configured responsibility/destination in a directed acyclic graph (DAG), not an account or a Letter. |
| Entry | Eligible starting purpose for new submission. |
| Human checkpoint | Configured acting responsibility with allowed actions and contextual editability. |
| Occupant | Account assigned to a checkpoint; individually eligible only with required role and complete capabilities. |
| Staffing | Version-specific mutable checkpoint assignments; not structural graph editing. |
| Coverage | Existence of fully eligible occupants for required reachable responsibilities. |
| Human task | Outstanding shared responsibility on an active Letter; distinct from the Letter and from a personal acknowledgement. |
| Trusted signal | Typed result of an authorized business action that determines configured routing. |
| Continuing destination | Designer-selected applicable actionable or END destination retaining the original Letter identity. |
| Letter | Business document with its own identity, lifecycle and content history. |
| Draft | Creator-owned, unsubmitted Letter bound to a workflow identity. |
| Revision | Immutable committed snapshot of a Letter's content and attachment associations. |
| Execution instance | A Letter's active/ended execution pinned to a published version. |
| Derived Letter | Independent Letter/instance created for an additional actionable branch with immediate-parent provenance; not a delivery. |
| Execution group | Related executions created by branching; completion is independent of individual Letter outcomes. |
| Active correction | Forward action on the same active Letter and instance, not a draft or a new submission. |
| Resubmission | Fresh authorized Letter and execution based on a finalized source; not reopening or transferring the source. |
| END | Explicit terminal destination for an actionable path. |
| Letter outcome | Final approved, rejected or neutral completion (exceptional termination is separate); not acknowledgement or group completion. |
| Current / draining | Current version admits ordinary new work when enabled; draining versions retain pinned unfinished work. |
| Suspension / termination | Reversible pause versus exceptional permanent stop of unfinished affected work; neither rewrites history. |

## Personal work and visibility

| Term | Meaning |
| --- | --- |
| Passive delivery | Read-only delivery of a Letter reference, not a new editable Letter. |
| SNAPSHOT | Delivery pinned to the exact originally delivered revision. |
| LIVE | Delivery following permitted committed revisions of the same Letter. |
| Notification | Own contextual message; may be notification-only or carry explicit authorized reference. |
| Acknowledgement | Personal non-blocking obligation for a delivery or notification; notification-read is a separate action. |
| Workspace | Personal context for a stable workflow identity, across relevant current/draining/history relationships. |
| Work Queue | Unified outstanding drafts, human tasks and personal acknowledgements; each row identifies a responsibility, not just a Letter. |
| Letter collection | Authorized accessible documents/references; not the unfinished Work Queue. |
| Visible revision | Revision the caller may actually read in a given context; the basis for search, counts and attachments. |
| History-only workspace | Retained authorized historical relationship without current staffing/submission rights. |
