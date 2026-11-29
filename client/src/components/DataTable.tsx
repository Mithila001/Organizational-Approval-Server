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
  return <div className="min-w-0 overflow-x-auto">
    <table className="w-full border-collapse text-left text-sm">
      <caption className="sr-only">{label}</caption>
      <thead className="bg-muted-surface text-muted">
        <tr>
          {columns.map(column => <th key={column.id} scope="col" className={'whitespace-nowrap border-b border-line px-3 py-2 font-medium ' + (column.className || '')}>{column.label}</th>)}
        </tr>
      </thead>
      <tbody>
        {rows.map(row => <tr key={rowKey(row)} className="border-b border-line last:border-b-0 hover:bg-hover">
          {columns.map(column => <td key={column.id} className={'h-11 px-3 py-2 align-middle ' + (column.className || '')}>{column.render(row)}</td>)}
        </tr>)}
        {!rows.length && <tr><td colSpan={columns.length}><State title={emptyMessage} /></td></tr>}
      </tbody>
    </table>
  </div>
}
