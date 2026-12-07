# Acceptance evidence and remaining boundaries

This is an evidence index, not a live test report. Results apply to the named tested commits and do not establish that later source changes passed.

## Demo-seeding refinement Phase 2

On 2026-12-07, seed implementation and acceptance ran on the current uncommitted working tree. Automated PostgreSQL tests used disposable Testcontainers. The final local reset used only the authorized Docker Compose `oas_dev` database; the backend was then restarted through the non-destructive startup script.

| Check | Result |
| --- | --- |
| Backend full gate | `mvnw clean spotless:check verify` compiled cleanly and passed 54 Surefire tests. Of 33 Failsafe tests, 32 passed; the sole failure identified two resubmission titles whose dash punctuation had been encoded as `?`. After correcting the fixture and adding an exact-title assertion, `-Dit.test=DevelopmentInitializationIT test-compile failsafe:integration-test failsafe:verify` passed all 5 seed tests, and its fresh report check passed. The other 32 integration tests passed in the full run. |
| Current backend report set | `verify_test_reports.py --all` passed: 20 Surefire classes / 54 tests and 15 Failsafe classes / 33 tests, with zero failures, errors or skips. The corrected seed class report replaces the earlier failing report. |
| Python verification tools | 7 tests passed. |
| API inventory and runtime contract | 117 method/path pairs matched; runtime security/contracts validated and committed OpenAPI matched. |
| Client | Typecheck passed. Lint reported 0 errors and 23 warnings. Production build passed; Vite reported chunks over 500 kB. Graph-route (304), workflow-revision (10), workflow-recovery and diagnostic-target checks passed. |
| Full seed configuration | 32 live accounts (31 ordinary, 1 protected), 8 units, 6 business roles, 12 profile fields and 249 profile values. Role assignments: 2 executive, 1 HR manager, 4 unit heads, 2 project managers, 11 reviewers and 11 officers. All accounts are ACTIVE and `must_change_password=false`. |
| Workflow validation and staffing | All 6 definitions validated and published through the backend services; the 37 active checkpoint/version staffing sets match the fixture exactly across all 7 published versions. Orion V1 retains 2 active pinned Letters while V2 is current. |
| Planned Letter scenarios | All 60 initial titles, authors, workflow identities and supplied content facts match the plan tables. Full contains 68 Letter records: 60 originals (9 approved, 9 rejected, 14 neutral, 8 drafts and 20 active originals with pending tasks), 2 linked resubmissions with the exact planned titles and 6 derived Letters. |
| Delivery and preferences | 27 personal receipts acknowledged, 27 open; 145 notifications remain unread; 30 account default-workflow preferences match the six planned workflow groups. |
| Authentication | All 32 accounts logged in directly with the common fixture password, before and after normal restart. No account required a first-login password change. `scripts/check.ps1 -Frontend -SeedAccounts` passed for readiness, protected login, setup, policy metadata and overview. |
| Frontend smoke | Fresh isolated browser showed the 32-account role picker. Selecting Imran Nizam logged in successfully; `/auth/login`, `/auth/me`, default-workflow, workspace, queue-count, queue and Letter requests returned 200, and the dashboard showed his Safety Audit work queue. No browser console errors. |
| Local persistence and state | After normal restart, `oas_dev` retained the final Full counts and exact resubmission titles; both local health checks were UP. Docker `oas-postgres`, backend on 8080 and Vite on 5173 are running. |

The first full integration run exposed fixture text encoding rather than a domain incompatibility. The fixture now preserves the plan's en dashes, and the seed integration test asserts the two resubmission titles. No API contract or valid domain behavior was changed. The backend tests were not rerun as one aggregate after that data-only correction; the affected integration class passed in a fresh targeted run, and all other integration classes passed in the full run. Client lint warnings and the Vite chunk-size notice remain non-blocking. The current local database is the corrected Full showcase seed.

## Identity and notification-recipient refinement Phase 2

On 2026-12-07, the consolidated automated evaluation and focused authenticated browser walkthrough completed on the current working tree. No commit had been created for this work. M-1 login was sampled against the pre-existing shared application, which was running an older backend; all current-code browser writes below used a disposable PostgreSQL 18.4 container, current backend, isolated Vite instance and seeded development accounts. No shared database was changed or restarted.

