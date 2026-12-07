# Demo seed refinement — implementation plan

Status: approved direction for the first showcase; implementation and verification pending.
Target: existing explicit local development fixture (Organization / Configured / Full / Extended), not a new seed framework or production data path.
Owner's objective: present a coherent, realistic organization and meaningful workflow communication immediately after a Full seed.

## 1. Product boundary and implementation authority

Ceylon Axis Engineering (Pvt) Ltd. is a fictional medium-sized engineering and construction contractor. Its approximately 200 employees do not all use OAS. It has selectively adopted OAS for particular structured Letter exchanges between named people and units, some recurring and some tied to a project or a temporary need. HR creates/configures/staffs the workflows. OAS is not an ERP, company-wide communication platform, construction management tool, payroll processor, procurement system, or substitute for professional technical decisions. Project names are context in profiles, workflow names and Letters, not new database entities. No scheduled expiry or new workflow lifecycle behavior is requested.

Read AGENTS.md, planning/README.md, docs/specs/{identity-and-authorization,workflows,letters-and-workspaces,organization-and-policies}.md, server/docs/project/DEVELOPMENT.md, the actual seed runners, seed JSON files and corresponding tests. The owner supplies the business dataset below; implementation chooses technical serialization, valid IDs, service calls and test setup. Backend is authoritative. Never change correct backend behavior, security, permissions, API contracts or validation just to make a seed work. If a specified scenario cannot be expressed with supported behavior, report the exact incompatibility and the smallest seed-only adjustment; do not silently redesign the business dataset. Keep changes focused.

### Existing integration points (observed on feature-a)

- server/config/dev-organization.seed.json: schema-versioned organization, units, ordinary roles, profile fields, employees and scopes.
- server/config/dev-workflows.seed.json: workflow graphs, staffing using numeric employee-number suffixes, and a special second procurement version.
- server/config/dev-activity.seed.json: scenario array; existing runner creates real revisions, tasks, dispatches and resubmissions using domain services, not fabricated status rows.
- scripts/seed-dev.ps1: Initialization, Organization, Configured, Full, Extended; guarded DROP/CREATE of oas_dev; backend starts after reset.
- Root .env.dev and .env.example; OAS_DEV_SEED_PASSWORD feeds the local fixture credential and loopback Vite account picker.
- Existing documentation describes 40 employees, 4 units, 7 ordinary roles, 3 workflows, 60 originals plus resubmissions. Replace stale references in code, tests, picker, docs and checks; the new numbers below supersede these legacy fixture assumptions only.

Preserve existing seed modes, runner protections, validation, ordinary startup persistence, deployment behavior and applied Flyway migrations. Actual runtime dev/demo profiles and the organization's demo designation are distinct. This plan upgrades the local Full showcase, not a production or publicly deployed demo provisioning mechanism. Do not enable the local activity runner in deployment profiles.

## 2. Organization, units and projects

Organization name: **Ceylon Axis Engineering (Pvt) Ltd.**; short name CAE; demo designation true; setup ACTIVE after normal finalization. Fictional headquarters Colombo. Two construction projects: Orion Business Park (Colombo, commercial office complex), Atlas Industrial Expansion (Katunayake, industrial facility extension). Executive management and head office/project groupings are descriptive; create exactly eight actual units, no extra parent units.

| Stable unit key | Display name | Employee count |
| --- | --- | ---: |
| exm | Executive Management | 3 |
| hra | Human Resources & Administration | 4 |
| fin | Finance & Accounts | 4 |
| end | Engineering & Design | 4 |
| qas | Quality & Safety | 3 |
| prs | Procurement & Stores | 3 |
| orn | Orion Project Site | 5 |
| atl | Atlas Project Site | 5 |
| Total | | 31 |

Display codes EXM/HRA/FIN/END/QAS/PRS/ORN/ATL are business identifiers; use lowercase keys in fixtures and only store display codes separately if an existing field supports them. One primary unit per employee.

## 3. Roles, capabilities and administrative scope

Exactly six ordinary fixture roles plus the existing reserved Super User (seven total). Do not create a second protected identity. Job titles are profile values, not additional permission roles.

| Stable role key | Role display name | Required intent |
| --- | --- | --- |
| hr_manager | HR Manager | Organization/user management and workflow creation, validation, publishing, staffing, scope and operational lifecycle per existing ordinary manager allowlists; authorized audit/configuration only |
| executive | Executive | Read, create/edit/delete own draft, submit, resubmit where authorized; approve/reject; personal acknowledgement |
| unit_head | Unit Head | Read, approve/reject, personal acknowledgement |
| project_manager | Project Manager | Read, approve/reject, personal acknowledgement |
| reviewer | Reviewer | Read, edit when checkpoint permits, verify/reject, personal acknowledgement |
| officer | Officer | Read, create/edit/delete own draft, submit, resubmit, personal acknowledgement |
| super_user | Super User | Reserved system role; unchanged protected authority, no wildcard Letter access |

Translate the intents to exact existing catalogue capability keys and prerequisite rules. Existing letter capability keys include letter.read, letter.create, letter.edit, letter.delete_draft, letter.submit, letter.resubmit, letter.verify, letter.approve, letter.reject, letter.acknowledge. No additional business authority inferred from a job title. Do not grant Letter capabilities to HR solely because HR manages workflows. Reuse existing manager capability and explicit administrative target/delegation patterns with the new ordinary role keys; never allow management of the protected identity, unrestricted self-escalation or delegating capabilities outside the manager's permitted allowlist. Dilini is the designated HR administrator with ALL_UNITS and ALL_WORKFLOWS administrative scope (or the equivalent legal setup) for this fictional organization. All other employees have their own primary unit only and no administrative workflow scope beyond what their role legally requires. Cross-unit workflow staffing is explicit and does not require blanket organizational scope. If the backend needs a concrete scope value for non-admins, use the existing least-privilege default.

## 4. Exact accounts and profile data

