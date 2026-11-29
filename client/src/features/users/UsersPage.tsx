import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Link } from 'react-router-dom'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { QueryState } from '../../components/QueryState'
import { Input, PageHeader, Panel, Select, StatusBadge } from '../../components/ui'
import { identityApi, allPages } from '../organization/api'
import { useAuth, hasCapability } from '../../auth/AuthContext'

export function UsersPage() {
  const { profile } = useAuth()
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [term, setTerm] = useState('')
  const [unit, setUnit] = useState('')
  const [status, setStatus] = useState('')
  const units = useQuery({ queryKey: ['units', 'options'], queryFn: () => allPages(identityApi.units) })
  const query = useQuery({ queryKey: ['users', page, term, unit, status], queryFn: () => identityApi.users({ page, search: term || undefined, unitId: unit || undefined, status: status || undefined }) })
  return <>
    <PageHeader title="Users" actions={hasCapability(profile, 'user.manage') && <Link to="/users/new" className="inline-flex h-9 items-center gap-2 rounded-md bg-primary px-3 font-medium text-on-primary"><Plus size={16} /> New User</Link>} />
    <Panel>
      <form className="flex flex-wrap items-end gap-3 p-3" onSubmit={e => { e.preventDefault(); setTerm(search.trim()); setPage(0) }}>
        <div className="w-64"><Input label="Search" value={search} onChange={e => setSearch(e.target.value)} placeholder="Name or username" /></div>
        <button className="h-9 rounded-md border border-line bg-surface px-3 hover:bg-hover" type="submit">Search</button>
        <div className="w-56"><Select label="Unit" value={unit} onChange={e => { setUnit(e.target.value); setPage(0) }}><option value="">All units</option>{units.data?.map(u => <option key={u.id} value={u.id}>{u.name}</option>)}</Select></div>
        <div className="w-40"><Select label="Status" value={status} onChange={e => { setStatus(e.target.value); setPage(0) }}><option value="">All</option><option value="ACTIVE">Active</option><option value="DISABLED">Disabled</option></Select></div>
      </form>
      <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>
        {query.data && <><DataTable label="Users" rows={query.data.items} rowKey={u => u.id} columns={[
          { id: 'name', label: 'Name', render: u => <Link to={'/users/' + u.id} className="font-medium text-primary hover:underline">{u.displayName}</Link> },
          { id: 'username', label: 'Username', render: u => u.username },
          { id: 'role', label: 'Role', render: u => u.roleName },
          { id: 'unit', label: 'Unit', render: u => u.unitName },
          { id: 'status', label: 'Status', render: u => <div className="flex flex-wrap gap-1"><StatusBadge tone={u.status === 'ACTIVE' ? 'success' : 'danger'}>{u.status === 'ACTIVE' ? 'Active' : 'Disabled'}</StatusBadge>{u.mustChange && <StatusBadge tone="warning">Password change</StatusBadge>}</div> },
        ]} /><Pagination {...query.data} onChange={setPage} /></>}
      </QueryState>
    </Panel>
  </>
}
