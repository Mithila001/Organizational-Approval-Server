import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useParams } from 'react-router-dom'
import { api } from '../../api/client'
import { hasCapability, useAuth } from '../../auth/AuthContext'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { QueryState } from '../../components/QueryState'
import { ReasonDialog } from '../../components/ReasonDialog'
import { Button, Input, PageHeader, Panel, Select, StatusBadge } from '../../components/ui'
import { allPages, identityApi } from '../organization/api'
import { formatDate } from '../../utils/format'
import { workflowApi } from './api'
import { completeTree, TreeEditor } from './TreeEditor'
import { WorkflowTree } from './WorkflowTree'
import { WorkflowMode } from './WorkflowsPage'
import type { TreeInput, WorkflowDetail, WorkflowNode } from './types'

type Action = 'rename' | 'drain' | 'end-draining' | 'reactivate' | 'pauses' | 'lift' | 'terminate' | 'replace' | 'leaf' | 'retire' | 'activate' | 'swap'
const titles: Record<Action, string> = { rename: 'Rename workflow', drain: 'Start draining', 'end-draining': 'End draining', reactivate: 'Open workflow', pauses: 'Pause workflow', lift: 'Lift pause', terminate: 'Terminate workflow', replace: 'Replace occupant', leaf: 'Add leaf', retire: 'Retire leaf', activate: 'Activate structural version', swap: 'Swap occupants' }

function History({ id }: { id: string }) {
  const [tab, setTab] = useState<'versions' | 'changes'>('versions')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState('')
  const versions = useQuery({ queryKey: ['workflows', id, 'versions', page], queryFn: () => workflowApi.versions(id, page), enabled: tab === 'versions' })
  const changes = useQuery({ queryKey: ['workflows', id, 'changes', page], queryFn: () => workflowApi.changes(id, page), enabled: tab === 'changes' })
  const detail = useQuery({ queryKey: ['workflows', id, 'version', selected], queryFn: () => workflowApi.version(id, selected), enabled: !!selected && tab === 'versions' })
  return <Panel><div className="flex gap-2 border-b border-line p-3"><Button variant={tab === 'versions' ? 'primary' : 'ghost'} onClick={() => { setTab('versions'); setPage(0) }}>Versions</Button><Button variant={tab === 'changes' ? 'primary' : 'ghost'} onClick={() => { setTab('changes'); setPage(0) }}>Changes</Button></div>
    {tab === 'versions' ? <QueryState pending={versions.isPending} error={versions.error}>{versions.data && <>
      <DataTable label="Structural versions" rows={versions.data.items} rowKey={v => v.id} columns={[
        { id: 'v', label: 'Version', render: v => <button className="font-medium text-primary hover:underline" onClick={() => setSelected(v.id)}>Version {v.versionNumber}</button> },
        { id: 'at', label: 'Activated', render: v => formatDate(v.activatedAt) },
        { id: 'ended', label: 'Ended', render: v => v.endedAt ? formatDate(v.endedAt) : 'Current' },
      ]} /><Pagination {...versions.data} onChange={setPage} />
      {selected && <div className="border-t border-line"><QueryState pending={detail.isPending} error={detail.error}>{detail.data && <WorkflowTree nodes={detail.data.nodes} historical />}</QueryState></div>}
    </>}</QueryState> : <QueryState pending={changes.isPending} error={changes.error}>{changes.data && <>
      <DataTable label="Configuration changes" rows={changes.data.items} rowKey={c => c.id} columns={[
        { id: 'kind', label: 'Change', render: c => c.kind.replaceAll('_', ' ') },
        { id: 'at', label: 'Date', render: c => formatDate(c.occurredAt) },
        { id: 'reason', label: 'Reason', render: c => c.reason || '—' },
      ]} /><Pagination {...changes.data} onChange={setPage} />
    </>}</QueryState>}
  </Panel>
}