Employee number prefix CAE-, padded three-digit suffix. The suffix below is the stable existing fixture reference, not a database primary key. All identities fictional; no real contact details. All 31 ordinary accounts active, credential setup complete in Organization/Configured/Full. The protected identity uses OAS_BOOTSTRAP_USERNAME (existing configured username; normally superuser or the documented default, do not assume its literal spelling). No ordinary account is to be disabled in the standard Full seed. Extended can deliberately suspend the specified shared reviewer after activity seeding.

| No. | Unit | Display name | Username | Role key | Designation | Joined date | Employment | Qualification (if applicable) |
| ---: | --- | --- | --- | --- | --- | --- | --- | --- |
| 001 | exm | Anura Wijesinghe | anuraw | executive | Managing Director | 2014-02-03 | permanent | BSc Engineering; MBA |
| 002 | exm | Nadeesha Perera | nadeeshap | executive | Director of Operations | 2016-05-16 | permanent | BSc Engineering; MSc Project Management |
| 003 | exm | Kavindu Jayasinghe | kavinduj | officer | Executive Assistant | 2023-08-07 | permanent | |
| 004 | hra | Dilini Fernando | dilinif | hr_manager | HR & Administration Manager | 2018-03-05 | permanent | |
| 005 | hra | Ruwani de Silva | ruwanid | reviewer | Senior HR Executive | 2020-07-01 | permanent | BSc Human Resource Management |
| 006 | hra | Fathima Rizna | fathimar | officer | HR Executive | 2023-01-09 | permanent | |
| 007 | hra | Kasun Weerasinghe | kasunw | officer | Administration Officer | 2025-02-10 | permanent | |
| 008 | fin | Shanaka Gunawardena | shanakag | unit_head | Finance Manager | 2017-09-04 | permanent | Chartered Accountant |
| 009 | fin | Isuri Madushani | isurim | reviewer | Senior Accounts Executive | 2021-04-05 | permanent | BCom Accounting |
| 010 | fin | Mohamed Azeem | mohameda | reviewer | Quantity Surveying & Cost Officer | 2022-06-06 | permanent | BSc Quantity Surveying |
| 011 | fin | Tharushi Bandara | tharushib | officer | Accounts Assistant | 2025-01-06 | permanent | |
| 012 | end | Dinesh Rajapaksa | dineshr | unit_head | Engineering Manager | 2015-08-17 | permanent | BSc Civil Engineering |
| 013 | end | Arjun Selvan | arjuns | reviewer | Senior Structural Engineer | 2019-06-03 | permanent | BSc Civil Engineering |
| 014 | end | Sachini Herath | sachinih | reviewer | Senior MEP Engineer | 2020-11-02 | permanent | BSc Electrical Engineering |
| 015 | end | Ramesh Kumar | rameshk | officer | Design Coordinator | 2023-04-03 | permanent | |
| 016 | qas | Nalin Abeysekara | nalina | unit_head | Quality & Safety Manager | 2018-01-08 | permanent | BSc Engineering; NEBOSH IGC |
| 017 | qas | Pavithra Sivarajah | pavithras | reviewer | Senior HSE Officer | 2021-02-01 | permanent | NEBOSH IGC |
| 018 | qas | Imran Nizam | imrann | officer | Quality & Safety Coordinator | 2024-06-03 | permanent | |
| 019 | prs | Pradeep Wickramasinghe | pradeepw | unit_head | Procurement & Stores Manager | 2018-10-01 | permanent | BSc Supply Chain Management |
| 020 | prs | Hasini Ranasinghe | hasinir | reviewer | Senior Procurement Executive | 2021-08-02 | permanent | Diploma in Procurement |
| 021 | prs | Dilan Silva | dilans | officer | Stores Coordinator | 2024-03-04 | permanent | |
| 022 | orn | Amila Rathnayake | amilar | project_manager | Orion Project Manager | 2019-01-07 | permanent | BSc Civil Engineering |
| 023 | orn | Malith Senanayake | maliths | officer | Site Engineer | 2023-07-03 | contract | |
| 024 | orn | Kavindi Karunaratne | kavindik | officer | Site Reporting Engineer | 2024-02-05 | contract | |
| 025 | orn | Thilini Jayawardena | thilinij | reviewer | Senior Site Engineer | 2020-03-02 | permanent | BSc Civil Engineering |
| 026 | orn | Riyas Ahamed | riyasa | reviewer | Site Coordination Engineer | 2022-09-05 | permanent | BSc Mechanical Engineering |
| 027 | atl | Suresh Nadarajah | sureshn | project_manager | Atlas Project Manager | 2018-06-04 | permanent | BSc Mechanical Engineering |
| 028 | atl | Anjali Priyadarshani | anjalip | officer | Site Engineer | 2023-05-08 | contract | |
| 029 | atl | Naveen Fernando | naveenf | officer | Site Installation Engineer | 2024-07-01 | contract | |
| 030 | atl | Ayesha Iqbal | ayeshai | reviewer | Senior Site Engineer | 2020-09-07 | permanent | BSc Civil Engineering |
| 031 | atl | Harsha Abeyratne | harshaa | reviewer | Site Mechanical Engineer | 2021-11-01 | permanent | BSc Mechanical Engineering |

Reuse the existing profile field schema. Set employee_number, designation, joined_date, employment_type (as above), work_email = username@ceylonaxis.example, work_location = colombo_head_office for exm/hra/fin/end/qas/prs, orion_colombo for orn, atlas_katunayake for atl (update selection options accordingly; existing actual schema keys may be mapped without changing their meaning). Existing qualification field is required for reviewer, executive, unit_head and project_manager; use listed values. Optional fields: office_extension = 200 + numeric suffix for head office employees only; leave personal phone numbers and photos absent; experience_years = whole years since joined date at seed time, if supplied (do not make inconsistent claims about total industry experience); safety_training true for QAS, ORN, ATL and false/unset for other employees; project_notes = corresponding project name for site employees; optional elsewhere. Use the existing profile validation mechanism and publish required definitions before provisioning.

