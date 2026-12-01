# Server documentation

- [API reference](api/README.md): current consumer contracts and route inventory.
- [Authentication](api/AUTHENTICATION.md): credentials, CSRF, current authority and setup/recovery gates.
- [Letters and workspaces](api/LETTERS.md): responsibility queues, revision visibility, delivery context and private media.
- [Administration](api/ADMINISTRATION.md): identities, profiles, workflow operations, audit and protected system controls.
- [Development](project/DEVELOPMENT.md): local runtime, organization initialization and disposable verification.
- [Deployment](project/DEPLOYMENT.md): operator configuration, maintenance and recovery.
- [Frontend handover](project/FRONTEND_HANDOVER.md): request sequencing and navigation contracts.
- [Engineering index](project/README.md) and [Foundation](project/FOUNDATION.md): backend structure and configuration.

Operational commands and permanent contracts live under `server/scripts/`, `scripts/`, and these documentation directories. Generated API shape is checked against [route-manifest.json](api/route-manifest.json) and a disposable runtime export. Historical implementation reports are not current API or acceptance specifications.

For intended domain behavior use the [living specifications](../../docs/README.md#product-specifications); for historical verification see [acceptance evidence](project/ACCEPTANCE.md).
