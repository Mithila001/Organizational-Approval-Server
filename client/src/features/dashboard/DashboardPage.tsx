import { ArrowRight, ClipboardCheck, FileText, ListChecks, Plus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { PageHeader, Panel, StatusBadge } from '../../components/ui'
import { previewMemberships, previewTasks, taskKinds } from '../../dev/fixtures'
import { TaskTable } from '../work-queue/TaskTable'

const icons = { DRAFTS: FileText, REVIEWS: ClipboardCheck, ACKNOWLEDGEMENTS: ListChecks }

export function DashboardPage() {
  return <>
    <PageHeader title="Dashboard" actions={
      <Link to="/letters/new" className="inline-flex min-h-9 items-center gap-2 rounded-md bg-primary px-3 font-medium text-on-primary hover:opacity-90"><Plus size={16} />New Letter</Link>
    } />
    <div className="mb-4 grid grid-cols-1 gap-3 sm:grid-cols-3">
      {taskKinds.map(kind => {
        const Icon = icons[kind.id]
        const tasks = previewTasks.filter(task => task.kind === kind.id)
        const blocked = tasks.filter(task => task.blocked).length
        return <Link key={kind.id} to={'/work-queue?kind=' + kind.id} className="flex min-w-0 items-center gap-3 rounded-md border border-line bg-surface p-3 hover:bg-hover">
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-md bg-primary-soft text-primary"><Icon size={21} /></span>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm text-muted">{kind.label}</p>
            <div className="flex flex-wrap items-baseline gap-2">
              <span className="text-2xl font-semibold tabular-nums">{tasks.length}</span>
              {blocked > 0 && <span className="text-xs text-warning">{blocked} blocked</span>}
            </div>
          </div>
          <ArrowRight size={16} className="shrink-0 text-muted" />
        </Link>
      })}
    </div>
    <Panel className="mb-4">
      <div className="flex items-center justify-between gap-3 px-3 py-3">
        <h2 className="font-semibold">Pending work</h2>
        <Link to="/work-queue" className="flex items-center gap-1 text-sm font-medium text-primary hover:underline">View queue <ArrowRight size={14} /></Link>
      </div>
      <TaskTable tasks={previewTasks.slice(0, 5)} />
    </Panel>
    <Panel>
      <div className="flex items-center justify-between gap-3 px-3 py-3">
        <h2 className="font-semibold">My workflows</h2>
        <Link to="/my-workflows" className="text-sm font-medium text-primary hover:underline">View memberships</Link>
      </div>
      <div className="grid gap-px border-t border-line bg-line sm:grid-cols-3">
        {previewMemberships.map(workflow => <div key={workflow.id} className="flex min-w-0 items-center justify-between gap-2 bg-surface px-3 py-3">
          <div className="min-w-0">
            <p className="truncate font-medium">{workflow.name}</p>
            <p className="text-xs text-muted">{workflow.responsibility}</p>
          </div>
          <StatusBadge tone={workflow.state === 'Open' ? 'success' : 'warning'}>{workflow.state}</StatusBadge>
        </div>)}
      </div>
    </Panel>
  </>
}