### Common demo credential and first sign-in

- Shared disposable fixture password: CaeDemo2026A (12 ASCII alphanumeric characters, adjusted from the initial proposed CaeDemo2026 to meet the documented 12-character minimum). Do not use this as a real credential.
- Use existing OAS_DEV_SEED_PASSWORD via the ignored root .env.dev and local launcher. Keep actual passwords out of JSON fixtures, logs, audit, deployment frontend builds and real deployment secrets; a documented demo-only example is not a production secret. Align the local example/default and local login helper. Existing root .env.dev is private: set the local fixture value explicitly for this run without overwriting unrelated settings.
- All seeded ordinary accounts, plus the isolated Full-seed protected account, use the same final fixture password. Bootstrap temporary password remains separate and must differ. Perform required password change through the established bootstrap flow. Reuse the authorized local reusable-fixture-login path for ordinary accounts.
- All accounts are ready to authenticate normally and access their appropriate dashboard without a username/password replacement or mandatory first-login credential setup. Normal authentication still verifies the password; never bypass it or set fabricated authentication state. Hash through existing Argon2id/service mechanisms. Initialization mode must retain its separate bootstrap credential, forced first-password change and INITIALIZING setup UI.
- Do not weaken password rules, forced-change rules for ordinary real provisioning, or deployment restrictions. Keep the existing dev-only click-to-login helper synchronized with the fixture; account picker must not leak into deployment builds.

## 5. Workflow design rules and notation

Create six distinct stable workflow identities. Display names below are exact. Business keys are seed references, not hard-coded database IDs. Use one entry per workflow (consistent with current design preference). Published versions, complete staffing and valid graph coverage are mandatory. All six current versions open to new Letters; temporary/project-specific describes the business purpose, not automatic expiry. Use CURRENT resubmission policy; do not allow source admission unless required by the supported current-version policy. Use PARTICIPANT_REVISIONS history for WF01, WF02, WF04, WF06; FULL_COMMITTED_HISTORY for WF03 and WF05, subject to contextual authorization. Do not implement new history modes.

Notation: E = ENTRY, H = HUMAN, P = PASSIVE_DELIVERY, N = WORKFLOW_NOTIFICATION, X = END. Staff listed by employee suffix (see roster); required role is the specified key, exactly one role per staffed checkpoint. For E, action SUBMIT, editable false, no other actions. H actions and edit flags explicitly listed. X, N have no staff/role/actions, not editable. P has no actions, not editable, same-role staff, specified reference/ack mode, limit equal to recipient count; N uses valid existing recipient selector fields, reference and ack mode; limit 100 (or smaller supported equivalent covering all recipients). Map actions to trusted signals SUBMITTED/VERIFIED/APPROVED/REJECTED according to actual fixture schema. Every action below has exactly one continuing primary destination. '+' indicates extra non-primary dispatch for the same action; an extra H creates an independent derived Letter, never a join. Shared staffing means any eligible occupant can independently complete one task; do not require every co-occupant to act. All human tasks end explicitly; final outcome follows the action leading to END (VERIFY/SUBMIT may be neutral completion; never invent approval). Notes and action comments must respect existing policy. A notification or passive receipt is not another human approval.

Use existing graph definitions/fixtures and validation. If current fixture runner cannot represent a specified checkpoint or scenario, extend that seed-specific machinery minimally rather than changing domain code. Do not generate arbitrary graph IDs or UI coordinates as business data; use valid stable seed keys and the current layout convention.

### WF01 — Staff Expense Reimbursement (expense_reimbursement)

Recurring formal exchange for selected staff expense claims. The system records verification and approval, not actual payment.

| Key | Label | Type | Role | Staff | Actions; editable |
| --- | --- | --- | --- | --- | --- |
| entry | Submit expense claim | E | officer | 003,006,007,011,015,018,021,023,024,028,029 | SUBMIT; no |
| review | Accounts verification | H | reviewer | 009,010 | VERIFY,REJECT; yes |
| approval | Finance approval | H | unit_head | 008 | APPROVE,REJECT; no |
| approved | Claim approved | X | | | |
| rejected | Claim rejected | X | | | |
| notice | Claim outcome | N | | | INFORMATIONAL; no reference; originatingCreator |

Routes: entry SUBMIT -> review; review VERIFY -> approval; review REJECT -> rejected + notice; approval APPROVE -> approved + notice; approval REJECT -> rejected + notice.

### WF02 — Management Circular (management_circular)

Recurring official instructions to selected managers and an HR representative; acknowledgement of receipt is not approval. Management submits a formal circular directly; no arbitrary extra approval.

| Key | Label | Type | Role | Staff | Actions / delivery |
| --- | --- | --- | --- | --- | --- |
| entry | Issue management circular | E | executive | 001,002 | SUBMIT; no |
| heads | Department heads | P | unit_head | 008,012,016,019 | SNAPSHOT; PERSONAL; limit 4 |
| sites | Project managers | P | project_manager | 022,027 | SNAPSHOT; PERSONAL; limit 2 |
| hr_records | HR records | P | reviewer | 005 | SNAPSHOT; INFORMATIONAL; limit 1 |
| end | Circular issued | X | | | |

Route: entry SUBMIT -> end + heads + sites + hr_records. Each personal receipt is independently acknowledged or outstanding; original completes neutrally, does not wait for acknowledgements. No fictitious approval action.

### WF03 — Orion Project – Engineering Variation (orion_variation)

Project-specific design deviations requiring site, engineering, cost, project and executive decision. Separate responsibilities are sequential because shared staffing is not an all-reviewer voting mechanism.

