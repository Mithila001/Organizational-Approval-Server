# Project knowledge

Choose the references relevant to the task. [AGENTS.md](../AGENTS.md) is the coding-agent entry point; [GLOSSARY.md](../GLOSSARY.md) defines shared terminology.

## Product specifications

These describe approved intended behavior. If implementation differs, report the discrepancy and resolve it rather than silently changing the requirement.

| Topic | Specification |
| --- | --- |
| Accounts, capabilities, delegation and scope | [Identity and authorization](specs/identity-and-authorization.md) |
| Graph, versions, staffing, coverage and routing | [Workflows](specs/workflows.md) |
| Content, decisions, delivery and personal work | [Letters and workspaces](specs/letters-and-workspaces.md) |
| Setup, profiles, policies and protected operations | [Organization and policies](specs/organization-and-policies.md) |

## Engineering and delivery

- [System architecture](ARCHITECTURE.md), [coding standards](CODING_STANDARDS.md), [architecture decisions](adr/README.md).
- [Server engineering and API](../server/docs/README.md), [client architecture](../client/docs/ARCHITECTURE.md), [UI guidelines](../client/docs/UI_GUIDELINES.md), [visual design system](../DESIGN.md).
- [Development and setup](GETTING_STARTED.md), [deployment](../server/docs/project/DEPLOYMENT.md), [troubleshooting](TROUBLESHOOTING.md).
- [User guide](USER_GUIDE.md), [acceptance evidence](../server/docs/project/ACCEPTANCE.md), [known alpha limitations](../CHANGELOG.md#limitations).
- [Planning and historical sources](../planning/README.md). Temporary proposals are not current specifications.

GitHub Actions runs backend and frontend verification on pull requests targeting `main`, and documentation verification on every push to any branch. The workflow definitions in [.github/workflows](../.github/workflows) list the individual checks.

Update the affected authoritative document with the corresponding implementation or approved requirement change. Keep references instead of copying facts between files.
