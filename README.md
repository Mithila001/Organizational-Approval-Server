# Organizational Approval System

<img src="docs/images/OAS-logo-blue-banner.svg" alt="Organizational Approval System banner" width="100%">

![Version](https://img.shields.io/badge/version-0.1.0--alpha.1-blue)
[![License](https://img.shields.io/badge/license-PolyForm%20Noncommercial%201.0.0-blue)](LICENSE)
[![Backend verification](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml/badge.svg)](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml)

The Organizational Approval System (OAS) is a configurable workflow-based application for official correspondence, document circulation and approvals. It is suited to government institutions, public-sector organizations and other organizations with formal communication across departments and locations.

Workflows can be established whenever they are needed, not just for permanent processes. For example, a government organization can bring employees from different departments or locations together for a project lasting a few weeks, create a dedicated workflow, assign responsibilities and exchange official correspondence for its duration. The same system can support administrative processes that continue for years.

Organizations can configure units, roles and permissions, design workflows on an interactive canvas, and exchange digital Letters with PDF and image attachments while maintaining a history of correspondence and decisions. OAS is an independently developed project exploring configurable workflows and structured organizational communication.

## Application preview

<table>
  <tr>
    <td width="50%" align="center"><strong>Personal dashboard</strong><br><a href="docs/images/application-ss/img-dashboard.png"><img src="docs/images/application-ss/img-dashboard.png" alt="Personal dashboard with employee workspace" width="100%"></a></td>
    <td width="50%" align="center"><strong>Workflow designer</strong><br><a href="docs/images/application-ss/img-workflow-1.png"><img src="docs/images/application-ss/img-workflow-1.png" alt="Workflow designer canvas" width="100%"></a></td>
  </tr>
  <tr>
    <td width="50%" align="center"><strong>Letter workspace</strong><br><a href="docs/images/application-ss/img-letter.png"><img src="docs/images/application-ss/img-letter.png" alt="Letter workspace" width="100%"></a></td>
    <td width="50%" align="center"><strong>Staff configuration</strong><br><a href="docs/images/application-ss/img-workflow-2.png"><img src="docs/images/application-ss/img-workflow-2.png" alt="Workflow staff configuration" width="100%"></a></td>
  </tr>
</table>

## Key features

- **Flexible workflow creation** — Bring employees from different units together, design processes on a canvas, define decision routes and assign eligible employees to responsibilities.
- **Workflow lifecycle and versioning** — Publish new versions while existing Letters remain associated with their original version. Earlier versions can drain, and exceptional termination preserves historical records.
- **Organizational administration** — Configure units, roles, employee accounts, permissions and administrative responsibilities through the protected Super User environment and delegated administration.
- **Digital correspondence** — Select an available workflow, compose and submit Letters with PDF or image attachments, and participate in structured review, verification and approval.
- **Personal workspaces** — Find assigned tasks, drafts, available workflows, received correspondence, notifications and acknowledgement requests; select a workflow and save a default preference.
- **Controlled access and traceability** — Retain Letter revisions, workflow version associations and recorded decisions, with correspondence access based on responsibility and context.

## Technology stack

| Area | Technologies |
| --- | --- |
| Backend | Java 25, Spring Boot 4.2, Spring Security, Maven |
| Frontend | React 19, TypeScript, Vite, Ant Design 6, Tailwind CSS 4, TanStack Query |
| Database | PostgreSQL 18, Flyway |
| Authentication and security | Argon2id, RS256 JWT, refresh-token rotation, CSRF protection |
| Infrastructure | Python lifecycle CLI, Docker Compose, Nginx, optional ClamAV |
| Verification | JUnit, Testcontainers, GitHub Actions |

## Quick start: Demo environment

Demo runs the application services in Docker and can be populated with optional sample data. You do not need Java, Maven, Node.js or PostgreSQL installed on the host.

### Prerequisites

Install Git, Python 3.10 or later, Docker with Compose v2 (2.24.4 or later) and BuildKit, and OpenSSL. On Windows, use Docker Desktop in Linux-container mode and Git for Windows with OpenSSL. On Ubuntu, use Docker Engine with the Compose v2 plugin and an account authorized to access the Docker daemon. Initial dependency and container image downloads require internet access.

Start Docker, then check the tools:

```text
git --version
python --version
openssl version
docker --version
docker compose version
docker info
```

Use `python3` in place of `python` where appropriate, such as on Ubuntu. Run the following commands from the repository root:

```text
git clone https://github.com/Mithila001/Organizational-Approval-Server.git
cd Organizational-Approval-Server
```

### Prepare and initialize

Setup creates missing private configuration and keys; validation checks the environment without starting services. Initialization applies migrations and establishes the protected administrator in the running database.

```text
python oas.py setup --env demo
python oas.py validate --env demo
python oas.py start --env demo --service database
python oas.py initialize --env demo
```

### Choose a population option

Before starting the backend or completing manual organization configuration, choose one option. The sample scenarios use Ceylon Axis Engineering, a fictional organization.

| Option | Description |
| --- | --- |
| Core initialization only | Start with an unconfigured organization and configure it manually. |
| Basic demonstration | Add a sample organization with employees, units and roles. |
| Full demonstration | Add the sample organization, staffed workflows and Letter activity. Recommended for exploring OAS immediately. |

For Basic, run:

```text
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Basic
```

For Full, run this instead:

```text
python oas.py populate --env demo --scenario Demo-CeylonAxisEngineering-Full
```

Population prompts for the protected account's current password. For a new local setup, the default username and generated temporary password are in the private `.env.demo` file as `OAS_BOOTSTRAP_USERNAME` and `OAS_BOOTSTRAP_PASSWORD`, unless you supplied them through another private configuration source. Population may consume that temporary password through a password change; use the current protected password afterward.

### Launch

```text
python oas.py start --env demo
```

Open **http://127.0.0.1:5174**. For manual setup, sign in with the protected bootstrap credentials and change the temporary password when prompted. After population, sign in with the current protected credentials or a disposable employee account such as `maliths`; the employee password is `OAS_DEMO_SEED_PASSWORD` in your private configuration. The [user guide](docs/USER_GUIDE.md) introduces the sample accounts and workflows. Keep credentials private.

Inspect the services or stop Demo with:

```text
python oas.py status --env demo
python oas.py stop --env demo
```

Stopping preserves application data. For host-based development and configuration, see [getting started](docs/GETTING_STARTED.md); for production deployment, see the [deployment guide](docs/operations/DEPLOYMENT.md).

## System architecture

OAS has a separate React frontend and a modular Spring Boot backend. The backend owns business rules, authorization and workflow execution; the frontend provides the corresponding interface. PostgreSQL stores relational data, while attachments are kept on a private filesystem. Docker Compose runs the containerized services, with Nginx serving the frontend and proxying API requests. ClamAV scanning is optional.

```mermaid
flowchart LR
    Browser[Browser] --> Nginx[Nginx / React frontend]
    Nginx -->|API| Backend[Spring Boot backend]
    Backend --> Database[(PostgreSQL)]
    Backend --> Files[Private attachment storage]
    Backend -.->|Optional scanning| Scanner[ClamAV]
```

Workflow definitions are versioned directed acyclic graphs. Submitted Letters remain pinned to their published version as workflows evolve. See the [architecture overview](docs/architecture/OVERVIEW.md) for the system's boundaries and design.

## Documentation

| Guide | Contents |
| --- | --- |
| [Getting started](docs/GETTING_STARTED.md) | Installation and configuration |
| [Application user guide](docs/USER_GUIDE.md) | Using OAS and the sample workflows |
| [System architecture](docs/architecture/OVERVIEW.md) | Components and responsibilities |
| [Backend development](docs/development/BACKEND.md) | Server implementation and workflows |
| [Frontend development](docs/development/FRONTEND.md) | Client architecture and development |
| [API reference](docs/api/README.md) | HTTP contracts |
| [Deployment](docs/operations/DEPLOYMENT.md) | Container deployment and production setup |
| [Backup and maintenance](docs/operations/MAINTENANCE.md) | Backup, recovery and operations |
| [Verification](docs/verification/VERIFICATION.md) | Checks and acceptance procedures |
| [Documentation index](docs/README.md) | Complete documentation navigation |

## Project status

OAS **0.1.0-alpha.1** is an independently developed showcase with implemented core functionality; it is not production-certified. The backend verification badge reports the GitHub Actions workflow for pull requests targeting `main`, not verification of this revision. See the [changelog](CHANGELOG.md) and [recorded acceptance evidence](docs/verification/ACCEPTANCE.md) for results and limitations.

## License

OAS is source-available under the [PolyForm Noncommercial License 1.0.0](LICENSE). The license permits uses covered by its terms, including personal study and noncommercial experimentation. Commercial use outside those terms requires separate permission from the rights holder.

Third-party components retain their respective licenses and notices, including the bundled [Impeccable license](.agents/skills/impeccable/LICENSE) and [third-party notices](.agents/skills/impeccable/NOTICE.md). The license change does not revoke permissions already granted for earlier MIT-licensed copies.
