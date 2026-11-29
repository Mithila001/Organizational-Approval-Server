import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { Button, Input, PageHeader, Panel, StatusBadge } from '../../components/ui'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { workflowApi } from './api'
import { completeTree, newNode, TreeEditor } from './TreeEditor'
import type { TreeInput, Workflow } from './types'

export function WorkflowMode({ mode }: { mode: Workflow['mode'] }) {
  return <StatusBadge tone={mode === 'OPEN' ? 'success' : mode === 'DRAINING' ? 'warning' : 'neutral'}>{mode}</StatusBadge>
}
export function WorkflowsPage() {
  const { profile } = useAuth()
  const [page, setPage] = useState(0)
  const query = useQuery({ queryKey: ['workflows', page], queryFn: () => workflowApi.list(page) })
  return <><PageHeader title="Workflows" actions={profile?.roleKey === 'SUPER_USER' && <Link to="/workflows/new" className="inline-flex h-9 items-center gap-2 rounded-md bg-primary px-3 font-medium text-on-primary"><Plus size={16} /> New Workflow</Link>} />
    <Panel><QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
      <DataTable label="Workflows" rows={query.data.items} rowKey={w => w.id} columns={[
        { id: 'name', label: 'Workflow', render: w => <Link to={'/workflows/' + w.id} className="font-medium text-primary hover:underline">{w.name}</Link> },
        { id: 'mode', label: 'Mode', render: w => <WorkflowMode mode={w.mode} /> },
        { id: 'pending', label: 'Unfinished', render: w => w.unfinishedCount ?? '—' },
      ]} /><Pagination {...query.data} onChange={setPage} />
    </>}</QueryState></Panel>
  </>
}
export function NewWorkflowPage() {
  const [name, setName] = useState('')
  const [nodes, setNodes] = useState<TreeInput[]>(() => [newNode()])
  const cache = useQueryClient()
  const navigate = useNavigate()
  const mutation = useMutation({ mutationFn: () => workflowApi.create(name, nodes), onSuccess: async w => { await cache.invalidateQueries({ queryKey: ['workflows'] }); navigate('/workflows/' + w.id) } })
  return <><PageHeader title="New Workflow" /><Panel className="p-4"><div className="grid gap-4">
    <div className="max-w-lg"><Input label="Name" value={name} onChange={e => setName(e.target.value)} /></div>
    <TreeEditor nodes={nodes} onChange={setNodes} />
    <ErrorMessage error={mutation.error} />
    <div className="flex gap-2"><Button onClick={() => navigate('/workflows')}>Cancel</Button><Button variant="primary" disabled={!name.trim() || !completeTree(nodes) || mutation.isPending} onClick={() => mutation.mutate()}>Create closed workflow</Button></div>
  </div></Panel></>
}
export function MyWorkflowsPage() {
  const { profile } = useAuth()
  const [page, setPage] = useState(0)
  const query = useQuery({ queryKey: ['eligible-workflows', page], queryFn: () => workflowApi.eligible(page) })
  return <><PageHeader title="My Workflows" /><Panel className="mb-4"><div className="border-b border-line px-3 py-2 font-semibold">Workflow responsibilities</div><DataTable label="Active memberships" rows={profile?.memberships ?? []} rowKey={m => m.workflowId + m.nodeId} columns={[{ id: 'role', label: 'Required role', render: m => m.requiredRole }, { id: 'workflow', label: 'Workflow', render: m => query.data?.items.find(w => w.id === m.workflowId)?.name || m.workflowId }]} /></Panel><Panel><div className="border-b border-line px-3 py-2 font-semibold">Submission eligibility</div><QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
    <DataTable label="My workflow memberships" rows={query.data.items} rowKey={w => w.id} columns={[
      { id: 'name', label: 'Workflow', render: w => w.name },
      { id: 'mode', label: 'Mode', render: w => <WorkflowMode mode={w.mode} /> },
      { id: 'available', label: 'Submission', render: w => <StatusBadge tone={w.available ? 'success' : 'warning'}>{w.available ? 'Available' : (w.unavailableReason || 'Unavailable').replaceAll('_', ' ')}</StatusBadge> },
    ]} /><Pagination {...query.data} onChange={setPage} />
  </>}</QueryState></Panel></>
}