| Key | Label | Type | Role | Staff | Actions; editable |
| --- | --- | --- | --- | --- | --- |
| entry | Submit engineering variation | E | officer | 023,024 | SUBMIT; no |
| site_review | Site feasibility check | H | reviewer | 025,026 | VERIFY,REJECT; yes |
| technical | Engineering review | H | reviewer | 013,014 | VERIFY,REJECT; yes |
| financial | Cost assessment | H | reviewer | 010,009 | VERIFY,REJECT; yes |
| project | Project manager decision | H | project_manager | 022 | APPROVE,REJECT; no |
| executive | Executive authorization | H | executive | 001,002 | APPROVE,REJECT; no |
| approved | Variation authorized | X | | | |
| rejected | Variation rejected | X | | | |
| notice | Variation outcome | N | | | INFORMATIONAL; no reference; originatingCreator + actualParticipants |

V1 routes: entry SUBMIT -> site_review; site_review VERIFY -> technical; technical VERIFY -> financial; financial VERIFY -> project; project APPROVE -> executive; executive APPROVE -> approved + notice. Every H REJECT -> rejected + notice. The project manager's approval is historical/local until executive approval leads to END. 
V2 (current): add H safety_check, label "Safety impact review", role reviewer, staff 017, VERIFY/REJECT, editable yes. Replace technical VERIFY -> financial with technical VERIFY -> safety_check; safety_check VERIFY -> financial; safety_check REJECT -> rejected + notice. All other nodes, policies and staffing unchanged. Business reason: the Orion project introduced a mandatory safety impact review for new variations. Publish V1 first, run the specifically designated V1 Letters, publish V2 through the normal workflow version mechanism. Keep V1 draining and pinned; no migration of existing instances, no extra workflow identity. Configured mode without activity should publish V1 then V2 directly; Full must arrange the V1 activity before V2 publication using a seed-specific stage or the existing version fixture mechanism. If that mechanism currently stages a second version differently, preserve correct domain lifecycle and adapt only the fixture orchestration.

### WF04 — Orion Project – Weekly Progress Report (orion_progress)

Project-specific weekly communication. The site verifies a report, then distributes the committed snapshot and opens a separate procurement impact check where the procurement team records its own follow-up decision. Each report in this particular workflow is intended to contain a procurement outlook. It does not run the weekly construction schedule or wait for procurement to finish.

| Key | Label | Type | Role | Staff | Actions / delivery |
| --- | --- | --- | --- | --- | --- |
| entry | Submit weekly progress report | E | officer | 023,024 | SUBMIT; no |
| site_review | Verify progress report | H | reviewer | 025,026 | VERIFY,REJECT; yes |
| procurement | Procurement impact check | H | reviewer | 020 | VERIFY,REJECT; yes |
| executives | Management distribution | P | executive | 001,002 | SNAPSHOT; INFORMATIONAL; limit 2 |
| department_heads | Department distribution | P | unit_head | 008,012,019 | SNAPSHOT; INFORMATIONAL; limit 3 |
| project_receipt | Project manager receipt | P | project_manager | 022 | SNAPSHOT; PERSONAL; limit 1 |
| completed | Report distributed | X | | | |
| procurement_done | Procurement review completed | X | | | |
| rejected | Report rejected | X | | | |
| procurement_rejected | Procurement review rejected | X | | | |
| notice | Review outcome | N | | | INFORMATIONAL; no reference; originatingCreator |

Routes: entry SUBMIT -> site_review; site_review VERIFY -> completed + procurement + executives + department_heads + project_receipt; site_review REJECT -> rejected + notice; procurement VERIFY -> procurement_done; procurement REJECT -> procurement_rejected. Procurement is a derived independent Letter and must not be represented as a second pending human task on the finalized original. No branch merging; no assumed family-wide access. Procurement rejection does not undo the distributed report.

### WF05 — Atlas Project – Technical Clearance (atlas_clearance)

Project-specific request for formal technical and safety clearance for selected site activities. No actual construction execution is controlled by the system.

| Key | Label | Type | Role | Staff | Actions; editable |
| --- | --- | --- | --- | --- | --- |
| entry | Submit clearance request | E | officer | 028,029 | SUBMIT; no |
| site_review | Site readiness check | H | reviewer | 030,031 | VERIFY,REJECT; yes |
| technical | Technical assessment | H | reviewer | 013,014 | VERIFY,REJECT; yes |
| safety | Safety assessment | H | reviewer | 017 | VERIFY,REJECT; yes |
| safety_decision | Quality & safety approval | H | unit_head | 016 | APPROVE,REJECT; no |
| project | Site clearance decision | H | project_manager | 027 | APPROVE,REJECT; no |
| approved | Clearance recorded | X | | | |
| rejected | Clearance refused | X | | | |
| notice | Clearance outcome | N | | | INFORMATIONAL; no reference; originatingCreator + actualParticipants |

Routes: entry SUBMIT -> site_review; site_review VERIFY -> technical; technical VERIFY -> safety; safety VERIFY -> safety_decision; safety_decision APPROVE -> project; project APPROVE -> approved + notice; every H REJECT -> rejected + notice. Final decision is only the last approval.

### WF06 — Annual Safety Audit – Corrective Action (safety_audit)

Temporary company-wide audit remediation communication. Assigned site coordinators report evidence; if inadequate, it is routed forward to the central quality coordinator for correction and then rechecked, rather than looping to Entry. This is a specific coordination workflow, not general incident management. Imran is explicitly authorized to coordinate correction evidence across both sites.

| Key | Label | Type | Role | Staff | Actions; editable |
| --- | --- | --- | --- | --- | --- |
| entry | Submit corrective evidence | E | officer | 018,023,024,028,029 | SUBMIT; no |
| initial | Evidence verification | H | reviewer | 017 | VERIFY,REJECT; yes |
| correction | Coordinate additional evidence | H | officer | 018 | SUBMIT; yes |
| recheck | Verify revised evidence | H | reviewer | 017 | VERIFY,REJECT; yes |
| decision | Safety manager decision | H | unit_head | 016 | APPROVE,REJECT; no |
| closed | Corrective action accepted | X | | | |
| rejected | Evidence refused | X | | | |
| notice | Audit outcome | N | | | INFORMATIONAL; no reference; originatingCreator + actualParticipants |

