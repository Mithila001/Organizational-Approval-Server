# User guide

A Letter carries a request or correspondence through a configured approval hierarchy. To try the complete lifecycle, use the [development accounts](GETTING_STARTED.md#development-accounts). With the sample workflow already loaded, start at step 4.

1. As a Super User, create organizational units and user accounts in Administration.
2. Assign roles and capabilities. Use individual grants for exceptions and HR scopes to delegate administration within selected units.
3. Create a workflow with a final approver at the root, intermediate reviewers below and participating employees at the leaves. Assign eligible occupants and open the workflow for submissions.
4. As `staff1`, draft a Letter, choose the Development Approval Workflow and submit it.
5. As `manager1`, find it in your review queue and verify it to forward it to `director`. Intermediate reviewers can also reject with a reason. Editing requires the applicable permission.
6. As `director`, approve or reject the Letter from your queue. The application records the decision against a specific revision.
7. Sign in as a participant assigned an acknowledgement under the outcome policy and complete it from the personal queue.
8. Open history and revisions to inspect actions and content. An eligible origin participant can start a linked correction for a rejected Letter, edit it and submit it again.

Super Users manage protected accounts and HR delegation. HR administrators operate within their delegated scope. Employees submit from eligible workflow positions. Reviewers need the review permission and a current assignment. Staffing gaps, pauses and eligibility changes can block actions to preserve routing integrity. Private attachments and historical revisions are available only to authorized users. Notifications help locate work, and the personal queue reflects current assignments. [Administration reference](../server/docs/api/ADMINISTRATION.md)
