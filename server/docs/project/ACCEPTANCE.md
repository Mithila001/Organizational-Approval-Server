# Acceptance evidence and remaining boundaries

This is an evidence index, not a live test report. Results apply to the named tested commits and do not establish that later source changes passed.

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