Routes: entry SUBMIT -> initial; initial VERIFY -> decision; initial REJECT -> correction (nonfinal; give a concrete reason); correction SUBMIT -> recheck; recheck VERIFY -> decision; recheck REJECT -> rejected + notice; decision APPROVE -> closed + notice; decision REJECT -> rejected + notice. No cycle and no return to Entry. Do not give a reviewer a server-side draft. A human correction SUBMIT is a supported forward action, not initial creator draft submission; validate eligibility.

## 6. Exact operational Letter scenarios

Seed 60 distinct initial original Letters, ten per workflow, plus two explicitly linked resubmissions below and the derived Letters created naturally by WF04. Each row provides ID (fixture reference), author (employee suffix), precise subject, target business state/checkpoint and the factual content to turn into a clear Letter (not random filler). Use explicit actor/staff lists and the normal domain actions to reach the target. Only persist states the domain actually generates. DRAFT = save unsubmitted; @key = submitted and advance until that named pending checkpoint; DONE = nondecision END; APPROVED/REJECTED = final approved/rejected through specified node; a pending derived task is independent. For each successful reviewer action, default to the first occupant listed in the checkpoint; where two are eligible alternate using odd/even scenario ID (odd first, even second), always choose an active eligible actor and keep actual attribution. For engineering technical reviews prefer Sachini (014) for MEP/electrical/mechanical work and Arjun (013) for structural/civil work; use 010 for cost assessments. Executive final decisions alternate 001/002. All site/department-specific authors are specified, not randomly chosen. For rejected paths stop at the indicated checkpoint. For any path through audit correction, record the specific deficiency then have 018 submit the revised evidence; 017 rechecks.

Generate complete 1–2 paragraph business descriptions directly from the subject and supplied facts; don't fabricate external records, signatures, approvals or actual payment. All dates/IDs/amounts fictional; monetary amounts in LKR. Use seed-relative/report-period wording if needed, real runtime timestamps and consistent ordering; no fabricated backdated audit events. Where required, action comments should use the concrete factual reason from the row (e.g. "Receipt totals reconciled to LKR 18,450", "Clearance withheld: approved access drawing missing"). Add a meaningful revised content sentence at editable verification stages where justified, not identical fake revisions. Initial submission, review and approval histories must be real service-generated records.

### WF01 — expense_reimbursement

| ID | Author | Subject | Target | Content / decision detail |
| --- | --- | --- | --- | --- |
| 01 | 023 | Orion site inspection travel claim | DRAFT | LKR 8,400 for two trips between head office and Orion; receipt reconciliation pending. |
| 02 | 006 | Recruitment fair transport reimbursement | @review | LKR 6,200 for taxi and parking; submit itemized expenses. |
| 03 | 029 | Atlas supplier inspection travel | @approval | LKR 12,600 for site-to-supplier travel; verified against approved visit. |
| 04 | 015 | Engineering drawing print expenses | APPROVED | LKR 18,450 for 30 A1 tender drawings; receipt total reconciled. |
| 05 | 021 | Emergency store transport charges | APPROVED | LKR 9,750 for urgent delivery coordination; scope confirmed. |
| 06 | 007 | Office meeting refreshments claim | REJECTED at review | LKR 14,800; itemized receipt missing, request fresh claim with evidence. |
| 07 | 028 | Atlas site survey travel claim | DRAFT | LKR 7,300 mileage and parking; draft awaiting mileage detail. |
| 08 | 003 | Client meeting documentation expenses | @review | LKR 4,900 printing and binding for client meeting packs. |
| 09 | 018 | Safety workshop registration claim | REJECTED at approval | LKR 32,000; manager declines claim outside approved training allocation. |
| 10 | 011 | Bank document courier reimbursement | APPROVED | LKR 2,350 courier costs for finance documents; verified and authorized. |

### WF02 — management_circular

All DONE rows have 4 department head + 2 project manager personal receipts, plus one informational HR receipt. Acknowledgement plan follows the table.

| ID | Author | Subject | Target | Content |
| --- | --- | --- | --- | --- |
| 11 | 001 | Revised internal document naming convention | DONE | Use project code, document type and revision on formal project correspondence; retain old references. |
| 12 | 002 | December project reporting coordination | DONE | Project managers coordinate reporting cut-off and confirm recipients before weekly submission. |
| 13 | 001 | Delegation during year-end closure | DONE | Existing approved delegations apply during office closure; urgent decisions follow designated contacts. |
| 14 | 002 | Site visitor induction requirements | DONE | All external visitors complete site induction and are accompanied by a responsible site representative. |
| 15 | 001 | Management review meeting preparation | DRAFT | Draft request for unit heads to prepare risk and outstanding-decision summaries. |
| 16 | 002 | Updated incident escalation contacts | DONE | Confirm current safety escalation contacts and retain the approved contact sheet outside OAS. |
| 17 | 001 | Internal purchase request reference format | DONE | Cite the purchase request reference in related correspondence; procurement remains outside OAS. |
| 18 | 002 | Temporary work-area access coordination | DRAFT | Draft instruction to coordinate access windows between site teams and subcontractors. |
| 19 | 001 | Confidential handling of commercial documents | DONE | Restrict circulation of supplier pricing to assigned participants; avoid broad forwarding. |
| 20 | 002 | Project handover records preparation | DONE | Unit heads identify required record owners for forthcoming handover preparation. |

### WF03 — orion_variation

Create 21–24 on V1 before publishing V2. V1 must retain active 21/22, final 23/24. All 25–30 are V2; a pending state means no action yet at that node.

