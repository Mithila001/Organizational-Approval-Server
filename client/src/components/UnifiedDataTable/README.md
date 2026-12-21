# Unified DataTable

`DataTable` wraps Ant Design Table with OAS presentation and accessible feedback. Import it and `RecordText` from `components/UnifiedDataTable`. Consumers own data retrieval, permissions, search and filters. Supply a meaningful `label`, stable `rowKey`, rows and Ant Design column definitions.

The default is comfortable density, visible headers, row separators and hover. Row separators use the theme's divider color. Pagination, toolbar, title, outer border, selection and expansion are opt-in. Choose `comfortable` or `spacious` density when needed. Configure widths, alignment, `hidden`, fixed columns and custom renderers through Ant Design columns. Use `scroll` for wide content and `sticky` for sticky headers. Use `rowTone` for semantic emphasis and existing `StatusBadge` for status. `RecordText` groups primary and secondary content. Use existing links, buttons and date formatting, right-align numerical columns and retain labels for icon actions.

```tsx
<DataTable label="Letters" rows={letters} rowKey="id" columns={columns}
  toolbar={{ search: { value: draft, onChange: setDraft, onSearch: applySearch }, onReset: reset }}
  pagination={{ page, pageSize, onChange: setPageAndSize }} />
<DataTable label="Recent letters" title="Recent letters" rows={recent} rowKey="id" columns={columns} />
<DataTable label="Pending" title="Pending" showHeader={false} rows={pending} rowKey="id" columns={compactColumns} />
```

Local mode expects the complete filtered collection and uses Ant Design comparators and pagination. Server mode requires the current page, total, controlled page and page size. Use `onChange` for server sorting and use Ant Design's controlled sort indicators without local comparator functions. Reset the page on applied search, filters, sort or page-size changes. The consumer handles out-of-range pages and asynchronous results. Page numbers at this interface are zero-based. Pagination supports `disabled` and `pageSizeOptions`. For specialized tables, `tableLayout`, `tableClassName`, and `onRow` pass through the corresponding Ant Design options.

Use `loading` for initial loading, `updating` for refreshes with retained rows, `error` and `onRetry` for failures, and `emptyText` for contextual empty states. Consumers control all states. Use theme roles and semantic tones in both themes. Keep table styling centralized and avoid per-page color overrides. Use custom renderers for specialized cells.

Reuse this system for new tables and extend existing capabilities before adding alternatives. Keep domain logic in consumers, avoid speculative abstractions, preserve compatibility where practical, and update this README when the public API, behavior or visual standards change.
