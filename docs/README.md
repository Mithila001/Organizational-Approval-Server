# Documentation

Start with the [project README](../README.md) for the overview, technology stack and installation options.

## Install and use

- [Installation and configuration](GETTING_STARTED.md): setup, seed options, environment settings, scanning and troubleshooting.
- [User guide](USER_GUIDE.md): organization setup, workflow design and Letter processing.
- [Glossary](GLOSSARY.md): consistent domain terminology.

## Develop and operate

- [System architecture](architecture/OVERVIEW.md) and [architecture decisions](architecture/adr/README.md).
- [Backend development](development/BACKEND.md), [frontend development](development/FRONTEND.md), [engineering standards](development/CODING_STANDARDS.md), [UI guidelines](development/UI_GUIDELINES.md) and [media](development/MEDIA.md).
- [API reference](api/README.md), [authentication](api/AUTHENTICATION.md), [administration](api/ADMINISTRATION.md), [Letters](api/LETTERS.md) and [client integration](api/CLIENT_INTEGRATION.md). The [OpenAPI export](api/openapi.json) and [route manifest](api/route-manifest.json) are checked against the API.
- [Deployment](operations/DEPLOYMENT.md), [backup and maintenance](operations/MAINTENANCE.md), [verification](verification/VERIFICATION.md), [acceptance evidence](verification/ACCEPTANCE.md) and [release limitations](../CHANGELOG.md#limitations).

## Product specifications

These approved business requirements are shared by developers and coding agents. They describe intended behavior; source and tests establish observed behavior. Resolve discrepancies rather than silently changing requirements.

| Topic | Specification |
| --- | --- |
| Accounts, capabilities, delegation and scope | [Identity and authorization](specs/identity-and-authorization.md) |
| Graph, versions, staffing and routing | [Workflows](specs/workflows.md) |
| Content, decisions, delivery and personal work | [Letters and workspaces](specs/letters-and-workspaces.md) |
| Setup, profiles, policies and protected operations | [Organization and policies](specs/organization-and-policies.md) |

## Development guidance

AI coding agents begin at [AGENTS.md](../AGENTS.md). [Planning](../planning/README.md) contains unfinished work, not current business specifications.
