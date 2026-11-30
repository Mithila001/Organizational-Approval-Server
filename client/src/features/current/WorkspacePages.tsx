import { useState } from 'react'
import type { ReactNode } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Button, PageHeader, Panel, PanelBody, State, StatusBadge } from '../../components/ui'
import { ClipboardList, FileText, CheckCircle2 } from 'lucide-react'
import { Badge, CommandDialog, dateTime, ErrorLine, humanize, localLetterUrl, Loading, PagedTable, post, RecordLink, useData, useList, useRefresh } from './shared'
import type { Counts, Draft, Entry, Kind, LetterRow, Paged, Responsibility, Workspace } from './contracts'

function WorkspaceChooser({children}: {children: (workspace: Workspace)=>ReactNode}) {
  const [params,setParams] = useSearchParams()
  const [search,setSearch] = useState('')
  const [page,setPage] = useState(0)
  const workspaces=useData<Paged<Workspace>>('/me/workspaces',{search:search||undefined,page,size:20})
  const selected=params.get('workflowId')
  const current=workspaces.data?.items.find(w=>w.id===selected) || (!selected?workspaces.data?.items[0]:undefined)
  return <>
    <div className="current-workspace-bar"><label className="font-semibold" htmlFor="workflow-choice">Workflow</label>
    <select id="workflow-choice" className="ui-field min-w-48 max-w-full" value={current?.id||''} onChange={e=>setParams({workflowId:e.target.value})}>
      {!current&&<option value="">Select workflow</option>}{workspaces.data?.items.map(w=><option key={w.id} value={w.id}>{w.name}{w.historyOnly?' · History':''}</option>)}</select>
    <input className="ui-field" aria-label="Find workflow" placeholder="Find workflow" value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
    <Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><Button disabled={!workspaces.data||page+1>=workspaces.data.totalPages} onClick={()=>setPage(p=>p+1)}>Next</Button>
    {current&&<Badge value={current.availability}/>}</div>
    {workspaces.isPending||workspaces.error?<Loading error={workspaces.error} retry={()=>void workspaces.refetch()}/>:current?<div key={current.id}>{children(current)}</div>:<State title="No workflow selected" description="Select an available workflow from your workspaces."/>}
  </>
}
function NewLetter({workspace}: {workspace: Workspace}) {
  const navigate=useNavigate()
  const refresh=useRefresh()
  const entries=useData<Entry[]>('/me/workspaces/'+workspace.id+'/entries',undefined,workspace.hasDocumentAccess&&!workspace.historyOnly)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState<unknown>(null)
  if (!entries.data?.some(e=>e.available)) return null
  return <div className="flex items-center gap-2"><ErrorLine error={error}/><Button variant="primary" loading={busy} disabled={busy} onClick={async()=>{
    setBusy(true);setError(null)
    try{const d=await post<Draft>('/letters',{workflowId:workspace.id,title:'',body:''});await refresh();navigate('/letters/'+d.id+'?workflowId='+workspace.id)}catch(e){setError(e)}finally{setBusy(false)}
  }}>New Letter</Button></div>
}
export function WorkspacePage({mode}: {mode:'dashboard'|'queue'|'letters'}) {
  return <><PageHeader title={mode==='dashboard'?'Dashboard':mode==='queue'?'Work Queue':'Letters'}/><WorkspaceChooser>{workspace=>mode==='letters'?<Letters workspace={workspace}/>:<Queue workspace={workspace} dashboard={mode==='dashboard'}/>}</WorkspaceChooser></>
}
function Queue({workspace,dashboard}: {workspace:Workspace;dashboard:boolean}) {
  const list=useList()
  const [kind,setKind]=useState<Kind|''>('')
  const [availability,setAvailability]=useState('')
  const [ack,setAck]=useState<Responsibility|null>(null)
  const filters={workflowId:workspace.id,kind:kind||undefined,availability:availability||undefined,search:list.search||undefined}
  const rows=useData<Paged<Responsibility>>('/me/work-queue',{...filters,page:list.page,size:dashboard?Math.min(list.size,10):list.size})
  const counts=useData<Counts>('/me/work-queue/counts',filters)
  return <div className="grid gap-4">
    {dashboard&&counts.data&&<div className="current-counts">{([['Drafts',counts.data.drafts,FileText],['Human tasks',counts.data.humanTasks,ClipboardList],['Acknowledgements',counts.data.acknowledgements,CheckCircle2]] as const).map(([label,n,Icon])=><Panel key={label}><PanelBody className="flex items-center gap-3"><span className="grid size-10 place-items-center rounded bg-primary-soft text-primary"><Icon size={20}/></span><div><p className="text-xs text-muted">{label}</p><p className="text-2xl font-semibold tabular-nums">{n}</p></div></PanelBody></Panel>)}</div>}
    <div className="flex items-center justify-between gap-3"><h2 className="font-semibold">{dashboard?'Work Queue':workspace.name} {counts.data&&<span className="ml-2 text-sm text-muted">{counts.data.total}</span>}</h2><NewLetter workspace={workspace}/></div>
    <PagedTable list={list} data={rows.data} headings={['Letter / responsibility','Kind','Availability','Updated','Action']} rowKey={r=>r.kind+':'+r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} filters={<>
      <label>Kind<select className="ui-field" value={kind} onChange={e=>{setKind(e.target.value as Kind|'');list.setPage(0)}}><option value="">All</option><option value="DRAFT">Draft</option><option value="HUMAN_TASK">Human task</option><option value="ACKNOWLEDGEMENT">Acknowledgement</option></select></label>
      <label>Availability<select className="ui-field" value={availability} onChange={e=>{setAvailability(e.target.value);list.setPage(0)}}><option value="">All</option>{['AVAILABLE','WORKFLOW_SUSPENDED','VERSION_SUSPENDED','ADMISSION_CLOSED','COVERAGE_UNAVAILABLE','CAPABILITY_UNAVAILABLE','SOURCE_UNAVAILABLE','WORKFLOW_TERMINATED'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
    </>} render={r=><>
      <td><RecordLink url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>{r.title||r.responsibilityLabel||'Personal acknowledgement'}</RecordLink>{r.title&&r.responsibilityLabel&&<div className="text-xs text-muted">{r.responsibilityLabel}</div>}{r.inherited&&<span className="text-xs text-muted">Derived Letter</span>}</td>
      <td><StatusBadge tone={r.kind==='HUMAN_TASK'?'info':r.kind==='ACKNOWLEDGEMENT'?'success':'neutral'}>{humanize(r.kind)}</StatusBadge></td>
      <td><Badge value={r.availability}/>{r.unavailableReason&&<p className="max-w-64 text-xs text-muted">{r.unavailableReason}</p>}</td><td>{dateTime(r.updatedAt||r.createdAt)}</td>
      <td>{r.kind==='ACKNOWLEDGEMENT'&&r.availability==='AVAILABLE'?<Button onClick={()=>setAck(r)}>Acknowledge</Button>:<RecordLink url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>Open</RecordLink>}</td>
    </>}/>
    {ack&&<CommandDialog title="Acknowledge delivery" operation="letter.acknowledge" onClose={()=>setAck(null)} perform={reason=>post('/delivery-acknowledgements/'+ack.id+'/complete',{reason})}/>}
  </div>
}
function Letters({workspace}: {workspace:Workspace}) {
  const list=useList()
  const [relationship,setRelationship]=useState('')
  const [state,setState]=useState('')
  const rows=useData<Paged<LetterRow>>('/letters',{workflowId:workspace.id,relationship:relationship||undefined,state:state||undefined,search:list.search||undefined,page:list.page,size:list.size},workspace.hasDocumentAccess)
  if(!workspace.hasDocumentAccess)return <State title="Document access unavailable"/>
  return <div className="grid gap-4"><div className="flex items-center justify-between"><h2 className="font-semibold">{workspace.name}</h2><NewLetter workspace={workspace}/></div>
  <PagedTable list={list} data={rows.data} headings={['Title','Relationship','State','Updated','']} rowKey={r=>r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} filters={<>
    <label>Relationship<select className="ui-field" value={relationship} onChange={e=>{setRelationship(e.target.value);list.setPage(0)}}><option value="">All</option>{['created','reviewed','received'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
    <label>State<select className="ui-field" value={state} onChange={e=>{setState(e.target.value);list.setPage(0)}}><option value="">All</option>{['DRAFT','ACTIVE','APPROVED','REJECTED','NEUTRAL','TERMINATED'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
  </>} render={r=><><td><RecordLink url={localLetterUrl(r.detailUrl,workspace.id)}>{r.title||'Untitled'}</RecordLink></td><td>{r.relationships.map(humanize).join(', ')}</td><td><Badge value={r.state}/></td><td>{dateTime(r.updatedAt)}</td><td><RecordLink url={localLetterUrl(r.detailUrl,workspace.id)}>Open</RecordLink></td></>}/>
  </div>
}
export function PersonalWorkspaces() {
  const list=useList()
  const data=useData<Paged<Workspace>>('/me/workspaces',{search:list.search||undefined,page:list.page,size:list.size})
  return <><PageHeader title="My Workflows"/><PagedTable list={list} data={data.data} headings={['Workflow','Availability','Outstanding','']} rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()} render={w=><><td>{w.name}{w.historyOnly&&<span className="ml-2 text-xs text-muted">History</span>}</td><td><Badge value={w.availability}/></td><td>{w.outstandingResponsibilities}</td><td><RecordLink url={'/work-queue?workflowId='+w.id}>Open queue</RecordLink></td></>}/></>
}