| ID | Author | Subject | Target | Content / decision detail |
| --- | --- | --- | --- | --- |
| 21 | 023 | Relocation of Level 2 electrical distribution panel | @financial V1 | Panel conflicts with a service riser; alternative location reviewed, LKR 185,000 estimate awaits cost check. |
| 22 | 024 | Revised basement drainage route | @technical V1 | Existing utility corridor conflicts with proposed route; engineering review pending. |
| 23 | 023 | Adjustment to lobby lighting layout | APPROVED V1 | Revised layout resolves ceiling coordination clash; verified LKR 96,000 variation. |
| 24 | 024 | Alternative fire-door specification | REJECTED at technical V1 | Proposed supplier substitution lacks equivalent fire rating evidence. |
| 25 | 023 | Level 3 slab opening position amendment | @safety_check V2 | Revised opening avoids MEP clash; technical review done, safety impact review outstanding. |
| 26 | 024 | External service trench alignment change | @project V2 | Existing utility discovered; revised alignment and LKR 210,000 estimate checked. |
| 27 | 023 | Revised rooftop equipment support detail | @executive V2 | Structural and safety checks completed; project manager endorsed LKR 340,000 estimate. |
| 28 | 024 | Alternative facade fixing arrangement | REJECTED at safety_check V2 | Proposed fixing method lacks a documented safe access arrangement. |
| 29 | 023 | Repositioning of sprinkler branch line | APPROVED V2 | Revised branch avoids duct clash; verified cost and safety impact, LKR 74,500. |
| 30 | 024 | Revision to entrance canopy connection | DRAFT V2 | Draft proposal for connection detail after architect coordination; drawing reference pending. |

### WF04 — orion_progress

For verified rows, seed exactly one derived procurement Letter via configured routing; use the derived target in the last column. The original is DONE irrespective of derived state. Subjects represent ten distinct reporting periods/packages, not generated clones.

| ID | Author | Subject | Original target | Content / derived target |
| --- | --- | --- | --- | --- |
| 31 | 023 | Orion weekly report – structural package W01 | DRAFT | Formwork and reinforcement progress; steel delivery outlook pending. No child. |
| 32 | 024 | Orion weekly report – structural package W02 | @site_review | Level 2 slab progress; next batch of reinforcement delivery requires coordination. No child yet. |
| 33 | 023 | Orion weekly report – MEP package W03 | DONE | First-fix work progressing; conduit order delivery confirmed. Child DONE (procurement VERIFY). |
| 34 | 024 | Orion weekly report – finishes package W04 | DONE | Blockwork ahead of plan; tile sample delivery outstanding. Child @procurement. |
| 35 | 023 | Orion weekly report – external works W05 | REJECTED at site_review | Drainage quantities inconsistent with site measurement record. No child. |
| 36 | 024 | Orion weekly report – MEP package W06 | DONE | Cable tray installation progressing; supplier delivery dates conflict with programme. Child REJECTED at procurement, reason: dates not confirmed. |
| 37 | 023 | Orion weekly report – structural package W07 | DONE | Concrete pour completed; formwork inventory needs reconciliation. Child @procurement. |
| 38 | 024 | Orion weekly report – finishes package W08 | @site_review | Partition installation ongoing; door hardware quotation pending. No child yet. |
| 39 | 023 | Orion weekly report – external works W09 | DONE | Drainage work resumed; pipes received as scheduled. Child DONE. |
| 40 | 024 | Orion weekly report – coordination W10 | DONE | Ceiling coordination resolved; revised lighting delivery forecast available. Child DONE. |

### WF05 — atlas_clearance

| ID | Author | Subject | Target | Content / decision detail |
| --- | --- | --- | --- | --- |
| 41 | 028 | Clearance request for equipment foundation pour | DRAFT | Foundation inspection evidence being prepared; request not yet submitted. |
| 42 | 029 | Clearance request for overhead cable tray installation | @site_review | Proposed work area and equipment references submitted for site check. |
| 43 | 028 | Clearance request for warehouse slab repair | @technical | Site readiness confirmed; repair method requires engineering review. |
| 44 | 029 | Clearance request for equipment delivery access | @safety | Technical route assessment done; safety review outstanding. |
| 45 | 028 | Clearance request for structural inspection access | @safety_decision | Inspection access evidence verified; safety manager decision pending. |
| 46 | 029 | Clearance request for mechanical installation zone | @project | Site, engineering and safety approvals recorded; final project decision pending. |
| 47 | 028 | Clearance request for loading bay repair | APPROVED | Inspection and work-area documentation checked; designated managers authorized clearance. |
| 48 | 029 | Clearance request for temporary equipment platform | REJECTED at technical | Missing approved engineering detail for the proposed platform. |
| 49 | 028 | Clearance request for restricted warehouse aisle | REJECTED at safety | Required controlled-access arrangement not documented. |
| 50 | 029 | Clearance request for pump room inspection | APPROVED | Existing inspection evidence and access coordination verified; final clearance recorded. |

### WF06 — safety_audit

| ID | Author | Subject | Target | Content / decision detail |
| --- | --- | --- | --- | --- |
| 51 | 018 | Audit finding QAS-01 – updated induction register | DRAFT | Coordinator preparing evidence of completed register review. |
| 52 | 023 | Audit finding ORN-02 – missing inspection labels | @initial | Replacement inspection labels recorded; submit evidence for verification. |
| 53 | 028 | Audit finding ATL-03 – incomplete visitor record | @correction via initial REJECT | Evidence omits two visitor entries; central coordinator to obtain completed record. |
| 54 | 024 | Audit finding ORN-04 – document revision index | @recheck via correction | Initial index omitted obsolete revisions; Imran submits corrected index. |
| 55 | 029 | Audit finding ATL-05 – inspection record ownership | @decision via initial VERIFY | Owners and references reconciled; safety manager decision pending. |
| 56 | 018 | Audit finding QAS-06 – emergency contact update | APPROVED via initial VERIFY | Updated contact record verified and accepted. |
| 57 | 023 | Audit finding ORN-07 – corrective evidence follow-up | APPROVED via correction/recheck | First submission lacked completion reference; coordinator adds it, reviewer verifies, manager accepts. |
| 58 | 028 | Audit finding ATL-08 – outstanding training record | REJECTED at recheck via correction | Revised evidence still lacks confirmation of required training record; rejected without false completion. |
| 59 | 024 | Audit finding ORN-09 – archived checklist reconciliation | @initial | Site reconciled archived checklist entries; awaits verification. |
| 60 | 029 | Audit finding ATL-10 – updated area inspection checklist | REJECTED at decision via initial VERIFY | Checklist verified as a record, but manager declines closure because a required follow-up is still outstanding. |

