# System architecture

OAS is a modular monolith with a separate web client. It supports selectively configured communication workflows rather than one predefined approval process. The separation lets the backend enforce business behavior consistently while the client focuses on administration and personal workspaces. React presents organizational administration, workflow design and personal Letter work. The Spring MVC API owns authorization, domain integrity and orchestration; PostgreSQL stores identity, configuration, execution, revisions and business audit. Private filesystem storage retains validated media.

    React / Vite client
             |
       HTTP /api/v1
             |
      Spring Boot API
      |             |
    PostgreSQL    Private media + ClamAV

A workflow identity has immutable published DAG versions; a Letter execution pins one version. A shared human task belongs to individually eligible occupants, not to the administrator. Committed actions can create independent derived Letters and durable delivery intents; final outcome is independent of other work. Read the relevant [product specifications](README.md#product-specifications) for business behavior.

## Code ownership

Backend Java packages under [server/src/main/java/com/oas/server](../server/src/main/java/com/oas/server/):

| Package | Responsibility |
| --- | --- |
| common, security | HTTP errors, validation, authorization guard, live authority and sessions |
| user, profile | Accounts, roles, administrative restrictions, private profile metadata/photo |
| system, policy | Setup, maintenance/recovery, protected overview, operation reasons |
| workflow | Definitions, staffing, bounded validation, versions and execution/dispatch |
| letter | Content, revisions, provenance and contextual visibility |
| orchestration | Atomic cross-domain business actions, upload coordination |
| workspace, notification | Authorized personal projections and recipient work |
| media, audit | Private validated files and attributed transactional audit |

Controllers validate transport and call owning services; SQL persistence is explicit. Flyway owns migrations. See [backend foundation](../server/docs/project/FOUNDATION.md) for lock order, transaction boundaries, module structure, schema and runtime contracts. Do not add parallel authorization or graph engines.

The [client architecture](../client/docs/ARCHITECTURE.md) describes routing, state, shared components and current feature paths. Browser authorization is presentation only. API consumers use the [validated API reference](../server/docs/api/README.md), not inferred contracts from old screens.

## Security and operational integrity

- Protect system flow: reject ordinary changes that invalidate domain invariants, required workflow coverage or retained data. Apply authorization and business validity independently, including to protected authority.
- Keep configuration purposeful and bounded; no speculative generic rule engines.
- Respect operator responsibility for valid business decisions. Explain rejected operations without automatically optimizing or repairing legitimate configuration.
- Separate disruptive operations (training, cleanup, suspension, termination) from ordinary configuration, with explicit authority, retention and recovery.
- Guarded writes follow shared/exclusive authorization and stable row-lock order. Keep network calls outside held business locks. Revision visibility applies before search/count/sort; never infer content access from administration.
- Technical logs and business audit have separate purposes. Media access is contextual, and uploads fail closed when enabled scanning is unavailable. See [media](../server/docs/project/MEDIA.md) and [authorization](specs/identity-and-authorization.md).

## Runtime and delivery

Native development runs Vite and Spring Boot with Compose PostgreSQL. The lifecycle CLI resolves environment-specific files, mounted settings and runtime variables. See [getting started](GETTING_STARTED.md). Demo and Production use the shared deployment overlay and compiled React served through Nginx. Scanning is optional and enabled by default in Production. [Deployment guide](../server/docs/project/DEPLOYMENT.md) owns operator instructions.

Operational snapshots quiesce the backend, pair PostgreSQL with private media, and stage both before cutover. The local maintenance lock coordinates lifecycle operations, and a journal fences application startup during interrupted cutover. [Maintenance guide](../server/docs/project/MAINTENANCE.md)

[Architecture decision records](adr/README.md) explain significant trade-offs; [verification](../server/docs/project/VERIFICATION.md) describes how to establish evidence; consult actual test and CI results. Approved requirements are not automatic claims that all behavior has been independently verified.
