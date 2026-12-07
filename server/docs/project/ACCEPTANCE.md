# Acceptance evidence and remaining boundaries

This index summarizes recorded verification. It is not a live test report. Evidence applies only to the tested source and environment; local working-tree results are not CI evidence for a release commit. The full [pre-cleanup report](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/server/docs/project/ACCEPTANCE.md) is preserved in Git history.

## Latest recorded local showcase acceptance — 2026-12-07

The demo-seeding Phase 2 run used disposable PostgreSQL Testcontainers and the authorized local Docker development database. Tests ran on the then-current working tree, not on a named clean release commit.

| Area | Recorded result |
| --- | --- |
| Backend | 54 Surefire tests passed; 32 of 33 Failsafe tests passed in the first full gate. The remaining seed case found punctuation corruption in two resubmission titles. After correction, all five DevelopmentInitializationIT cases passed in a fresh targeted run; combined reports showed 54 unit and 33 integration tests without failures, errors or skips. The aggregate gate was not rerun after correction. |
| API and verification tooling | 7 Python tests passed; 117 method/path pairs matched and runtime OpenAPI/security checks passed. |
| Frontend | Typecheck and build passed; lint had 0 errors and 23 warnings; large Vite chunk warning. Focused graph/revision/recovery/diagnostic checks passed. |
| Organization | 32 active accounts (31 ordinary + protected), eight units, six ordinary roles, 12 profile fields and 249 profile values. All 32 accounts logged in without a forced password change. |
| Workflows | Six identities, seven published versions and 37 checkpoint/version staffing sets; two active Orion V1 Letters remained pinned while V2 was current. |
| Letters | 68 records: 60 initial originals (9 approved, 9 rejected, 14 neutral, 8 drafts, 20 active), two linked resubmissions and six derived Letters. |
| Delivery | 27 personal receipts acknowledged, 27 open; 145 unread notifications; 30 default workflow preferences. |
| Browser sample | Local fixture picker and Imran's authenticated Safety Audit dashboard/queue worked without application console errors. This was not full role-matrix acceptance. |
| Local restart | Non-destructive backend restart retained counts, titles and credentials; local health checks passed. |

See [development](DEVELOPMENT.md) for current fixture behavior and the [archived seed specification](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/demo-seeding/PLAN.md) for exact planned scenarios.

## Earlier evidence

- **Identity and notification-recipient refinement, 2026-12-07:** recorded full backend gate 54 unit/30 integration tests, API inventory 117 and OpenAPI match; migration tests, client type/lint/build and scoped recipient discovery, save, reload and user normalization sampled in a disposable browser. A later focused correction was not independently verified in that report. See the [detailed record](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/server/docs/project/ACCEPTANCE.md#identity-and-notification-recipient-refinement-phase-2).
- **Error management, 2026-12-06 and 07:** backend full gate 52 unit/30 integration tests passed with a targeted compatibility rerun; 116 routes matched. Client type/lint/build and a real authorized missing-Letter error were sampled; mutation and network-error paths were not comprehensively exercised. See [backend](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/server/docs/project/ACCEPTANCE.md#error-management-phase-2) and [frontend](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/server/docs/project/ACCEPTANCE.md#frontend-error-management-phase-2-sampled).
- **Backend upgrade:** recorded commit [90cb6e7](https://github.com/Mithila001/Organizational-Approval-Server/commit/90cb6e73d395a43811b648fa3127a42ba141e89a) and [CI run 46485396472](https://github.com/Mithila001/Organizational-Approval-Server/actions/runs/46485396472) passed 31 unit and 28 integration tests and API checks. Older evidence is not proof for later source.
- **UI and canvas:** source implementation and several model/browser checks exist, but the latest camera/gesture changes and remaining browser matrix were not fully rechecked. Preserve the [UI refinement report](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/STATUS.md) and [workflow canvas report](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/workflow-canvas/STATUS.md). An earlier tally of 9 PASS, 0 confirmed FAIL and 11 BLOCKED applied to an earlier canvas revision, not the final release candidate.

## Documentation refinement — Phase 2, 2026-12-07

Source baseline: [77da1ff](https://github.com/Mithila001/Organizational-Approval-Server/commit/77da1ff4cd1d75af9fea01094b33a78d6fc2abec). This pass is documentation and license-notice work only, not new application acceptance.

| Check | Result |
| --- | --- |
| Tracked documentation and agent paths | Phase 1 tree contains 95 Markdown files (44 project documents and 51 bundled Impeccable documents). The [documentation workflow run 47841227992](https://github.com/Mithila001/Organizational-Approval-Server/actions/runs/47841227992) completed successfully on the exact baseline; both checker unit tests and `python scripts/check-docs.py` passed in CI. |
| Heading references and placeholders | Reviewed project Markdown heading links; corrected the client architecture reference to the consolidated evidence section. Four labelled cells in the root README's 2-by-2 HTML preview are intentional placeholders, not missing image URLs. Actual captures are pending. |
| Setup, configuration and seed examples | Source review of root scripts, environment template, Vite config, Maven/npm metadata, migrations and the three seed fixtures confirms supported modes, ports, fixture credential, 31 ordinary accounts, eight units, six ordinary roles, six workflows plus Orion V2, 60 initial scenarios, two linked resubmissions and six derived follow-ups. The user-guide reimbursement, circular, progress and correction paths match configured staffing. Clarified pre-release branch selection and container setup; updated migration summaries through V12. These are static checks, not fresh runtime counts. |
| Frontend standalone checks | Previous [identity/recipient acceptance report](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/server/docs/project/ACCEPTANCE.md#identity-and-notification-recipient-refinement-phase-2) records the staffing-model standalone import-resolution failure. Source still contains the extensionless runtime import and frontend CI still invokes the check. Documented it as unresolved; recheck in the release gate. |
| License | Root license matches the SPDX PolyForm Noncommercial 1.0.0 text plus the OAS copyright notice; Maven and root client package/lock metadata agree. Added the Apache 2.0 license and notices from Impeccable engine-v0.1.36, plus upstream MIT texts for the identified platform references and modern-screenshot bundle. Third-party files are not relicensed. GitHub currently reports MIT on the default main branch; no GitHub release exists. Recheck license presentation after authorized merge. Rights to relicense and complete dependency redistribution compliance remain owner review items, not a legal certification. |

Local checkout failed with `Could not resolve host: github.com` during `git ls-remote`. Docker and PowerShell are unavailable in this execution environment. Consequently, a clean Windows install, actual seed/login and scanner/deployment validation, local `git diff --check`, and fresh application tests were not performed. Do not reset the owner's working database to verify documentation. Verify the documented commands on an authorized disposable Windows/Docker setup during release acceptance; inspect documentation CI for the follow-up commit.

## Current boundaries

- Local development seed/restart evidence exists; full container deployment, restart persistence across deployed containers and live ClamAV operations are unverified.
- Uploads fail closed when scanning is disabled/unavailable. Reset/media coordination supports one backend writer process and its private media root.
- Full role and failure-state browser acceptance is not established. Automated gates do not prove every interaction.
- Legacy workflow data is retained as non-admitting; automatic migration of in-flight tree instances into DAGs is not supported.
- Production readiness, load, multi-instance behavior and operational recovery at scale are not certified.

The [release-finalization plan](../../../planning/release-finalization/PLAN.md) owns outstanding release checks. Run [bounded verification](VERIFICATION.md) for implementation changes; record actual commands, revision and results rather than inferring success from older reports.