### Linked resubmission, revisions and acknowledgement

Create two additional originals via the supported explicit resubmission action, not a reopened instance:
- R01: author 007 resubmits rejected 06 as "Office meeting refreshments claim – itemized receipt supplied"; add factual clarification that the itemized receipt is now available, submit and advance to @review. Original remains rejected.
- R02: author 024 resubmits rejected V1 Letter 24 as "Alternative fire-door specification – compliance evidence supplied"; explain that equivalent rating evidence is now supplied for review, submit into current V2 and advance to @technical. Original remains rejected on V1. Do not fake a real certification or actual attachment; use fictional narrative.

For WF02 DONE rows 11,12,13,14,16,17,19,20: acknowledge the six PERSONAL recipients of 11 and 12; for 13 and 14 acknowledge 008,012,022 only; for 16 and 17 acknowledge 016,019,027 only; leave all six outstanding for 19 and 20. HR record receipt remains informational. For WF04 DONE rows 33,34,36,37,39,40: Amila acknowledges 33,39,40; leave 34,36,37 outstanding. This yields 24 completed and 24 outstanding personal circular receipts; plus 3 completed and 3 outstanding progress receipts = 27 each, assuming one personal receipt per specified recipient per delivery. Verify actual receipt IDs through the domain model. Let normal notification delivery processing complete. Leave outcome notifications unread unless a small existing fixture read operation can mark e.g. 04's creator and 23's creator as read using the real service; do not invent read records.

Expected normal Full counts: 31 ordinary + 1 protected account, eight units, six ordinary roles plus reserved role, six identities/seven published versions (WF03 V1/V2), 60 originals plus two linked resubmissions = 62 original Letters, six naturally derived Letters from WF04 = 68 Letter records, subject to exact definition of original vs draft vs instance counts. 60 does not include derived Letters or the two corrections. Verify 6 derived from the six DONE progress rows and 0 from the other workflows. Distinguish draft counts from submitted instances and family totals. If actual model counts differ, reconcile by querying persisted domain objects rather than changing expected counts to hide discrepancies.

### Selected attachments (optional scanner-dependent showcase)

Default dev scanning is off and uploads fail closed. Do not insert READY rows or unscanned files. Baseline Full must succeed without attachments when the scanner is unavailable. If the owner has enabled the real scanner and it is ready, add a small repeatable optional fixture through normal upload/staging/commit and authorization (not a new mandatory framework):
- 04, expense-print-summary.pdf: "CAE demonstration expense summary; Engineering drawing printing; 30 A1 prints; Total LKR 18,450; Fictional sample, not a tax invoice."
- 25, orion-variation-note.pdf: "Orion Business Park; Level 3 slab opening position amendment; Site coordination note; Safety review pending; Fictional demonstration document."
- 54, audit-revision-index.pdf: "Orion Business Park; Audit finding ORN-04; Corrected document index includes obsolete revision references; Fictional demonstration evidence."
Use simple valid PDFs, no real signatures, photos, private details or malware. Attach at creator draft or authorized editable correction action before committing the revision (54 at correction). If scanner cannot be used in local verification, explicitly report attachments not seeded/tested and keep the core seed complete. Never silently enable unsafe uploads, change deployment scanner policy or wipe arbitrary media.

## 7. Default workflow choices and login presentation

Use existing default preference mechanism only for users with actual eligible personal workspaces. Set after workflow/activity configuration; default selection does not grant access. Exact intended mapping for Full:
- management_circular: 001,002,005,008,012,016,019.
- expense_reimbursement: 003,006,007,009,011,015,021.
- orion_variation: 010,013,014,022,023,025,026.
- orion_progress: 020,024.
- atlas_clearance: 027,028,029,030,031.
- safety_audit: 017,018.
- 004 HR Manager and protected account: no personal default.

All 30 non-HR ordinary employees included exactly once. If a requested workspace is not available before activity in Configured mode, leave that default unset until it becomes authorized; do not grant extra access. HR should land on permitted administrative/dashboard experience. Keep existing fixture-driven local login helper with current account names and role groups; ensure selected roles and displayed usernames are not stale. Verify protected login uses actual configured protected username and shared final fixture password; normal manual sign-in works for all active Full accounts. Update stale hard-coded fixture references in Extended and tests, not the production UI authentication contracts.

## 8. Mode behavior and implementation phases

### Phase 1 — Implement

