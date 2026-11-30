# Configurable employee profiles

**Status:** Scope and safe configuration direction agreed; exact schema and lifecycle proposed.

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

Recommended common organization-wide fields plus role-specific fields, so shared employee number/email need not be duplicated. Decide whether role-specific fields depend on application roles or a separate job/profile category; role is a capability bundle, not necessarily a job title. A role change should retain old values but stop requiring/displaying them in the active form unless still applicable. Provide the new required fields as part of a safe role transition.

Use private-by-default access. Decide whether each field is admin-only, employee-editable, or visible to other users. Apply existing scoped administrative access (or its agreed successor), never assume letter reviewers may see personal contact data. Profile photographs are a separate possible feature using existing validated media infrastructure with distinct ownership and access checks; not part of dynamic scalar storage.

## Field lifecycle

Proposed draft -> active/published -> retired. Before publication, allow broad changes. After publication, allow label/description/order edits, safe new optional fields, and additions to selection options. Do not destructively change field type or stable key, delete populated definitions, or remove options already used; retire instead. Retired values stay retained and non-editable through ordinary active forms; historical display/access and appropriate retention/deletion policy must be decided.

New required fields can invalidate existing profiles. Recommended staged activation/backfill or explicit grandfathering rule, rather than blocking unrelated operations unexpectedly. Do not make broad irreversible setup decisions when safe additive evolution is possible.

## Open decisions

- Common + role-specific fields, or separate profile categories independent of authorization roles?
- Required-field activation and behavior for existing incomplete profiles.
- Editing and visibility permissions per field; employee self-service vs administrator-only.
- Retirement visibility, reactivation and retained values, privacy/retention policy.
- Initial supported field types, limits, uniqueness constraints (e.g. employee ID), and search/sort of selected custom fields.
- Profile image requirements and access policy, if included.
