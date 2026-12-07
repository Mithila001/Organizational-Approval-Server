# Documentation

Start with the [project README](../README.md) for the overview, technology stack and installation options.

## Install and use

- [Installation and configuration](GETTING_STARTED.md): setup, seed options, environment settings, scanning and troubleshooting.
- [User guide](USER_GUIDE.md): organization setup, workflow design and Letter processing.
- [Glossary](GLOSSARY.md): consistent domain terminology.

## Develop and operate

- [System architecture](ARCHITECTURE.md), [engineering and documentation standards](CODING_STANDARDS.md), [architecture decisions](adr/README.md).
- [Backend engineering and API](../server/docs/README.md), [deployment](../server/docs/project/DEPLOYMENT.md), [verification](../server/docs/project/VERIFICATION.md).
- [Client development](../client/README.md), [client architecture](../client/docs/ARCHITECTURE.md), [API integration](../client/docs/API_INTEGRATION.md), [UI guidelines](../client/docs/UI_GUIDELINES.md).
- [Acceptance evidence](../server/docs/project/ACCEPTANCE.md) and [release limitations](../CHANGELOG.md#limitations).

## Product specifications

These approved business requirements are shared by developers and coding agents. They describe intended behavior; source and tests establish observed behavior. Resolve discrepancies rather than silently changing requirements.

| Topic | Specification |
| --- | --- |
| Accounts, capabilities, delegation and scope | [Identity and authorization](specs/identity-and-authorization.md) |
| Graph, versions, staffing and routing | [Workflows](specs/workflows.md) |
| Content, decisions, delivery and personal work | [Letters and workspaces](specs/letters-and-workspaces.md) |
| Setup, profiles, policies and protected operations | [Organization and policies](specs/organization-and-policies.md) |

## Development guidance

AI coding agents begin at [AGENTS.md](../AGENTS.md). [Planning](../planning/README.md) contains unfinished work and pointers to selected historical records, not current business specifications.
