# First alpha release finalization

Goal: publish a coherent, runnable showcase, not a production-certified system. Avoid major feature development. Resolve meaningful defects, record known limitations and preserve backend authority. Leave the local seed login helper unchanged until the final release preparation.

## 1. Documentation Phase 2

Repository/source evaluation completed; see [recorded Phase 2 evidence](../../server/docs/project/ACCEPTANCE.md#documentation-refinement--phase-2-2026-12-07). The Phase 1 documentation CI passed and the follow-up repairs the stale heading link, setup guidance, migration descriptions and third-party licensing notices. No business rules, application source, fixtures, login UI or working database changed.

Remaining release-local checks (not passed by this source review):
- Run the documented clean setup and Full seed on an authorized disposable Windows/Docker environment; check sign-in, actual ports and application state. Do not reset the working database for documentation verification.
- Run `python scripts/check-docs.py`, `git diff --check` and inspect final-candidate CI; confirm rendered README and headings after adding real screenshots.
- Confirm the right to relicense project-owned code and any remaining dependency/distribution notices before publication. Check GitHub license presentation on main after merge; earlier MIT permissions remain valid.
- Remove the pre-release `git switch feature-a` instruction when documenting the published tag/default branch.

## 2. Focused functional and visual acceptance

Use the new Full fixture or an isolated disposable database for mutations. Sample protected setup, HR configuration, creation/review/decision, read-only delivery, independent derived work, correction/resubmission, notifications and default workspace behavior. Check light/dark themes at representative desktop sizes (1440x900 and 1280x720; narrower where practical), keyboard/focus, errors, authorization and navigation. Do not change correct backend contracts for UI convenience.

Reconcile earlier frontend issues against current source:
- Reproduce and resolve the documented standalone staffing-model regression import-resolution failure (native Node TypeScript loader); run it as a focused local check and run the frontend gate. Routine CI now checks lint/build and core graph/canvas models only; targeted checks remain available. Do not weaken or remove the staffing assertion simply to make a test green.
- Actual save/recovery/leave/conflict/staffing flows; lost responses, required/optional/off reason policy, stale validation, remote permission changes and cancellation. Never silently retry an uncertain write.
- Scoped role/occupant and notification-recipient pickers; cross-unit discovery with a suitably authorized restricted account, selected-name retention, apply/reload and published inspection. Verify contextual breadcrumbs, deep links, personal receipts and protected/unauthorized access denial.
- Actual UI error states: duplicate/reason conflict, 5xx/network/refresh/revocation, safe feedback and deliberate recovery. Prior identity/recipient follow-up corrections need current-code verification.
- Canvas: source plus/handle pointer access after multiple edges (T01/T07); multi-signal Human picker selection and Cancel, direct single-signal Entry (T02); invalid/self/cycle/duplicate/no-action/terminal routes and supported graph bounds (T03); nonzero source/destination popup and valid reconnection (T04); label/segment geometry, reset and adverse layouts (T08).
- Canvas gestures: current full viewport signed-coordinate camera, pan/zoom/fit, palette insertion without camera jump, selected-edge reconnect, multi-select/undo, Escape/native input behavior, blur/lost capture (T14), published layout persistence, and camera/keyboard behavior. Recheck after the later owner-driven camera change; historical tests do not prove current behavior.
- Canvas concurrency/recovery (T17/T18), authorized staffing discovery (T19) and large-graph responsiveness (T20). Test 100 nodes/400 edges with disposable data where practical; no performance certification required.
- Revisit unresolved improvement observations in the [pre-cleanup changelog](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/CHANGELOG.md#frontend-inspection-future-work) and [UI guidelines](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/client/docs/UI_GUIDELINES.md). Fix only meaningful showcase defects; explicitly defer larger redesigns. Do not reopen authorization policy or End-node semantics without owner approval.

Historical details: [UI refinement matrix](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/PLAN.md), [correction matrix](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/CORRECTIONS.md), [UI status](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/STATUS.md), [canvas plan](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/workflow-canvas/PLAN.md), [canvas evidence](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/workflow-canvas/STATUS.md). These records preserve exact requirement IDs, reproduction steps and previous results, not current requirements.

## 3. Deployment and operational verification

Complete the [containerized demo and Full seed plan](../containerized-demo/PLAN.md) before the final showcase walkthrough. The isolated Docker demo must support explicit Full initialization, normal data-preserving startup and an authorized demo-only reset; development and production databases/volumes remain untouched. Reuse its verified Compose, credential, login, readiness, serving and restart/reset results for release acceptance rather than repeating the same checks. Keep production seed-disabled and never run the development launcher against deployed data. Real scanner acceptance remains separate if not exercised; unscanned uploads must fail closed. A remotely accessible demo is optional; the initial seeded deployment is loopback-only.

## 4. Presentation and release

After functional refinement, capture four real screenshots (dashboard, workflow designer, Letter workspace, organization administration) and fill the README's 2-by-2 layout. Do not fabricate captures. At the final step remove visible seed information from the development login page as requested by the owner; retain manual local fixture login and keep deployment bundles free of fixture credentials.

Run final gates on a named candidate revision: fresh setup/seed on authorized disposable data, representative end-to-end browser flow, current backend tests and one runtime OpenAPI comparison, frontend checks, docs checker, secret/unnecessary-file review and CI via the PR to main. The bounded PR gate runs only when a pull request targets main and is updated; reuse its successful equivalent checks rather than rerunning them locally. Run additional focused checks when relevant. Record commands, actual results, revision, limitations and unresolved items. Resolve or explicitly defer outstanding items; do not mark untested behavior passed.

Prepare release notes. After owner approval, merge the intended candidate into main, verify applicable CI and publish tag/prerelease `v0.1.0-alpha.1`. No production readiness claims or unrelated feature work. Consolidate verification evidence and remove completed active plans after release acceptance.
