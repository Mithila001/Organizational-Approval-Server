# OAS coding-agent guide

Organizational Approval System (OAS) is a Java 25/Spring Boot/PostgreSQL modular server and React/TypeScript client. The server owns business authority; the client consumes its HTTP contracts.

## Start here

Read only the references relevant to the assigned task. Start with the current checkout and preserve unrelated changes.

| Task | Read |
| --- | --- |
| Domain terminology or behavior | [Glossary](docs/GLOSSARY.md), relevant [living specification](docs/README.md#product-specifications) |
| Architecture or implementation | [Architecture](docs/architecture/OVERVIEW.md), [coding standards](docs/development/CODING_STANDARDS.md), relevant module |
| Backend/API | [Server guide](docs/README.md), [foundation](docs/development/BACKEND.md), [API](docs/api/README.md) |
| Frontend | [Client architecture](docs/development/FRONTEND.md), [UI guidelines](docs/development/UI_GUIDELINES.md), [API integration](docs/api/CLIENT_INTEGRATION.md) |
| Setup/configuration | [Getting started](docs/GETTING_STARTED.md), [development](docs/development/BACKEND.md), [deployment](docs/operations/DEPLOYMENT.md), root environment template and scripts |
| Verification | [Backend verification](docs/verification/VERIFICATION.md), [client verification](docs/verification/VERIFICATION.md#frontend-verification) |
| Larger proposed changes | [Planning conventions](planning/README.md) |

## Authority and boundaries

- The owner's current authorized request and living specifications determine intended behavior; code and tests establish observed behavior. Do not silently change a requirement to match a bug. Resolve material contradictions before changing behavior.
- API shapes come from validated OpenAPI, actual controllers and the independent route manifest; ADRs explain accepted design choices. Historical plans are evidence, not active instructions.
- Backend first, frontend second: the server is authoritative for business behavior, validation, authorization and API contracts. For changes involving both layers, design, implement and verify the backend and its contracts before adapting the frontend. Do not change or compromise correct backend design, domain rules or API contracts merely to fit existing frontend implementation choices; use legitimate client needs as design input, then align the frontend with the approved backend. Frontend-only presentation changes do not require backend changes.
- Preserve protected authority, contextual Letter/media access, transaction integrity, and applied Flyway migrations. Never weaken controls to satisfy tests.
- Never reset/reseed a working database, delete operational records, expose secrets, or change deployment/security settings outside the authorized task. Local environment files and optional ignored helper.txt are private; do not require them for ordinary source review.
- Use the repository's expected system capability and documented workflow first (for example, Docker for disposable container work). If access is denied, try the same operation through an available approved access path, such as an elevated command when the tool reports that elevation is required. If it remains unavailable, stop the dependent task and report the exact tool/command, error and access needed. Do not silently switch to an uncommon alternative runtime, toolchain or workaround; use a substitute only when the repository documents it or the owner authorizes it. Continue independent work that does not depend on the blocked capability.
- Before starting a development service, check whether the configured port already has a listener and identify it before reuse. Track services you start, stop them when no longer needed, and report any left running; never stop an unrelated or user-owned process without authorization.
- Keep changes focused. Do not add dependencies, abstractions or agent automation without a concrete benefit.

## Project capabilities

Use these repository-local skills when applicable (load SKILL.md explicitly if the coding tool does not discover them):

- [impeccable](.agents/skills/impeccable/SKILL.md): design and document frontend visual systems and interfaces.
- [ui-development](.agents/skills/ui-development/SKILL.md): design, implement, review and refine frontend UI; load only the relevant visual, interaction, component or workspace guidance.
- [oas-domain-change](.agents/skills/oas-domain-change/SKILL.md): business behavior and cross-module changes.
- [oas-verify](.agents/skills/oas-verify/SKILL.md): focused verification, API changes and acceptance.
- [oas-maintain-harness](.agents/skills/oas-maintain-harness/SKILL.md): maintain project knowledge, skills, scripts and CI.

The public lifecycle entry point is [oas.py](oas.py). [Operational maintenance](docs/operations/MAINTENANCE.md) covers scoped backups, restoration and resets. Operational modules and standalone verification helpers live in [scripts/](scripts/). Backend contract and report tools live in [server/scripts/](server/scripts/). Automated checks live in [.github/workflows/](.github/workflows/). CI is a bounded verification gate for pull requests targeting `main` only; do not add push-triggered or deployment automation without owner approval. Keep detailed checks available locally and run them according to the risk of the change (see the verification guides). Run `python scripts/check-docs.py` after knowledge/capability changes, and run its unit tests when the checker changes. The existing .codex/hooks.json configures Impeccable checks; preserve the local tool setup. Do not install additional hooks or skill frameworks merely to work here.

## Completion and maintenance

- Verify the affected behavior with proportionate checks; use disposable test resources. Report actual commands/results and unverified areas; do not claim success from skipped tests.
- Follow the Approachable Professional documentation style in [engineering standards](docs/development/CODING_STANDARDS.md#documentation-style--approachable-professional). Update affected authoritative knowledge in the same change: glossary/specs for domain changes, architecture/ADRs for structural decisions, API/verification artifacts for contracts, setup guides for config, UI guidance for lasting conventions.
- When skills, scripts, hooks or CI change, update this capability map and affected references. Improve the smallest relevant source or deterministic check for recurring failures, not a new rule for every mistake.
- Keep temporary plans out of the normal knowledge path. On completion incorporate lasting decisions, retain evidence, and remove or archive completed working notes. Do not maintain duplicate copies of the same instructions.
