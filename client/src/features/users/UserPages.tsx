import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate, useParams } from 'react-router-dom'
import { api, getApiProblem } from '../../api/client'
import type { Employee, HrScope, Permission } from '../../api/types'
import { useAuth, hasCapability } from '../../auth/AuthContext'
import { Button, Input, PageHeader, Panel, PanelBody, PanelFooter, PanelHeader, Select, StatusBadge } from '../../components/ui'
import { ErrorMessage, fieldError, QueryState } from '../../components/QueryState'
import { ReasonDialog } from '../../components/ReasonDialog'
import { identityApi, allPages } from '../organization/api'

function useOptions() {
  const units = useQuery({ queryKey: ['units', 'options'], queryFn: () => allPages(identityApi.units) })
  const roles = useQuery({ queryKey: ['roles', 'options'], queryFn: () => allPages(identityApi.roles) })
  return { units, roles }
}

export function NewUserPage() {
  const navigate = useNavigate()
  const cache = useQueryClient()
  const { units, roles } = useOptions()
  const [form, setForm] = useState({ username: '', displayName: '', unitId: '', roleId: '', temporaryPassword: '' })
  function field(key: keyof typeof form, value: string) { setForm(previous => ({ ...previous, [key]: value })) }
  const mutation = useMutation({ meta: { successMessage: 'User created' }, mutationFn: () => api.post<Employee>('/users', form).then(r => r.data), onSuccess: async user => { await cache.invalidateQueries({ queryKey: ['users'] }); navigate('/users/' + user.id) } })
  return <><PageHeader title="New User" /><Panel className="max-w-3xl p-4"><QueryState pending={units.isPending || roles.isPending} error={units.error || roles.error}>
    <form className="grid gap-3 md:grid-cols-2" onSubmit={e => { e.preventDefault(); mutation.mutate() }}>
      <Input label="Display name" error={fieldError(mutation.error, 'displayName')} value={form.displayName} onChange={e => field('displayName', e.target.value)} required />
      <Input label="Username" error={fieldError(mutation.error, 'username')} value={form.username} onChange={e => field('username', e.target.value)} required autoComplete="off" />
      <Select label="Unit" error={fieldError(mutation.error, 'unitId')} value={form.unitId} required onChange={e => field('unitId', e.target.value)}><option value="">Select unit</option>{units.data?.filter(u => u.active).map(u => <option key={u.id} value={u.id}>{u.name}</option>)}</Select>
      <Select label="Role" error={fieldError(mutation.error, 'roleId')} value={form.roleId} required onChange={e => field('roleId', e.target.value)}><option value="">Select role</option>{roles.data?.filter(r => r.active && r.key !== 'SUPER_USER').map(r => <option key={r.id} value={r.id}>{r.displayName}</option>)}</Select>
      <div className="md:col-span-2"><Input label="Temporary password" error={fieldError(mutation.error, 'temporaryPassword')} helperText="12–128 characters." hint="The user must change this password on first sign-in." type="password" autoComplete="new-password" minLength={12} maxLength={128} value={form.temporaryPassword} onChange={e => field('temporaryPassword', e.target.value)} required /></div>
      <div className="md:col-span-2"><ErrorMessage error={mutation.error} /><div className="mt-3 flex gap-2"><Button onClick={() => navigate('/users')}>Cancel</Button><Button type="submit" variant="primary" loading={mutation.isPending}>Create user</Button></div></div>
    </form>
  </QueryState></Panel></>
}

const delegatedKeys = ['user.manage','user.transfer','access.grant_individual','access.historical_read_manage','workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read']
function GrantEditor({ user, isHr }: { user: Employee; isHr: boolean }) {
  const cache = useQueryClient()
  const catalogue = useQuery({ queryKey: ['permissions'], queryFn: identityApi.permissions })
  const grants = useQuery({ queryKey: ['user-grants', user.id], queryFn: () => identityApi.userPermissions(user.id) })
  const [selected, setSelected] = useState<string[] | null>(null)
  const values = selected ?? grants.data ?? []
  const allowed = (p: Permission) => p.individualGrantable || (isHr && delegatedKeys.includes(p.key))
  const mutation = useMutation({ meta: { successMessage: 'Individual permissions saved' }, mutationFn: () => api.put('/users/' + user.id + '/individual-permissions', { permissionIds: values }), onSuccess: async () => { await cache.invalidateQueries({ queryKey: ['user-grants', user.id] }); setSelected(null) } })
  return <Panel><PanelHeader title="Individual permissions" /><QueryState pending={catalogue.isPending || grants.isPending} error={catalogue.error || grants.error}>
    <PanelBody><div className="grid gap-1">{catalogue.data?.filter(allowed).map(p => <label key={p.id} className="flex gap-2 border-b border-line py-2"><input type="checkbox" checked={values.includes(p.id)} onChange={e => setSelected(e.target.checked ? [...values, p.id] : values.filter(id => id !== p.id))} />{p.key}</label>)}</div>
    <ErrorMessage error={mutation.error} /></PanelBody><PanelFooter><Button variant="primary" disabled={selected === null || mutation.isPending} onClick={() => mutation.mutate()}>Save grants</Button></PanelFooter>
  </QueryState></Panel>
}

