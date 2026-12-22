# Engineering standards

Use these judgment-based rules with the actual code and [architecture](../architecture/OVERVIEW.md). Formatters, compilers, linters and architecture tests own mechanical enforcement.

- Understand the relevant flow and existing module before editing. Prefer reusing existing components, services, helpers and native platform features over new abstractions or dependencies. Fix the root cause in the narrowest owning module.
- Favor understandable, moderately explicit code. Avoid clever one-liners, speculative extension points, generic rule engines and duplicate pathways. Split large responsibilities where it improves cohesion; do not collapse established boundaries just to reduce file count.
- Keep controllers transport-focused; business rules belong to owning services, and cross-domain transactions in orchestration. Do not bypass live authority, contextual access or transaction ordering. Protect secrets and private data in errors, logs, lists and media. Do not edit applied migrations; add reviewed forward migrations.
- Frontend: reuse shared layout, UI primitives and list controls. Keep server state in the existing query layer and local presentation state local. No inferred API responses, fake permission grants, optimistic security decisions or automatic retries of stale/destructive actions. Follow [UI guidelines](UI_GUIDELINES.md).
- Prefer complete testable behavior over disconnected layer work. Cover meaningful successful and denied paths, concurrency or data preservation where relevant. Reuse fixtures and verify actual reports; do not add a framework for one small check.
- Comments should explain non-obvious constraints or trade-offs, not restate code. Preserve durable decisions in a selective ADR, and keep current business behavior in the relevant specification.
- Keep public contracts, documentation and development commands synchronized with intentional changes. Do not expand scope into unrelated refactoring or convert each ordinary mistake into a permanent rule.

For verification choose the smallest check covering the risk; use full gates when warranted. See [backend verification](../verification/VERIFICATION.md) and [frontend checks](../verification/VERIFICATION.md#frontend-verification).


## Documentation style — Approachable Professional

Write for developers in natural, professional language. Start with what the subject does, why it exists and how it fits into the system. Explain the concept, component relationships, practical usage and important limitations. Adapt the order to the subject rather than imposing a template.

- Use plain, internationally understandable English and technical terminology where it improves precision. Assume readers know common programming concepts; explain advanced or non-obvious behavior in context.
- Use meaningful headings, readable paragraphs, compact tables, examples and diagrams when useful. Avoid filler, corporate phrasing and academic language. Keep API references, specifications, ADRs and verification records precise and easy to scan.
- Explain the purpose and consequences of setup commands before listing them; distinguish required, optional, destructive and environment-specific steps.
- Explain significant design decisions and trade-offs. Link to authoritative details rather than repeating them.
- Describe the current system rather than narrating implementation phases. Keep historical context for decisions, migrations and evidence. Ground documentation in current code, configuration and evidence; distinguish requirements, verified behavior and limitations.

The root README is a technical introduction and runnable quick start, not an exhaustive manual. The user guide covers practical operation; shared specifications define business rules. AI-only instructions belong in AGENTS.md or the relevant skill. Keep temporary plans separate and consolidate enduring information at completion. Review links, anchors and factual accuracy after changes.
