# First alpha release finalization

Goal: publish a coherent, runnable showcase, not a production-certified system. Avoid major feature development. Resolve meaningful defects, record known limitations and preserve backend authority. Leave the local seed login helper unchanged until the final release preparation.

## 1. Documentation Phase 2

Phase 1 rewrites the developer README and user guide, consolidates local setup/troubleshooting, moves the shared glossary and client API integration guide, preserves root PRODUCT.md and DESIGN.md for Impeccable, consolidates historical evidence, and adopts PolyForm Noncommercial 1.0.0. Verify rather than assume completion:

- Inventory the actual checkout and review the documentation diff. Check relative links, heading anchors, HTML screenshot placeholders and moved-document references, including skills and scripts. Run `python scripts/check-docs.py` and `git diff --check`; the checker does not cover HTML links or anchors.
- Compare commands, environment keys, profiles, versions, seed counts, usernames, workflow scenarios, role/permission assumptions and setup requirements with source and runtime. Verify the root README installation sequence on a clean disposable setup.
- Verify license text and project-owned Maven/npm metadata, remaining MIT references, dependency and vendored-tool notices, rights to relicense project-owned code and GitHub release license presentation. Preserve third-party terms; prior MIT grants are not revoked.
- Confirm docs, AGENTS.md and skills remain usable; PRODUCT.md, DESIGN.md and tool sidecars retain their expected formats and root paths. Review against the Approachable Professional conventions in the engineering standards.
- Do not modify domain behavior, reset the existing database or change login UI during documentation verification. Report discrepancies separately.

## 2. Focused functional and visual acceptance

Use the new Full fixture or an isolated disposable database for mutations. Sample protected setup, HR configuration, creation/review/decision, read-only delivery, independent derived work, correction/resubmission, notifications and default workspace behavior. Check light/dark themes at representative desktop sizes (1440x900 and 1280x720; narrower where practical), keyboard/focus, errors, authorization and navigation. Do not change correct backend contracts for UI convenience.

Reconcile earlier frontend issues against current source:
- Actual save/recovery/leave/conflict/staffing flows; lost responses, required/optional/off reason policy, stale validation, remote permission changes and cancellation. Never silently retry an uncertain write.
- Scoped role/occupant and notification-recipient pickers; cross-unit discovery with a suitably authorized restricted account, selected-name retention, apply/reload and published inspection. Verify contextual breadcrumbs, deep links, personal receipts and protected/unauthorized access denial.
- Actual UI error states: duplicate/reason conflict, 5xx/network/refresh/revocation, safe feedback and deliberate recovery. Prior identity/recipient follow-up corrections need current-code verification.
- Canvas: source plus/handle pointer access after multiple edges (T01/T07); multi-signal Human picker selection and Cancel, direct single-signal Entry (T02); invalid/self/cycle/duplicate/no-action/terminal routes and supported graph bounds (T03); nonzero source/destination popup and valid reconnection (T04); label/segment geometry, reset and adverse layouts (T08).
- Canvas gestures: current full viewport signed-coordinate camera, pan/zoom/fit, palette insertion without camera jump, selected-edge reconnect, multi-select/undo, Escape/native input behavior, blur/lost capture (T14), published layout persistence, and camera/keyboard behavior. Recheck after the later owner-driven camera change; historical tests do not prove current behavior.
- Canvas concurrency/recovery (T17/T18), authorized staffing discovery (T19) and large-graph responsiveness (T20). Test 100 nodes/400 edges with disposable data where practical; no performance certification required.
- Revisit unresolved improvement observations in the [pre-cleanup changelog](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/CHANGELOG.md#frontend-inspection-future-work) and [UI guidelines](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/client/docs/UI_GUIDELINES.md). Fix only meaningful showcase defects; explicitly defer larger redesigns. Do not reopen authorization policy or End-node semantics without owner approval.

Historical details: [UI refinement matrix](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/PLAN.md), [correction matrix](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/CORRECTIONS.md), [UI status](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/ui-refinement/STATUS.md), [canvas plan](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/workflow-canvas/PLAN.md), [canvas evidence](https://github.com/Mithila001/Organizational-Approval-Server/blob/0a2d14a7644e487f8b5f1714959035d2465a6b04/planning/workflow-canvas/STATUS.md). These records preserve exact requirement IDs, reproduction steps and previous results, not current requirements.

## 3. Deployment and operational verification

Use an isolated demo target. Validate Compose configuration, private database role, unique credentials, signing keys, backend startup, frontend build and serving, reverse proxy/API origin, readiness and authenticated operations. Verify container restart persistence and environment isolation. Use real ClamAV for upload validation if available; record unverified cases and never permit unscanned uploads. Do not use the development Full runner against deployment data. A remotely accessible demo is optional; otherwise describe the release as a local showcase.

## 4. Presentation and release

After functional refinement, capture four real screenshots (dashboard, workflow designer, Letter workspace, organization administration) and fill the README's 2-by-2 layout. Do not fabricate captures. At the final step remove visible seed information from the development login page as requested by the owner; retain manual local fixture login and keep deployment bundles free of fixture credentials.

Run final gates on a named candidate revision: fresh setup/seed on authorized disposable data, representative end-to-end browser flow, current backend tests and OpenAPI/route checks, frontend checks, docs checker, secret/unnecessary-file review and CI via the PR to main. Record commands, actual results, revision, limitations and unresolved items. Resolve or explicitly defer outstanding items; do not mark untested behavior passed.

Prepare release notes. After owner approval, merge the intended candidate into main, verify applicable CI and publish tag/prerelease `v0.1.0-alpha.1`. No production readiness claims or unrelated feature work. Consolidate verification evidence and remove completed active plans after release acceptance.
