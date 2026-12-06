# Frontend error management Phase 1 status

Phase 1 implementation is complete on checkout `4b500ec070c82e123e3a55c646f8a378e18cdfe6` (backend corrections remain uncommitted in the working tree).

## Implemented

- Backend prerequisite fixes classify caller-selected missing profile fields, roles, and units as concealed 404s, preserve internal missing-row handling, and reject negative credential versions.
- Frontend problem parsing allowlists safe Problem Details fields, validates optional issues and workflow diagnostics, uses controlled local validation errors, and preserves bounded error Blob parsing.
- Shared command dialogs distinguish duplicate conflicts from stale or uncertain outcomes, prevent automatic mutation retries, and provide a refresh retry after failed post-write refresh. Letter save, upload, and removal also remain blocked after an ambiguous outcome until the current Letter can be reviewed, with an explicit retry if that refresh fails.
- Active identity, profile, profile-definition, setup, Letter, and workspace forms show server issues or safe summaries and retain entered data across version refreshes.
- Profile field definition feedback is mapped for employee visibility/editability, numeric bounds, applicable roles, and indexed select-option issues.
- Role display-name updates bind server field issues to the existing display-name control.
- Controlled staffing compatibility failures and factory-reset completion codes retain safe, intentional local messages in error feedback.
- Letter edit and attachment commands require current task edit authority. Session restore distinguishes transient failure from rejected credentials and fails closed while identity is unavailable.
- Workflow diagnostics display server titles and explanations, estimate workload, and share typed target resolution between canvas and Problems panel.
- Setup, profile, role, and employee editors retain their local form state across server-version changes; a failed refresh keeps existing profile data available for review.
- Documentation now records shared error presentation and recovery conventions. This status records the Phase 1 handoff.

## Verification

- `server/.\mvnw.cmd '-Dtest=LiveAccountFilterTest,ApiErrorsTest' test` passed 16 tests.
- `server/.\mvnw.cmd '-Dit.test=IdentityAdministrationIT,ProfileSetupPolicyIT' test-compile failsafe:integration-test failsafe:verify` initially exposed a test fixture ordering error. The corrected `ProfileSetupPolicyIT` rerun passed. `IdentityAdministrationIT` passed on the initial run.
- `npm run typecheck` in `client/` passed after the final code changes.
- Focused ESLint across changed active client sources passed with 0 errors and 15 React Fast Refresh warnings in existing shared-export files.
- `node --experimental-strip-types client/scripts/check-diagnostic-targets.mjs` and `git diff --check` passed.
- `python scripts/check-docs.py` passed for 104 Markdown files and local skills with 0 errors using a process-local Git safe-directory setting.

## Remaining acceptance

No authenticated browser verification has been performed. Both-theme and narrow-layout review, live session outage flows, and the full command-recovery matrix remain for the explicitly locked Phase 2. Phase 2 has not started.