function ScopeForm({ userId, initial }: { userId: string; initial: HrScope | null }) {
  const cache = useQueryClient()
  const units = useQuery({ queryKey: ['units', 'options'], queryFn: () => allPages(identityApi.units) })
  const [kind, setKind] = useState<HrScope['kind']>(initial?.kind ?? 'SELECTED_UNITS')
  const [ids, setIds] = useState(initial?.unitIds ?? [])
  const mutation = useMutation({ meta: { successMessage: 'HR scope updated' }, mutationFn: (remove: boolean) => remove ? api.delete('/users/' + userId + '/hr-scope') : api.put('/users/' + userId + '/hr-scope', { kind, unitIds: kind === 'ALL_UNITS' ? [] : ids }), onSuccess: () => cache.invalidateQueries({ queryKey: ['hr-scope', userId] }) })
  return <><PanelBody className="grid content-start gap-3"><Select label="Scope" value={kind} onChange={e => setKind(e.target.value as HrScope['kind'])}><option value="SELECTED_UNITS">Selected units</option><option value="ALL_UNITS">All units</option></Select>
    {kind === 'SELECTED_UNITS' && <QueryState pending={units.isPending} error={units.error}><div className="grid gap-2">{units.data?.filter(u => u.active && !u.isHr).map(u => <label key={u.id} className="flex gap-2"><input type="checkbox" checked={ids.includes(u.id)} onChange={e => setIds(e.target.checked ? [...ids, u.id] : ids.filter(id => id !== u.id))} />{u.name}</label>)}</div></QueryState>}
    <ErrorMessage error={mutation.error} /></PanelBody><PanelFooter><Button variant="primary" disabled={mutation.isPending || (kind === 'SELECTED_UNITS' && !ids.length)} onClick={() => mutation.mutate(false)}>Save scope</Button>{initial && <Button variant="danger" disabled={mutation.isPending} onClick={() => mutation.mutate(true)}>Remove scope</Button>}</PanelFooter>
  </>
}
function ScopeEditor({ userId }: { userId: string }) {
  const scope = useQuery({ queryKey: ['hr-scope', userId], queryFn: async () => { try { return await identityApi.scope(userId) } catch (e) { if (getApiProblem(e).status === 404) return null; throw e } } })
  return <Panel><PanelHeader title="HR administrative scope" /><QueryState pending={scope.isPending} error={scope.error}>{scope.data !== undefined && <ScopeForm key={JSON.stringify(scope.data)} userId={userId} initial={scope.data} />}</QueryState></Panel>
}

