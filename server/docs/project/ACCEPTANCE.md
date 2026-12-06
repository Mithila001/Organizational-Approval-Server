# Acceptance evidence and remaining boundaries

This is an evidence index, not a live test report. Results apply to the named tested commits and do not establish that later source changes passed.

## Error-management Phase 2

On 2026-12-06, Phase 2 acceptance passed for the working tree based on `59cf416`. The checkout was built and tested in an isolated temporary copy so the existing application process and local database were not touched. Corrections from evaluation preserve the established concealed `RESOURCE_NOT_FOUND` behavior when a linked Letter is no longer visible, and clamp workflow end timestamps to their row start timestamps to satisfy database ordering constraints even if the system clock moves backward.

| Check | Result |
| --- | --- |
| `mvnw clean spotless:check verify` | BUILD SUCCESS; 38 unit tests and 30 integration tests, zero failures/errors/skips |
| Current report checker | Both Surefire and Failsafe reports matched this run |
| Python verification tooling | 7 tests passed |
| Source routes and runtime OpenAPI | 116 method/path pairs matched; runtime security/contracts validated and committed OpenAPI matched |
| Targeted `LetterMediaIT` after corrections | 10 tests passed |
| Client typecheck, lint, build | Passed; lint reported 23 warnings and no errors; Vite reported a large chunk warning |
| Client graph/recovery/revision scripts | Passed; graph routes 304 checks, revision 10 checks |
| `git diff --check` | Passed |

These checks cover privacy, correlation, transactions, workflow diagnostics, media, reset and recovery through the documented unit/integration/runtime acceptance scenarios. Browser visual/role walkthroughs, deployment readiness, load/performance and multi-instance behavior remain outside this acceptance.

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
- Full dev seed currently creates ACTIVE organization configuration and eight accounts, not workflows or Letter history. See [development](DEVELOPMENT.md).
- New uploads fail closed when scanning is disabled/unavailable; live ClamAV/deployment and restart persistence acceptance remain open. Reset/media coordination is bounded to one application process and its own media root.
- Frontend type/lint/build and authenticated end-to-end/visual verification are distinct. Full role and error-state browser acceptance is not established; see [client guide](../../../client/README.md).
- Production readiness, performance/load and multi-instance behavior are not certified.

Run [bounded verification](VERIFICATION.md) for changes, retain actual test/CI evidence, and update this index only for meaningful acceptance milestones or changed limitations.
