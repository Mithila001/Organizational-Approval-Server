# Backend documentation

The Java 25 / Spring Boot backend owns the REST API, business rules, authorization, workflow execution and persistence. Start with the [system architecture](../../docs/ARCHITECTURE.md) for context.

## Develop and operate

| Guide | Scope |
| --- | --- |
| [Foundation](project/FOUNDATION.md) | Module structure, schema, transactions, security and runtime configuration |
| [Development](project/DEVELOPMENT.md) | Native runtime, seed fixture internals and initialization |
| [Deployment](project/DEPLOYMENT.md) | Operator configuration, Compose, TLS, backup and recovery |
| [Media](project/MEDIA.md) | Private files, scanner behavior, limits and reconciliation |
| [Verification](project/VERIFICATION.md) | Automated checks and test coverage |
| [Acceptance evidence](project/ACCEPTANCE.md) | Recorded results and remaining boundaries |

## API

- [API reference](api/README.md): common conventions and route inventory.
- [Authentication](api/AUTHENTICATION.md): credentials, CSRF, sessions, authority and setup/recovery.
- [Letters and workspaces](api/LETTERS.md): queues, revision visibility, delivery and attachments.
- [Administration](api/ADMINISTRATION.md): identity, workflow management, policies and protected operations.
- [Client API integration](../../client/docs/API_INTEGRATION.md): request sequencing, navigation and consumer preconditions.

The committed [OpenAPI export](api/openapi.json) and independent [route manifest](api/route-manifest.json) are checked against actual runtime behavior. The [shared business specifications](../../docs/README.md#product-specifications) describe intended rules.