type Operation = 'change-role' | 'transfer-unit' | 'disable' | 'enable' | 'reset-password'
function UserEditor({ user }: { user: Employee }) {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'SUPER_USER'
  const cache = useQueryClient()
  const { units, roles } = useOptions()
  const [name, setName] = useState(user.displayName)
  const [editVersion, setEditVersion] = useState(user.version)
  const [opVersion, setOpVersion] = useState(user.version)
  const [op, setOp] = useState<Operation | null>(null)
  const [value, setValue] = useState('')
  const targetHr = units.data?.find(u => u.id === user.unitId)?.isHr === true
  const manage = hasCapability(profile, 'user.manage')
  const transfer = hasCapability(profile, 'user.transfer')
  const update = useMutation({ meta: { successMessage: 'Profile saved' }, mutationFn: () => api.patch<Employee>('/users/' + user.id, { displayName: name, expectedVersion: editVersion }).then(r => r.data), onSuccess: async updated => { setName(updated.displayName); setEditVersion(updated.version); await cache.invalidateQueries({ queryKey: ['users'] }) } })
  const history = useMutation({ meta: { successMessage: 'Historical reading updated' }, mutationFn: (enabled: boolean) => api.put('/users/' + user.id + '/historical-reading', { enabled }) })
  function start(operation: Operation) { setValue(''); setOpVersion(user.version); setOp(operation) }
  const labels: Record<Operation, string> = { 'change-role': 'Change role', 'transfer-unit': 'Transfer unit', disable: 'Disable account', enable: 'Enable account', 'reset-password': 'Reset password' }
  return <>
    <div className="ui-panel-grid">
      <Panel><PanelHeader title="Account" /><PanelBody className="grid content-start gap-3 md:grid-cols-2">
        <Input label="Username" value={user.username} readOnly /><Input label="Display name" value={name} onChange={e => setName(e.target.value)} disabled={!manage} />
        <Input label="Role" value={user.roleName} readOnly /><Input label="Unit" value={user.unitName} readOnly />
        <div className="md:col-span-2 flex flex-wrap gap-2"><StatusBadge tone={user.status === 'ACTIVE' ? 'success' : 'danger'}>{user.status}</StatusBadge>{user.mustChange && <StatusBadge tone="warning">Password change required</StatusBadge>}</div>
        {manage && <div className="md:col-span-2"><ErrorMessage error={update.error} /></div>}</PanelBody>{manage && <PanelFooter><Button variant="primary" disabled={update.isPending || name === user.displayName || !name.trim() || editVersion !== user.version} onClick={() => update.mutate()}>Save profile</Button>{editVersion !== user.version && <Button className="ml-2" onClick={() => { setName(user.displayName); setEditVersion(user.version) }}>Reload profile</Button>}</PanelFooter>}
      </Panel>
      <Panel><PanelHeader title="Account actions" /><PanelBody><div className="flex flex-wrap gap-2">
        {manage && user.roleKey !== 'SUPER_USER' && <Button onClick={() => start('change-role')}>Change role</Button>}
        {transfer && !targetHr && user.roleKey !== 'SUPER_USER' && <Button onClick={() => start('transfer-unit')}>Transfer unit</Button>}
        {manage && <Button onClick={() => start('reset-password')}>Reset password</Button>}
        {manage && user.id !== profile?.id && <Button variant={user.status === 'ACTIVE' ? 'danger' : 'secondary'} onClick={() => start(user.status === 'ACTIVE' ? 'disable' : 'enable')}>{user.status === 'ACTIVE' ? 'Disable account' : 'Enable account'}</Button>}
      </div>{!su && hasCapability(profile, 'access.historical_read_manage') && <div className="mt-4 border-t border-line pt-3"><h3 className="mb-2 font-medium">Individual historical reading</h3><div className="flex gap-2"><Button disabled={history.isPending} onClick={() => history.mutate(true)}>Enable</Button><Button disabled={history.isPending} onClick={() => history.mutate(false)}>Disable</Button></div><ErrorMessage error={history.error} />{history.isSuccess && <p className="text-success">Updated</p>}</div>}</PanelBody></Panel>
      {su && user.roleKey !== 'SUPER_USER' && units.data && <GrantEditor user={user} isHr={targetHr} />}
      {su && targetHr && <ScopeEditor userId={user.id} />}
    </div>
    {op && <ReasonDialog successMessage={op === 'reset-password' ? 'Password reset' : 'User updated'} title={labels[op]} danger={op === 'disable'} onClose={() => setOp(null)} onSubmit={async reason => {
      const body: Record<string, unknown> = { reason }
      if (op !== 'reset-password') body.expectedVersion = opVersion
      if (op === 'change-role') { if (!value) throw new Error('Select a role.'); body.roleId = value }
      if (op === 'transfer-unit') { if (!value) throw new Error('Select a unit.'); body.unitId = value }
      if (op === 'reset-password') { if (value.length < 12 || value.length > 128) throw new Error('Password must contain 12–128 characters.'); body.temporaryPassword = value }
      await api.post('/users/' + user.id + '/' + op, body)
      await cache.invalidateQueries({ queryKey: ['users'] })
    }}>
      {op === 'change-role' && <Select label="New role" value={value} onChange={e => setValue(e.target.value)}><option value="">Select role</option>{roles.data?.filter(r => r.active && r.id !== user.roleId && r.key !== 'SUPER_USER').map(r => <option key={r.id} value={r.id}>{r.displayName}</option>)}</Select>}
      {op === 'transfer-unit' && <Select label="New unit" value={value} onChange={e => setValue(e.target.value)}><option value="">Select unit</option>{units.data?.filter(u => u.active && !u.isHr && u.id !== user.unitId).map(u => <option key={u.id} value={u.id}>{u.name}</option>)}</Select>}
      {op === 'reset-password' && <Input label="Temporary password" type="password" autoComplete="new-password" value={value} onChange={e => setValue(e.target.value)} />}
      {op === 'disable' && <p className="text-sm text-danger">This revokes access and may block active workflow responsibilities.</p>}
    </ReasonDialog>}
  </>
}

export function UserDetailPage() {
  const { userId = '' } = useParams()
  const query = useQuery({ queryKey: ['users', userId], queryFn: () => identityApi.user(userId), enabled: !!userId })
  return <><PageHeader title={query.data?.displayName || 'User details'} /><QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <UserEditor key={query.data.id} user={query.data} />}</QueryState></>
}