| Check | Result |
| --- | --- |
| Backend `spotless:check verify` | BUILD SUCCESS; Surefire 54 tests across 20 classes and Failsafe 30 tests across 15 classes, zero failures/errors/skips |
| Fresh backend report validation | Passed for the full gate |
| Python verification tooling | 7 tests passed |
| Source routes and runtime OpenAPI | 117 method/path pairs matched; runtime security/contracts validated and committed OpenAPI matched |
| Migration `SchemaIT` | 3 tests passed: legacy role upgrade retains UUID grants; invalid keys and case-fold collisions fail without changing stored keys, role IDs or grants |
| Client typecheck | Passed |
| Client lint | Passed with 0 errors and 23 warnings; warnings include Fast Refresh export patterns and a `TreeEditor` hook dependency |
| Client build | Passed; Vite reported chunks larger than 500 kB |
| Role/profile key, graph-route, workflow recovery/revision, diagnostic-target and canvas model scripts | All passed after updating stale key assertions |
| `git diff --check` | Passed |
| M-1 browser sampling | Login succeeded against the older shared backend. Malformed role key feedback and employee username guidance were inspected; no form was submitted. |
| Current-code disposable browser | Valid role creation and malformed-key rejection; mixed-case employee creation normalized the username, forced password change completed, and case-variant login succeeded. |
| Scoped recipient editor | A workflow editor without `user.read` searched and selected two ordinary in-scope employees; an out-of-scope search returned no option. Selections remained visible across searches. Cancel discarded provisional selections and reopening allowed reconfiguration; all four recipient sources were configured and applied. |
| Recipient persistence and directory isolation | Draft save and full reload retained the compact recipient summary. Network trace showed scoped `recipient-choices` requests (including selected IDs) and no general user-directory request. |
| Published workflow inspection | Published version opened in inspect mode with no Save control; its existing graph and recipients were not modified. |

The consolidated backend run exposed legacy development fixtures and assertions that still used uppercase role keys or punctuation in usernames; these were aligned with the canonical rules and the final gate passed. The targeted migration tests additionally cover invalid legacy values and case-fold collisions without merging role IDs or grants. The shared M-1 application still returned uppercase role keys and ordered an inactive role among active roles, confirming it was running older backend behavior; that observation is not evidence against the tested source. The M-1 Division Head account had no editable workflow configuration, so the current-code walkthrough used seeded disposable accounts instead. Live browser denial for a protected account and end-to-end delivery/audience deduplication were not independently exercised; the backend acceptance and workflow runtime tests remain the evidence for those invariants. No database reset/reseed, shared service restart, deployment, load/performance or multi-instance acceptance was performed.

The initial `mvn clean spotless:check verify` attempt could not remove a Windows `hsperfdata` file under `target`; no process or file was stopped or deleted. The documented non-clean `spotless:check verify` gate then passed. Client lint warnings and the Vite chunk-size notice are recorded above; no baseline comparison was performed. An extra, undocumented `check-staffing-model.mjs` invocation could not resolve an extensionless TypeScript import under Node's required strip-types invocation; the documented and task-relevant client checks passed.

The subsequent focused correction addresses source-review findings in `ec53de5`: exact selected-ID lookup, popup validation and cancellation/inspection, frontend username validation, bootstrap compatibility, and accidental text encoding changes. The previous acceptance results describe the pre-correction implementation; they are not fresh evidence for these fixes. Existing integration tests were extended for the selected-ID blank-search case and initial/existing protected bootstrap behavior. Runtime checks for these corrections remain pending: run targeted `IdentityAdministrationIT` and `WorkflowDefinitionIT`, client typecheck, and a focused authenticated recipient/username walkthrough. No new migration or route shape is introduced. See the updated API contract prose.

## Error-management Phase 2

