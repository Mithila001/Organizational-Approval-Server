# Changelog

## OAS 0.1 (0.1.0) — first public release (in preparation)

- Configurable, versioned DAG workflows with scoped staffing, validation, independent derived Letters and read-only delivery.
- Organization setup, units, roles, employee profiles, individual permissions and protected administration.
- Letter drafting, submission, verification, approval, rejection, immutable finalized revisions and linked resubmissions.
- Work Queue, workspace preferences, notifications, acknowledgements, audit and private attachments.
- Desktop-first React/Ant Design client with a workflow designer and light/dark themes.
- Windows setup scripts, PostgreSQL/Flyway, separate deployment profiles and automated verification.
- Ceylon Axis Full showcase: 32 accounts, eight units, six workflow identities, seven published versions and 68 Letter records.
- PolyForm Noncommercial 1.0.0 license for project-owned software in this revision.

### Limitations

- Verification boundaries: representative backend and local showcase verification is recorded; not all authenticated browser paths, failure states and canvas interactions have been independently exercised on the final revision.
- Historical containerized Demo deployment and restart evidence exists; current-candidate deployment, restart persistence and live scanner acceptance remain open.
- Scanning defaults off in Dev/Demo and on in Prod. Explicitly disabling it permits otherwise valid unscanned uploads; enabled but unavailable scanning rejects uploads. File validation remains active.
- One backend writer process owns its private media root; load, multi-instance and production readiness are not certified.
- The client is desktop-first; larger usability and performance refinements are deferred.

See [acceptance evidence](docs/verification/ACCEPTANCE.md) and [release finalization](planning/release-finalization/PLAN.md). Earlier development discussions remain in Git history.

### Release version

The intended first GitHub release is OAS 0.1, with tag `v0.1.0`. Tag and publish after release acceptance. Subsequent versions follow Semantic Versioning.
