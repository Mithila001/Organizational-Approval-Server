# Acceptance evidence and remaining boundaries

This is an evidence index, not a live test report. Results apply to the named tested commits and do not establish that later source changes passed.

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
- The full local Ceylon Axis development fixture defines 40 ordinary employees across four units and seven roles, plus the protected account, workflows and 60 Letter scenarios. The sampled M-1 browser evaluation above used existing accounts, not a fresh full seed run. See [development](DEVELOPMENT.md).
- New uploads fail closed when scanning is disabled/unavailable; live ClamAV/deployment and restart persistence acceptance remain open. Reset/media coordination is bounded to one application process and its own media root.
- Frontend type/lint/build and authenticated end-to-end/visual verification are distinct. Full role and error-state browser acceptance is not established; see [client guide](../../../client/README.md).
- Production readiness, performance/load and multi-instance behavior are not certified.

Run [bounded verification](VERIFICATION.md) for changes, retain actual test/CI evidence, and update this index only for meaningful acceptance milestones or changed limitations.
