# Backend list conventions

**Status:** Round 15 — application-wide list behavior agreed; endpoint-specific supported fields and implementation contracts delegated.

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

## Round 15 — Single search input and purposeful list controls (agreed)

The owner confirms the shared application-wide standard and explicitly rejects the need to support every table column or separate search inputs for individual columns. Provide one search input per list; the backend searches across a selected meaningful set of fields (not every stored field). Choose resource-appropriate sortable columns and useful filters. Do not require every displayed column to support all three operations. This is a delegated practical engineering selection, not arbitrary user-defined query configuration.

Examples (illustrative, adapt to finalized schema and actual access): users search name/username/authorized employee identifier and filter role/unit/state; Letters search visible title/reference and filter status/relationship/date; work queue searches visible title/reference/responsibility and filters kind/availability; workflows search name/description and filter operational state. Only support sort keys useful for each collection. Search, filters, ordering and counts must use authorized resource/revision projections, especially fixed delivery and historical Letter access. Never expose private profile fields, restricted audit metadata or inaccessible later revisions via matching, ordering or counts. Use one shared search input plus separate meaningful filters.

Selected defaults: zero-based page, size 20 by default, 1–100, one trimmed bounded search parameter, allowlisted sort and direction, validated typed filters and deterministic tie-breakers. Apply search/filter/order to the full authorized set before pagination. Reuse shared validated request/response helpers; domain owns predicates and field mappings. Preserve bounded exceptions (e.g. graph definition, permission catalogue). No general query language, external search infrastructure or exhaustive all-column functionality required. Exact fields, indexes, case matching, defaults and consistency contracts are engineering choices. No legacy compatibility period is mandated by the discussion; consolidate migration and backend-first client adoption.

## Remaining engineering details

- Exact names/defaults for list parameters and supported search/sort columns per endpoint.
- Which bounded lists are exceptions.
- Whether count/page queries need a shared consistent snapshot for specific critical lists.
- Whether any existing endpoints need a compatibility period for old client contracts.

## Acceptance examples (future)

Search results and counts cannot expose unauthorized records; sorting is across the entire authorized filtered result before paging; invalid sort keys are rejected; repeated equal sort values have stable ordering; empty and out-of-range pages behave consistently. Backend tests must precede frontend adoption.
