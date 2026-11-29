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
