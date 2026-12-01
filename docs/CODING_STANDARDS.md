# Engineering standards

Use these judgment-based rules with the actual code and [architecture](ARCHITECTURE.md). Formatters, compilers, linters and architecture tests own mechanical enforcement.

- Understand the relevant flow and existing module before editing. Prefer reusing existing components, services, helpers and native platform features over new abstractions or dependencies. Fix the root cause in the narrowest owning module.
- Favor understandable, moderately explicit code. Avoid clever one-liners, speculative extension points, generic rule engines and duplicate pathways. Split large responsibilities where it improves cohesion; do not collapse established boundaries just to reduce file count.
- Keep controllers transport-focused; business rules belong to owning services, and cross-domain transactions in orchestration. Do not bypass live authority, contextual access or transaction ordering. Protect secrets and private data in errors, logs, lists and media. Do not edit applied migrations; add reviewed forward migrations.
- Frontend: reuse shared layout, UI primitives and list controls. Keep server state in the existing query layer and local presentation state local. No inferred API responses, fake permission grants, optimistic security decisions or automatic retries of stale/destructive actions. Follow [UI guidelines](../client/docs/UI_GUIDELINES.md).
- Prefer complete testable behavior over disconnected layer work. Cover meaningful successful and denied paths, concurrency or data preservation where relevant. Reuse fixtures and verify actual reports; do not add a framework for one small check.
- Comments should explain non-obvious constraints or trade-offs, not restate code. Preserve durable decisions in a selective ADR, and keep current business behavior in the relevant specification.
- Keep public contracts, documentation and development commands synchronized with intentional changes. Do not expand scope into unrelated refactoring or convert each ordinary mistake into a permanent rule.

For verification choose the smallest check covering the risk; use full gates when warranted. See [backend verification](../server/docs/project/VERIFICATION.md) and [frontend checks](../client/README.md#verification).
