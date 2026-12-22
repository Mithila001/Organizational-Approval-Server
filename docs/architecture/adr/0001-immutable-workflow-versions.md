# 0001 — Immutable published graph versions

Status: Accepted (consolidated from the November 30 workflow decisions)

## Context

Organizational approval routes change while Letters are in progress. Editing a live definition would change the meaning of prior decisions or force work to stop before each change. A tree also cannot express intentional independent branches and converging graph structure without extra special cases.

## Decision

Use stable workflow identities with immutable published directed acyclic graph versions and version-pinned Letter instances. Publish a new current version without rewriting draining work. Keep operational staffing and suspension separate from structural definition. Use explicit typed action signals and continuing/derived destinations.

## Consequences

Old and new versions can operate concurrently, preserving historical meaning. Coverage validation must include operational versions, and retirement must wait for required work and close source resubmission admission. No automatic in-flight conversion or cross-version routing. See [workflow specification](../../specs/workflows.md).