On 2026-12-06, Phase 2 backend acceptance passed for the working tree based on `d2c10ba` with the profile compatibility correction recorded in [the implementation handoff](https://github.com/Mithila001/Organizational-Approval-Server/blob/64f227c7e33bd746b2c85873727322fbeb5337fa/planning/error-management-completion/PLAN.md). The first full run found that a self-service write to a non-writable profile field returned `INVALID_PROFILE_VALUES`; the established HTTP contract expects `INVALID_REQUEST`. The correction restored that code for the concealed/non-writable case while preserving `INVALID_PROFILE_VALUES` for profile-value validation. The existing acceptance assertion was retained.

| Check | Result |
| --- | --- |
| `mvnw spotless:check verify` | BUILD SUCCESS; Surefire 52 tests across 19 classes and Failsafe 30 tests across 15 classes, zero failures/errors/skips |
| Targeted `BackendAcceptanceIT` after correction | 1 test passed; zero failures/errors/skips |
| Fresh report checker | Both current Surefire and Failsafe reports matched the full run |
| Python verification tooling | 7 tests passed |
| Source routes and runtime OpenAPI | 116 method/path pairs matched; runtime security/contracts validated and committed OpenAPI matched |
| `git diff --check` | Passed |

These checks cover typed error definitions, database write conflicts, scoped not-found behavior, profile atomicity, actual HTTP/filter behavior, workflow diagnostics, worker logging, transaction/recovery behavior and runtime API alignment through the documented backend acceptance scenarios. No frontend files or checks were in scope. Browser visual/role walkthroughs, deployment readiness, load/performance and multi-instance behavior remain outside this acceptance.

## Frontend error-management Phase 2 (sampled)

On 2026-12-07, Phase 2 browser and build verification ran against the working tree based on `d8efa1b` plus the uncommitted dark-pagination foreground correction. It used the local M-1 accounts and existing `oas_dev` data. No database reset/reseed, business write, backend suite or dependency installation was performed. Existing Vite (Node PID 24540), Java backend (PID 24740) and `oas-postgres` services were reused; duplicate start attempts were refused by the repository scripts, and no user service was stopped.

| Check | Result |
| --- | --- |
| `npm run typecheck` | Passed |
| `npm run lint` | Passed with 0 errors and 23 warnings (Fast Refresh exports and one legacy `TreeEditor` hook dependency warning) |
| `npm run build` | Passed; Vite reported chunks larger than 500 kB |
| Graph route, workflow recovery/revision, profile key, role key and diagnostic target scripts | All passed |
| M-1 login and `/auth/me` | `POST /auth/login` and `GET /auth/me` returned 200 in an isolated browser context |
| Authorized missing Letter | Actual `application/problem+json` 404 with `RESOURCE_NOT_FOUND` rendered “Resource not found” and a Retry action; Retry repeated only the GET and returned 404 |
| M-1 Letter/profile screens | Own empty draft stayed non-submittable; profile-field list and configuration dialog loaded. One M-1 HR account had no personal workflow |
| Desktop/theme review | 1440×900 Letter draft and 1920×900 system overview reviewed; active pagination text measured 6.18:1 on dark surface and 6.14:1 on light after using the semantic theme foreground |

No M-1 human task or workflow draft was available for diagnostic preview, decision, media, stale-version or authority-change checks. Duplicate/reason conflicts, ambiguous mutation outcomes, 5xx/network failures and refresh/revocation outages were not forced because they would require writes or disrupting the shared development service without a designated disposable database. These flows remain unverified; the browser sample is not full role-matrix acceptance. No application JavaScript errors occurred on the successful login/profile/Letter screens; the intentional 404 appeared as a failed network request in the browser console.

## Backend upgrade

The [recorded upgrade handoff](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/planning/backend-upgrade/STATUS.md) identifies tested commit [90cb6e7](https://github.com/Mithila001/Organizational-Approval-Server/commit/90cb6e73d395a43811b648fa3127a42ba141e89a) and [GitHub Actions run 46485396472](https://github.com/Mithila001/Organizational-Approval-Server/actions/runs/46485396472), job 142083469303, as successful. According to that record, the run used Java 25 and disposable PostgreSQL 18.4 Testcontainers.

| Recorded check | Result at tested commit |
| --- | --- |
| Maven spotless:check verify | BUILD SUCCESS |
| Surefire | 31 tests, 16 classes; zero failures/errors/skips |
| Failsafe | 28 tests, 15 classes; zero failures/errors/skips |
| Python tooling tests | 7 passed |
| Source and runtime API inventory | 111 operations matched; normalized OpenAPI matched |

The handoff also records Windows checks at 3aee620 on December 1: native launch/health, authorized setup recovery and authenticated smoke, and isolated runtime API comparison passed after resolving the documented local prerequisites. Skipped-test packaging was preparation, not new full acceptance evidence. See the pinned handoff for command exits, fixture limits and exact context. CI artifacts may expire. Recheck the current checkout's actual CI and affected source; don't reuse a historical green result after relevant changes.

Earlier release verification: [historical Phase 07 report](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/server/docs/project/PHASE_07_ACCEPTANCE.md).

## Current boundaries

- Legacy workflow/Letter data is retained/non-admitting; no automatic in-flight migration to DAG.
- The local Ceylon Axis seed defines 31 ordinary employees across eight units and six roles, plus the protected account, six workflows and 60 initial Letter scenarios. The seed integration test runs on disposable PostgreSQL and exercises 68 Full Letter records, including two linked resubmissions and six derived follow-ups. See [development](DEVELOPMENT.md).
- New uploads fail closed when scanning is disabled/unavailable; live ClamAV/deployment and restart persistence acceptance remain open. Reset/media coordination is bounded to one application process and its own media root.
- Frontend type/lint/build and authenticated end-to-end/visual verification are distinct. Full role and error-state browser acceptance is not established; see [client guide](../../../client/README.md).
- Production readiness, performance/load and multi-instance behavior are not certified.

Run [bounded verification](VERIFICATION.md) for changes, retain actual test/CI evidence, and update this index only for meaningful acceptance milestones or changed limitations.
