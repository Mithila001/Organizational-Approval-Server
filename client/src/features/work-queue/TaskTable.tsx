import { Link } from 'react-router-dom'
import { DataTable } from '../../components/DataTable'
import type { Column } from '../../components/DataTable'
import { StatusBadge } from '../../components/ui'
import type { Task } from '../../dev/fixtures'
import { formatDate } from '../../utils/format'

const columns: Column<Task>[] = [
  { id: 'title', label: 'Letter', render: task => <Link className="font-medium text-primary hover:underline" to={'/letters/' + task.id}>{task.title}</Link> },
  { id: 'workflow', label: 'Workflow', render: task => task.workflow },
  { id: 'action', label: 'Task', render: task => <div className="flex flex-wrap gap-1">
    <StatusBadge tone={task.kind === 'DRAFTS' ? 'neutral' : 'info'}>{task.action}</StatusBadge>
    {task.blocked && <StatusBadge tone="warning">Blocked</StatusBadge>}
    {task.inherited && <StatusBadge>Inherited</StatusBadge>}
  </div> },
  { id: 'updated', label: 'Updated', className: 'whitespace-nowrap text-muted', render: task => formatDate(task.updatedAt) },
]

export function TaskTable({ tasks }: { tasks: Task[] }) {
  return <DataTable columns={columns} rows={tasks} rowKey={task => task.id} label="Work items" emptyMessage="No work items match." />
}
