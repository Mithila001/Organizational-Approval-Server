import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { FilterBar } from '../../components/FilterBar'
import { useListFilters } from '../../components/useListFilters'
import { DataTable } from '../../components/DataTable'
import { QueryState } from '../../components/QueryState'
import { ButtonLink, PageHeader, Panel, Select, StatusBadge } from '../../components/ui'
import { identityApi, allPages } from '../organization/api'
import { useAuth, hasCapability } from '../../auth/AuthContext'

export function UsersPage() {
  const { profile } = useAuth()
  const filters = useListFilters({ search: '', unitId: '', status: '', roleId: '' })
  const { draft, applied, page, setPage, set, apply, reset } = filters
  const units = useQuery({ queryKey: ['units', 'options'], queryFn: () => allPages(identityApi.units), staleTime: 120_000 })
  const roles = useQuery({ queryKey: ['roles', 'options'], queryFn: () => allPages(identityApi.roles), staleTime: 120_000 })
  const query = useQuery({ queryKey: ['users', page, applied], placeholderData: keepPreviousData, queryFn: ({ signal }) => identityApi.users({ page, search: applied.search.trim() || undefined, unitId: applied.unitId || undefined, status: applied.status || undefined, roleId: applied.roleId || undefined }, signal) })
  return <>
    <PageHeader title="Users" actions={hasCapability(profile, 'user.manage') && <ButtonLink to="/users/new" variant="primary"><Plus />New User</ButtonLink>} />
    <Panel>
      <FilterBar search={{ value: draft.search, onChange: value => set('search', value), placeholder: 'Name or username' }}
        primary={<Select label="Unit" value={draft.unitId} onChange={e => set('unitId', e.target.value)}><option value="">All units</option>{units.data?.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}</Select>}
        advanced={<><Select label="Status" value={draft.status} onChange={e => set('status', e.target.value)}><option value="">All statuses</option><option value="ACTIVE">Active</option><option value="DISABLED">Disabled</option></Select><Select label="Role" value={draft.roleId} onChange={e => set('roleId', e.target.value)}><option value="">All roles</option>{roles.data?.map(r => <option key={r.id} value={r.id}>{r.displayName}</option>)}</Select></>}
        advancedCount={Number(!!applied.status) + Number(!!applied.roleId)} onApply={apply} onReset={reset} />
      {(units.error || roles.error) && <p className="px-4 py-2 text-xs text-danger">Some filter options could not be loaded.</p>}
      <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>
        {query.data && <><DataTable busy={query.isFetching} pagination={{ ...query.data, onChange: setPage }} label="Users" rows={query.data.items} rowKey={u => u.id} columns={[
          { id: 'name', label: 'Name', render: u => <Link to={'/users/' + u.id} className="font-medium text-primary hover:underline">{u.displayName}</Link> },
          { id: 'username', label: 'Username', render: u => u.username },
          { id: 'role', label: 'Role', render: u => u.roleName },
          { id: 'unit', label: 'Unit', render: u => u.unitName },
          { id: 'status', label: 'Status', render: u => <div className="flex flex-wrap gap-1"><StatusBadge tone={u.status === 'ACTIVE' ? 'success' : 'danger'}>{u.status === 'ACTIVE' ? 'Active' : 'Disabled'}</StatusBadge>{u.mustChange && <StatusBadge tone="warning">Password change</StatusBadge>}</div> },
        ]} /></>}
      </QueryState>
    </Panel>
  </>
}
