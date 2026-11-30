# Planning index — Organizational Approval System

## Active backend upgrade — 30 November 2026

Start with [backend-upgrade/README.md](backend-upgrade/README.md) for the current **five-phase** backend implementation handoff. It is based on the finalized November 30 identity, graph workflow, Letter lifecycle, workspace and governance decisions, with three implementation phases and two bounded evaluation phases. Execute only the phase explicitly assigned by the owner, then stop for the model switch. Progress is temporary in that folder's `STATUS.md`.

The `backend/` seven-phase plan and `baseline/` contracts below describe the earlier implementation. They are historical and must not override the later decisions or restart the old phase sequence. The new plan is documentation only until an implementation phase is explicitly started. The official product name remains Organizational Approval System.

## Historical first implementation bundle — 29 November 2026

The original bundle below was the backend implementation handoff. Older baseline titles use Hierarchical Approval System and refer to the same application. Preserve these records only as useful historical context; the current upgrade's source precedence is defined in `backend-upgrade/AGREED_REQUIREMENTS.md`.

### Historical authority and scope

1. `baseline/REQUIREMENTS.md` is an exact copy of the then-final consolidated business and conceptual handover (29 November 2026). It prevailed over earlier discovery, but later finalized November 30 decisions now supersede conflicting requirements.
2. `baseline/DATABASE_DESIGN.md` and `baseline/API_CONTRACT.md` are exact copies of the proposed physical schema/technical design and API contract. `baseline/LOGICAL_ERD.html` is the earlier logical visual reference. Physical design refines the ERD; technical choices must not silently change requirements.
3. `backend/MASTER_PLAN.md` and phase documents add execution order, agreed stack, verification restrictions and narrow implementation defaults. They supersede older testing cadence and obsolete project-name conventions, not business rules. Where designs disagree or a major gap is discovered, document it and resolve before implementing affected behavior. Keep source baseline files immutable; record approved implementation refinements in `server/docs/project/` and update consumer docs in `server/docs/api/`.
4. The generated Spring Boot skeleton is an owner prerequisite. No frontend development is authorized.

See `backend/ENDPOINT_PHASE_MAP.md` for all 82 baseline API routes and ownership. The original baseline documents may refer to their previous filenames; use the corresponding files above. Plans are not verified migrations, code or an exported OpenAPI specification.

