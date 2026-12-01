# Changelog

## 0.1.0-alpha.1

- Introduces organizational units, user administration, scoped HR and delegated permissions.
- Supports hierarchical Letter workflows, staffing handovers, review and decisions, linked corrections, immutable revisions, acknowledgements and private attachments.
- Includes personal queues, notifications, audit history, Windows setup scripts and MIT licensing.

### Limitations

Alpha maturity. Backend verification covers representative workflows, authorization and concurrency cases. Frontend integration coverage remains partial across roles and error states. [Acceptance evidence and current boundaries](server/docs/project/ACCEPTANCE.md)

The original release's validation-only upload path has been superseded in the current backend: new uploads fail closed when scanning is disabled or unavailable. Production requires real malware scanning. Full Docker deployment, persistence across container restarts and scanner-backed operations remain unverified. Production readiness has yet to be established.

### GitHub release

**Title** — Organizational Approval System v0.1.0-alpha.1

**Tag** — `v0.1.0-alpha.1` (prerelease)

**Notes** — The first alpha demonstrates hierarchical Letter approval from draft through review, decision and acknowledgement, with delegated administration and a traceable revision history. The Windows setup guide includes a sample organization and accounts for evaluation. Production deployment and real scanner verification are deferred.

Future versions follow Semantic Versioning. Use `0.1.0-alpha.2` for subsequent alpha improvements, `0.1.0-beta.1` for the first beta, `0.1.0` for the first non-prerelease in this series and `1.0.0` for the first stable major release.
