# 0002 — Separate administration and content visibility

Status: Accepted (consolidated from the November 30 authorization review)

## Context

Administrators need to manage users and diagnose workflow operation. Giving every administrator blanket document visibility would conflate management authority with business participation and disclose private correspondence.

## Decision

Use independently scoped administrative capabilities, explicit target rules, protected system operations and contextual Letter revision grants. Super User is a dedicated protected identity, not a wildcard business participant. Resolve authorized revision projections before detail, search, counts, ordering and media access.

## Consequences

Managers can inspect authorized operational metadata without reading business content. Queries must enforce context consistently, including historical and fixed/live delivery references; this requires explicit policy and negative integration tests. See [identity](../../specs/identity-and-authorization.md) and [Letter visibility](../../specs/letters-and-workspaces.md#content-visibility).