function ActionDialog({ workflow: currentWorkflow, node: currentNode, action, pauseId, onClose }: { workflow: WorkflowDetail; node?: WorkflowNode; action: Action; pauseId: string; onClose: () => void }) {
  const cache = useQueryClient()
  const [workflow] = useState(currentWorkflow)
  const [node] = useState(currentNode)
  const [value, setValue] = useState(action === 'rename' ? workflow.name : '')
  const [role, setRole] = useState('')
  const [secondWorkflow, setSecondWorkflow] = useState(workflow.id)
  const [secondNodeId, setSecondNode] = useState('')
  const [confirmedImpact, setConfirmedImpact] = useState<{ version: number; affectedInstances: number } | null>(null)
  const [secondAssignment, setSecondAssignment] = useState<{ workflowId: string; nodeId: string; expectedOccupantId: string; expectedVersion: number } | null>(null)
  const [nodes, setNodes] = useState<TreeInput[]>(() => workflow.nodes.filter(n => !n.retiredAt).map(n => ({ clientKey: n.nodeId, parentClientKey: n.parentNodeId, nodeId: n.nodeId, requiredRoleId: n.requiredRoleId, occupantUserId: n.occupantUserId ?? '' })))
  const staffing = action === 'replace' || action === 'leaf'
  const users = useQuery({ queryKey: ['users', 'options'], queryFn: () => allPages((page, size) => identityApi.users({ page, size, status: 'ACTIVE' })), enabled: staffing })
  const roles = useQuery({ queryKey: ['roles', 'options'], queryFn: () => allPages(identityApi.roles), enabled: action === 'leaf' })
  const workflows = useQuery({ queryKey: ['workflows', 'options'], queryFn: () => allPages(workflowApi.list), enabled: action === 'swap' })
  const second = useQuery({ queryKey: ['workflows', secondWorkflow], queryFn: () => workflowApi.detail(secondWorkflow), enabled: action === 'swap' && secondWorkflow !== workflow.id })
  const target = secondWorkflow === workflow.id ? workflow : second.data
  const impact = useQuery({ queryKey: ['workflows', workflow.id, 'termination-impact'], queryFn: () => api.get<{ affectedInstances: number; version: number }>('/workflows/' + workflow.id + '/termination-impact').then(r => r.data), enabled: action === 'terminate', staleTime: 0 })
  const url = '/workflows/' + workflow.id
  async function submit(reason: string) {
    const body = { expectedVersion: workflow.version, reason }
    switch (action) {
      case 'rename': if (!value.trim()) throw new Error('Name is required.'); await api.patch(url, { ...body, name: value }); break
      case 'lift': await api.post(url + '/pauses/' + pauseId + '/lift', body); break
      case 'replace': if (!node || !value) throw new Error('Select an occupant.'); await api.post(url + '/nodes/' + node.nodeId + '/replace-occupant', { ...body, replacementUserId: value, expectedOccupantUserId: node.occupantUserId ?? null }); break
      case 'leaf': if (!node || !role || !value) throw new Error('Select a role and occupant.'); await api.post(url + '/nodes', { ...body, parentNodeId: node.nodeId, requiredRoleId: role, occupantUserId: value }); break
      case 'retire': if (!node) throw new Error('Select a node.'); await api.post(url + '/nodes/' + node.nodeId + '/retire', body); break
      case 'activate': if (!completeTree(nodes)) throw new Error('Provide a complete valid tree.'); await workflowApi.activate(workflow.id, workflow.version, reason, nodes); break
      case 'terminate': if (!confirmedImpact || !impact.data || confirmedImpact.version !== impact.data.version || confirmedImpact.affectedInstances !== impact.data.affectedInstances) throw new Error('Review and confirm the current termination impact.'); await api.post(url + '/terminate', { expectedVersion: confirmedImpact.version, reason, confirm: true }); break
      case 'swap': {
        if (!node?.occupantUserId || !secondAssignment || secondAssignment.nodeId === node.nodeId) throw new Error('Select two occupied nodes.')
        await api.post('/workflow-occupant-swaps', { first: { workflowId: workflow.id, nodeId: node.nodeId, expectedOccupantId: node.occupantUserId, expectedVersion: workflow.version }, second: secondAssignment, reason }); break
      }
      default: await api.post(url + '/' + action, body)
    }
    await Promise.all([cache.invalidateQueries({ queryKey: ['workflows'] }), cache.invalidateQueries({ queryKey: ['eligible-workflows'] }), cache.invalidateQueries({ queryKey: ['work-queue'] }), cache.invalidateQueries({ queryKey: ['letters'] })])
  }
  return <ReasonDialog wide={action === 'activate'} title={titles[action]} onClose={onClose} onSubmit={submit} danger={action === 'terminate' || action === 'retire'}>
    {action === 'rename' && <Input label="Name" value={value} onChange={e => setValue(e.target.value)} />}
    {action === 'leaf' && <Select label="Required role" value={role} onChange={e => { setRole(e.target.value); setValue('') }}><option value="">Select role</option>{roles.data?.filter(r => r.active && r.key !== 'SUPER_USER').map(r => <option key={r.id} value={r.id}>{r.displayName}</option>)}</Select>}
    {staffing && <QueryState pending={users.isPending} error={users.error || roles.error}><Select label="Occupant" value={value} onChange={e => setValue(e.target.value)}><option value="">Select user</option>{users.data?.filter(u => !u.mustChange && u.roleId === (action === 'leaf' ? role : node?.requiredRoleId) && !workflow.nodes.some(n => !n.retiredAt && n.occupantUserId === u.id)).map(u => <option key={u.id} value={u.id}>{u.displayName} · {u.unitName}</option>)}</Select></QueryState>}
    {action === 'swap' && <><Select label="Other workflow" value={secondWorkflow} onChange={e => { setSecondWorkflow(e.target.value); setSecondNode(''); setSecondAssignment(null) }}><option value={workflow.id}>{workflow.name}</option>{workflows.data?.filter(w => w.id !== workflow.id).map(w => <option key={w.id} value={w.id}>{w.name}</option>)}</Select><Select label="Other node" value={secondNodeId} onChange={e => { const id = e.target.value; setSecondNode(id); const other = target?.nodes.find(n => n.nodeId === id); setSecondAssignment(target && other?.occupantUserId ? { workflowId: target.id, nodeId: other.nodeId, expectedOccupantId: other.occupantUserId, expectedVersion: target.version } : null) }}><option value="">Select node</option>{target?.nodes.filter(n => !n.retiredAt && n.occupantUserId && n.nodeId !== node?.nodeId).map(n => <option key={n.nodeId} value={n.nodeId}>{n.requiredRoleNameAtAdd} · {n.occupantDisplayName}</option>)}</Select></>}
    {action === 'activate' && <TreeEditor nodes={nodes} onChange={setNodes} />}
    {action === 'terminate' && <QueryState pending={impact.isPending} error={impact.error}><p className="text-danger">{impact.data?.affectedInstances} unfinished Letters may be permanently terminated.</p><label className="flex gap-2"><input type="checkbox" checked={!!confirmedImpact && confirmedImpact.version === impact.data?.version && confirmedImpact.affectedInstances === impact.data?.affectedInstances} onChange={e => setConfirmedImpact(e.target.checked && impact.data ? { ...impact.data } : null)} /> I confirm emergency termination.</label></QueryState>}
    {action === 'retire' && <p className="text-sm text-muted">Pending acknowledgements for this node may become no longer required. The server checks unfinished dependencies.</p>}
    {action === 'drain' && <p className="text-sm text-muted">Stops new submissions while existing Letters continue.</p>}
    {action === 'pauses' && <p className="text-sm text-muted">Stops submission and review progression. Acknowledgements remain available.</p>}
  </ReasonDialog>
}
function WorkflowEditor({ workflow }: { workflow: WorkflowDetail }) {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'SUPER_USER'
  const [selectedId, setSelected] = useState(workflow.nodes.find(n => !n.retiredAt && !n.parentNodeId)?.nodeId || '')
  const [action, setAction] = useState<Action | null>(null)
  const [pauseId, setPause] = useState('')
  const node = workflow.nodes.find(n => n.nodeId === selectedId && !n.retiredAt)
  const leaf = node && !!node.parentNodeId && !workflow.nodes.some(n => !n.retiredAt && n.parentNodeId === node.nodeId)
  return <>
    <PageHeader title={workflow.name} actions={<><WorkflowMode mode={workflow.mode} />{!!workflow.activePauses.length && <StatusBadge tone="warning">Paused</StatusBadge>}{su && <Button onClick={() => setAction('rename')}>Rename</Button>}</>} />
    <Panel className="mb-4 p-3"><div className="flex flex-wrap items-center gap-2">
      <span className="mr-2 text-muted">Structural version {workflow.structuralVersion.versionNumber}</span>
      {su && workflow.mode === 'CLOSED' && <Button variant="primary" onClick={() => setAction('reactivate')}>Open</Button>}
      {su && workflow.mode === 'OPEN' && <Button onClick={() => setAction('drain')}>Drain</Button>}
      {su && workflow.mode === 'DRAINING' && <Button onClick={() => setAction('end-draining')}>End draining</Button>}
      {hasCapability(profile, 'workflow.pause') && workflow.mode !== 'CLOSED' && <Button onClick={() => setAction('pauses')}>Pause</Button>}
      {su && <Button onClick={() => setAction('activate')}>New structural version</Button>}
      {su && workflow.mode !== 'CLOSED' && <Button variant="danger" onClick={() => setAction('terminate')}>Terminate</Button>}
    </div>
    {!!workflow.activePauses.length && <div className="mt-3 grid gap-2 border-t border-line pt-3">{workflow.activePauses.map(p => <div key={p.id} className="flex flex-wrap items-center gap-2"><StatusBadge tone="warning">{p.authorityClass} pause</StatusBadge><span className="text-muted">{formatDate(p.imposedAt)} {p.reason}</span>{(su || (hasCapability(profile,'workflow.pause') && p.authorityClass === 'HR')) && <Button onClick={() => { setPause(p.id); setAction('lift') }}>Lift pause</Button>}</div>)}</div>}
    </Panel>
    <div className="mb-4 grid gap-3 xl:grid-cols-[minmax(0,1fr)_19rem]">
      <Panel><div className="flex items-center justify-between border-b border-line px-3 py-2"><h2 className="font-semibold">Approval tree</h2><span className="text-xs text-muted">Approval moves upward</span></div><WorkflowTree nodes={workflow.nodes} selected={selectedId} onSelect={setSelected} /></Panel>
      <Panel className="p-3"><h2 className="mb-3 font-semibold">Node details</h2>{node ? <div className="grid gap-3"><p className="font-medium">{node.requiredRoleNameAtAdd}</p><p className="text-muted">{node.occupantDisplayName || 'Occupant unavailable or restricted'}</p><StatusBadge tone={node.available ? 'success' : 'warning'}>{node.available ? 'Available' : 'Unavailable'}</StatusBadge>
        {hasCapability(profile,'workflow.occupant_manage') && (su || node.occupantUserId) && <Button onClick={() => setAction('replace')}>Replace occupant</Button>}
        {hasCapability(profile,'workflow.occupant_manage') && node.occupantUserId && <Button onClick={() => setAction('swap')}>Swap occupants</Button>}
        {hasCapability(profile,'workflow.leaf_manage') && <Button onClick={() => setAction('leaf')}>Add child node</Button>}
        {hasCapability(profile,'workflow.leaf_manage') && leaf && <Button variant="danger" onClick={() => setAction('retire')}>Retire leaf</Button>}
      </div> : <p className="text-muted">Select a node.</p>}</Panel>
    </div>
    <History id={workflow.id} />
    {action && <ActionDialog key={action + selectedId} workflow={workflow} node={node} action={action} pauseId={pauseId} onClose={() => setAction(null)} />}
  </>
}
export function WorkflowDetailPage() {
  const { workflowId = '' } = useParams()
  const query = useQuery({ queryKey: ['workflows', workflowId], queryFn: () => workflowApi.detail(workflowId) })
  return <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <WorkflowEditor key={query.data.id} workflow={query.data} />}</QueryState>
}
