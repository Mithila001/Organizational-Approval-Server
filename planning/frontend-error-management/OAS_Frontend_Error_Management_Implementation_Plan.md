# OAS frontend error management — implementation and evaluation plan

**Repository:** Mithila001/Organizational-Approval-Server, branch `feature-a`  
**Reviewed commit:** `4b500ec070c82e123e3a55c646f8a378e18cdfe6`  
**Suggested location:** `planning/frontend-error-management/PLAN.md`

## Scope and authorization

Complete frontend alignment with the existing backend error-management implementation. This is a corrective UI/UX and API-consumer task, not a redesign or a second backend error-management project. Preserve the desktop-first Ant Design UI, current themes, route layout, business rules and server authority. Do not change the backend in this frontend task. If the server contract needs a correction, identify the specific defect separately rather than working around it in the browser.

**Prerequisite:** The backend acceptance report records 52 unit and 30 integration tests passing, successful Docker-based OpenAPI generation and verification of 116 routes. Static inspection nevertheless confirms that `ProfileFieldService.get/update/transition` use `load(id)` with a raw `queryForObject`, and `IdentityConfigurationService` uses raw `role(id)` / `unit(id)` lookups for caller-selected identifiers, while `ApiErrors.missingRow` maps unclassified missing rows to INTERNAL_ERROR. Before executing frontend Phase 1, correct those selected-resource paths explicitly to the established safe 404 semantics, distinguishing post-write/internal missing rows. Verify missing IDs with authorized callers and preserve concealment. Also restore the existing nonnegative credential-version bound in `LiveClaimsValidator.credentialVersion` if not already corrected; the new exact-integer conversion accepts negative values although the old validator explicitly rejected them. Preserve the shared numeric parser. Use focused backend tests only; do not repeat the backend architecture work. If no DTO/status contract changed beyond restoring intended behavior, do not regenerate an identical schema merely for reassurance. Confirm current backend commit/evidence. These are separate backend prerequisite corrections, not a third frontend phase.

Read `AGENTS.md`, `client/docs/ARCHITECTURE.md`, `client/docs/UI_GUIDELINES.md`, `DESIGN.md`, `server/docs/api/README.md`, the relevant administration/Letters/authentication API guides, generated `server/docs/api/openapi.json`, and `planning/error-management-completion/PLAN.md`. Follow relevant repository-local skills. Verify the latest checkout; the pinned source is a reference, not a replacement for local inspection. Existing UI-refinement and workflow-canvas plans are adjacent historical/active work, not a dedicated frontend error-contract alignment plan; do not restart them.

**Exactly two execution phases.** Phase 1 implementation is for the more capable model. Phase 2 evaluation is for a lower-cost model and is locked until the owner explicitly authorizes it. Stop after Phase 1. No extensive testing, repeated builds, browser suite or unrelated quality campaign in Phase 1. Use minimal compile/type feedback for safe implementation. Do not install a new test framework or run backend acceptance again unless explicitly required by a separately approved backend change.

## Phase 1 — Implementation

### F1. Normalize the current API problem contract once

Primary files: `client/src/api/client.ts`, `client/src/api/queryClient.ts`, `client/src/features/current/contracts.ts`, `client/src/components/QueryState.tsx`. Inspect actual active callers via `client/src/app/AuthenticatedApp.tsx`; do not migrate unmounted legacy tree/HR screens merely because they exist.

Keep Axios, Problem Details, `getApiProblem`, `errorMessage`, `fieldProblem` and the existing two transports. Extend current TypeScript contracts to represent the optional documented extensions: `errors` array of `{field?, code, detail}`, `mode`, `policyRevision`, `issues` (setup), `version`, `fieldIds`, workflow `diagnostics` and first-error reference fields. Use the actual OpenAPI shapes. Reuse one diagnostic type for preview and publication. Keep all optional properties optional; unknown future codes and target types degrade safely. Avoid circular imports by locating shared DTO types in an existing suitable contract module or using type-only imports.

