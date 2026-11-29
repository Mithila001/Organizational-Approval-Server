import { ArrowLeft } from 'lucide-react'
import { Link, useParams } from 'react-router-dom'
import { DataTable } from '../components/DataTable'
import { PageHeader, Panel, State, StatusBadge } from '../components/ui'
import { previewMemberships, previewTasks } from './fixtures'

export function PendingPage({ title }: { title: string }) {
  return <>
    <PageHeader title={title} />
    <Panel><State title="Not implemented yet" description="This route is reserved for the next frontend stages." /></Panel>
  </>
}

export function MyWorkflowsPreview() {
  return <>
    <PageHeader title="My Workflows" />
    <Panel>
      <DataTable label="Workflow memberships" rows={Array.from(previewMemberships)} rowKey={row => row.id} columns={[
        { id: 'name', label: 'Workflow', render: row => <span className="font-medium">{row.name}</span> },
        { id: 'responsibility', label: 'Responsibility', render: row => row.responsibility },
        { id: 'state', label: 'Availability', render: row => <StatusBadge tone={row.state === 'Open' ? 'success' : 'warning'}>{row.state}</StatusBadge> },
      ]} />
    </Panel>
  </>
}

export function LetterPreview() {
  const { letterId } = useParams()
  const item = previewTasks.find(task => task.id === letterId)
  return <>
    <Link to="/work-queue" className="mb-3 inline-flex items-center gap-1.5 text-sm text-primary hover:underline"><ArrowLeft size={15} />Work Queue</Link>
    <PageHeader title={item?.title || 'Letter'} />
    <Panel className="p-4">
      {item ? <>
        <dl className="grid gap-3 sm:grid-cols-2">
          <div><dt className="text-xs text-muted">Workflow</dt><dd className="font-medium">{item.workflow}</dd></div>
          <div><dt className="text-xs text-muted">Task</dt><dd className="flex flex-wrap gap-1"><StatusBadge tone="info">{item.action}</StatusBadge>{item.blocked && <StatusBadge tone="warning">Blocked</StatusBadge>}</dd></div>
        </dl>
        <div className="mt-4 border-t border-line pt-4 text-sm text-muted">Sample record. The Letter editor and review actions will be connected in a later stage.</div>
      </> : <State title="Letter not found" />}
    </Panel>
  </>
}
