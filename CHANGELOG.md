# Changelog

## 0.1.0-alpha.1

- Introduces organizational units, user administration, scoped HR and delegated permissions.
- Supports hierarchical Letter workflows, staffing handovers, review and decisions, linked corrections, immutable revisions, acknowledgements and private attachments.
- Includes personal queues, notifications, audit history, Windows setup scripts and MIT licensing.

### Limitations

Alpha maturity. Backend verification covers representative workflows, authorization and concurrency cases. Frontend integration coverage remains partial across roles and error states. [Acceptance evidence and current boundaries](server/docs/project/ACCEPTANCE.md)

Application-wide work remains to add appropriate client-side validation, clear feedback and contextual tooltips wherever forms need them. Server validation remains authoritative.

Workflow administration needs UI/UX improvement: role permission checkboxes do not explain that an individual workflow scope also limits access. A user can have every workflow permission yet be unable to create or manage workflows when their scope is empty; creation currently requires All workflows scope, while the Super User cannot create ordinary workflows directly. Make these restrictions and the steps to configure access clear, including the broader effects of All workflows scope. Review whether backend authorization and scope rules should change to support the intended administration experience; any change requires an explicit decision on protected authority and security before implementation.

Workflow Notification recipient configuration now uses recipient-source checkboxes and searchable role/employee selection instead of a raw JSON editor. This is an interim frontend refinement; the existing selector format, validation, and delivery behavior remain unchanged. Further evaluation is needed for the meaning and usefulness of each recipient source (especially actual participants and workflow-staffed roles), recipient discovery for workflow editors without employee-directory access, retained or inaccessible recipient labels, role and account selection at scale, and clear feedback for audience limits, unavailable recipients, reference permissions and personal acknowledgement. Test mixed sources, derived Letters, staffing changes, duplicate recipients, read-only versions, draft recovery and both themes in an authenticated browser. Review any proposed authorization or delivery changes explicitly before implementation.

Role keys require uppercase while profile field keys require lowercase, an inconsistent convention that needs review. Any future standardization must account for existing stored keys and references, API clients and configuration compatibility.

#### Frontend inspection: future work

These are observations and requests from application inspection, not verified defects or approved changes to existing security and workflow rules. Investigate current behavior and resolve any specification conflicts before implementation.

- **Keyboard and forms:** Support appropriate keyboard actions for OK and similar buttons. Review inputs and labels across the frontend to prevent password managers such as Bitwarden from incorrectly offering autofill; allow appropriate autofill on the login page.
- **Roles and permissions:** Replace the generic “Invalid Request” on role creation with the specific reason. Move role editing to a separate page and consider a step-by-step role creation and permission assignment flow to reduce accidental creation without permissions. List inactive roles after active roles.
- **Employees and Letters:** Significantly improve the Employee page and Letter page UI/UX. Improve the visibility and presentation of Letter revisions. Investigate whether users can delete draft Letters, what permission is required, and how the frontend should expose it.
- **Dropdowns and actions:** Review dropdowns that contain pagination and remove that interaction in favor of a usable selection experience. For actions a user's role can potentially use but current configuration or authorization prevents, keep the action visible and disabled with a clear reason where appropriate; for example, New Workflow. Review disclosure and authorization rules before applying this consistently.
- **Workflow designer:** Consider enabling “Continue original Letter” by default where applicable. Allow workflow arrows to connect to any side of a node. Investigate the legend area remaining expanded after validation errors disappear until refresh. Improve validation success/error presentation and messages. Review whether requiring End nodes in every scenario creates unnecessary canvas clutter and whether the concept should change.
- **Workflow selection:** When a user has exactly one assigned workflow, open the application in that workflow after login. Remember the selected workflow for the browser session across logout and login, while checking that it remains available to the current user. This request differs from the no-auto-selection direction in the earlier [UI refinement plan](planning/ui-refinement/PLAN.md); resolve the intended behavior before implementation.
- **Notifications:** Provide a way to open the related Letter or content page from a notification when available and authorized.
- **Usernames:** Review and enforce a more consistent backend username standard, including compatibility with existing accounts and clients.

The original release's validation-only upload path has been superseded in the current backend: new uploads fail closed when scanning is disabled or unavailable. Production requires real malware scanning. Full Docker deployment, persistence across container restarts and scanner-backed operations remain unverified. Production readiness has yet to be established.

### GitHub release

**Title** — Organizational Approval System v0.1.0-alpha.1

**Tag** — `v0.1.0-alpha.1` (prerelease)

**Notes** — The first alpha demonstrates hierarchical Letter approval from draft through review, decision and acknowledgement, with delegated administration and a traceable revision history. The Windows setup guide includes a sample organization and accounts for evaluation. Production deployment and real scanner verification are deferred.

Future versions follow Semantic Versioning. Use `0.1.0-alpha.2` for subsequent alpha improvements, `0.1.0-beta.1` for the first beta, `0.1.0` for the first non-prerelease in this series and `1.0.0` for the first stable major release.