- Normalize only recognized safe fields from actual HTTP problem responses; trust the HTTP status for recovery, not a conflicting body status. Validate field types and issue/diagnostic arrays; ignore malformed extensions without crashing. Do not spread arbitrary payloads into trusted UI data. Accept existing server JSON serialization and ordinary non-problem HTTP errors safely.
- Preserve bounded JSON error-Blob decoding for downloads; verify both transports and do not consume successful binary responses. Preserve the existing 30-second request timeout and longer media upload timeout.
- Distinguish transport failure, timeout, server rejection and internal UI exception. Display the server's intentional safe detail for verified problems, and a controlled generic fallback otherwise. Avoid arbitrary JS exception messages, HTML error pages, raw SQL, request payloads or Axios config. For deliberate client-side validation messages (e.g. `fieldValue` or session prerequisites), retain a clearly controlled local message path, not all `Error.message` values.
- Expose request reference ID for technical failures in a compact, selectable/copyable way where appropriate. Do not show credentials, tokens or private content in diagnostic UI or console.
- Reuse existing helper functions and shared Ant Design alerts/fields rather than building a new error framework. One concise shared recovery classification helper is justified only if reused by multiple consumers.

Acceptance: valid structured problems retain precise explanations and issues; malformed/unknown payloads, absent optional values and Blob errors cannot break rendering; safe fallback exists; request reference is usable; no mutation retry introduced.

### F2. Correct shared error presentation and command recovery

Primary files: `client/src/features/current/shared.tsx` (`ErrorLine`, `Loading`, `CommandDialog`), `client/src/components/fields.tsx`, `client/src/components/QueryState.tsx`, `client/src/components/Dialog.tsx`, `client/src/components/toastStore.ts` / `ToastViewport.tsx`. `CommandDialog` currently blocks on all 409 responses. Replace this blanket behavior with explicit recovery choices based on the actual status/code and operation semantics. Inspect callers before changing its contract. Keep one notification presenter and existing layout/spacing/theme.

| Failure family | Presentation and recovery |
| --- | --- |
| `INVALID_REQUEST`, `INVALID_PROFILE_VALUES`, `PROFILE_REQUIRED`, other known validation codes | Inline issues for matching fields, short form summary for unmatched/object issues. Preserve values. Allow correction and renewed submission. |
| `DUPLICATE_USERNAME`, `DUPLICATE_UNIT_NAME`, `DUPLICATE_ROLE_KEY`, `DUPLICATE_PROFILE_FIELD_KEY` | Specific conflict text and field error. Do not require reload or permanently disable confirmation just because status is 409. |
| `STALE_VERSION`, `STALE_WORKFLOW`, `STALE_REVISION`, `STALE_POLICY`, `TASK_ALREADY_COMPLETED` | Refresh relevant authoritative data and authority; retain unsaved changes; require review and explicit renewed intent. Completed/unavailable task cannot be replayed. |
| `REASON_POLICY_MISMATCH` and applicable reason-required failures | Present reason error; refresh authoritative mode/revision, preserve safe input where permitted, require explicit reconfirmation. If OFF, do not transmit a reason. Do not treat as graph error. |
| `FORBIDDEN`, concealed `RESOURCE_NOT_FOUND`, unavailable actions | Clear safe explanation; never guess whether hidden resource exists; disable invalid action when authority is confirmed; use safe navigation/reload only as appropriate. |
| `MAINTENANCE_MODE`, service unavailable, database contention, `INTERNAL_ERROR`, network/timeout | Explain temporary/unexpected failure and reference if present. For reads allow a controlled retry. For a mutation, outcome may be unknown; review current state before any renewed submission. |
| Unknown code/status | Safe message and conservative recovery; never infer rollback, automatically replay or invent a business-specific explanation. |

Retain the current bounded read retry policy in `queryClient.ts` where appropriate; do not retry mutations. Avoid refresh failure masking a successful mutation as a rejected mutation: separate command result from subsequent read refresh, and show unconfirmed current state if the latter fails. Protect all dialogs against duplicate submissions while pending; do not make them permanently unusable on correctable validation. A failed refresh itself needs a retry/review path. Keep critical failures persistent near the operation, not solely a toast. Avoid repeating identical full messages both inline and in a toast. Reuse `FieldFrame` accessible descriptions and invalid states; focus or provide navigation to the first correctable issue when useful. Clear only stale field feedback on correction or a new request; don't erase other issues or input arbitrarily. Ensure narrow layouts and both themes remain readable.

