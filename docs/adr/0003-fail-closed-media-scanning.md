# 0003 — Fail-closed private media

Status: Superseded by [0004](0004-configurable-malware-scanning.md).

## Context

Development machines may not have resources for a live malware scanner. Format checks alone cannot establish that an uploaded file is safe; accepting unscanned content would create a distinct, weaker upload path.

## Decision

Keep scanner enablement configurable in development and demo, but reject new uploads if scanning is disabled, unavailable, or not explicitly clean. Production requires scanning. Preserve authorized downloads; use one validated private upload pipeline with distinct Letter/revision and employee-photo ownership checks.

## Consequences

Development can run without ClamAV for non-upload work; upload acceptance requires a live scanner. A mocked scan is not deployment evidence. Revalidate authority at promotion after file I/O. See [media handling](../../server/docs/project/MEDIA.md).
