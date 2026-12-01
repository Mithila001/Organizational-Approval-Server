import { useWorkspace } from './WorkspaceContext'
import { useState } from 'react'
import type { ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'
import { Button, PageHeader, State, StatusBadge } from '../../components/ui'
import { Badge, CommandDialog, dateTime, ErrorLine, humanize, localLetterUrl, Loading, PagedTable, post, RecordLink, useData, useList, useRefresh } from './shared'
import type { Counts, Draft, Entry, Kind, LetterRow, Paged, Responsibility, Workspace } from './contracts'

function WorkspaceChooser({children}: {children: (workspace: Workspace)=>ReactNode}) {
  const {id,selected}=useWorkspace()
  if(!id)return <State title="No workflow selected" description="Select a workflow from the navigation bar."/>
  if(selected.isPending||selected.error)return <Loading error={selected.error} retry={()=>void selected.refetch()}/>
  return selected.data?<div key={selected.data.id}>{children(selected.data)}</div>:<State title="Workflow unavailable" description="This workflow is not available to your account."/>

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
  const rows=useData<Paged<Responsibility>>('/me/work-queue',{...filters,page:list.page,size:list.size})
  const counts=useData<Counts>('/me/work-queue/counts',filters)
  return <div className="grid gap-4">
    <div className="flex items-center justify-between gap-3"><h2 className="font-semibold">{dashboard?'Work Queue':workspace.name} {counts.data&&<span className="ml-2 text-sm text-muted">{counts.data.total}</span>}</h2><NewLetter workspace={workspace}/></div>
    <PagedTable list={list} data={rows.data}  rowKey={r=>r.kind+':'+r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} filters={<>
      <label onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>Kind<select className="ui-field" value={kind} onChange={e=>{setKind(e.target.value as Kind|'');list.setPage(0)}}><option value="">All</option><option value="DRAFT">Draft</option><option value="HUMAN_TASK">Human task</option><option value="ACKNOWLEDGEMENT">Acknowledgement</option></select></label>
      <label onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>Availability<select className="ui-field" value={availability} onChange={e=>{setAvailability(e.target.value);list.setPage(0)}}><option value="">All</option>{['AVAILABLE','WORKFLOW_SUSPENDED','VERSION_SUSPENDED','ADMISSION_CLOSED','COVERAGE_UNAVAILABLE','CAPABILITY_UNAVAILABLE','SOURCE_UNAVAILABLE','WORKFLOW_TERMINATED'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
    </>} columns={[{title:"Letter / responsibility",render:r=><><RecordLink url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>{r.title||r.responsibilityLabel||'Personal acknowledgement'}</RecordLink>{r.title&&r.responsibilityLabel&&<div className="text-xs text-muted">{r.responsibilityLabel}</div>}{r.inherited&&<span className="text-xs text-muted">Derived Letter</span>}</>},{title:"Kind",render:r=><><StatusBadge tone={r.kind==='HUMAN_TASK'?'info':r.kind==='ACKNOWLEDGEMENT'?'success':'neutral'}>{humanize(r.kind)}</StatusBadge></>},{title:"Availability",render:r=><><Badge value={r.availability}/>{r.unavailableReason&&<p className="max-w-64 text-xs text-muted">{r.unavailableReason}</p>}</>},{title:"Updated",render:r=><>{dateTime(r.updatedAt||r.createdAt)}</>},{title:"Action",render:r=><>{r.kind==='ACKNOWLEDGEMENT'&&r.availability==='AVAILABLE'?<Button onClick={()=>setAck(r)}>Acknowledge</Button>:(r.detailUrl?<RecordLink url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>Open</RecordLink>:<span className="text-muted">—</span>)}</>}]}/>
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
  <PagedTable list={list} data={rows.data}  rowKey={r=>r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} filters={<>
    <label onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>Relationship<select className="ui-field" value={relationship} onChange={e=>{setRelationship(e.target.value);list.setPage(0)}}><option value="">All</option>{['created','reviewed','received'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
    <label onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>State<select className="ui-field" value={state} onChange={e=>{setState(e.target.value);list.setPage(0)}}><option value="">All</option>{['DRAFT','ACTIVE','APPROVED','REJECTED','NEUTRAL','TERMINATED'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</select></label>
  </>} columns={[{title:"Title",render:r=><><RecordLink url={localLetterUrl(r.detailUrl,workspace.id)}>{r.title||'Untitled'}</RecordLink></>},{title:"Relationship",render:r=><>{r.relationships.map(humanize).join(', ')}</>},{title:"State",render:r=><><Badge value={r.state}/></>},{title:"Updated",render:r=><>{dateTime(r.updatedAt)}</>},{title:"",render:r=><><RecordLink url={localLetterUrl(r.detailUrl,workspace.id)}>Open</RecordLink></>}]}/>
  </div>
}
export function PersonalWorkspaces() {
  const list=useList()
  const data=useData<Paged<Workspace>>('/me/workspaces',{search:list.search||undefined,page:list.page,size:list.size})
  return <><PageHeader title="My Workflows"/><PagedTable list={list} data={data.data}  rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()} columns={[{title:"Workflow",render:w=><>{w.name}{w.historyOnly&&<span className="ml-2 text-xs text-muted">History</span>}</>},{title:"Availability",render:w=><><Badge value={w.availability}/></>},{title:"Outstanding",render:w=><>{w.outstandingResponsibilities}</>},{title:"",render:w=><><RecordLink url={'/work-queue?workflowId='+w.id}>Open queue</RecordLink></>}]}/></>
}
