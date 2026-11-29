# Planning index — Organizational Approval System

This bundle is the backend implementation handoff. It does not implement the application. Copy `planning/` into the repository root. Work from `backend/MASTER_PLAN.md`, then one phase file at a time. The official product name is Organizational Approval System; older baseline titles use Hierarchical Approval System and refer to the same application.

## Authority and scope

1. `baseline/REQUIREMENTS.md` is an exact copy of the final consolidated business and conceptual handover (29 November 2026). It prevails over all prior discovery.
2. `baseline/DATABASE_DESIGN.md` and `baseline/API_CONTRACT.md` are exact copies of the proposed physical schema/technical design and API contract. `baseline/LOGICAL_ERD.html` is the earlier logical visual reference. Physical design refines the ERD; technical choices must not silently change requirements.
3. `backend/MASTER_PLAN.md` and phase documents add execution order, agreed stack, verification restrictions and narrow implementation defaults. They supersede older testing cadence and obsolete project-name conventions, not business rules. Where designs disagree or a major gap is discovered, document it and resolve before implementing affected behavior. Keep source baseline files immutable; record approved implementation refinements in `server/docs/project/` and update consumer docs in `server/docs/api/`.
4. The generated Spring Boot skeleton is an owner prerequisite. No frontend development is authorized.

See `backend/ENDPOINT_PHASE_MAP.md` for all 82 baseline API routes and ownership. The original baseline documents may refer to their previous filenames; use the corresponding files above. Plans are not verified migrations, code or an exported OpenAPI specification.
