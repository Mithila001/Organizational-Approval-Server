import type { Key, ReactNode } from 'react'
import { Empty, Skeleton } from 'antd'
import { Pagination } from './Pagination'
import type { ComponentProps } from 'react'

export function TableSkeleton() {
  return <div className="ui-table-skeleton" role="status" aria-label="Loading records"><Skeleton active title={false} paragraph={{ rows: 5, width: '100%' }} /></div>
}

export interface Column<T> {
  id: string
  label: string
  render: (row: T) => ReactNode
  className?: string
  headerClassName?: string
  width?: string | number
}

export function DataTable<T>({ columns, rows, rowKey, label, emptyMessage = 'No records found.', pagination, busy = false }: {
  columns: Column<T>[]
  rows: T[]
  rowKey: (row: T) => Key
  label: string
  emptyMessage?: string
  pagination?: ComponentProps<typeof Pagination>
  busy?: boolean
}) {
  return <div className="min-w-0" aria-busy={busy || undefined}>{busy ? <TableSkeleton /> : <div className="ui-table-wrap" data-updating={busy} role="region" aria-label={label} tabIndex={0}>
    <table className="ui-table">
      <caption className="sr-only">{label}</caption>
      <thead>
        <tr>
          {columns.map(column => <th key={column.id} scope="col" className={column.headerClassName || column.className || ''} style={{ width: column.width }}>{column.label}</th>)}
        </tr>
      </thead>
      <tbody>
        {rows.map(row => <tr key={rowKey(row)}>
          {columns.map(column => <td key={column.id} className={column.className || ''}>{column.render(row)}</td>)}
        </tr>)}
        {!rows.length && <tr><td colSpan={columns.length}><Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={emptyMessage} /></td></tr>}
      </tbody>
    </table>
  </div>}{pagination && <Pagination {...pagination} disabled={busy || pagination.disabled} />}</div>
}
