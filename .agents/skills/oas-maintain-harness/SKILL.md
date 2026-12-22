---
name: oas-maintain-harness
description: Maintain OAS repository knowledge and agent capabilities when specifications, terminology, architecture, skills, scripts, configuration, hooks or CI change, or when repeated agent mistakes reveal stale guidance or missing safeguards. Use for documentation cleanup and development harness reviews.
---

# Maintain the development harness

1. Inspect the current checkout, [AGENTS.md](../../../AGENTS.md), [knowledge index](../../../docs/README.md), affected implementation and tools. Identify the authoritative location; do not load all historical material.
2. For a terminology gap update [GLOSSARY.md](../../../docs/GLOSSARY.md); for approved behavior update the relevant specification; for a structural change update architecture and an ADR only if justified. Code/tests establish actual behavior, not permission to rewrite approved requirements.
3. For setup, API, UI or verification changes update the corresponding durable guide and executable contract/check as needed. Remove stale duplicated instructions rather than appending corrections in multiple places.
4. For a skill change keep name/description/activation precise, instructions short and references to authoritative docs. Store repository-local skills under .agents/skills; update the root capability index on additions/removals or changed capabilities. Keep tool-specific metadata optional for portability.
5. For a script or CI change document invocation, prerequisites, effects and safety boundaries in the owning guide. Prefer existing commands. Hooks are optional and tool-specific: add one only for a demonstrated repeated missed cheap deterministic check, with explicit event, script, approval/trust and failure behavior. Never automate destructive data changes, pushing commits or costly full suites on each edit. No mandatory hooks are configured initially.
6. For completed work follow [planning conventions](../../../planning/README.md): integrate durable decisions, retain evidence and remove completed plans from active use. Do not discard unaccounted requirements.
7. Run python scripts/check-docs.py and git diff --check from root. If the checker changes, run its tests; for skill changes inspect metadata, links and representative task discoverability. Verify affected scripts without touching working data. Record limitations.

For a recurring mistake fix the smallest relevant glossary entry, specification, standard, skill or executable check; an ordinary one-off mistake does not warrant a permanent rule. Keep the harness understandable and removable without changing application runtime.
