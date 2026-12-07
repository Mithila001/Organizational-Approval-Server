import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../../api/client'
import type { Role } from '../../api/types'
import { useAuth, hasCapability } from '../../auth/AuthContext'
import { DataTable } from '../../components/DataTable'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, Input, PageHeader, Panel, PanelBody, PanelFooter, PanelHeader, StatusBadge } from '../../components/ui'
import { identityApi } from '../organization/api'

export function RolesPage() {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'super_user'
  const cache = useQueryClient()
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState(false)
  const [key, setKey] = useState('')
  const [displayName, setName] = useState('')
  const query = useQuery({ queryKey: ['roles', page], queryFn: () => identityApi.roles(page) })
  const save = useMutation({ meta: { successMessage: 'Role created' }, mutationFn: () => api.post('/roles', { key, displayName }), onSuccess: async () => { await cache.invalidateQueries({ queryKey: ['roles'] }); setOpen(false) } })
  return <>
    <PageHeader title="Roles & Permissions" actions={su && <Button variant="primary" onClick={() => { save.reset(); setKey(''); setName(''); setOpen(true) }}><Plus size={16} /> New Role</Button>} />
    <Panel><QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>
      {query.data && <><DataTable label="Roles" rows={query.data.items} rowKey={r => r.id} columns={[
        { id: 'name', label: 'Role', render: r => <Link to={'/roles/' + r.id} state={{ role: r }} className="font-medium text-primary hover:underline">{r.displayName}</Link> },
        { id: 'key', label: 'Key', render: r => r.key },
        { id: 'status', label: 'Status', render: r => <StatusBadge tone={r.active ? 'success' : 'neutral'}>{r.active ? 'Active' : 'Inactive'}</StatusBadge> },
      ]} /><Pagination {...query.data} onChange={setPage} /></>}
    </QueryState></Panel>
    {open && <Dialog open title="New role" onClose={() => { if (!save.isPending) setOpen(false) }} footer={<><Button onClick={() => setOpen(false)} disabled={save.isPending}>Cancel</Button><Button variant="primary" disabled={!key.trim() || !displayName.trim() || save.isPending} onClick={() => save.mutate()}>Create</Button></>}>
      <div className="grid gap-3"><Input label="Stable key" hint="The stable key identifies the role. Use the agreed naming convention." value={key} onChange={e => setKey(e.target.value)} /><Input label="Display name" value={displayName} onChange={e => setName(e.target.value)} /><ErrorMessage error={save.error} /></div>
    </Dialog>}
  </>
}

function RoleEditor({ role }: { role: Role }) {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'super_user'
  const protectedRole = role.key === 'super_user'
  const cache = useQueryClient()
  const [displayName, setName] = useState(role.displayName)
  const [active, setActive] = useState(role.active)
  const [selected, setSelected] = useState<string[] | null>(null)
  const catalogue = useQuery({ queryKey: ['permissions'], queryFn: identityApi.permissions, enabled: su && !protectedRole })
  const grants = useQuery({ queryKey: ['role-grants', role.id], queryFn: () => identityApi.rolePermissions(role.id), enabled: su && !protectedRole })
  const values = selected ?? grants.data ?? []
  const ordinary = catalogue.data?.filter(p => p.key.startsWith('letter.')) ?? []
  const update = useMutation({ meta: { successMessage: 'Role saved' }, mutationFn: () => api.patch('/roles/' + role.id, { displayName, active }), onSuccess: () => cache.invalidateQueries({ queryKey: ['roles'] }) })
  const saveGrants = useMutation({ meta: { successMessage: 'Role permissions saved' }, mutationFn: () => api.put('/roles/' + role.id + '/permissions', { permissionIds: values.filter(id => ordinary.some(p => p.id === id)) }), onSuccess: async () => { await cache.invalidateQueries({ queryKey: ['role-grants', role.id] }); setSelected(null) } })
  const history = useMutation({ meta: { successMessage: 'Historical reading updated' }, mutationFn: (enabled: boolean) => api.put('/roles/' + role.id + '/historical-reading', { enabled }), onSuccess: () => cache.invalidateQueries({ queryKey: ['role-grants', role.id] }) })
  return <div className="ui-panel-grid">
    <Panel>
      <PanelHeader title="Role details" />
      <PanelBody className="grid content-start gap-3"><Input label="Key" value={role.key} readOnly /><Input label="Display name" value={displayName} onChange={e => setName(e.target.value)} disabled={!su || protectedRole} />
        <label className="flex items-center gap-2"><input type="checkbox" checked={active} disabled={!su || protectedRole} onChange={e => setActive(e.target.checked)} /> Active</label>
        <ErrorMessage error={update.error} /></PanelBody>{su && !protectedRole && <PanelFooter><Button variant="primary" disabled={update.isPending || !displayName.trim() || (displayName === role.displayName && active === role.active)} onClick={() => update.mutate()}>Save role</Button></PanelFooter>}
    </Panel>
    {su && !protectedRole && <Panel><PanelHeader title="Role permissions" /><QueryState pending={catalogue.isPending || grants.isPending} error={catalogue.error || grants.error}>
      <PanelBody><div className="grid gap-1">{ordinary.map(p => <label key={p.id} className="flex items-center gap-2 border-b border-line py-2"><input type="checkbox" checked={values.includes(p.id)} onChange={e => setSelected(e.target.checked ? [...values, p.id] : values.filter(id => id !== p.id))} /><span>{p.key}</span></label>)}</div>
      <ErrorMessage error={saveGrants.error} /></PanelBody><PanelFooter><Button variant="primary" disabled={selected === null || saveGrants.isPending} onClick={() => saveGrants.mutate()}>Save permissions</Button></PanelFooter>
    </QueryState></Panel>}
    {!su && !protectedRole && hasCapability(profile, 'access.historical_read_manage') && <Panel><PanelHeader title="Historical reading" /><PanelBody><div className="flex gap-2"><Button disabled={history.isPending} onClick={() => history.mutate(true)}>Enable</Button><Button disabled={history.isPending} onClick={() => history.mutate(false)}>Disable</Button></div><ErrorMessage error={history.error} />{history.isSuccess && <p className="mt-2 text-success">Updated</p>}</PanelBody></Panel>}
  </div>
}

export function RoleDetailPage() {
  const { roleId = '' } = useParams()
  const query = useQuery({ queryKey: ['roles', roleId], queryFn: async () => {
    const first = await identityApi.roles(0, 100)
    for (let page = 0; page < first.totalPages; page++) {
      const result = page === 0 ? first : await identityApi.roles(page, 100)
      const role = result.items.find(row => row.id === roleId)
      if (role) return role
    }
    throw new Error('Role not found.')
  }, enabled: !!roleId, })
  // Each detail has its own cache entry to avoid displaying another role.
  return <><PageHeader title={query.data?.displayName || 'Role details'} /><QueryState pending={query.isPending} error={query.error}>{query.data && <RoleEditor key={query.data.id} role={query.data} />}</QueryState></>
}
