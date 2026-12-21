import { Empty, Input, Pagination, Skeleton, Table } from 'antd'
import type { TableProps } from 'antd'
import type { ReactNode } from 'react'
import { Button, State } from '../ui'
import './DataTable.css'

export function TableSkeleton() {
  return <div className="ui-table-skeleton" role="status" aria-label="Loading records"><Skeleton active title={false} paragraph={{ rows: 5, width: '100%' }} /></div>
}

export type TableTone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'
type PaginationConfig = { page: number; pageSize: number; total?: number; onChange: (page: number, pageSize: number) => void; showSizeChanger?: boolean; disabled?: boolean; pageSizeOptions?: number[] }
export type DataTableProps<T extends object> = {
  label: string
  rows: T[]
  rowKey: TableProps<T>['rowKey']
  columns: NonNullable<TableProps<T>['columns']>
  title?: ReactNode
  headerActions?: ReactNode
  bordered?: boolean
  toolbar?: { search?: { value: string; onChange: (value: string) => void; onSearch: () => void }; filters?: ReactNode; onReset?: () => void; actions?: ReactNode }
  density?: 'compact' | 'comfortable' | 'spacious'
  hover?: boolean
  showHeader?: boolean
  pagination?: PaginationConfig
  mode?: 'local' | 'server'
  onChange?: TableProps<T>['onChange']
  tableClassName?: string
  tableLayout?: TableProps<T>['tableLayout']
  onRow?: TableProps<T>['onRow']
  rowSelection?: TableProps<T>['rowSelection']
  expandable?: TableProps<T>['expandable']
  sticky?: TableProps<T>['sticky']
  scroll?: TableProps<T>['scroll']
  onRowClick?: (row: T) => void
  rowTone?: (row: T) => TableTone | undefined
  loading?: boolean
  updating?: boolean
  error?: string
  onRetry?: () => void
  emptyText?: ReactNode
}

export function DataTable<T extends object>({ label, rows, rowKey, columns, title, headerActions, bordered = false, toolbar, density = 'comfortable', hover = true, showHeader = true, pagination, mode = 'local', onChange, tableClassName, tableLayout, onRow, rowSelection, expandable, sticky, scroll, onRowClick, rowTone, loading, updating, error, onRetry, emptyText = 'No records found.' }: DataTableProps<T>) {
  const total = mode === 'server' ? pagination?.total ?? 0 : rows.length
  const sizeChanger = pagination?.showSizeChanger ? { showSearch: false, autoComplete: 'off' } : false
  return <section className="unified-table" tabIndex={scroll ? 0 : undefined} data-bordered={bordered} data-hover={hover} data-density={density} aria-label={label} aria-busy={loading || updating || undefined}>
    {(title || headerActions) && <header className="unified-table-header">{title && <h2>{title}</h2>}{headerActions}</header>}
    {toolbar && <form className="unified-table-toolbar" onSubmit={event => { event.preventDefault(); toolbar.search?.onSearch() }}>
      {toolbar.search && <><Input aria-label="Search records" placeholder="Search" maxLength={250} value={toolbar.search.value} onChange={event => toolbar.search?.onChange(event.target.value)} /><Button type="submit">Search</Button></>}
      {toolbar.filters}{toolbar.onReset && <Button onClick={toolbar.onReset}>Reset</Button>}{toolbar.actions}
    </form>}
    {updating && <span className="unified-table-updating" role="status">Updating results…</span>}
    {error ? <State title="Unable to load records" description={error} action={onRetry && <Button onClick={onRetry}>Retry</Button>} /> : loading ? <TableSkeleton /> : <Table<T>
      className={tableClassName} tableLayout={tableLayout} rowKey={rowKey} dataSource={rows} columns={columns} showHeader={showHeader} size={density === 'compact' ? 'small' : density === 'comfortable' ? 'middle' : 'large'}
      pagination={mode === 'local' && pagination ? { current: pagination.page + 1, pageSize: pagination.pageSize, total, showSizeChanger: sizeChanger, pageSizeOptions: pagination.pageSizeOptions, disabled: pagination.disabled, showTotal: count => `${count} records`, onChange: (page, size) => pagination.onChange(page - 1, size) } : false}
      onChange={onChange} rowSelection={rowSelection} expandable={expandable} sticky={sticky} scroll={scroll} rowHoverable={hover}
      locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={emptyText} /> }}
      rowClassName={row => rowTone?.(row) ? `unified-row-${rowTone(row)}` : ''}
      onRow={onRow ?? (row => onRowClick ? { onClick: event => { if (!(event.target as HTMLElement).closest('a,button,input,select,textarea,[role="button"]')) onRowClick(row) } } : {})}
    />}
    {mode === 'server' && pagination && !loading && !error && <footer className="unified-table-footer"><span>{total} records</span><Pagination size="small" current={pagination.page + 1} pageSize={pagination.pageSize} total={total} showSizeChanger={sizeChanger} disabled={pagination.disabled} pageSizeOptions={pagination.pageSizeOptions} onChange={(page, size) => pagination.onChange(page - 1, size)} /></footer>}
  </section>
}

export function RecordText({ primary, secondary }: { primary: ReactNode; secondary?: ReactNode }) {
  return <div className="unified-record-text"><span>{primary}</span>{secondary && <span className="unified-record-secondary">{secondary}</span>}</div>
}