Acceptance: representative stale, duplicate, reason, permission and uncertain mutation outcomes have different appropriate recovery; generic 409 no longer means reload in every flow; no blind replay, false success/rollback, hidden denial or form data loss.

### F3. Align active identity, profile and system forms

Primary files: `client/src/features/current/IdentityPages.tsx`, `ProfilePages.tsx`, `SystemPages.tsx`, and relevant shared form controls. Employee creation and profile editing already call `fieldProblem`; extend existing wiring, don't replace those screens. Unit and role dialogs and profile-definition `FieldEditor` are important missing consumers.

- Employee creation: bind `username`, `displayName`, `temporaryPassword` and authorized `profileValues.<UUID>` issues. Cover role/unit selection and delegation/scope paths from actual DTOs; if a field is not individually identifiable, show a section/form summary rather than guessing. Duplicate username must highlight the input and allow correction without discarding values.
- Unit create/update: `name`; role create: `key`, `displayName`; role edit/permissions/delegation: actual returned paths/codes. Preserve scope restrictions, allowed choices and existing normalization. Do not invent additional naming rules.
- Profile values: consume structured issues for authorized rendered/writable fields, including required `profileValues.<UUID>` entries. Retain `fieldIds` as compatibility fallback only for visible/writable fields; never resolve or display hidden IDs. Non-writable `INVALID_REQUEST` stays generic. Preserve photo and value changes on failures without claiming an ambiguous mutation rolled back.
- Profile definition editor: wire `definition.key`, `.label`, `.type`, `.displayOrder`, `.helpText`, `.employeeEditable`, `.roleIds`, `.options` and further actual nested paths from source and API. Connect duplicate key and range/option issues to existing controls or their sections. Use the smallest shared `CommandDialog` error-access mechanism needed for children, e.g. an optional render function or existing form state; do not introduce a form library. Setup readiness `issues` is a domain result, not an API failure: show relevant checklist/section feedback and preserve stale version handling.
- Reason policies, preferences, reset and other active management commands: use shared recovery and safe fallback; preserve fresh authentication, one-use reset confirmation, current gates and unknown-outcome recovery. No reset testing against operational data.

Acceptance: server-returned errors appear at the corresponding visible field or useful form section; correctable errors permit another deliberate attempt; data is retained; optional and unfamiliar issues have a readable summary; no scope or privacy change.

### F4. Finish workflow diagnostic presentation

Primary files: `client/src/features/current/WorkflowPages.tsx`, `GraphCanvas.tsx`, `contracts.ts`, existing graph model/inspector/staffing helpers. Current code already supports targets, validation epochs and a Problems panel. Preserve the editor, canvas interaction, save/version/recovery logic and draft incompleteness.

- Display the actual backend `title`, `explanation` and severity in the existing Problems panel. Use compact error/warning counts and accessible non-color meaning. Keep code available in details, not primary copy. Show workload when provided even if staffing is invalid; label it a design estimate, not execution evidence. Do not fabricate advice, IDs or severities.
- Consolidate the duplicated target resolution in `WorkflowPages` and `GraphCanvas` into one small pure function if useful. Resolve `CHECKPOINT`, `EDGE`, `SIGNAL`, `STAFFING`, `CONFIGURATION` (including `nodes[i]`, `edges[i]`, `primaryRoutes[i]`, nested paths) and `WORKFLOW`. Resolve indexes against the exact evaluated snapshot, not a later edited graph. Do not collapse duplicate submitted keys into a misleading single target; use index/inspector or fallback context when no unambiguous canvas element exists. Distinguish node/edge keys by target kind where collisions are possible. Honor multiple cycle members and related targets. Prefer highest severity when multiple issues affect an element. Do not expose hidden employee IDs/names or invent labels.
- Locate/select relevant existing canvas element or inspector section, action/signal or staffing selection when supported. Preserve zoom/pan/layout, avoid unrelated canvas redesign or forced recenter. Whole-workflow/ambiguous diagnostics remain readable without a fake Locate action.
- Preserve evaluation epoch invalidation for definition, relevant staffing/authority and server version changes. Preview HTTP 200 invalid is not a transport failure. A publication error with validated diagnostics uses the same panel; a reason mismatch, stale conflict or 5xx uses its proper error/recovery path. Bind publication diagnostics to the saved evaluated definition; prevent older response from overriding newer state. Never mark invalid/unknown technical validation successful.

