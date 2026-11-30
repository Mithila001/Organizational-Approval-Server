# Architecture

The React client presents administration, the Letter editor and personal queues. The Spring Boot API checks permissions and orchestrates operations across identity, workflow, Letters and media. PostgreSQL stores policies, assignments, revisions, decisions and audit events.

```text
Browser (React) -> Spring Boot API -> PostgreSQL
                         |
                         +-> Private file storage and ClamAV when enabled
```

An organizational unit determines administrative scope. A workflow node assigns responsibility along an approval route. Submission records the route for that instance and each decision records the revision and actor. Supported handovers move unfinished responsibilities to eligible replacements while preserving historical actions. [Letter workflow and visibility rules](../server/docs/api/LETTERS.md)

Roles and individual grants supply permissions. The API also checks live account state, scope and workflow context. Browser requests use bearer access tokens, with rotating refresh cookies and CSRF protection on cookie-authenticated operations. [Authentication](../server/docs/api/AUTHENTICATION.md)

The API authorizes downloads and retains attachment associations with historical revisions. Dev and demo allow format validation for trusted samples with scanning disabled. Production requires ClamAV scanning and rejects uploads when scanning is unavailable. [Media handling](../server/docs/project/MEDIA.md)

In development, Vite and Spring Boot run natively and Compose supplies PostgreSQL. Vite proxies requests to the backend. The deployment overlay defines a containerized server with persistent storage and operator-provided secrets. [Backend engineering notes](../server/docs/project/README.md) · [Deployment](../server/docs/project/DEPLOYMENT.md)

## Configuration and operational integrity principles

These are agreed, enduring design principles for OAS, including its next version. They describe required design behavior, not a claim that every safeguard has already been implemented in the current alpha.

- **Protect system flow.** Reject ordinary configuration changes that violate domain invariants, invalidate published workflow responsibilities, prevent unfinished work from completing, or leave retained data or operational processes inconsistent. Apply authorization and business-integrity checks independently, including to Super User operations. Use explicit backend rules; an authorized actor does not bypass domain validity.
- **Keep configurability purposeful.** Expose configuration where real organizational needs justify it. Keep fundamental security, consistency and lifecycle constraints fixed; prefer a small, understandable set of options to arbitrary rule engines or speculative flexibility.
- **Respect operator responsibility.** Authorized users are responsible for choosing appropriate business configurations. The system enforces clear boundaries and explains rejected changes, but does not attempt to optimize, second-guess or automatically repair every valid business decision. For example, a properly authorized role reassignment is not invalid merely because the destination role has more permissions.
- **Separate disruptive operations from ordinary configuration.** Training, controlled cleanup, draining or emergency termination must be considered separately, with explicitly defined authority, lifecycle, data-retention and recovery rules. They must not become a shortcut for bypassing ordinary configuration restrictions. Their exact supported behavior is to be finalized through the relevant architecture discussions.

The detailed operation-level checks and verification cases must be agreed during domain design and the final capability and authorization review before implementation.

## Identity and authorization

V4 separates the protected system principal from ordinary role and unit membership. Ordinary authorization combines role capabilities with individual ALLOW and DENY overrides. Delegated administration additionally requires an operation target and the applicable scope. Administrative unit and workflow scopes are independent of contextual Letter access. The organization setup state participates in live account validity for login, refresh and bearer requests.

Security changes take the exclusive authorization advisory lock before reading authority or locking workflows. Ordinary business transactions take the shared lock. Identity mutations affecting legacy assignments fail closed when coverage cannot be verified. Emergency suspension commits account denial, session invalidation, audit and a durable impact marker together.
