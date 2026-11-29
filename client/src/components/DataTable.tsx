import type { Key, ReactNode } from 'react'
import { State } from './ui'

export interface Column<T> {
  id: string
  label: string
  render: (row: T) => ReactNode
  className?: string
}

export function DataTable<T>({ columns, rows, rowKey, label, emptyMessage = 'No records found.' }: {
  columns: Column<T>[]
  rows: T[]
  rowKey: (row: T) => Key
  label: string
  emptyMessage?: string
}) {
  return <div className="ui-table-wrap">
    <table className="ui-table">
      <caption className="sr-only">{label}</caption>
      <thead>
        <tr>
          {columns.map(column => <th key={column.id} scope="col" className={column.className || ''}>{column.label}</th>)}
        </tr>
      </thead>
      <tbody>
        {rows.map(row => <tr key={rowKey(row)}>
          {columns.map(column => <td key={column.id} className={column.className || ''}>{column.render(row)}</td>)}
        </tr>)}
        {!rows.length && <tr><td colSpan={columns.length}><State title={emptyMessage} /></td></tr>}
      </tbody>
    </table>
  </div>
}
