# Backend upgrade — five-phase implementation handoff

**Prepared:** 30 November 2026. **Repository:** `Mithila001/Organizational-Approval-Server`, `main`. **Reviewed source commit:** `5cce6148e3a71e7229228b8cb1add57196dfe4e2`.

This is the active execution plan for the backend redesign agreed in the November 30 architecture discussions. The current request authorizes preparing and pushing this plan. Backend implementation begins when the owner instructs their local coding agent to execute a specific phase, one selected phase per invocation. This planning commit changes documentation only. It does not claim the redesign is already implemented or tested.

The goal is a coherent, independently usable backend today, with the more capable model doing design-sensitive implementation and a cost-effective model running the necessary verification. The five rows below are the only execution phases. Numbered tasks inside a phase are work order, not extra phases or separate approval checkpoints.

## 1. Run order and model switches

| Phase | Recommended model | Deliverable | Verification budget |
|---|---|---|---|
| [01 — Identity and foundation](PHASE_01_IDENTITY_AND_FOUNDATION.md) | More capable | New authority model, protected system identity, shared authorization/reason/list foundations, additive migration, safe setup gate | One end-of-phase test compilation; at most one narrowly selected test command for a concrete uncertainty |
| [02 — Foundation check](PHASE_02_FOUNDATION_CHECK.md) | Cost-effective | Execute the specified foundation checks; correct mechanical defects; establish usable foundation evidence | One targeted foundation batch, then rerun only failures affected by fixes |
| [03 — Workflow and Letter engine](PHASE_03_WORKFLOW_AND_LETTER_ENGINE.md) | More capable | Versioned DAG, staffing/validation/simulation, atomic Letter actions, independent derivation, delivery and protected runtime | Test compilation; author necessary tests; no full suite or broad experiment loop |
| [04 — Workspaces and operations](PHASE_04_WORKSPACES_AND_OPERATIONS.md) | More capable | Unified scoped queries, profiles, organization setup/reset, policies/overview, durable API documentation and verification tooling | Test compilation and necessary small static checks; no full backend/frontend suite |
| [05 — Backend acceptance](PHASE_05_BACKEND_ACCEPTANCE.md) | Cost-effective; escalate difficult fixes | One consolidated backend regression run, essential API/schema checks, and truthful acceptance handoff | One complete backend verification run for the final candidate; targeted reruns thereafter |

Phase 02 catches foundation defects before they spread through the engine. Phase 05 is bounded acceptance of this backend change, not an open-ended production certification, performance study, or frontend end-to-end campaign. There is no separate phase 0, optional phase 6, or automatic continuation.

The amount of work remains substantial. Fewer phases reduce handoff overhead; they do not justify omitting agreed behavior. Finish the selected phase or report a specific blocker. Do not silently relabel incomplete work as complete to fit a time estimate.

## 2. Mandatory execution rules

1. Read root `AGENTS.md`, this README, `STATUS.md`, and the selected phase. Read the relevant rows of [REPOSITORY_MAP.md](REPOSITORY_MAP.md), then the exact source files named by the phase. Do not reread all historical discussion documents or audit the whole repository on every invocation.
2. Run **only the phase named by the user**. If no phase is specified and the user only asks to start this plan, start Phase 01. After finishing or reaching a real blocker, update `STATUS.md`, report the result, and **stop**. The user switches models and starts the next phase. Never call another agent to execute a later phase in the same turn.
3. Later implementation phases require the previous phase's handoff. Phase 03 requires Phase 02's foundation gate to pass. If that gate is blocked, resolve that gate under the user's selected model; do not skip it. Small remaining documentation notes may be recorded; broken migrations, denied-boundary failures, missing runtime prerequisites and failing required tests are blockers.
4. Keep backend work in `server/`, relevant root deployment/setup scripts, CI, and enduring backend docs. Leave `client/` implementation and frontend test/build tooling for the later frontend task. Document changed contracts in the backend handover.
5. Existing source is evidence of what is implemented, not authority to overrule the final decisions. [AGREED_REQUIREMENTS.md](AGREED_REQUIREMENTS.md) summarizes the superseding decisions and assigns them to phases. Follow its source precedence.
6. Preserve the existing modular monolith, SQL/JdbcTemplate-oriented services, Spring Security, Flyway and media safeguards where sound. The presence of a JPA dependency is not a task to rewrite persistence. No dependency/platform upgrade is part of this plan.
7. More capable implementation phases must write meaningful tests for new invariants, adapt obsolete tests, and leave them compilable. They do not need to execute all those tests. Verification phases execute them. Avoid tests that merely mirror getters, trivial mappings or cosmetic edits.
8. Use actual PostgreSQL for transaction, authorization-change, schema and concurrency tests. Do not substitute H2 or remove assertions/disable Testcontainers to get a green result. Deterministic rule tests may run without Docker.
9. No automatic commits/pushes are needed between phases. Local commits are reasonable if the user's harness convention requires them; inspect only intended changes. **Do not automatically push each phase:** the existing GitHub workflow runs the full backend suite for server changes. Keep CI enabled; publish according to the user's explicit request, preferably after the final handoff.
10. Do not amend unrelated user work, discard changes, force-push, rewrite applied migrations or run a real factory reset as an implementation step. Implementing protected maintenance does not authorize using it against the user's organization.

