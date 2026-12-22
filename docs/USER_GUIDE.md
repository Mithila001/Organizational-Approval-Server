# Using the Organizational Approval System

OAS helps organizations run selected communication processes without replacing their other business tools. A workflow defines where a Letter goes, who can act and what happens after each action. A Letter is the document being communicated; a checkpoint is a responsibility within a workflow, and an occupant is an employee assigned to that responsibility.

This guide uses the local Ceylon Axis engineering and construction showcase. Follow [installation](GETTING_STARTED.md). Full is already active and has published workflows and Letter history; you do not need to configure the organization again.

## Explore the showcase

Use OAS_DEV_SEED_PASSWORD from root .env.dev (disposable default CaeDemo2026A). Sign out before switching accounts.

| Account | Experience |
| --- | --- |
| system (or configured bootstrap username) | Protected overview and policies; no ordinary Letter workspace |
| dilinif | HR Manager — employees, roles, workflows and staffing |
| maliths | Officer — Orion variation/progress submission |
| arjuns | Reviewer — technical review |
| amilar | Project Manager — Orion decisions and acknowledgements |
| anuraw | Executive — variation decisions and circulars |
| hasinir | Reviewer — independent procurement follow-up |
| imrann | Officer — safety-audit corrections |

The six workflows cover recurring expense claims and management circulars, two Orion project processes, Atlas technical clearance and a temporary safety audit. Each account sees only its authorized work and documents.

## Set up an organization from scratch

Use Initialization only on a disposable local database when you want to experience initial setup. Sign in as the protected account with bootstrap credentials, change the temporary password and sign in again. Configure the organization, units, roles, capabilities, delegation, profile fields and policies as required. Resolve readiness checks and finalize setup.

An authorized ordinary administrator can then provision employees and create workflows. Each ordinary account has a primary unit and role; capabilities, individual permissions and administrative scope determine authority. Role names do not grant permissions by themselves. The protected account is separate from ordinary participation.

## Configure a workflow

Sign in as an authorized workflow administrator such as Dilini. For a process between a site and engineering office:

1. Create a workflow draft with a meaningful name.
2. Add an Entry for submission, Human checkpoints for review/decision and explicit End destinations for actionable paths. Add Passive delivery or Workflow notification for information distribution where needed.
3. Configure Human actions, editing behavior, required roles and eligible occupants.
4. Connect action signals. Specify the continuing route for the original Letter; an additional actionable destination creates an independent derived Letter. Configure rejection routes and recipients.
5. Validate the definition, correct blocking diagnostics, publish with complete staffing, and enable admission as appropriate.

Published definitions are immutable; a changed process needs a new version, while staffing can change separately. Existing Letters stay pinned to their original version. Multiple occupants can share a task, but only the first valid action completes it.

## Submit and process a Letter

Use **Staff Expense Reimbursement** for a straightforward example.

1. Sign in as maliths, select the expense workspace, create a Letter or open a draft. Enter a subject and description. Save until ready, then submit through the Entry.
2. Sign in as isurim or mohameda. In the same workspace, open the submitted Human Task in Work Queue. If editing is allowed, commit corrections with Verify, or Reject when the claim cannot proceed.
3. If verified, sign in as shanakag. Open Finance approval and approve or reject. The continuing route reaching End establishes the final outcome. OAS records the decision, not the payment.
4. Return to the creator account to inspect the Letter and its notification.

Finalized Letters cannot be reopened for editing. An eligible user can create a fresh linked resubmission according to the configured version policy. A nonfinal rejection can also move forward to a correction responsibility, as in the Annual Safety Audit.

## Work Queue, Letters and notifications

- **Work Queue** shows outstanding drafts, shared Human Tasks and personal acknowledgements.
- **Letters** shows authorized documents and delivery references, including completed history.
- **Notifications** shows contextual messages across workflows. Reading a notification is different from acknowledging a delivery.
- **Revision history** retains committed content and decisions. Snapshot delivery shows the originally delivered revision; live delivery follows permitted committed changes.

For another example, an Executive submits a Management Circular and a project manager receives an acknowledgement task. The original is already complete. In Orion Weekly Progress Report, the separate procurement follow-up can remain pending after the report has been distributed.

Attachments require a ready scanner when scanning is enabled. If an operator explicitly disables scanning, otherwise valid uploads are accepted without a malware verdict. See [scanner configuration](operations/DEPLOYMENT.md#scanner). See [business specifications](README.md#product-specifications) for exact rules and [known limitations](../CHANGELOG.md#limitations) for the alpha's current boundaries.
