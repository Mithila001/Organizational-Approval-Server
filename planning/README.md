# Planning and historical records

Create a plan only for a significant change that benefits from coordination or cross-session continuity. Small fixes do not need a planning directory entry.

For a larger initiative, create a short `planning/<change>/PLAN.md` with intended behavior/delta, scope, affected contracts, meaningful acceptance criteria and execution order. Add temporary STATUS.md only when resuming across sessions requires it; replace stale progress rather than appending a diary. Plans do not authorize unrelated changes or override approved current specifications.

On completion, consolidate approved behavior into [living specifications](../docs/README.md#product-specifications), record enduring decisions where justified, retain verification evidence, and remove completed temporary work from the active checkout. Keep an archive only if it has demonstrated ongoing reference value.

## Active work

- [Identity and notification-recipient refinement — Phase 1 implementation](identity-recipient-refinement/PHASE_1_IMPLEMENTATION.md) and [Phase 2 evaluation](identity-recipient-refinement/PHASE_2_EVALUATION.md). Scope B02–B05; keep the evaluation separate from implementation.
- [UI refinement](ui-refinement/STATUS.md) and [workflow canvas](workflow-canvas/STATUS.md): retain the remaining acceptance records; source implementation alone is not integrated acceptance.

## Historical sources (read only for a specific unresolved detail)

Original files are preserved through these commit-pinned links. They contain earlier proposals, superseded rules and one-time phase/model/testing instructions, not current work. The current specifications and API/engineering guides are the normal development path.

- [Completed backend error-management implementation and acceptance handoff](https://github.com/Mithila001/Organizational-Approval-Server/blob/64f227c7e33bd746b2c85873727322fbeb5337fa/planning/error-management-completion/PLAN.md); current evidence is in the acceptance index.
- [Original baseline and seven-phase plan](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/planning/README.md)
- [Five-phase backend upgrade, agreed requirements and handoff](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/planning/backend-upgrade/README.md)
- [Backend upgrade acceptance/Windows evidence](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/planning/backend-upgrade/STATUS.md); see [current acceptance evidence index](../server/docs/project/ACCEPTANCE.md)
- [Architecture decision discussions](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/docs/architecture-discussion/README.md)
- [Frontend design discussion](https://github.com/Mithila001/Organizational-Approval-Server/blob/7246db2c3344b2687c8e3e09e23079e846ad75ca/docs/frontend-discussion/README.md)
- [First-release implementation and acceptance reports](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/server/docs/project/IMPLEMENTATION_STATUS.md) and [Phase 07](https://github.com/Mithila001/Organizational-Approval-Server/blob/f1bff1f69cf8c20e80894e956aacc00f49bef895/server/docs/project/PHASE_07_ACCEPTANCE.md)

The archives retain exact prior requirement IDs and trade-offs. If a material ambiguity remains, inspect the relevant finalized decision, not an earlier proposal, and confirm before changing business behavior.