## 3. Verification cost controls

Use [COMMANDS.md](COMMANDS.md), which is based on the actual Maven, Failsafe, Spotless, Docker and API-check setup in this repository.

| Situation | Required behavior |
|---|---|
| Starting an implementation phase | Check worktree and named prerequisite handoff; inspect only affected files. Do not run the existing full suite to rediscover its baseline. |
| During implementation | Compile only when it resolves a concrete error; normally one final `test-compile` is sufficient. Small formatter application is allowed. |
| Unsure about a critical pure rule | One targeted test command is allowed; name the invariant and why it cannot wait. This is an exception, not an extra full checkpoint. |
| Writing integration tests | Implement them with deterministic fixtures and explicit assertions; compile them; list their intended selectors for the evaluation model. |
| Required check fails | Read the failing test and a small relevant error excerpt; fix the cause. Rerun that test/class plus directly affected checks. |
| Same root cause survives two focused corrective attempts | Stop the retry loop. Record reproduction, expected/actual behavior and suspected boundary; escalate within the same phase. Security/lifecycle defects can require escalation immediately. |
| Network, Java or Docker blocker | Report it as an environment blocker. Do not repeatedly download, rebuild images, enable the scanner, or rewrite application logic to conceal it. |
| Full suite already passed on the exact final source commit | Reuse the evidence. Do not duplicate a local and CI full run just for reassurance. If source changed afterward, rerun what the change can affect. |

Never run unbounded experiments, broad benchmarks, mutation testing, coverage-chasing, repeated `clean` builds, frontend suites, or an unrelated security/refactoring audit under this plan. One final clean verification is allowed to remove stale compiled classes after renamed/removed sources. Report skipped/deferred checks explicitly without claiming they passed.

Keep bulky logs in ignored `runtime/backend-upgrade-checks/`; show a short result and, on failure, the relevant tail. Do not paste complete Maven logs or repeatedly read the full test-report directory into the conversation.

## 4. Local environment and development credentials

- The owner says **Docker is already started**. Verify reachability only when a check needs it. If Docker is unavailable, ask the owner to start Docker Desktop/the engine, explain the command that failed, and wait; do not keep retrying or reinstall Docker.
- The local repository root contains an ignored **`helper.txt`**, referenced by root `AGENTS.md`. The owner explicitly permits reading it for temporary development database names, users and passwords. It is unavailable in this tracked planning snapshot; that is expected.
- Read `helper.txt` as data. Select the required values; do not blindly execute/source its contents. Never print its contents, passwords, tokens, private keys or full credential-bearing URLs in logs, chat, status, fixtures or commits. Keep it ignored. If a necessary value is absent, first use the documented local configuration; ask only for the missing prerequisite.
- Use the checked-in `server/mvnw.cmd` on Windows and `bash server/mvnw` on Linux, with the path/working-directory details in `COMMANDS.md`. Verify the existing Java 25 toolchain; do not upgrade frameworks or system installations as part of implementation.
- Development has a small Docker memory budget. Keep the existing scanner-disabled development default. Do not launch ClamAV solely for routine tests; retain scanner unit/protocol tests and the deployed-profile requirement.
- Use isolated PostgreSQL/Testcontainers databases and temporary media roots for automated checks. Tests must not point to the helper file's working database. Never use `docker compose down -v`, delete the user's media folder, or prune Docker globally to make a test pass.