1. Inspect current checkout, exact seed runner input schema, validation/eligibility, tests, startup scripts and frontend fixture reader. Trace actual code from root launcher through initialization, workflow publication/staffing and activity. Preserve unrelated changes. Identify any incompatibility before seeding. Use existing roles/capabilities and normal service operations as above.
2. Replace the three fixture datasets, adapt hard-coded stage/version/actor/state/default assumptions in seed-specific code where required, and update checks/docs/picker. Keep stable human-readable fixture keys and actual employee numbers. Preserve Initialization behavior. Organization creates only the 31 ordinary users + protected identity, eight units, six ordinary roles, active setup and profiles. Configured adds all six published staffed workflows, current V2 and eligible defaults, without operational Letters. Full seeds all scenarios and the V1-to-V2 sequence, actual dispatches and defaults. Extended adds existing optional stress draft and controlled shared-reviewer suspension; use orion_variation or atlas_clearance coverage and suspend 026 (Riyas) only after activity, with eligible 025 retained on shared Orion review. If existing Extended scenario requires a different fixture adaptation, keep its demonstrated coverage and report the exact choice. No disabled account in normal Full. Preserve retry/no-op/explicit seed semantics, limits, transaction boundaries and no normal-start reseeding. Do not edit already-applied migrations.
3. Verify local Docker PostgreSQL and authorized target. The owner explicitly authorizes resetting the existing disposable local oas_dev database if required to implement or verify this seed. Reset destroys existing local development records. Stop the user's OAS backend gracefully (or request the owner close it if process ownership cannot be established), close database clients, confirm no active sessions, confirm actual Docker dev DB/role and root .env.dev; use existing guarded root seed script. Do not drop volumes, other databases, real deployment data, or delete unrelated files. No factory reset API needed. Do not connect to unrelated native PostgreSQL. Do not silently terminate unrelated services. If useful take a local backup before destructive verification, without committing it. The existing script may remove its documented obsolete oas_dev_seed only after its normal ownership/no-session checks; no other cleanup authorized.

   From repository root on Windows, with Docker Desktop running and correct ignored .env.dev:
   - Set OAS_DEV_SEED_PASSWORD=CaeDemo2026A for the fixture; keep bootstrap password different.
   - If prerequisites are missing, run .\\scripts\\setup.ps1 (or documented equivalent).
   - Stop backend and connected clients, then run .\\scripts\\seed-dev.ps1 -Mode Full. This explicitly replaces oas_dev, applies Flyway and starts the server.
   - Start frontend separately with .\\scripts\\start-frontend.ps1 if needed; check port owners before starting. Keep the rebuilt Full seed available for the owner's manual walkthrough; if another seed mode was tested on the working DB, restore Full last. Tests should use disposable test resources where possible. Normal non-destructive start must preserve all data and credentials.
   - If Docker/access is blocked, follow AGENTS.md: use approved access path, report exact blocker, never substitute a native database or claim successful seeding.

### Phase 2 — Verify and hand over

Use existing verification skills/tools, focused fixture tests and real domain reads, then suitable backend/frontend smoke checks. The change is not complete just because JSON parses.

- Verify fixture references, exact unit/user/role counts, username syntax and uniqueness, required profiles, active organization, admin scope, common credential and no forced change in Full, and mandatory bootstrap change in Initialization. Verify normal provisioning/security paths unchanged. Representative manual/automated logins: protected identity, dilinif, anuraw, shanakag, amilar, arjuns, maliths, sureshn, hasinir, imrann. Where practical test login of all 31, but do not expose passwords in test logs. No protected wildcard Letter visibility.
- Validate/publish every graph and all versions through actual backend checks; verify explicit routes, supported actions/signals, coverage, correct staffing/permissions, reachability, no cycle, correct selectors and delivery semantics. Use actual version/lifecycle queries to prove WF03 V1 drains with 21/22 pinned, current V2 accepts new Letters and R02; check no automatic merge, correction loop or cross-workflow fallback.
- Compare exact scenario titles, creators, target checkpoints, final outcomes and counts; verify real revision/action/audit attribution and no fabricated pending states. For shared checkpoints check actual first valid commit semantics in disposable tests; verify derived child independence on 34/36/37 and that originals are finalized. Verify final immutability, resubmission provenance, notifications, 27 pending/27 completed personal receipts, informational receipts excluded from work queue, correct default workspace and account-specific queue/recent Letter lists. Test one unauthorized cross-unit/nonparticipant read; no scope-based Letter access. If scanner enabled, verify upload safety and exact revision attachment read; otherwise mark this optional case unverified.
- Verify picker shows new names/roles, the shared credential works, no first-login credential screen, dashboard has meaningful pending actions/drafts/acknowledgements by account, workflow canvas labels/staffing are correct, and lists/search/filters show valid data. Verify no demo roster/password in deployment build. Do not change frontend design outside seed-related compatibility.
- Run focused existing seed integration tests, backend test-compile/format checks and relevant frontend checks, root docs check (python scripts/check-docs.py), and existing .\\scripts\\check.ps1 -Frontend -SeedAccounts where appropriate. Use documented Maven/Node commands from current checkout. Run broader acceptance if proportionate; don't claim skipped checks. Do not regenerate OpenAPI or add migrations without an actual approved contract/schema need.
- Confirm a normal restart leaves Letter counts, account passwords, workflow versions and operational state intact. Confirm all expected modes are still supported; test destructive modes only on authorized disposable targets. If Extended is run on working dev restore Full for the owner.
- Update README, docs/GETTING_STARTED.md, server/docs/project/DEVELOPMENT.md and other affected seed documentation/acceptance evidence with new counts, actual command, account helper behavior and optional attachment caveat. Preserve permanent security/deployment specifications. Record exact commands/results, actual final fixture counts, example accounts/workflow paths, any discrepancy and actual local service state; no claim of completion until tested. Document and hand back any unsupported business specification without inventing a workaround. On completion consolidate enduring facts and archive/remove temporary plan per planning conventions once owner has reviewed.

## 9. Decisions introduced to complete the specification

The owner chose the engineering/construction company, selective adoption, concrete roster and common alphanumeric demo credential, no forced first-login replacement, and authorized local reset. The detailed checkpoint graphs, extra version, 60 subjects and target paths, role keys/designations, acknowledgement schedule, exact defaults and optional attachment behavior above are concrete planning decisions for this showcase, not claims about the current seed. The 12-character credential is selected to comply with existing documented minimum. The real backend must validate all these choices during implementation. The supplied example ICT-Trainee-Salary export informed role-based checkpoint structure and creator/participant notifications; no governmental job titles, exported UUIDs or unrelated workflow data are copied. No production rollout, new database, organization-wide process redesign or app-wide refactor is authorized.
