import { useQuery } from '@tanstack/react-query'
import { ArrowRight, Building2, ClipboardCheck, FileText, ListChecks, ShieldCheck, Users, Workflow } from 'lucide-react'
import { Link } from 'react-router-dom'
import { ButtonLink, PageHeader, Panel, PanelBody, PanelHeader } from '../../components/ui'
import { QueryState } from '../../components/QueryState'
import { NewLetterButton } from '../letters/NewLetterButton'
import { useAuth } from '../../auth/AuthContext'
import { workApi, workKinds } from '../work-queue/api'
import type { WorkKind } from '../work-queue/api'
import { LiveWorkTable } from '../work-queue/LiveWorkTable'

const icons = { DRAFTS: FileText, REVIEWS: ClipboardCheck, ACKNOWLEDGEMENTS: ListChecks }
function QueueSection({ kind, label }: { kind: WorkKind; label: string }) {
  const query = useQuery({ queryKey: ['work-queue', kind, 'dashboard'], queryFn: () => workApi.list(kind, 0, 5), refetchOnWindowFocus: true })
  return <Panel><PanelHeader title={label} actions={<ButtonLink size="compact" variant="ghost" to={'/work-queue?kind=' + kind}>View queue <ArrowRight /></ButtonLink>} /><QueryState pending={query.isPending} error={query.error}>{query.data && <LiveWorkTable items={query.data.items} kind={kind} />}</QueryState></Panel>
}
export function LiveDashboard() {
  const { profile } = useAuth()
  const counts = useQuery({ queryKey: ['work-queue', 'counts'], queryFn: workApi.counts, refetchOnWindowFocus: true })
  const su = profile?.roleKey === 'SUPER_USER'
  return <>
    <PageHeader title="Dashboard" actions={<NewLetterButton />} />
    <div className="ui-stat-grid mb-4">
      {workKinds.map(kind => {
        const Icon = icons[kind.id]
        return <Link key={kind.id} to={'/work-queue?kind=' + kind.id} className="ui-stat-card" data-tone={kind.id.toLowerCase()}>
          <span className="ui-stat-icon"><Icon size={21} /></span><div className="min-w-0 flex-1"><p className="text-[13px] font-medium text-muted">{kind.label}</p><p className="text-[27px] leading-tight font-semibold tabular-nums">{counts.data?.[kind.countKey] ?? '—'}</p></div><ArrowRight size={16} className="shrink-0 text-muted" />
        </Link>
      })}
    </div>
    {counts.error && <div className="mb-3"><QueryState pending={false} error={counts.error} retry={() => void counts.refetch()}>{null}</QueryState></div>}
    <div className="grid gap-4">
      {su && <Panel><PanelHeader title="Administration" /><PanelBody className="flex flex-wrap gap-2">{[{ title:'Manage users', to:'/users', Icon:Users }, { title:'Units', to:'/units', Icon:Building2 }, { title:'Roles & permissions', to:'/roles', Icon:ShieldCheck }, { title:'Configure workflows', to:'/workflows', Icon:Workflow }].map(({ title,to,Icon }) => <ButtonLink key={to} to={to}><Icon className="text-primary" />{title}</ButtonLink>)}</PanelBody></Panel>}
      <QueueSection kind="REVIEWS" label="Pending reviews" />
      <QueueSection kind="ACKNOWLEDGEMENTS" label="Outstanding acknowledgements" />
      <QueueSection kind="DRAFTS" label="Drafts" />
    </div>
  </>
}
