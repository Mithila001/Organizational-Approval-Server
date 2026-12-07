# Organizational Approval System

![Alpha](https://img.shields.io/badge/status-alpha-orange)
![Version](https://img.shields.io/badge/version-0.1.0--alpha.1-blue)
[![MIT License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Backend verification](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml/badge.svg)](https://github.com/Mithila001/Organizational-Approval-Server/actions/workflows/backend.yml)

The Organizational Approval System helps organizations route internal Letters through configurable, versioned workflows. Employees submit correspondence, reviewers verify or reject it, and final approvers record a decision. It is designed for teams that need clear responsibility and a record of who decided what. **v0.1.0-alpha.1** is the first demonstration release.

## Features

- Organizational units, users, roles, individual permission grants and scoped HR administration.
- Versioned directed-acyclic workflow graphs, shared responsibilities, independent derived Letters and staffing handovers.
- Letter drafting, submission, verification, approval and rejection, with revision history and linked corrections.
- Outcome acknowledgements, private attachments, personal work queues, notifications and administrative audit history.

## Screenshots

Application screenshots will be added under `docs/images/`.

<!-- Dashboard: docs/images/dashboard.png -->
<!-- Workflow configuration: docs/images/workflow.png -->
<!-- Letter drafting and approval: docs/images/letter.png -->
<!-- Administration: docs/images/administration.png -->

## How approvals work

A creator submits a Letter into an eligible Entry of a published workflow version. Assigned occupants act on Human responsibilities; the configured action routes the Letter forward, may derive independent Letters, deliver read-only references or end the actionable path. Published versions are immutable, and each execution stays pinned to its original version. Personal acknowledgements are non-blocking. Organizational management scope does not grant automatic Letter access.

```text
Creator -> Entry -> Shared review task -> Decision -> END
                              |             |
                         Forward route   Read-only delivery
```

## Technology stack

| Area | Technologies |
| --- | --- |
| Frontend | React 19, TypeScript 5.8, Vite 7, Tailwind CSS 4, TanStack Query 5 |
| Backend | Java 25, Spring Boot 4.2.0, Maven Wrapper, Spring Security, springdoc 3.1.1 |
| Database | PostgreSQL 18.4 and Flyway |
| Authentication | Argon2id, RS256 access tokens, rotating refresh cookies and CSRF protection |
| Infrastructure | Docker Compose; ClamAV optional for dev/demo startup, required for uploads and production |

## Quick start

Install Git for Windows, Java 25, Node.js 22.12+, and Docker Desktop with Compose v2. Start Docker Desktop, clone the repository, check out the intended branch and run:

```powershell
.\scripts\setup.ps1
```

All local configuration is in root .env.dev. Development uses a single database, oas_dev. Choose one destructive seed to initialize it:

```powershell
.\scripts\seed-dev.ps1 -Mode Initialization
# OR (not both):
.\scripts\seed-dev.ps1 -Mode Full
```

The seed starts the backend. In another terminal, run:

```powershell
.\scripts\start-frontend.ps1
```

Open http://127.0.0.1:5173. Full seed: Ceylon Axis includes 31 ordinary employees in eight units, six workflows, and 68 Letters including resubmissions and derived follow-ups. Click a grouped fixture account on the local development login page, or sign in manually using OAS_DEV_SEED_PASSWORD in root .env.dev (default CaeDemo2026A). Initialization seed: use OAS_BOOTSTRAP_PASSWORD, change it, and complete the setup UI. For later starts use the non-destructive start-backend.ps1 script. See [installation](docs/GETTING_STARTED.md) for details.

## Documentation

| Guide | Covers |
| --- | --- |
| [Installation](docs/GETTING_STARTED.md) | Setup, startup and sample accounts |
| [Application usage](docs/USER_GUIDE.md) | A complete approval lifecycle |
| [Architecture and business rules](docs/ARCHITECTURE.md) | Components, responsibilities and access |
| [API](server/docs/api/README.md) | Endpoint reference and OpenAPI contract |
| [Authentication](server/docs/api/AUTHENTICATION.md) | Tokens, sessions and authorization |
| [Deployment](server/docs/project/DEPLOYMENT.md) | Demo and production configuration |
| [Troubleshooting](docs/TROUBLESHOOTING.md) | Local startup and runtime issues |
| [Known limitations](CHANGELOG.md#limitations) | Verification coverage and deployment gaps |
| [Product specifications and engineering index](docs/README.md) | Current business rules and technical guidance |
| [Agent guidance](AGENTS.md) | Repository-local development capabilities |

## Status and license

Backend acceptance evidence is commit-specific. Frontend integration coverage remains partial; full deployment, restart persistence and live scanner acceptance remain open. Uploads fail closed when scanning is disabled or unavailable. See [acceptance evidence](server/docs/project/ACCEPTANCE.md).

The project uses the [MIT License](LICENSE). Dependencies retain their own licenses.
