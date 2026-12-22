# Documentation

Start with the [project README](../README.md) for the overview, technology stack and installation options.

## Install and use

- [Installation and configuration](GETTING_STARTED.md): setup, seed options, environment settings, scanning and troubleshooting.
- [User guide](USER_GUIDE.md): organization setup, workflow design and Letter processing.
- [Glossary](GLOSSARY.md): consistent domain terminology.

## Develop and operate

- [System architecture](architecture/OVERVIEW.md), [engineering and documentation standards](development/CODING_STANDARDS.md), [architecture decisions](architecture/adr/README.md).
- [Backend engineering](development/BACKEND.md), [deployment](operations/DEPLOYMENT.md), [verification](verification/VERIFICATION.md).
- [Client development](../client/README.md), [client architecture](development/FRONTEND.md), [API integration](api/CLIENT_INTEGRATION.md), [UI guidelines](development/UI_GUIDELINES.md).
- [Acceptance evidence](verification/ACCEPTANCE.md) and [release limitations](../CHANGELOG.md#limitations).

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

## Backend and API navigation

The Java 25 / Spring Boot backend owns the REST API, business rules, authorization, workflow execution and persistence. Start with the [system architecture](architecture/OVERVIEW.md) for context.

### Develop and operate

| Guide | Scope |
| --- | --- |
| [Foundation](development/BACKEND.md) | Module structure, schema, transactions, security and runtime configuration |
| [Development](development/BACKEND_DEVELOPMENT_PHASE2.md) | Native runtime, seed fixture internals and initialization |
| [Deployment](operations/DEPLOYMENT.md) | Operator configuration, Compose, TLS, backup and recovery |
| [Media](development/MEDIA.md) | Private files, scanner behavior, limits and reconciliation |
| [Verification](verification/VERIFICATION.md) | Automated checks and test coverage |
| [Acceptance evidence](verification/ACCEPTANCE.md) | Recorded results and remaining boundaries |

### API

- [API reference](api/README.md): common conventions and route inventory.
- [Authentication](api/AUTHENTICATION.md): credentials, CSRF, sessions, authority and setup/recovery.
- [Letters and workspaces](api/LETTERS.md): queues, revision visibility, delivery and attachments.
- [Administration](api/ADMINISTRATION.md): identity, workflow management, policies and protected operations.
- [Client API integration](api/CLIENT_INTEGRATION.md): request sequencing, navigation and consumer preconditions.

The committed [OpenAPI export](api/openapi.json) and independent [route manifest](api/route-manifest.json) are checked against actual runtime behavior. The [shared business specifications](README.md#product-specifications) describe intended rules.

Phase 2 consolidation is pending for [backend development](development/BACKEND_DEVELOPMENT_PHASE2.md) and the [client README content](development/CLIENT_README_PHASE2.md).
