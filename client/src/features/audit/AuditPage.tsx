import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { api } from '../../api/client'
import type { Page } from '../../api/types'
import { DataTable } from '../../components/DataTable'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { QueryState } from '../../components/QueryState'
import { Button, Input, PageHeader, Panel } from '../../components/ui'
import { actorName } from '../letters/LetterHistory'
import { formatDate } from '../../utils/format'

interface AuditEvent { id:string; actorId:string|null; action:string; targetKind:string; targetId:string|null; occurredAt:string; reason:string|null; actorSnapshot:Record<string,unknown>|null; context:unknown; affectedUnits:unknown }
function AuditDetail({ id, onClose }: { id:string; onClose:()=>void }) {
  const query = useQuery({ queryKey:['audit',id], queryFn:()=>api.get<AuditEvent>('/audit-events/'+id).then(r=>r.data) })
  return <Dialog open wide title="Audit event" onClose={onClose} footer={<Button onClick={onClose}>Close</Button>}>
    <QueryState pending={query.isPending} error={query.error}>{query.data && <div className="grid gap-4">
      <dl className="grid gap-3 sm:grid-cols-2">{[{label:'Action',value:query.data.action},{label:'Actor',value:actorName(query.data.actorSnapshot,query.data.actorId)},{label:'Target',value:query.data.targetKind},{label:'Date',value:new Date(query.data.occurredAt).toLocaleString()},{label:'Reason',value:query.data.reason || '—'},{label:'Target ID',value:query.data.targetId || '—'}].map(f=><div key={f.label}><dt className="text-xs text-muted">{f.label}</dt><dd className="break-all font-medium">{f.value}</dd></div>)}</dl>
      <div><h3 className="mb-1 font-medium">Context</h3><pre className="max-h-72 overflow-auto rounded border border-line bg-muted-surface p-3 text-xs whitespace-pre-wrap break-all">{JSON.stringify(query.data.context,null,2)}</pre></div>
      <div><h3 className="mb-1 font-medium">Actor snapshot</h3><pre className="overflow-auto rounded border border-line bg-muted-surface p-3 text-xs whitespace-pre-wrap break-all">{JSON.stringify(query.data.actorSnapshot,null,2)}</pre></div>
      <div><h3 className="mb-1 font-medium">Affected units</h3><pre className="overflow-auto rounded border border-line bg-muted-surface p-3 text-xs whitespace-pre-wrap break-all">{JSON.stringify(query.data.affectedUnits,null,2)}</pre></div>
    </div>}</QueryState>
  </Dialog>
}
export function AuditPage() {
  const [page,setPage]=useState(0)
  const [action,setAction]=useState('')
  const [targetKind,setTargetKind]=useState('')
  const [filter,setFilter]=useState({action:'',targetKind:''})
  const [selected,setSelected]=useState('')
  const query=useQuery({queryKey:['audit','list',page,filter],queryFn:()=>api.get<Page<AuditEvent>>('/audit-events',{params:{page,action:filter.action||undefined,targetKind:filter.targetKind||undefined}}).then(r=>r.data)})
  return <><PageHeader title="Audit History" /><Panel>
    <form className="flex flex-wrap items-end gap-3 p-3" onSubmit={e=>{e.preventDefault();setFilter({action:action.trim(),targetKind:targetKind.trim()});setPage(0)}}>
      <div className="w-64"><Input label="Action" value={action} onChange={e=>setAction(e.target.value)} /></div><div className="w-52"><Input label="Target type" value={targetKind} onChange={e=>setTargetKind(e.target.value)} /></div><Button type="submit">Filter</Button>
    </form>
    <QueryState pending={query.isPending} error={query.error} retry={()=>void query.refetch()}>{query.data && <><DataTable label="Audit events" rows={query.data.items} rowKey={e=>e.id} columns={[
      {id:'action',label:'Action',render:e=><button className="text-primary hover:underline" onClick={()=>setSelected(e.id)}>{e.action}</button>},
      {id:'actor',label:'Actor',render:e=>actorName(e.actorSnapshot,e.actorId)},
      {id:'target',label:'Target',render:e=>e.targetKind},
      {id:'date',label:'Date',render:e=>formatDate(e.occurredAt)},
      {id:'reason',label:'Reason',render:e=>e.reason||'—'},
    ]} /><Pagination {...query.data} onChange={setPage} /></>}</QueryState>
  </Panel>{selected && <AuditDetail id={selected} onClose={()=>setSelected('')} />}</>
}
