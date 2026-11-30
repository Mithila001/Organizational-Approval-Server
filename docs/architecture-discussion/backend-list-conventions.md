# Backend list conventions

**Status:** Principle agreed; API design proposed.

## Agreed direction

Any list that can grow beyond a small bounded collection (roughly ten records is a useful heuristic, not a hard threshold) should default to pagination, searching and sorting. Include useful resource-specific filters. A shared backend setup is preferred because the same behavior recurs across the application. Exceptions are permitted where a list is fixed, bounded or structurally meaningful as a whole, e.g. the permission catalogue or a workflow graph.

## Existing implementation

Most list endpoints already use zero-based pages, SQL LIMIT/OFFSET, count queries, default size 20 and maximum 100. Users and letters have search/filter support; sorting is typically fixed in SQL. Work queue requires a kind and resolves letter titles through extra client requests. The current shared `PageParameters` covers pagination validation but not all list behavior. See `server/src/main/java/com/oas/server/common/PageParameters.java`, `letter/LetterService.java` and `workflow/WorkflowQueries.java`.

## Proposed contract

Example: `GET /api/v1/users?page=0&size=20&search=manager&sort=displayName&direction=asc&unitId=...`

| Parameter | Convention |
|---|---|
| page | Zero-based; default 0 |
| size | Default 20; 1–100 |
| search | Trimmed, bounded text; resource-specific searchable fields |
| sort | Allowlisted resource-specific key |
| direction | asc or desc |
| filters | Resource-specific, validated |

Retain the existing page shape: items, page, size, totalItems, totalPages. Use stable tie-breakers (typically ID). Apply authorization and resource scope first, then search/filter, sort and pagination. The count must use the same authorized filter as the page. Do not allow arbitrary SQL identifiers or concatenate untrusted sort expressions; map supported keys to fixed expressions and bind values.

## Implementation shape to discuss

Share a small validated list request/response convention, sort-direction enum, safe sort mapping utility, and pagination helpers. Keep resource-specific queries, access predicates and filter semantics in the domain that owns them. Avoid building an ORM or generic query language. Offset pagination is adequate at current scale; document concurrent-mutation behavior and revisit only when measurements justify it.

Apply across users, roles, units, workflows, letters, work queue, notifications, audit history and other growing collections where meaningful. Do not enable frontend header sorting on paginated datasets until the backend supports global sorting. Searchable work queue rows should carry title and workflow identity directly.

## Open decisions

- Exact names/defaults for list parameters and supported search/sort columns per endpoint.
- Which bounded lists are exceptions.
- Whether count/page queries need a shared consistent snapshot for specific critical lists.
- Whether any existing endpoints need a compatibility period for old client contracts.

## Acceptance examples (future)

Search results and counts cannot expose unauthorized records; sorting is across the entire authorized filtered result before paging; invalid sort keys are rejected; repeated equal sort values have stable ordering; empty and out-of-range pages behave consistently. Backend tests must precede frontend adoption.
