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

| Approach | Best for | Runtime |
| --- | --- | --- |
| Local development | Exploring the showcase or changing source | Spring Boot and Vite on the host; PostgreSQL in Docker |
| Containerized deployment | Isolated demo or deployment evaluation | Backend and PostgreSQL in Docker; frontend built and served separately |

The local Windows setup is the recommended starting point. Full container deployment acceptance is not yet established.

### Local development (Windows)

Install Java 25, Node.js 22.12+, Git for Windows (with OpenSSL), Docker Desktop in Linux-container mode, and PowerShell 5.1 or 7. Start Docker Desktop.

```powershell
git clone https://github.com/Mithila001/Organizational-Approval-Server.git
cd Organizational-Approval-Server
# Before the first release, use the current development branch.
git switch feature-a
.\scripts\setup.ps1
```

The branch command is needed while the first release is being prepared. Once a release is published, use its tag or the corresponding released branch instead. Setup prepares the local environment file, database and signing keys, and installs frontend dependencies. It preserves existing database records.

For a first evaluation, initialize the sample organization:

```powershell
.\scripts\seed-dev.ps1 -Mode Full
```

**Warning:** Explicit seeding replaces the local `oas_dev` database. Stop the backend and disconnect database clients before reseeding. Do not run a seed just to start the application again.

The seed starts the backend. Open a second terminal at the repository root:

```powershell
.\scripts\start-frontend.ps1
```

Open **http://127.0.0.1:5173**. The Full seed provides a fictional engineering company, Ceylon Axis Engineering, with 32 accounts (including the protected administrator), eight units, six workflows and 68 Letters including follow-ups and resubmissions.

Use a showcase account such as `maliths` (site engineer) or `dilinif` (HR manager) with the value of `OAS_DEV_SEED_PASSWORD` in root `.env.dev`. The disposable default is `CaeDemo2026A`. The local development login helper currently offers fixture accounts. Never use these credentials for public deployment.

For later starts, use the non-destructive command below and start the frontend separately:

```powershell
.\scripts\start-backend.ps1
```

See [installation and configuration](docs/GETTING_STARTED.md) for more details.

### Containerized deployment

The local containerized demo uses Docker Desktop, Git for Windows with OpenSSL, and PowerShell 5.1 or 7. It serves the frontend at `http://127.0.0.1:5174`. Initialize once with ` .\scripts\start-demo.ps1 -Seed Full`, then use ` .\scripts\start-demo.ps1` for ordinary data-preserving startup. Stop with `docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml -f compose.demo.yaml --profile demo down`. The explicit reset command is ` .\scripts\start-demo.ps1 -Seed Full -Reset`. Configuration and fixture password are in ignored `.env.demo`. Named database, media and log volumes persist across stop. This seeded shared-password demo is for loopback use only.

For production-oriented configuration, use [compose.yaml](compose.yaml) with [compose.deploy.yaml](compose.deploy.yaml) and follow the [deployment guide](server/docs/project/DEPLOYMENT.md). Do not use the demo credentials on public interfaces.

Prepare a separate environment file, database role/database, unique credentials and signing keys. For example, after copying `.env.example` to `.env.demo` and configuring it, validate the isolated Compose project from the repository root:

```powershell
docker compose -p oas-demo --env-file .env.demo -f compose.yaml -f compose.deploy.yaml --profile demo config --quiet
```

Follow the [deployment guide](server/docs/project/DEPLOYMENT.md) for provisioning PostgreSQL, building and starting the server, initial administrator setup and serving the separately built frontend through a web server or reverse proxy. Do not run local seed commands against deployment data. The runtime profile is a technical setting, not a claim of production readiness or a grant of commercial-use rights.

## Configuration

The single [environment template](.env.example) defines the common settings. Each environment has a private root configuration file; do not commit it.

| Profile | File | Purpose |
| --- | --- | --- |
| dev | .env.dev | Local development and seeded showcase |
| demo | .env.demo | Isolated demonstration runtime |
| prod | .env.prod | Production-oriented settings; not certified production-ready |

| Setting | Purpose | Local default |
| --- | --- | --- |
| OAS_API_PORT | Backend HTTP port | 8080 |
| OAS_FRONTEND_PORT | Vite development port | 5173 |
| OAS_DB_PORT | PostgreSQL host port | 5433 |
| OAS_DEV_SEED_PASSWORD | Shared disposable fixture credential | CaeDemo2026A |
| OAS_BOOTSTRAP_USERNAME | Protected administrator username | system |
| OAS_SCANNER_ENABLED | Enable malware scanning | false |
| VITE_API_BASE_URL | Frontend API base | /api/v1 |

Uploads are rejected when scanning is disabled or unavailable. See [file scanning](docs/GETTING_STARTED.md#file-scanning) before testing attachments. Deployment requires separate database credentials, signing keys and browser access configuration.

### Seed options

All local seed modes use the same database. Choose one based on the part of the application you want to explore.

| Mode | Data created |
| --- | --- |
| Initialization | Protected account only; complete setup through the UI |
| Organization | Active organization, roles, units and employees |
| Configured | Organization plus published, staffed workflows |
| Full | Complete Ceylon Axis showcase with operational history |
| Extended | Full plus a large draft and controlled suspension scenario |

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

See [system architecture](docs/ARCHITECTURE.md) and [business specifications](docs/README.md#product-specifications).

## Using the application

The [application user guide](docs/USER_GUIDE.md) explains initial setup, ordinary administration, workflow creation and the Letter lifecycle with Ceylon Axis examples.

## Development

| Location | Responsibility |
| --- | --- |
| [server/](server/) | Java backend, Flyway migrations, seed fixtures, integration tests |
| [client/](client/) | React application and frontend verification |
| [scripts/](scripts/) | Setup, startup, seed, smoke and documentation checks |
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

GitHub Actions runs verification only for pull requests targeting `main`, including updates to an open pull request. Ordinary branch pushes without such a pull request do not start CI. The gate runs backend unit and PostgreSQL integration tests, static API contract checks, frontend lint/build and core graph/canvas checks, and documentation validation. Superseded runs are cancelled. Run additional checks locally when the affected code or release risk warrants them; see [backend verification](server/docs/project/VERIFICATION.md) and [client development](client/README.md). There is no automatic deployment pipeline.

## Documentation

| Guide | Purpose |
| --- | --- |
| [Installation](docs/GETTING_STARTED.md) | Setup, configuration and troubleshooting |
| [User guide](docs/USER_GUIDE.md) | Practical application walkthrough |
| [Architecture](docs/ARCHITECTURE.md) | System design and responsibilities |
| [Backend and API](server/docs/README.md) | Implementation and HTTP contracts |
| [Frontend](client/README.md) | Client development |
| [Documentation index](docs/README.md) | All shared references |

## Project status

This is an alpha showcase. Automated verification and local seed acceptance are recorded in the [acceptance evidence](server/docs/project/ACCEPTANCE.md). Complete browser role coverage, deployment and scanner-backed operations remain unverified. See the [changelog and limitations](CHANGELOG.md).

## License

Project-owned software in this revision is available under the [PolyForm Noncommercial License 1.0.0](LICENSE). It permits uses covered by its terms, including personal study and noncommercial experimentation; commercial use outside those terms requires separate permission from the rights holder. This is source-available software, not an OSI-approved open-source license.

Third-party components and dependencies retain their respective licenses and notices. In particular, the bundled [Impeccable tool license](.agents/skills/impeccable/LICENSE) and [third-party notices](.agents/skills/impeccable/NOTICE.md) remain separate from the OAS license. The license change does not revoke permissions already granted for earlier MIT-licensed copies.
