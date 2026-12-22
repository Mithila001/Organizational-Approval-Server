# Organizational Approval System

![Version](https://img.shields.io/badge/version-0.1.0--alpha.1-blue)
[![License](https://img.shields.io/badge/license-PolyForm%20Noncommercial%201.0.0-blue)](LICENSE)
[![Backend verification](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml/badge.svg)](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml)

The Organizational Approval System (OAS) is a configurable workflow-based communication platform for internal correspondence. Organizations define specific processes, assign employees to responsibilities, and route documents called **Letters** through those processes.

It is intended for communication that needs clear responsibilities, formal decisions, controlled access and a traceable history. An organization can establish a recurring workflow or a temporary project-specific workflow without moving all its daily operations into OAS. The application is not an ERP or a replacement for general communication tools.

This project is an alpha showcase of a modular backend and its corresponding web application.

## Technology stack

| Area | Technologies |
| --- | --- |
| Backend | Java 25, Spring Boot 4.2, Spring MVC, Spring Security, Maven |
| Frontend | React 19, TypeScript, Vite, Ant Design 6, Tailwind CSS 4, TanStack Query |
| Database | PostgreSQL 18, Flyway |
| Authentication | Argon2id, RS256 JWT access tokens, rotating refresh cookies, CSRF protection |
| Infrastructure | Docker Compose, private file storage, ClamAV |
| Verification | JUnit, Testcontainers, GitHub Actions |

## Application preview

<table>
  <tr>
    <td width="50%" align="center"><strong>Personal dashboard</strong><br><img src="docs/images/image1.png" alt="Personal dashboard showing the work queue and recent Letters"></td>
    <td width="50%" align="center"><strong>Workflow designer</strong><br><img src="docs/images/image3.png" alt="Workflow designer showing checkpoints and routes"></td>
  </tr>
  <tr>
    <td width="50%" align="center"><strong>Workflow staffing</strong><br><img src="docs/images/image4.png" alt="Workflow staffing dialog showing eligible employees"></td>
    <td width="50%" align="center"><strong>System overview</strong><br><img src="docs/images/image2.png" alt="System overview showing readiness and organization records"></td>
  </tr>
</table>

## What it can do

- **Organization administration:** configure units, roles, individual permissions, profiles and administrative scope.
- **Workflow design:** create versioned workflow graphs, define routes and assign eligible participants to checkpoints.
- **Letter processing:** draft, submit, verify, approve and reject Letters, with revision history and linked resubmissions.
- **Communication:** distribute read-only references, create independent follow-up Letters, send notifications and request personal acknowledgements.
- **Personal workspaces:** view pending tasks, drafts, acknowledgements and authorized correspondence.
- **Operational controls:** retain business audit events, protect private attachments and inspect system readiness.

## Installation

OAS uses Python and Docker Compose for environment setup and lifecycle commands. Dev runs Java and Vite on the host. Demo and Prod run PostgreSQL, Spring Boot and the compiled React frontend in Docker. All environments have separate data and credentials. [Prerequisites and configuration](docs/GETTING_STARTED.md)

From the repository root, prepare a local Dev environment:

```text
python oas.py setup --env dev
python oas.py start --env dev --service database
python oas.py initialize --env dev
```

In separate terminals, run `python oas.py start --env dev --service backend` and `python oas.py start --env dev --service frontend`. Open **http://127.0.0.1:5173**. For a prepopulated local showcase, run `python oas.py populate --env dev --scenario Demo-CeylonAxisEngineering-Full` before starting the backend.

For a fully containerized local showcase, use `--env demo` for setup, database startup, initialization and optional population. Start both application services with `python oas.py start --env demo` and open **http://127.0.0.1:5174**. The deployment guide covers Production, exact HTTPS origins and private configuration. [Deployment](docs/operations/DEPLOYMENT.md)

For scheduled snapshots, recovery and maintenance, see [Backup, restoration and operational resets](docs/operations/MAINTENANCE.md).

## System design

OAS is a modular monolith with a separate React client. Spring Boot owns business rules, authorization and workflow execution. PostgreSQL stores organization and workflow data, Letters, revisions and audit events. Validated file bytes are stored on a private filesystem.

```mermaid
flowchart LR
    UI["React / Vite"] -->|REST API| API["Spring Boot"]
    API --> DB[("PostgreSQL")]
    API --> MEDIA["Private file storage"]
    API --> SCAN["ClamAV"]
```

Workflows are directed acyclic graphs (DAGs). Each published version defines checkpoint responsibilities and routes; a Letter stays pinned to its submitted version. For example:

```text
Site engineer -> Site review -> Engineering review -> Project decision -> End
                                                          |
                                               Notify participants
```

A continuing route keeps the original Letter. Additional actionable branches create independent derived Letters; passive delivery distributes read-only references. Acknowledgement does not block finality, and administration does not automatically grant Letter-content access.

See [system architecture](docs/architecture/OVERVIEW.md) and [business specifications](docs/README.md#product-specifications).

## Using the application

The [application user guide](docs/USER_GUIDE.md) explains initial setup, ordinary administration, workflow creation and the Letter lifecycle with Ceylon Axis examples.

## Development

| Location | Responsibility |
| --- | --- |
| [server/](server/) | Java backend, Flyway migrations, seed fixtures, integration tests |
| [client/](client/) | React application and frontend verification |
| [oas.py](oas.py) / [scripts/](scripts/) | Environment lifecycle and development verification |
| [docs/](docs/) | Shared documentation, business rules and architecture decisions |

The backend is authoritative for business behavior and API contracts. Use disposable databases for destructive tests.

From the repository root:

```powershell
.\scripts\check.ps1 -Frontend
python scripts/check-docs.py
```

Backend tests (from `server/`, Docker running):

```powershell
.\mvnw.cmd spotless:check verify
```

Frontend checks (from `client/`):

```powershell
npm run typecheck
npm run lint
npm run build
```

GitHub Actions runs verification only for pull requests targeting `main`, including updates to an open pull request. Ordinary branch pushes without such a pull request do not start CI. The gate runs backend unit and PostgreSQL integration tests, static API contract checks, frontend lint/build and core graph/canvas checks, and documentation validation. Superseded runs are cancelled. Run additional checks locally when the affected code or release risk warrants them; see [backend verification](docs/verification/VERIFICATION.md) and [frontend development](docs/development/FRONTEND.md). There is no automatic deployment pipeline.

## Documentation

| Guide | Purpose |
| --- | --- |
| [Installation](docs/GETTING_STARTED.md) | Setup, configuration and troubleshooting |
| [User guide](docs/USER_GUIDE.md) | Practical application walkthrough |
| [Architecture](docs/architecture/OVERVIEW.md) | System design and responsibilities |
| [Backend and API](docs/README.md) | Implementation and HTTP contracts |
| [Frontend](docs/development/FRONTEND.md) | Client development |
| [Documentation index](docs/README.md) | All shared references |

## Project status

This is an alpha showcase. Automated verification and local seed acceptance are recorded in the [acceptance evidence](docs/verification/ACCEPTANCE.md). Complete browser role coverage, deployment and scanner-backed operations remain unverified. See the [changelog and limitations](CHANGELOG.md).

## License

Project-owned software in this revision is available under the [PolyForm Noncommercial License 1.0.0](LICENSE). It permits uses covered by its terms, including personal study and noncommercial experimentation; commercial use outside those terms requires separate permission from the rights holder. This is source-available software, not an OSI-approved open-source license.

Third-party components and dependencies retain their respective licenses and notices. In particular, the bundled [Impeccable tool license](.agents/skills/impeccable/LICENSE) and [third-party notices](.agents/skills/impeccable/NOTICE.md) remain separate from the OAS license. The license change does not revoke permissions already granted for earlier MIT-licensed copies.
