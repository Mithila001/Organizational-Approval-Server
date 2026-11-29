import { useQuery } from '@tanstack/react-query'
import { ArrowRight, ClipboardCheck, FileText, ListChecks } from 'lucide-react'
import { Link } from 'react-router-dom'
import { PageHeader, Panel, StatusBadge } from '../../components/ui'
import { QueryState } from '../../components/QueryState'
import { NewLetterButton } from '../letters/LettersPage'
import { useAuth } from '../../auth/AuthContext'
import { workApi, workKinds } from '../work-queue/api'
import type { WorkKind } from '../work-queue/api'
import { LiveWorkTable } from '../work-queue/LiveQueue'

const icons = { DRAFTS: FileText, REVIEWS: ClipboardCheck, ACKNOWLEDGEMENTS: ListChecks }
function QueueSection({ kind, label }: { kind: WorkKind; label: string }) {
  const query = useQuery({ queryKey: ['work-queue', kind, 'dashboard'], queryFn: () => workApi.list(kind, 0, 5) })
  return <Panel><div className="flex items-center justify-between gap-2 border-b border-line px-3 py-2"><h2 className="font-semibold">{label}</h2><Link className="flex items-center gap-1 text-sm text-primary hover:underline" to={'/work-queue?kind=' + kind}>View queue <ArrowRight size={14} /></Link></div><QueryState pending={query.isPending} error={query.error}>{query.data && <LiveWorkTable items={query.data.items} kind={kind} />}</QueryState></Panel>
}
export function LiveDashboard() {
  const { profile } = useAuth()
  const counts = useQuery({ queryKey: ['work-queue', 'counts'], queryFn: workApi.counts })
  const su = profile?.roleKey === 'SUPER_USER'
  return <>
    <PageHeader title="Dashboard" actions={<NewLetterButton />} />
    <div className="mb-4 grid gap-3 sm:grid-cols-3">
      {workKinds.map(kind => {
        const Icon = icons[kind.id]
        return <Link key={kind.id} to={'/work-queue?kind=' + kind.id} className="flex min-w-0 items-center gap-3 rounded-md border border-line bg-surface p-3 hover:bg-hover">
          <span className="grid h-10 w-10 shrink-0 place-items-center rounded-md bg-primary-soft text-primary"><Icon size={21} /></span><div className="min-w-0 flex-1"><p className="truncate text-muted">{kind.label}</p><p className="text-2xl font-semibold tabular-nums">{counts.data?.[kind.countKey] ?? '—'}</p></div><ArrowRight size={16} className="shrink-0 text-muted" />
        </Link>
      })}
    </div>
    {counts.error && <div className="mb-3"><QueryState pending={false} error={counts.error} retry={() => void counts.refetch()}>{null}</QueryState></div>}
    <div className="grid gap-4">
      {su && <Panel className="p-3"><div className="flex flex-wrap items-center gap-2"><StatusBadge tone="info">Administration</StatusBadge>{[{ title:'Manage users', to:'/users' }, { title:'Units', to:'/units' }, { title:'Roles & permissions', to:'/roles' }, { title:'Configure workflows', to:'/workflows' }].map(a => <Link key={a.to} to={a.to} className="rounded-md border border-line px-3 py-2 text-primary hover:bg-hover">{a.title}</Link>)}</div></Panel>}
      <QueueSection kind="REVIEWS" label="Pending reviews" />
      <QueueSection kind="ACKNOWLEDGEMENTS" label="Outstanding acknowledgements" />
      <QueueSection kind="DRAFTS" label="Drafts" />
    </div>
  </>
}
