import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { api } from '../../api/client'
import type { Unit } from '../../api/types'
import { DataTable } from '../../components/DataTable'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, Input, PageHeader, Panel, StatusBadge } from '../../components/ui'
import { identityApi } from './api'

export function UnitsPage() {
  const cache = useQueryClient()
  const [page, setPage] = useState(0)
  const [editor, setEditor] = useState<Unit | 'new' | null>(null)
  const [name, setName] = useState('')
  const [active, setActive] = useState(true)
  const query = useQuery({ queryKey: ['units', page], queryFn: () => identityApi.units(page) })
  const save = useMutation({ meta: { successMessage: 'Unit saved' }, mutationFn: async () => {
    if (editor === 'new') await api.post('/units', { name })
    else if (editor) await api.patch('/units/' + editor.id, { name, active })
  }, onSuccess: async () => { await cache.invalidateQueries({ queryKey: ['units'] }); setEditor(null) } })
  function open(unit: Unit | 'new') { save.reset(); setEditor(unit); setName(unit === 'new' ? '' : unit.name); setActive(unit === 'new' || unit.active) }
  return <>
    <PageHeader title="Organizational Units" actions={<Button variant="primary" onClick={() => open('new')}><Plus size={16} /> New Unit</Button>} />
    <Panel><QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>
      {query.data && <><DataTable label="Units" rows={query.data.items} rowKey={row => row.id} columns={[
        { id: 'name', label: 'Name', render: row => <span className="font-medium">{row.name}</span> },
        { id: 'type', label: 'Type', render: row => row.isHr ? 'HR' : 'Ordinary' },
        { id: 'status', label: 'Status', render: row => <StatusBadge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</StatusBadge> },
        { id: 'actions', label: 'Actions', className: 'text-right', render: row => <Button onClick={() => open(row)}>Edit</Button> },
      ]} /><Pagination {...query.data} onChange={setPage} /></>}
    </QueryState></Panel>
    {editor && <Dialog open title={editor === 'new' ? 'New unit' : 'Edit unit'} onClose={() => { if (!save.isPending) setEditor(null) }} footer={<><Button disabled={save.isPending} onClick={() => setEditor(null)}>Cancel</Button><Button variant="primary" disabled={save.isPending || !name.trim()} onClick={() => save.mutate()}>Save</Button></>}>
      <div className="grid gap-3"><Input label="Name" value={name} maxLength={250} onChange={e => setName(e.target.value)} />
        {editor !== 'new' && !editor.isHr && <label className="flex items-center gap-2"><input type="checkbox" checked={active} onChange={e => setActive(e.target.checked)} /> Active</label>}
        <ErrorMessage error={save.error} /></div>
    </Dialog>}
  </>
}
