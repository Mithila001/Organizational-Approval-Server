---
name: oas-domain-change
description: Apply when changing OAS business behavior, authorization, workflow graphs or execution, Letter lifecycle, delivery, organizational governance, or cross-module domain contracts. Not needed for isolated visual or mechanical fixes that preserve behavior.
---

# Domain change

1. Read the relevant [living specification](../../../docs/README.md#product-specifications), [glossary](../../../docs/GLOSSARY.md) and owning code. Trace callers, current tests, and affected projections or contracts. Use historical decisions only to resolve a specific ambiguity.
2. Identify the intended behavior delta, affected actors/resources, authority and domain invariants. Distinguish actual implementation from approved behavior. If a material contradiction would change security, business meaning or retained data, surface the exact conflict; do not invent a new requirement.
3. For a significant change, define compact acceptance criteria and an ordered plan per [planning conventions](../../../planning/README.md). Prefer a complete testable slice; do not manufacture phases for small fixes.
4. Reuse the owning policy/service and transaction boundary. Check relevant live authorization, target/scope, coverage, version pinning, revision visibility, audit, and concurrent/stale requests. Preserve applied Flyway migrations; use a reviewed forward migration if necessary.
5. Update the consumer contract only for intended API changes; do not adapt the server to a guessed UI shape. Add focused positive and denied/concurrent cases where relevant.
6. Use [oas-verify](../oas-verify/SKILL.md) for appropriate checks. Update the affected specification and glossary only when their meaning changes; record an ADR only for a significant accepted trade-off. Remove completed temporary notes after integrating durable knowledge.

Deliver the implemented behavior, meaningful verification evidence, and any unresolved discrepancies or limitations. Never treat historical implementation instructions or a preview result as authority to change the application.