Acceptance: invalid preview and rejected publication show consistent meaningful diagnostic content, multiple precise targets including cycles and duplicate keys, no stale markers after edits, correct separate technical failure state, valid workload display and unchanged draft/save recovery.

### F5. Letter/task, upload and workspace failure handling

Primary files: `client/src/features/current/LetterPages.tsx`, `WorkspacePages.tsx`, `WorkspaceContext.tsx`, `WorkspacePreferencePanel.tsx`, current receipt/download consumers, shared helpers. `LetterDetail` already contains `allowedActions`, `taskId`, `visibleRevisionId` and `canEditForDecision`. The current edit button uses `canEditForDecision`, but an already-open editor can remain open when authority changes. This is the original documented salary-letter concern; do not reintroduce general-capability-only editing.

- Derive current edit eligibility from the authoritative current task and `canEditForDecision`, draft `SAVE` availability, relevant version and current authority. Recheck before submitting changes; stale or unavailable edits remain read-only/reviewable, not silently discarded or submitted. Disable upload/removal and decision-with-edits if current task doesn't authorize them. Explain the safe reason and provide explicit review/discard only as appropriate; do not invent unavailable permissions. Verify decisions without edits are still possible when allowed, and keep action-specific validation (including reject semantics) consistent with backend.
- Align draft content, attachment limits, invalid content, scanner/storage unavailable, rate limit, stale revision, already-submitted, unavailable entry/task/workflow and ack responses to known backend messages. Preserve authorized attachment download context, valid read-only Letter/history/receipt access, existing unsaved-work guard, staged files and recovery after failed/ambiguous mutation. Do not duplicate or bypass server checks. Never send a second decision automatically after a timeout or completed task; distinguish read refresh from replay.
- Reuse code-based recovery and visible inline/panel feedback. Valid unavailable workspace/responsibility states are not exceptions; preserve current preference and selection behavior. Avoid expanding scope into new Letter UX features or notification architecture.

Acceptance: editable and noneditable tasks, stale/competing decisions and media failure paths receive clear guidance while authorization, revision context and user input remain intact.

### F6. Authentication and temporary infrastructure failures

Primary files: `client/src/auth/session.ts`, `AuthContext.tsx`, `AuthPages.tsx`, `app/AuthenticatedApp.tsx`. The current refresh catch clears session on every error and restore returns null on every error; a temporary outage can appear as an ordinary logout and erase workflow recovery. Correct narrowly, preserving fail-closed security.

- Distinguish definitive authentication rejection/revocation from transient infrastructure failure and ambiguous refresh outcome. Preserve cross-tab Web Lock, session epoch, generation marker, refresh-cookie rotation/replay protections, memory-only token and current 401 protection. No repeated refresh or mutation replay; a failed refresh may have consumed the old cookie. Do not treat all 403 as invalid session. Do not keep protected screens/data accessible when identity cannot be verified. Provide explicit unavailable/retry or sign-in recovery as appropriate; do not clear account-scoped recovery solely due to temporary failure unless security requires it. On actual logout/account change/revocation continue clearing private caches/recovery; never restore private content under a different identity. If ambiguous rotated cookie cannot safely recover, use explicit reauthentication rather than inventing retry guarantees.
- Handle failed restore distinctly from absent session; ensure loading settles in all paths. Login, password change and sign-out retain safe messages and existing forced-change/CSRF behavior. Support maintenance/recovery routing as authorized; do not remove setup or reset gates.

Acceptance: valid credentials rejected by temporary backend outage do not appear as invalid credentials; no protected operation executes without verified identity; no cross-account disclosure, replay or indefinite loading; actual revoked sessions return to safe login.

### F7. Finalize implementation and handoff

Update `client/docs/ARCHITECTURE.md` / `UI_GUIDELINES.md` and relevant existing verification guidance with concise permanent frontend error presentation/recovery conventions. Mark the observed Letter editing and error-feedback issues resolved only after evidence; keep any unresolved backend issue accurately tracked. Do not change design foundations for this task. Inspect active consumers of `getApiProblem`, `errorMessage`, `fieldProblem`, status 409 and direct `Error.message` handling; cover meaningful omissions without rewriting legacy code or unrelated pages. Preserve existing formatting outside affected hunks. Keep test additions minimal and directly tied to changed pure helpers; Phase 2 owns broad evaluation. Run one focused TypeScript compile/typecheck (and lint changed files if necessary) as implementation sanity; no full repeated build/test cycle. Report concrete changes, code-based decisions, current backend commit, any API compatibility concerns, changed files and actual minimal checks. Keep this plan and a short status section ready for another agent. **STOP. Phase 2 NOT STARTED until owner explicitly authorizes.**