## 5. Schema and migration decision

Default to forward Flyway changes after existing `V1`–`V3`: Phase 01 identity/foundation, Phase 03 graph/runtime, Phase 04 profiles/governance/read models. Suggested next versions are V4/V5/V6; verify the highest migration number in the local checkout before allocating. A phase can contain more than one migration if dependencies require it; this does not create more phases.

Keep applied migrations immutable. Build and test the new backend on an empty isolated database. Do not infer a lossless tree-to-DAG or active-Letter conversion: the old and new business semantics differ. Preserve old rows until a deliberate supported migration or disposable-development initialization is selected. Mark incompatible legacy workflow definitions non-admitting; do not assign invented routing/finality or silently broaden permissions. An existing installation must not be reported as ready merely because old tables have rows.

The owner previously accepted replacement of obsolete development data. That permits preparing a targeted development initialization path; it does not identify every database/volume as disposable. Inspect the actual target before any destructive action. Prefer a separately named development database when retaining the existing one is easy. If incompatible operational data is encountered, complete code against disposable fixtures, explain the exact mapping gap, and request only the needed data-handling decision. Production data conversion is not implicitly guaranteed by this same-day redesign.

During intermediate phases, unfinished HTTP route families may fail closed with an explicit unavailable error. Do not keep old authorization or tree behavior exposed as a temporary compatibility bypass. Phase 04 must remove temporary implementation gates for completed features and retire obsolete routes deliberately.

## 6. One temporary progress record

Use **[STATUS.md](STATUS.md) only** for plan progress and model handoff. Update it once at the end of the assigned phase, or when a blocker materially changes the next step. It is not a diary and must not become a permanent project-status system.

Record: selected phase and state; concise changes/paths; exact commands and results; tests authored but not run; schema/API decisions the next phase must know; blockers with a concrete reproduction; next permitted phase. Keep only the latest useful handoff, generally under 120 lines. Long command logs belong in ignored runtime output, not Git.

Do not append this upgrade's progress to `server/docs/project/IMPLEMENTATION_STATUS.md`, `PHASE_07_ACCEPTANCE.md`, old phase files, or additional plan logs. Update enduring architecture/API/setup documentation when behavior changes; those files describe the product, not phase status.

After acceptance, all essential facts must live in code, migrations, tests and permanent docs under `docs/` and `server/docs/`. No build, CI check, runtime resource, script or API contract may depend on `planning/backend-upgrade/`, `planning/backend/`, `planning/baseline/`, or `docs/architecture-discussion/`. The user may then delete the plan/discussion records without breaking the project. Do not delete them automatically during these five phases.

## 7. Definition of a completed implementation phase

- All assigned behaviors are implemented or a specific blocker is reported; no hidden stub, permissive fallback or deferred security check.
- Current production and test sources compile; the exact allowed command result is recorded.
- Relevant new tests exist, with deterministic setup and the key expected outcomes.
- Durable API/architecture facts touched by the phase are updated; final documentation reconciliation belongs to Phase 04.
- Temporary `STATUS.md` is current. The final response names the completed phase, verification actually performed, remaining risk, recommended next model and phase, then stops.

Use `IMPLEMENTED — awaiting scheduled evaluation` for implementation-only evidence. Use `PASSED` only for a verification gate actually executed successfully. When a cheap-model agent finds an architectural/security/lifecycle defect, it should preserve the failing evidence and request a more capable model to repair it **within the current phase**, not redesign requirements itself or advance to the next phase.

## 8. Copyable phase prompts

**Start:** “Read `AGENTS.md` and `planning/backend-upgrade/README.md`. Implement Phase 01 only, using its phase file and `STATUS.md`. Docker is already started. You may read ignored root `helper.txt` for development settings; never expose or commit its contents. Follow the limited verification budget, update only the temporary handoff for progress, then stop.”

**Continue with a selected model:** “Execute Phase NN only from `planning/backend-upgrade/`. Read `README.md`, `STATUS.md`, `COMMANDS.md` and that phase file. Confirm its prerequisite from the handoff, follow its verification budget, update `STATUS.md`, and stop. Do not advance to another phase.”

Replace `NN` with 02, 03, 04 or 05. Do not use an instruction such as “continue until everything is finished” while model switching is required.
