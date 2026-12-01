# User guide

OAS routes Letters through configured workflows. Ordinary users work in a workflow workspace; administration and protected system operations are separate.

## Prepare an example organization

Follow [getting started](GETTING_STARTED.md). The Full development seed creates an ACTIVE organization with units, roles and eight accounts, but **no workflows or Letters**. See the [current seed roster](../server/docs/project/DEVELOPMENT.md#full-seed) for usernames and credential settings. Never reseed a working database just to try a workflow.

1. Sign in as the protected system account to configure organization policy and provision ordinary users if necessary. With the Initialization seed, complete password change, readiness and finalization first.
2. Sign in as an authorized workflow manager (the Full seed includes manager). Create an editable DAG with an eligible Entry, Human responsibilities and explicit END destinations. Assign eligible creator, reviewer and approver occupants; configure allowed actions and the continuing routes for supported signals, including rejection. Validate and publish, then enable ordinary admission as appropriate.
3. Sign in as creator. Select the workflow workspace, create a draft, enter content, save and submit through an eligible submission purpose.
4. Sign in as an assigned reviewer (for example reviewer1). Open the shared Human Task in Work Queue, edit only if allowed, and Verify or Reject according to the configured responsibility. A decision and any authorized content changes submit together.
5. Sign in as approver. Take the configured final decision through END. An earlier rejection may route forward to correction instead, depending on the graph.
6. If configured, an eligible recipient opens their delivery/reference and completes their own acknowledgement. Reading a notification is different; acknowledgement does not block finality.
7. Use the Letters collection, receipt context and revision history to view authorized content. An eligible viewer may create a fresh linked resubmission from a finalized Letter when the configured version admits it.

Work Queue lists outstanding responsibilities, including temporarily unavailable work when still authorized. Letters lists authorized documents. A workflow can have concurrent pinned versions; ordinary users select the identity, not the version. Administrators do not automatically receive Letter content. See [workflow and Letter rules](README.md#product-specifications).

Uploads require a working scanner; development defaults to scanner disabled. Existing authorized downloads and ordinary non-upload tasks can still work. Follow [development instructions](../server/docs/project/DEVELOPMENT.md) before testing uploads.
