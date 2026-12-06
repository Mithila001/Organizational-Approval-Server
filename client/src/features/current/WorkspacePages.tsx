import { EmptyState } from '../../components/EmptyState'
import { getApiProblem } from '../../api/client'
import { useWorkspace } from './WorkspaceContext'
import { useState } from 'react'
import type { ReactNode } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { ArrowRight, ClipboardCheck, FileText, ListChecks, Workflow as WorkflowIcon } from 'lucide-react'
import { ChoiceField, Button, ButtonLink, PageHeader, Panel, PanelHeader, PanelBody, StatusBadge } from '../../components/ui'
import { Badge, CommandDialog, dateTime, ErrorLine, humanize, localLetterUrl, Loading, PagedTable, post, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import type { Counts, Draft, Entry, Kind, LetterRow, Paged, Responsibility, Workspace } from './contracts'

function WorkspaceChooser({children}: {children: (workspace: Workspace)=>ReactNode}) {
  const {id,selected,preference}=useWorkspace()
  if(preference.error&&!id)return <Loading error={preference.error} retry={()=>void preference.refetch()}/>
  if(selected.error)return <Loading error={selected.error} retry={()=>void selected.refetch()}/>
  if(selected.isFetching&&!selected.data)return <Loading error={selected.error} retry={()=>void selected.refetch()}/>
  if(!id)return <EmptyState size="page" icon={<WorkflowIcon size={22}/>} title="No workflow selected" description="Select a workflow from the navigation bar."/>
  if(selected.isPending||selected.error)return <Loading error={selected.error} retry={()=>void selected.refetch()}/>
  return selected.data?<div key={selected.data.id}>{children(selected.data)}</div>:<EmptyState size="page" icon={<WorkflowIcon size={22}/>} title="Workflow unavailable" description="This workflow is not available to your account."/>

}
function NewLetter({workspace}: {workspace: Workspace}) {
  const navigate=useNavigate()
  const refresh=useRefresh()
  const {can}=useAuthority()
  const canCreate=can('letter.create')&&can('letter.submit')
  const entries=useData<Entry[]>('/me/workspaces/'+workspace.id+'/entries',undefined,!workspace.historyOnly&&canCreate)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState<unknown>(null)
  const [uncertain,setUncertain]=useState(false)
  if (!workspace.historyOnly && !canCreate) return <span className="text-sm text-muted">You do not have permission to create and submit Letters.</span>
  if (!workspace.historyOnly && entries.isPending) return <span className="text-sm text-muted">Checking Letter availability…</span>
  if (!workspace.historyOnly && entries.error) return <div className="flex items-center gap-2"><span className="text-sm">Could not check Letter availability.</span><Button size="compact" onClick={()=>void entries.refetch()}>Retry</Button></div>
  if (!entries.data?.some(e=>e.available)) return <span className="text-sm text-muted">{workspace.historyOnly ? 'This workflow is available for history only.' : 'No submission purpose is available. Contact your workflow administrator.'}</span>
  return <div className="flex items-center gap-2"><ErrorLine error={error}/>{uncertain&&<span role="alert">Review your Letters before creating another.</span>}<Button variant="primary" loading={busy} disabled={busy||uncertain} onClick={async()=>{
    setBusy(true);setError(null)
    try{const d=await post<Draft>('/letters',{workflowId:workspace.id,title:'',body:''});await refresh();navigate('/letters/'+d.id+'?workflowId='+workspace.id)}catch(e){setError(e);const status=getApiProblem(e).status;if(!status||status>=500||status===408)setUncertain(true)}finally{setBusy(false)}
  }}>New Letter</Button></div>
}
export function WorkspacePage({mode}: {mode:'dashboard'|'queue'|'letters'}) {
  const location=useLocation()
  if(mode==='dashboard')return <DashboardHome/>
  return <><PageHeader title={mode==='queue'?'Work Queue':'Letters'}/><WorkspaceChooser>{workspace=>mode==='letters'?<Letters workspace={workspace}/>:<Queue key={workspace.id+':'+location.search} workspace={workspace}/>}</WorkspaceChooser></>
}
function DashboardHome() {
  const {id,selected,preference}=useWorkspace()
  if(!id&&(preference.isPending||selected.isFetching))return <><PageHeader title="Dashboard"/><Loading/></>
  if(id&&selected.isPending)return <><PageHeader title="Dashboard"/><Loading/></>
  if(id&&selected.data&&!selected.error)return <SelectedDashboard key={selected.data.id} workspace={selected.data}/>
  return <DashboardWorkflows unavailable={!!id&&!selected.error} error={selected.error||preference.error} retry={selected.error?()=>void selected.refetch():preference.error?()=>void preference.refetch():undefined}/>
}

function DashboardWorkflows({unavailable,error,retry}:{unavailable:boolean;error:unknown;retry?:()=>void}) {
  const {choose,preference}=useWorkspace()
  const data=useData<Paged<Workspace>>('/me/workspaces',{page:0,size:8,sort:'outstanding',direction:'DESC'})
  return <><PageHeader title="Dashboard" actions={<ButtonLink to="/settings">Workspace preferences</ButtonLink>}/>
    {unavailable&&<div className="mb-3"><EmptyState size="compact" icon={<WorkflowIcon size={22}/>} title="Selected workflow is unavailable" description="Choose another workflow below."/><ErrorLine error={error}/></div>}
    {!unavailable&&!!error&&<div className="mb-3 flex items-center gap-2"><ErrorLine error={error}/>{retry&&<Button size="compact" onClick={retry}>Retry</Button>}</div>}
    <Panel><PanelHeader title="Your workflows" actions={<ButtonLink variant="ghost" to="/my-workflows">View all <ArrowRight size={15}/></ButtonLink>}/><PanelBody className="grid gap-3">
      {data.isPending||data.error?<Loading error={data.error} retry={()=>void data.refetch()}/>:data.data?.items.length?<div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">{data.data.items.map(w=><button key={w.id} type="button" className="flex min-w-0 items-center gap-3 rounded-md border border-line p-3 text-left hover:bg-hover" onClick={()=>choose(w)}><WorkflowIcon size={20} className="shrink-0 text-primary"/><span className="min-w-0 flex-1"><span className="block break-words font-semibold">{w.name}</span><span className="block text-xs text-muted">{w.outstandingResponsibilities} outstanding responsibilities{w.id===preference.data?.defaultWorkflowId?' · Default':''}</span></span><Badge value={w.availability}/><ArrowRight size={15} className="shrink-0 text-muted"/></button>)}</div>:<EmptyState icon={<WorkflowIcon size={22}/>} title="No personal workflows available" description="Your assigned workflows and authorized Letter history will appear here."/>}
    </PanelBody></Panel>
  </>
}

function SelectedDashboard({workspace}:{workspace:Workspace}) {
  const counts=useData<Counts>('/me/work-queue/counts',{workflowId:workspace.id})
  const queue=useData<Paged<Responsibility>>('/me/work-queue',{workflowId:workspace.id,page:0,size:6,sort:'updatedAt',direction:'DESC'})
  const letters=useData<Paged<LetterRow>>('/letters',{workflowId:workspace.id,page:0,size:5,sort:'updatedAt',direction:'DESC'},workspace.hasDocumentAccess)
  const navigate=useNavigate()
  const params='?workflowId='+encodeURIComponent(workspace.id)
  const stats=[{label:'Pending human tasks',kind:'HUMAN_TASK',value:counts.data?.humanTasks,icon:ClipboardCheck},{label:'Drafts',kind:'DRAFT',value:counts.data?.drafts,icon:FileText},{label:'Acknowledgements',kind:'ACKNOWLEDGEMENT',value:counts.data?.acknowledgements,icon:ListChecks}]
  return <><PageHeader title="Dashboard" actions={<NewLetter workspace={workspace}/>}/>
    <div className="mb-4 flex flex-wrap items-center gap-2"><h2 className="font-semibold text-base">{workspace.name}</h2><Badge value={workspace.availability}/>{workspace.historyOnly&&<span className="text-xs text-muted">History only</span>}</div>
    <div className="grid gap-3 md:grid-cols-3 mb-4">{stats.map(({label,kind,value,icon:Icon})=><button key={kind} type="button" className="ui-stat-card w-full text-left" onClick={()=>navigate('/work-queue'+params+'&kind='+kind)}><span className="ui-stat-icon"><Icon size={20}/></span><span className="min-w-0 flex-1"><span className="block text-sm text-muted">{label}</span><strong className="block text-2xl tabular-nums">{value??'—'}</strong></span><ArrowRight size={16} className="text-muted"/></button>)}</div>
    {counts.error&&<div className="mb-3"><ErrorLine error={counts.error}/><Button size="compact" onClick={()=>void counts.refetch()}>Retry counts</Button></div>}
    <div className="grid gap-4">
      <Panel><PanelHeader title="Work queue" actions={<ButtonLink variant="ghost" to={'/work-queue'+params}>View queue <ArrowRight size={15}/></ButtonLink>}/>
        {queue.isPending||queue.error?<Loading error={queue.error} retry={()=>void queue.refetch()}/>:queue.data?.items.length?<div className="overflow-x-auto"><table className="ui-dashboard-table w-full text-left text-sm"><thead className="text-xs text-muted"><tr><th className="px-4 py-2 font-medium">Letter / responsibility</th><th className="px-4 py-2 font-medium">Kind</th><th className="px-4 py-2 font-medium">Availability</th><th className="px-4 py-2 font-medium">Updated</th></tr></thead><tbody>{queue.data.items.map(r=><tr key={r.kind+':'+r.id} className="border-t border-line"><td className="px-4 py-3"><RecordLink url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>{r.title||r.responsibilityLabel||'Personal acknowledgement'}</RecordLink>{r.title&&r.responsibilityLabel&&<div className="text-xs text-muted">{r.responsibilityLabel}</div>}{r.kind==='ACKNOWLEDGEMENT'&&r.availability==='AVAILABLE'&&<div><ButtonLink variant="ghost" to={'/work-queue'+params+'&kind=ACKNOWLEDGEMENT'}>Go to acknowledgements</ButtonLink></div>}</td><td className="px-4 py-3">{humanize(r.kind)}</td><td className="px-4 py-3"><Badge value={r.availability}/></td><td className="px-4 py-3 whitespace-nowrap text-xs text-muted">{dateTime(r.updatedAt||r.createdAt)}</td></tr>)}</tbody></table></div>:<EmptyState icon={<ClipboardCheck size={22}/>} title="No outstanding responsibilities" description="You are up to date in this workflow."/>}
      </Panel>
      <div className="grid gap-4 xl:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <Panel><PanelHeader title="Recent Letters" actions={workspace.hasDocumentAccess&&<ButtonLink variant="ghost" to={'/letters'+params}>View Letters <ArrowRight size={15}/></ButtonLink>}/>
          {!workspace.hasDocumentAccess?<EmptyState icon={<FileText size={22}/>} title="No Letter history available"/>:letters.isPending||letters.error?<Loading error={letters.error} retry={()=>void letters.refetch()}/>:letters.data?.items.length?<div className="divide-y divide-divider">{letters.data.items.map(l=><div key={l.id} className="flex items-center justify-between gap-3 px-4 py-3"><div className="min-w-0"><RecordLink url={localLetterUrl(l.detailUrl,workspace.id)}>{l.title||'Untitled'}</RecordLink><div className="text-xs text-muted">{dateTime(l.updatedAt)}</div></div><Badge value={l.state}/></div>)}</div>:<EmptyState icon={<FileText size={22}/>} title="No recent Letters"/>}
        </Panel>
        <Panel><PanelHeader title="Workflow information"/><PanelBody className="grid gap-3"><div className="flex items-center justify-between gap-2"><span className="text-muted text-sm">Availability</span><Badge value={workspace.availability}/></div><div className="flex items-center justify-between gap-2"><span className="text-muted text-sm">Current published version</span><span className="font-medium">{workspace.currentVersionId?'Available':'None'}</span></div><div className="flex items-center justify-between gap-2"><span className="text-muted text-sm">Outstanding</span><strong>{counts.data?.total??'—'}</strong></div><ButtonLink variant="ghost" to="/my-workflows">My workflows <ArrowRight size={15}/></ButtonLink></PanelBody></Panel>
      </div>
    </div>
  </>
}

function Queue({workspace}: {workspace:Workspace}) {
  const location=useLocation()
  const saved=location.state?.list
  const list=useList(saved)
  const [params]=useSearchParams()
  const requestedKind=params.get('kind')
  const [kind,setKind]=useState<Kind|''>(()=>saved?.kind || (requestedKind==='DRAFT'||requestedKind==='HUMAN_TASK'||requestedKind==='ACKNOWLEDGEMENT'?requestedKind:''))
  const [availability,setAvailability]=useState(saved?.availability || '')
  const [ack,setAck]=useState<Responsibility|null>(null)
  const filters={workflowId:workspace.id,kind:kind||undefined,availability:availability||undefined,search:list.search||undefined}
  const rows=useData<Paged<Responsibility>>('/me/work-queue',{...filters,page:list.page,size:list.size})
  const counts=useData<Counts>('/me/work-queue/counts',filters)
  return <div className="grid gap-4">
    <div className="flex items-center justify-between gap-3"><h2 className="font-semibold">{workspace.name} {counts.data&&<span className="ml-2 text-sm text-muted">{counts.data.total}</span>}</h2><NewLetter workspace={workspace}/></div>
    <PagedTable list={list} data={rows.data}  rowKey={r=>r.kind+':'+r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} onResetFilters={()=>{setKind('');setAvailability('')}} filters={<>
      <ChoiceField label="Kind" value={kind} onChange={value=>{setKind(value as Kind|'');list.setPage(0)}} options={[{"value":"","label":"All"},{"value":"DRAFT","label":"Draft"},{"value":"HUMAN_TASK","label":"Review task"},{"value":"ACKNOWLEDGEMENT","label":"Acknowledgement"}]}/>
      <ChoiceField label="Availability" value={availability} onChange={value=>{setAvailability(value);list.setPage(0)}} options={[{value:'',label:'All'},...["AVAILABLE","WORKFLOW_SUSPENDED","VERSION_SUSPENDED","ADMISSION_CLOSED","COVERAGE_UNAVAILABLE","CAPABILITY_UNAVAILABLE","SOURCE_UNAVAILABLE","WORKFLOW_TERMINATED"].map(s=>({value:s,label:humanize(s)}))]}/>
    </>} columns={[{title:"Letter / responsibility",render:r=><><RecordLink state={{returnTo:location.pathname+location.search,list:{search:list.search,page:list.page,size:list.size,kind,availability}}} url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>{r.title||r.responsibilityLabel||'Personal acknowledgement'}</RecordLink>{r.title&&r.responsibilityLabel&&<div className="text-xs text-muted">{r.responsibilityLabel}</div>}{r.inherited&&<span className="text-xs text-muted">Derived Letter</span>}</>},{title:"Kind",render:r=><><StatusBadge tone={r.kind==='HUMAN_TASK'?'info':r.kind==='ACKNOWLEDGEMENT'?'success':'neutral'}>{r.kind==='HUMAN_TASK'?'Review task':humanize(r.kind)}</StatusBadge></>},{title:"Availability",render:r=><><Badge value={r.availability}/>{r.unavailableReason&&<p className="max-w-64 text-xs text-muted">{r.unavailableReason}</p>}</>},{title:"Updated",render:r=><>{dateTime(r.updatedAt||r.createdAt)}</>},{title:"Action",render:r=><>{r.kind==='ACKNOWLEDGEMENT'&&r.availability==='AVAILABLE'?<Button onClick={()=>setAck(r)}>Acknowledge</Button>:(r.detailUrl?<RecordLink state={{returnTo:location.pathname+location.search,list:{search:list.search,page:list.page,size:list.size,kind,availability}}} url={localLetterUrl(r.detailUrl,workspace.id,r.kind==='HUMAN_TASK'?r.id:undefined)}>Open</RecordLink>:<span className="text-muted">—</span>)}</>}]}/>
    {ack&&<CommandDialog title="Acknowledge delivery" operation="letter.acknowledge" onClose={()=>setAck(null)} perform={reason=>post('/delivery-acknowledgements/'+ack.id+'/complete',{reason})}/>}
  </div>
}
function Letters({workspace}: {workspace:Workspace}) {
  const location=useLocation()
  const saved=location.state?.list
  const list=useList(saved)
  const [relationship,setRelationship]=useState(saved?.relationship || '')
  const [state,setState]=useState(saved?.state || '')
  const rows=useData<Paged<LetterRow>>('/letters',{workflowId:workspace.id,relationship:relationship||undefined,state:state||undefined,search:list.search||undefined,page:list.page,size:list.size},workspace.hasDocumentAccess)
  if(!workspace.hasDocumentAccess)return <EmptyState size="page" title="Document access unavailable"/>
  return <div className="grid gap-4"><div className="flex items-center justify-between"><h2 className="font-semibold">{workspace.name}</h2><NewLetter workspace={workspace}/></div>
  <PagedTable list={list} data={rows.data}  rowKey={r=>r.id} error={rows.error} pending={rows.isPending} retry={()=>void rows.refetch()} onResetFilters={()=>{setRelationship('');setState('')}} filters={<>
    <ChoiceField label="Relationship" value={relationship} onChange={value=>{setRelationship(value);list.setPage(0)}} options={[{value:'',label:'All'},...["created","reviewed","received"].map(s=>({value:s,label:humanize(s)}))]}/>
    <ChoiceField label="State" value={state} onChange={value=>{setState(value);list.setPage(0)}} options={[{value:'',label:'All'},...["DRAFT","ACTIVE","APPROVED","REJECTED","NEUTRAL","TERMINATED"].map(s=>({value:s,label:humanize(s)}))]}/>
  </>} columns={[{title:"Title",render:r=><RecordLink state={{returnTo:location.pathname+location.search,list:{search:list.search,page:list.page,size:list.size,relationship,state}}} url={localLetterUrl(r.detailUrl,workspace.id)}>{r.title||'Untitled'}</RecordLink>},{title:"Relationship",render:r=><span className="text-muted">{r.relationships.map(humanize).join(', ')}</span>},{title:"State",render:r=><Badge value={r.state}/>},{title:"Updated",render:r=><span className="text-muted">{dateTime(r.updatedAt)}</span>}]}/>
  </div>
}
export function PersonalWorkspaces() {
  const list=useList()
  const data=useData<Paged<Workspace>>('/me/workspaces',{search:list.search||undefined,page:list.page,size:list.size})
  return <><PageHeader title="My Workflows"/><PagedTable list={list} data={data.data}  rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()} columns={[{title:"Workflow",render:w=><>{w.name}{w.historyOnly&&<span className="ml-2 text-xs text-muted">History</span>}</>},{title:"Availability",render:w=><><Badge value={w.availability}/></>},{title:"Outstanding",render:w=><>{w.outstandingResponsibilities}</>},{title:"",render:w=><><RecordLink url={'/work-queue?workflowId='+w.id}>Open queue</RecordLink></>}]}/></>
}
