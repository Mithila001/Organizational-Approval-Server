---
name: oas-verify
description: Select and execute proportionate verification for OAS source, API, migration, integration, UI, configuration or documentation changes. Use for regression checks, acceptance, contract refresh, and concrete test failures; report actual evidence.
---

# Verify OAS

Inspect the change and existing evidence before running commands. Do not repeat an unchanged green full suite for reassurance; compare affected content and tested commit first.

| Affected area | Verification reference |
| --- | --- |
| Backend policy/domain/SQL | [Backend verification](../../../docs/verification/VERIFICATION.md) |
| HTTP routes or DTOs | Same guide: independent manifest and runtime OpenAPI comparison |
| Frontend | [Client checks](../../../docs/verification/VERIFICATION.md#frontend-verification), [visual guidance](../../../docs/development/UI_GUIDELINES.md) |
| Setup/launch/seed | [Getting started](../../../docs/GETTING_STARTED.md), [development](../../../docs/development/BACKEND.md) |
| Deployment/scanner/reset | [Deployment](../../../docs/operations/DEPLOYMENT.md), [media](../../../docs/development/MEDIA.md) |
| Documentation, skills or CI references | From root: python scripts/check-docs.py; review git diff --check |

1. Choose the smallest check that addresses the risk. Run the full backend gate for material cross-domain changes or final backend acceptance, not for Markdown edits. Check the exit status and actual fresh test reports; a skipped-test package is not acceptance.
2. Use disposable resources for database/migration/reset and runtime contract checks. Never seed/reset a working database for verification. Protect local credentials, logs and owner processes.
3. For intentional route changes update the independent inventory, rebuild and refresh generated OpenAPI using the existing helper; never hand-edit generated JSON to hide mismatches.
4. For UI work use typecheck/lint/build as relevant and inspect rendered behavior when possible. Distinguish static checks from authenticated browser acceptance. No fabricated simulation, scanner or deployment success.
5. Investigate the first concrete failure, fix the root cause within scope and rerun affected checks. Do not suppress tests or loosen security to get green results.

Report commands and outcomes, tested revision/content, test counts where available, skipped/unavailable checks and concrete remaining risks. Update [acceptance evidence](../../../docs/verification/ACCEPTANCE.md) only for meaningful milestones, not every invocation.
