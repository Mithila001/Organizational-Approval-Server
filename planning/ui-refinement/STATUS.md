# Correction pass status

Baseline: `0d62d0dab8cc43d9bd3fecdc07dfc31cf6ac0aa8`. See [CORRECTIONS.md](CORRECTIONS.md) and [PLAN.md](PLAN.md).

## In progress — phase 1

Source implementation in `2ead56f324db5234ea3d0cec76c6726ad0a82580`:
- Introduced strictly-newer server revision reconciliation: clean working draft adopts the new definition, dirty/uncertain/pending staffing preserves local work and records a conflict; late older revisions do not overwrite state.
- Added request identity for validation; invalidation accompanies definition edits/history changes and authoritative replacements.
- Strengthened save request guard, navigation blocking during in-flight work/uncertainty/recovery, cancel behavior and editing/undo/redo guards.
- Added focused revision classification checks; adjusted draft inspector to avoid displaying obsolete local copy while temporarily noneditable.

Verification: Node 22.16.0 ran `node --experimental-strip-types client/scripts/check-workflow-revision.mjs` against isolated exact copies of the committed helper and test. Six assertions passed; blob SHAs matched GitHub. No integrated build, React router test, backend test or browser acceptance was run. Git clone from this environment failed with DNS resolution error. Documentation checks not run.

Remaining phase 1: review and exercise the complete real save/leave/conflict/recovery flows; finish any missing published staffing command synchronization, recovery permission handling, revision reconciliation and errors identified by testing. The helper test does not verify React integration or network behavior.

Phases 2–6: pending. Do not claim the correction initiative complete or archive the plans. Preserve existing progress; implement remaining source fixes before handing off final local verification.