## Phase 2 — Evaluation and completion (locked)

After explicit owner authorization, inspect Phase 1 diff and handoff. Verify the new behavior instead of redoing architecture research. Use the project's existing tooling and real authenticated flows; no new Playwright or other framework installation for this task. If an existing test harness is already available and suited, use it. Use controlled test data/accounts, isolated disposable Docker resources when needed, never reset or reseed existing databases, never exercise destructive reset on operational records. Check existing ports/processes before starting; stop only owned processes. If Docker/browser access fails, report exact blocker, use only approved access paths, and do not substitute native PostgreSQL or weaken sandbox/security. Owner can run interactive checks manually; identify unverified cases.

### Automated gate (once after settled implementation)

From `client/` with existing dependencies (use `npm ci` only if needed):

```powershell
npm run typecheck
npm run lint
npm run build
```

Check each exit status; record existing warnings separately from new failures. From repository root, run relevant existing scripts, including:

```powershell
node --experimental-strip-types client/scripts/check-graph-routes.mjs
node --experimental-strip-types client/scripts/check-workflow-recovery.mjs
node --experimental-strip-types client/scripts/check-workflow-revision.mjs
node --experimental-strip-types client/scripts/check-profile-field-key.mjs
node --experimental-strip-types client/scripts/check-role-key.mjs
python scripts/check-docs.py
git diff --check
```

Use other existing canvas/staffing checks only if touched; don't run redundant suites just for count. Add or run a small dependency-free check for the new pure error parsing, recovery and target mapping if warranted. Do not claim that scripts prove browser behavior. A build may repeat typecheck internally; follow the existing project gate, not repeated full runs after each minor fix. No backend code or OpenAPI regeneration unless owner separately approves a discovered backend defect.

### Focused acceptance matrix

| Area | Representative evaluation |
| --- | --- |
| Parser and feedback | Real problem JSON; optional/malformed extensions; 5xx reference; network/timeout; private Blob download failure; unknown code. No raw internals, crash, duplicated alert/toast. |
| Form validation | Duplicate username/unit/role/profile key; multiple invalid/required profile fields; profile definition errors; reason-policy change. Edit and resubmit without losing data; unmatched issues summarized. |
| Recovery | Stale versions, completed task, denied/hidden resource, known state conflict; successful write followed by failed refresh; ambiguous network/5xx mutation. Confirm no automatic replay or false rollback. |
| Workflow | Invalid key, duplicate keys, unsupported signal, missing primary, cycle, independent staffing issue, estimate when graph measurable; preview vs publish; edit while validation in flight; typed targets and locate/highlight. |
| Letter/media | Draft save, editable/noneditable checkpoint, live authority change while editing, decision without edits, competing task, scanner/storage/attachment errors, authorized and concealed downloads/receipts. |
| Session | Invalid credential, revoked token, forced password change, transient refresh/restore outage, ambiguous refresh, cross-tab account change, sign-out. Fail closed and retain only permitted state. |
| UI/UX | Representative active form, dialog, Letter and workflow Problems panel in light and dark; desktop and one narrower layout; keyboard/focus, readable errors and safe action recovery. |

Use existing known good data for non-destructive read/visual review only with owner's permission; for writes use designated disposable/test data. Where needed, use targeted fixture responses or controlled browser interception to exercise failure states that are unsafe or hard to force; label mocked versus real backend verification. Do not run every permutation or repeat the full backend suite. Fix only relevant issues, rerun affected checks, and perform final gate once if necessary. Escalate business/security ambiguities rather than changing server policy. Report actual passed/failed/skipped checks, unresolved limits, new vs existing warnings and cleanup. Retain enduring standards and concise evidence; remove completed temporary frontend plan/status only after successful authorized Phase 2 according to repository conventions and without removing linked acceptance evidence. No commit/push unless authorized.
