# Configurable employee profiles

**Status:** Round 16 — profile applicability, required-field evolution, per-field self-service, retirement/reactivation and optional photograph agreed; exact schema, capability mapping and validation contracts delegated.

## Agreed intent

Organizations have different employee information requirements. Provide fixed system fields plus custom fields, initially for user profiles only. Do not expand dynamic fields to workflow, letter, unit or role records without a concrete need. Greater flexibility is desirable during initial setup. Adding fields later is generally safe (requiredness needs care). Removing a field from active configuration should not erase historical values; future users no longer enter that field. The owner accepts an appropriate established industry approach rather than a bespoke storage mechanism.

## Existing behavior

The users table contains identity, display name, role/unit, account state, credentials and concurrency metadata. Profile and admin user responses are minimal; no dynamic fields or profile photo support. Authentication/authorization fields must remain fixed and not be driven by custom profile data.

## Proposed storage

Keep relational identity and field definitions; use separate per-user/per-field values. PostgreSQL JSONB is a native, mature type suitable for representing dynamic scalar/selection values, not a validation mechanism or portable SQL standard. Avoid dynamic ALTER TABLE operations for each organization. Compared with a single JSONB blob per user, separate values provide stable field identifiers, foreign keys, field-level updates and access/lifecycle management.

Illustrative model (not a schema specification):

- profile_field_definitions: stable ID/key, label, type, requiredness, applicability, order, lifecycle state, validation options.
- profile_field_roles: field/role association if multiple applicable roles are supported; distinguish all-role fields.
- user_profile_values: user ID, field ID, JSONB value; unique pair, references to user and definition.

Server validates types, length/range, selection options, applicability and requiredness. A field definition is data, not executable code. Stable identities must not be repurposed for a different meaning.

Proposed simple types: short/long text, integer/decimal, email, phone, date, boolean, single selection; consider multi-selection and URL only if useful. Phone/employee identifiers are strings, not numeric measurements. Do not support arbitrary scripts, calculated fields or nested forms initially.

## Applicability and access

Recommended common organization-wide fields plus role-specific fields, so shared employee number/email need not be duplicated. Round 16 confirms selected application-role applicability alongside common organization-wide fields; do not add a separate profile category system. Role is still a capability bundle, not necessarily a job title. A role change should retain old values but stop requiring/displaying them in the active form unless still applicable. Retain values and identify new applicable required-field gaps. Role changes and unrelated workflow activity must not be blocked solely by newly introduced profile incompleteness; enforce requiredness at relevant profile creation/update boundaries (round 16). Role/assignment integrity is validated separately.

Use private-by-default access. Round 16 confirms per-field employee self-service editing. Use independent employee visibility and editing settings, with editing requiring visibility. No automatic exposure of another employee's private fields. Apply existing scoped administrative access (or its agreed successor), never assume letter reviewers may see personal contact data. Optional profile photographs are agreed in round 16, using existing validated media infrastructure with distinct ownership and access checks; not part of dynamic scalar storage.

## Field lifecycle

Proposed draft -> active/published -> retired. Before publication, allow broad changes. After publication, allow label/description/order edits, safe new optional fields, and additions to selection options. Do not destructively change field type or stable key, delete populated definitions, or remove options already used; retire instead. Retired values stay retained and non-editable through ordinary active forms; historical display/access and appropriate retention/deletion policy must be decided.

Round 16 confirms temporary incompleteness of existing profiles when required fields are introduced; enforce requiredness on creation and relevant subsequent profile updates, without blocking unrelated operations. Track/report incomplete profiles for authorized backfill. Do not make broad irreversible setup decisions when safe additive evolution is possible.

## Round 16 — Profile closure (2026-11-30)

| ID | Agreed decision |
|---|---|
| EP-01 | Custom employee profile fields may apply to all ordinary employees or selected application roles. Fixed identity, credential and authority fields remain independent of custom metadata; no generic custom fields elsewhere. |
| EP-02 | New required fields can be activated without completing all existing applicable profiles first. Existing profiles may be incomplete temporarily; require applicable values when creating or subsequently updating profiles. Do not block unrelated work. |
| EP-03 | Per-field employee self-service editing is configurable. Keep employee visibility and employee-editable/admin-managed settings distinct, with editing implying visibility. Apply current effective capabilities and scoped administration. Other users do not automatically see private profile data. |
| EP-04 | Retired fields may be reactivated if original data type and meaning remain unchanged. Preserve retained values; ordinary active forms exclude retired/nonapplicable fields. Validate reactivation and option compatibility; never repurpose a stable definition for a different meaning. |
| EP-05 | Support one optional current profile photograph per ordinary account, with authorized replacement/removal; reuse existing validated image/media infrastructure. Keep photograph ownership and visibility distinct from Letter attachment access. |

Selected implementation direction: relational definitions and per-user/per-field values using validated JSONB scalars where appropriate; no dynamic schema-per-organization or executable field rules. Initial bounded catalogue: short text, long text, number, date, email, phone, boolean, single selection. Use stable identifiers/options, type-specific bounds and reasonable uniqueness where justified; avoid introducing unnecessary searchable/sortable private fields. Definition publication may permit safe label/description/order updates, adding fields and options, validated requiredness changes and retirement. Do not destructively change established type/key or remove previously used values/options; retire them. Before publication allow broad valid draft edits. Reactivation must preserve meaning/type, surface incompatibilities and use the same requiredness policy. Exact field validation, allowed uniqueness, limits and schema follow implementation planning.

Requiredness and authorization must cooperate: validate creation for all applicable required fields, validate relevant subsequent profile edits according to the actor's authority and editable field scope, and do not force employees to fill inaccessible/admin-managed fields or block unrelated account/security/workflow operations. Report outstanding gaps for authorized administrators; enforce new applicable values when an authorized profile editor can supply them. Role change keeps prior values but updates active applicability and completeness, independently of identity/workflow validation. Retired values remain retained and subject to scoped access; exact historic visibility, retention/privacy cleanup, image access and administrative permissions follow final capability review. Use the shared list standard with an authorized incomplete-profile filter.

## Historical open decisions (round 16 supersedes resolved product choices)

- Common + role-specific fields, or separate profile categories independent of authorization roles?
- Required-field activation and behavior for existing incomplete profiles.
- Editing and visibility permissions per field; employee self-service vs administrator-only.
- Retirement visibility, reactivation and retained values, privacy/retention policy.
- Initial supported field types, limits, uniqueness constraints (e.g. employee ID), and search/sort of selected custom fields.
- Profile image requirements and access policy, if included.
