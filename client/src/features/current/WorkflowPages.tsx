import { Checkbox } from 'antd'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useBeforeUnload, useBlocker, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { getApiProblem } from '../../api/client'
import { Plus, Redo2, Undo2, PanelRightClose, PanelRightOpen } from 'lucide-react'
import { Button, ButtonLink, IconButton, Input, PageHeader, Panel, PanelBody, PanelHeader, Select, State, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, get, humanize, Loading, PagedTable, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import { GraphCanvas } from './GraphCanvas'
import { parseWorkflowRecovery } from './workflowRecovery'
import { incomingRevision } from './workflowRevision'
import type { StaffingRecovery, WorkflowRecovery } from './workflowRecovery'
import { autoLayout, changeSignals, connectionError, isActionable, isDelivery, isStaffed, labels, makeNode, newKey, removeEdge, removeNode, setPrimary, signals } from './graphModel'
import type { Positions } from './graphModel'
import type { Action, CheckpointType, Definition, Edge, Employee, GraphNode, Metadata, Paged, Preview, Role, Signal, Version, VersionDefinition, Workflow } from './contracts'

type Created={workflowId:string;versionId:string}
type Impact={version:number;activeInstances:number;pendingDispatches:number}
type PendingCommand={title:string;operation?:string;perform:(reason?:string)=>Promise<unknown>;danger?:boolean;description?:string}
const actions:Action[]=['SUBMIT','VERIFY','APPROVE','REJECT']

export function WorkflowList() {
  const {profile,system,can}=useAuthority()
  const list=useList(),navigate=useNavigate(),refresh=useRefresh()
  const data=useData<Paged<Workflow>>('/workflows',{search:list.search||undefined,page:list.page,size:list.size})
  const [create,setCreate]=useState(false),[name,setName]=useState(''),[error,setError]=useState<unknown>(null),[busy,setBusy]=useState(false)
  const [selected,setSelected]=useState<Workflow|null>(null)
  const chosen=data.data?.items.find(w=>w.id===selected?.id)||selected
  const allowCreate=!system&&can('workflow.create')&&profile?.administrativeScope?.workflowMode==='ALL_WORKFLOWS'
  return <>
    <PageHeader title="Workflows" actions={allowCreate&&<Button variant="primary" onClick={()=>{setName('');setCreate(true)}}><Plus size={16}/> New workflow</Button>}/>
    <PagedTable list={list} data={data.data}  columns={[{title:"Name",render:w=><span className="font-semibold">{w.name}</span>},{title:"Admission",render:w=><><Badge value={w.mode}/></>},{title:"Execution",render:w=><><Badge value={w.terminated?'TERMINATED':w.suspended?'SUSPENDED':'ACTIVE'}/></>},{title:"Current version",render:w=><>{w.currentVersionId?'Published':'Not published'}</>},{title:"",render:w=><><Button size="compact" onClick={()=>setSelected(w)}>Manage</Button></>}]} rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()}/>
    {chosen&&<div className="mt-4"><WorkflowVersions key={chosen.id} workflow={chosen} close={()=>setSelected(null)}/></div>}
    {create&&<Dialog open title="New workflow" onClose={()=>{if(!busy)setCreate(false)}} footer={<><Button onClick={()=>setCreate(false)} disabled={busy}>Cancel</Button><Button variant="primary" loading={busy} disabled={!name.trim()} onClick={async()=>{setBusy(true);setError(null);try{const d=await post<Created>('/workflows',{name:name.trim()});await refresh();navigate('/workflows/'+d.workflowId+'/versions/'+d.versionId+'?name='+encodeURIComponent(name.trim()));setCreate(false)}catch(e){setError(e)}finally{setBusy(false)}}}>Create</Button></>}><div className="grid gap-3"><Input label="Name" value={name} maxLength={250} onChange={e=>setName(e.target.value)}/><ErrorLine error={error}/></div></Dialog>}
  </>
}
function WorkflowVersions({workflow:w,close}:{workflow:Workflow;close:()=>void}) {
  const {system,can}=useAuthority()
  const navigate=useNavigate()
  const [page,setPage]=useState(0)
  const base='/workflows/'+w.id
  const versions=useData<Version[]>(base+'/versions',{page,size:20},!system)
  const [command,setCommand]=useState<PendingCommand|null>(null)
  const [impactOpen,setImpactOpen]=useState(false)
  const impact=useData<Impact>(base+'/termination-impact',undefined,impactOpen&&system)
  const editUrl=(id:string)=>base+'/versions/'+id+'?name='+encodeURIComponent(w.name)
  return <Panel><PanelHeader title={w.name} actions={<Button onClick={close}>Close</Button>}/><PanelBody className="grid gap-4">
    <div className="flex flex-wrap gap-2">
      {!system&&can('workflow.edit_draft')&&!w.terminated&&<Button variant="primary" onClick={()=>setCommand({title:'Create draft version',operation:'workflow.edit_draft',description:'The current graph is copied without staffing. Published instances remain on their original version.',perform:async reason=>{const d=await post<Created>(base+'/versions',{sourceVersionId:w.currentVersionId||undefined,reason});navigate(editUrl(d.versionId))}})}>New version</Button>}
      {!system&&can('workflow.admission_manage')&&!w.terminated&&<Button onClick={()=>setCommand({title:w.mode==='OPEN'?'Close admission':'Open admission',operation:'workflow.admission_manage',perform:reason=>put(base+'/admission',{expectedVersion:w.version,enabled:w.mode!=='OPEN',reason})})}>{w.mode==='OPEN'?'Close admission':'Open admission'}</Button>}
      {!system&&can('workflow.suspend_resume')&&!w.terminated&&<Button onClick={()=>setCommand({title:w.suspended?'Resume workflow':'Suspend workflow',operation:'workflow.suspend_resume',perform:reason=>post(base+'/suspension',{expectedVersion:w.version,enabled:!w.suspended,reason})})}>{w.suspended?'Resume':'Suspend'}</Button>}
      {system&&!w.terminated&&<Button variant="danger" onClick={()=>setImpactOpen(true)}>Termination impact</Button>}
    </div>
    {!system&&(versions.isPending||versions.error?<Loading error={versions.error} retry={()=>void versions.refetch()}/>:<><div className="ui-table-wrap"><table className="ui-table"><thead><tr><th>Version</th><th>Lifecycle</th><th>Source admission</th><th>Execution</th><th/></tr></thead><tbody>{versions.data?.map(v=><tr key={v.id}><td>v{v.number}{v.id===w.currentVersionId?' · Current':''}</td><td><Badge value={v.lifecycle}/></td><td>{v.sourceAdmission?'Open':'Closed'}</td><td>{v.suspended?'Suspended':'Available'}</td><td><RecordLink url={editUrl(v.id)}>{v.lifecycle==='DRAFT'?'Design':'Inspect'}</RecordLink></td></tr>)}</tbody></table></div>{!versions.data?.length&&<State title="No versions found"/>}<div className="flex justify-end gap-2"><Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><Button disabled={(versions.data?.length||0)<20} onClick={()=>setPage(p=>p+1)}>Next</Button></div></>)}
    {system&&impactOpen&&<Panel><PanelHeader title="Termination impact"/><PanelBody className="grid gap-3">{impact.isPending||impact.error?<Loading error={impact.error} retry={()=>void impact.refetch()}/>:impact.data&&<><p>{impact.data.activeInstances} active instances · {impact.data.pendingDispatches} pending dispatches</p><Button variant="danger" onClick={()=>setCommand({title:'Terminate workflow',operation:'system.workflow.terminate',danger:true,description:'Unfinished execution is terminated. Committed history and receipts are retained.',perform:reason=>post(base+'/terminate',{expectedVersion:impact.data!.version,confirm:true,reason})})}>Terminate</Button></>}</PanelBody></Panel>}
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} onClose={()=>setCommand(null)} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </PanelBody></Panel>
}
export function WorkflowEditorPage() {
  const {workflowId='',versionId=''}=useParams(),[params]=useSearchParams()
  const name=params.get('name')||''
  const {profile}=useAuthority()
  const data=useData<VersionDefinition>('/workflows/'+workflowId+'/versions/'+versionId)
  const catalogue=useData<Paged<Workflow>>('/workflows',{search:name||undefined,page:0,size:100})
  const workflow=catalogue.data?.items.find(w=>w.id===workflowId)
  const denied=[401,403,404].includes(getApiProblem(data.error).status||0)
  useEffect(()=>{if(denied)try{sessionStorage.removeItem('oas-workflow-recovery:'+profile?.id+':'+workflowId+':'+versionId)}catch{/* Storage may be unavailable. */}},[denied,profile?.id,workflowId,versionId])
  if(denied)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data&&(data.isPending||data.error))return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Version unavailable"/>
  return <Designer key={profile?.id+':'+workflowId+':'+versionId} server={data.data} workflowId={workflowId} workflow={workflow} name={name}/>
}
function Designer({server,workflowId,workflow}:{server:VersionDefinition;workflowId:string;workflow?:Workflow;name:string}) {
  const {system,can,profile}=useAuthority()
  const editable=!system&&server.lifecycle==='DRAFT'&&can('workflow.edit_draft')
  const recoveryKey='oas-workflow-recovery:'+profile?.id+':'+workflowId+':'+server.id
  const [recovery,setRecovery]=useState<WorkflowRecovery|null>(()=>{try{return parseWorkflowRecovery(sessionStorage.getItem(recoveryKey))}catch{return null}})
  const [recoveryOpen,setRecoveryOpen]=useState(!!recovery)
  const [baseline,setBaseline]=useState(server)
  const [definition,setDefinition]=useState<Definition>(server.definition)
  const [saveOpen,setSaveOpen]=useState(false),[saving,setSaving]=useState(false),[saveError,setSaveError]=useState<unknown>(null),[conflict,setConflict]=useState<VersionDefinition|null>(null),[uncertain,setUncertain]=useState(false),[leaveAfterSave,setLeaveAfterSave]=useState(false),[reason,setReason]=useState('')
  const policy=useData<Metadata>('/me/runtime-metadata',undefined,saveOpen)
  const refresh=useRefresh()
  const [positions,setPositions]=useState<Positions>(()=>autoLayout(server.definition))
  const [past,setPast]=useState<Definition[]>([]),[future,setFuture]=useState<Definition[]>([])
  const [selected,setSelected]=useState('')
  const [tab,setTab]=useState<'policies'|'configure'|'records'>('policies')
  const [collapsed,setCollapsed]=useState(false)
  const [resultsOpen,setResultsOpen]=useState(false)
  const [focusTarget,setFocusTarget]=useState<{key:string}|null>(null)
  const [preview,setPreview]=useState<Preview|null>(null),[evaluating,setEvaluating]=useState(false),[error,setError]=useState<unknown>(null)
  const [command,setCommand]=useState<PendingCommand|null>(null)
  const [newDestination,setNewDestination]=useState('')
  const [newSignal,setNewSignal]=useState<Signal|' ' >(' ')
  const [localError,setLocalError]=useState('')
  const [pendingStaffing,setPendingStaffing]=useState(false)
  const [pendingStaffingData,setPendingStaffingData]=useState<StaffingRecovery|null>(null)
  const renaming=useRef(false)
  const saveInFlight=useRef(false)
  const validationEpoch=useRef(0)
  const validationInFlight=useRef(false)
  const base='/workflows/'+workflowId,versionPath=base+'/versions/'+server.id
  const node=definition.nodes.find(n=>n.checkpoint.key===selected)
  const edge=definition.edges.find(e=>e.key===selected)
  const dirty=JSON.stringify(definition)!==JSON.stringify(baseline.definition)
  const remoteAdvanced=server.version>baseline.version
  const editLocked=saving||evaluating||!!command
  const invalidatePreview=useCallback(()=>{
    validationEpoch.current+=1
    validationInFlight.current=false
    setEvaluating(false);setPreview(null);setError(null);setResultsOpen(false)
  },[])
  const adoptServer=useCallback((next:VersionDefinition)=>{
    invalidatePreview()
    setBaseline(next);setDefinition(next.definition);setPast([]);setFuture([])
    setSelected(key=>next.definition.nodes.some(n=>n.checkpoint.key===key)||next.definition.edges.some(e=>e.key===key)?key:'')
    setNewDestination('');setNewSignal(' ');setLocalError('')
    renaming.current=false
  },[invalidatePreview])
  // A background query is not an instruction to overwrite the working draft.
  // The save/command handler owns reconciliation until its request completes.
  useEffect(()=>{
    if(saving||command)return
    const disposition=incomingRevision(baseline.version,server.version,dirty||pendingStaffing||uncertain)
    if(disposition==='ignore')return
    if(disposition==='conflict'){
      invalidatePreview()
      setConflict(previous=>previous&&previous.version>=server.version?previous:server)
      setUncertain(true)
      setSaveError((previous:unknown)=>previous||new Error('A newer server revision is available. Local changes have been retained.'))
      return
    }
    adoptServer(server)
  },[server,baseline.version,dirty,pendingStaffing,uncertain,saving,command,adoptServer,invalidatePreview])
  useEffect(()=>{if(recoveryOpen)return;try{if(dirty||uncertain||pendingStaffing)sessionStorage.setItem(recoveryKey,JSON.stringify({schema:1,baseVersion:baseline.version,definition,positions,staffing:pendingStaffingData||undefined}));else sessionStorage.removeItem(recoveryKey)}catch{/* Browser storage may be unavailable. */}},[recoveryOpen,dirty,uncertain,pendingStaffing,pendingStaffingData,recoveryKey,baseline.version,definition,positions])
  const protectLeave=dirty||saving||pendingStaffing||uncertain||recoveryOpen||!!command
  const blocker=useBlocker(protectLeave)
  useBeforeUnload(e=>{if(protectLeave){e.preventDefault();e.returnValue=''}})
  useEffect(()=>{
    if(blocker.state==='blocked'&&!protectLeave)blocker.reset()
  },[blocker,protectLeave])
  function clearRecovery(){try{sessionStorage.removeItem(recoveryKey)}catch{/* Storage may be unavailable. */}}
  const mode=policy.data?.operations['workflow.edit_draft']
  const shapeError=definition.nodes.some(n=>!n.label.trim()) ? 'Every checkpoint needs a name.' : definition.nodes.some(n=>isStaffed(n.checkpoint.type)&&!n.requiredRoleId) ? 'Choose a required role for every staffed checkpoint before saving.' : definition.edges.some(e=>!e.signals.length) ? 'Every connection needs at least one signal.' : ''
  async function save(){
    if(!editable||saveInFlight.current||saving||uncertain||remoteAdvanced||pendingStaffing||!!command||evaluating||!dirty||shapeError||!mode||mode==='REQUIRED'&&!reason.trim())return
    saveInFlight.current=true
    setSaving(true);setSaveError(null)
    const snapshot=definition
    try {
      const revision=await put<number>(versionPath+'/definition',{expectedVersion:baseline.version,definition:snapshot,reason:mode==='OFF'?undefined:reason.trim()||undefined})
      setBaseline({...baseline,version:revision,definition:snapshot});clearRecovery();setSaveOpen(false);setReason('');invalidatePreview()
      let canLeave=true
      try {const confirmed=await get<VersionDefinition>(versionPath);if(confirmed.version===revision){setBaseline(confirmed);setDefinition(confirmed.definition)}else {canLeave=false;setUncertain(true);setConflict(confirmed);setSaveError(new Error('The draft changed again after this save. Review the latest version.'))}} catch {setSaveError(new Error('Save succeeded, but refreshing the version failed. Reload before publishing.'));setUncertain(true)}
      void refresh()
      if(leaveAfterSave && blocker.state==='blocked' && canLeave)blocker.proceed()
    } catch(e){
      setSaveError(e)
      const status=getApiProblem(e).status
      if(status===409||!status){setUncertain(true);try{setConflict(await get<VersionDefinition>(versionPath))}catch{/* Keep retry blocked until the authoritative version can be read. */}}
    } finally {saveInFlight.current=false;setSaving(false);setLeaveAfterSave(false)}
  }
  function modify(next:Definition,coalesce=false){if(!editable||editLocked||saveInFlight.current)return;if(!coalesce)setPast(old=>[...old.slice(-39),definition]);setFuture([]);setDefinition(next);if(selected&&!next.nodes.some(n=>n.checkpoint.key===selected)&&!next.edges.some(e=>e.key===selected))setSelected('');invalidatePreview();setLocalError('')}
  function add(type:CheckpointType,position?:{x:number;y:number}){if(!editable||editLocked||pendingStaffing||saveInFlight.current||definition.nodes.length>=100)return;const n=makeNode(type);if(position)setPositions(old=>({...old,[n.checkpoint.key]:position}));modify({...definition,nodes:[...definition.nodes,n]});setSelected(n.checkpoint.key);setTab('configure')}
  function updateNode(next:GraphNode,coalesce=false){if(!editable||editLocked||saveInFlight.current)return;const old=definition.nodes.find(n=>n.checkpoint.key===next.checkpoint.key);if(!old)return;const changed=old.checkpoint.actions.join()!==next.checkpoint.actions.join();if(changed&&definition.edges.some(e=>e.source===next.checkpoint.key&&e.signals.some(s=>!next.checkpoint.actions.some(a=>signals[a]===s)))&&!window.confirm('Removing this action also removes its connection signals and continuing routes. Continue?'))return;const edges=changed?definition.edges.map(e=>e.source===next.checkpoint.key?{...e,signals:e.signals.filter(s=>next.checkpoint.actions.some(a=>signals[a]===s))}:e).filter(e=>e.signals.length):definition.edges;modify({...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===next.checkpoint.key?next:n),edges,primaryRoutes:definition.primaryRoutes.filter(p=>edges.some(e=>e.key===p.edgeKey&&e.signals.includes(p.route.signal)))},coalesce)}
  function undo(){if(!editable||editLocked||pendingStaffing||saveInFlight.current)return;const previous=past.at(-1);if(!previous)return;setFuture(f=>[definition,...f]);setPast(p=>p.slice(0,-1));setDefinition(previous);if(!previous.nodes.some(n=>n.checkpoint.key===selected)&&!previous.edges.some(e=>e.key===selected))setSelected('');invalidatePreview()}
  function redo(){if(!editable||editLocked||pendingStaffing||saveInFlight.current)return;const next=future[0];if(!next)return;setPast(p=>[...p,definition]);setFuture(f=>f.slice(1));setDefinition(next);if(!next.nodes.some(n=>n.checkpoint.key===selected)&&!next.edges.some(e=>e.key===selected))setSelected('');invalidatePreview()}
  async function evaluate(){
    if(validationInFlight.current||saving||saveInFlight.current||pendingStaffing||command||remoteAdvanced)return
    const epoch=++validationEpoch.current
    validationInFlight.current=true
    const snapshot=definition
    setEvaluating(true);setError(null);setPreview(null);setResultsOpen(true)
    try{const result=await post<Preview>(base+'/validate',snapshot);if(epoch===validationEpoch.current)setPreview(result)}
    catch(e){if(epoch===validationEpoch.current)setError(e)}
    finally{if(epoch===validationEpoch.current){validationInFlight.current=false;setEvaluating(false)}}
  }
  function connect(){if(!editable||editLocked||pendingStaffing||saveInFlight.current||!node||!newDestination||newSignal===' ')return;const message=connectionError(definition,node.checkpoint.key,newDestination);if(message){setLocalError(message);return}const e:Edge={key:newKey('edge'),source:node.checkpoint.key,destination:newDestination,signals:[newSignal]};modify({...definition,edges:[...definition.edges,e]});setSelected(e.key);setNewDestination('');setNewSignal(' ')}
  return <div className="current-designer">
    <PageHeader title={workflow?.name||'Workflow designer'} actions={<><Badge value={server.lifecycle}/><span className="text-xs font-medium">{saving?'Saving...':recoveryOpen?'Recovery available':conflict?'Version conflict':uncertain?'Review server version':saveError?'Save failed':dirty||pendingStaffing?'Unsaved changes':'Saved'}</span><ButtonLink to="/workflows">Workflows</ButtonLink>{!system&&can('workflow.validate')&&<Button loading={evaluating} disabled={pendingStaffing||saving||!!command||remoteAdvanced} onClick={()=>void evaluate()}>Validate</Button>}{editable&&<Button variant="primary" disabled={editLocked||uncertain||remoteAdvanced||pendingStaffing||!dirty} onClick={()=>{setSaveError(null);setLeaveAfterSave(false);setSaveOpen(true)}}>Save</Button>}{editable&&can('workflow.publish')&&<Button variant="success" disabled={dirty||pendingStaffing||!workflow||editLocked||uncertain||remoteAdvanced} onClick={()=>setCommand({title:'Publish version',operation:'workflow.publish',description:'The server revalidates the saved graph and staffing. Existing instances retain their pinned version.',perform:reason=>post(versionPath+'/publish',{expectedDraftVersion:baseline.version,expectedWorkflowVersion:workflow!.version,reason})})}>Publish</Button>}</>}/>
    <ErrorLine error={saveError}/>{uncertain&&<div role="alert" className="flex flex-wrap items-center gap-2 rounded border border-warning p-2">The server version must be reviewed before another save. {conflict&&conflict.version===baseline.version&&JSON.stringify(conflict.definition)===JSON.stringify(baseline.definition)&&<Button onClick={()=>{setUncertain(false);setConflict(null);setSaveError(null)}}>Keep edits and allow retry</Button>} {conflict&&<Button onClick={()=>{adoptServer(conflict);setConflict(null);setUncertain(false);setSaveError(null);setPendingStaffing(false);setPendingStaffingData(null);clearRecovery()}}>{JSON.stringify(conflict.definition)===JSON.stringify(definition)&&!pendingStaffing?'Confirm current server version':'Discard local changes and load server version'}</Button>}<Button onClick={async()=>{try{setConflict(await get<VersionDefinition>(versionPath))}catch(e){setSaveError(e)}}}>Refresh server version</Button></div>}
    <div className="current-designer-body" data-panel-closed={collapsed}>
      <GraphCanvas definition={definition} positions={positions} onPosition={(key,p)=>setPositions(old=>({...old,[key]:p}))} onLayout={()=>setPositions(autoLayout(definition))} selected={selected} onSelect={key=>{if(pendingStaffing)return;renaming.current=false;setSelected(key);setTab('configure');setCollapsed(false);setNewDestination('');setNewSignal(' ');setLocalError('')}} editable={editable&&!editLocked&&!pendingStaffing} preview={preview} onAdd={add} focusTarget={focusTarget}/>
      <aside className="current-designer-panel"><header className="current-designer-panel-header"><div className="flex items-center gap-1"><IconButton label={collapsed?'Open control panel':'Collapse control panel'} disabled={pendingStaffing} onClick={()=>setCollapsed(c=>!c)}>{collapsed?<PanelRightOpen size={17}/>:<PanelRightClose size={17}/>}</IconButton>{!collapsed&&editable&&<><IconButton label="Undo" disabled={!past.length||editLocked||pendingStaffing} onClick={undo}><Undo2 size={16}/></IconButton><IconButton label="Redo" disabled={!future.length||editLocked||pendingStaffing} onClick={redo}><Redo2 size={16}/></IconButton></>}</div></header>
        {!collapsed&&<><div className="current-designer-tabs">{(['configure','policies','records'] as const).map(t=><button key={t} data-active={tab===t} onClick={()=>{if(!pendingStaffing)setTab(t)}}>{humanize(t)}</button>)}</div><div className="current-designer-controls">
        {tab==='policies'&&<><Select label="History policy" hint="Controls which committed revisions authorized participants can read for this Letter. Existing access rules still apply." disabled={!editable||evaluating} value={definition.historyPolicy} onChange={e=>modify({...definition,historyPolicy:e.target.value as Definition['historyPolicy']})}><option value="PARTICIPANT_REVISIONS">Participant revisions</option><option value="FULL_COMMITTED_HISTORY">Full committed history</option></Select><Select label="Resubmission policy" hint="Determines whether an eligible resubmission uses the current or source workflow version. The source version must remain operational, valid and open; there is no automatic fallback." value={definition.resubmissionPolicy} disabled={!editable||evaluating} onChange={e=>modify({...definition,resubmissionPolicy:e.target.value as Definition['resubmissionPolicy']})}><option value="CURRENT">Current version</option><option value="SOURCE">Source version</option></Select></>}
        {tab==='configure'&&node&&<><NodeFields key={selected+':'+(server.lifecycle==='PUBLISHED'?baseline.version:'')} node={node} workflowId={workflowId} versionId={server.id} checkpointId={baseline.checkpointIds[node.checkpoint.key]} editable={editable&&!editLocked} apply={updateNode} rename={value=>{updateNode({...node,label:value},renaming.current);renaming.current=true}} endRename={()=>{renaming.current=false}} pending={setPendingStaffing} pendingData={setPendingStaffingData} initialStaffing={pendingStaffingData?.key===selected?pendingStaffingData:null} navigationBlocked={blocker.state==='blocked'} staffing={!editable&&!system&&server.lifecycle==='PUBLISHED'&&can('workflow.staffing_manage')&&isStaffed(node.checkpoint.type)?users=>setCommand({title:'Replace staffing',operation:'workflow.staffing_manage',perform:async reason=>{let result:{version:number};try{result=await put<{version:number}>(versionPath+'/checkpoints/'+baseline.checkpointIds[node.checkpoint.key]+'/staffing',{expectedVersion:baseline.version,userIds:users,reason})}catch(e){if(getApiProblem(e).status===409||!getApiProblem(e).status){setUncertain(true);try{setConflict(await get<VersionDefinition>(versionPath))}catch{/* Keep local staffing until the server can be read. */}}throw e}const next={...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===node.checkpoint.key?{...n,occupants:users}:n)};invalidatePreview();setDefinition(next);setBaseline({...baseline,version:result.version,definition:next});setPendingStaffing(false);setPendingStaffingData(null);try{const confirmed=await get<VersionDefinition>(versionPath);if(confirmed.version===result.version){setDefinition(confirmed.definition);setBaseline(confirmed)}else{setConflict(confirmed);setUncertain(true)}}catch{setUncertain(true);setSaveError(new Error('Staffing was saved, but the version could not be refreshed.'))}return result}}):undefined}/><div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Connections</h3>{definition.edges.filter(e=>e.source===node.checkpoint.key).length===0?<p className="text-xs text-muted">No outgoing connections</p>:definition.edges.filter(e=>e.source===node.checkpoint.key).map(e=><Button key={e.key} onClick={()=>{if(!pendingStaffing)setSelected(e.key)}}>{definition.nodes.find(n=>n.checkpoint.key===e.destination)?.label||'Unavailable checkpoint'} - {e.signals.map(humanize).join(', ')}</Button>)}</div>{editable&&!evaluating&&isActionable(node.checkpoint.type)&&<div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Add connection</h3><Select label="Destination" value={newDestination} onChange={e=>setNewDestination(e.target.value)}><option value="">Select checkpoint</option>{definition.nodes.filter(n=>n.checkpoint.key!==selected&&n.checkpoint.type!=='ENTRY').map(n=><option key={n.checkpoint.key} value={n.checkpoint.key}>{n.label}</option>)}</Select><Select label="Signal" value={newSignal} onChange={e=>setNewSignal(e.target.value as Signal|' ')}><option value=" ">Select signal</option>{node.checkpoint.actions.map(a=><option key={a} value={signals[a]}>{humanize(signals[a])}</option>)}</Select>{localError&&<p role="alert" className="text-danger">{localError}</p>}<Button variant="primary" disabled={!newDestination||newSignal===' '} onClick={connect}>Connect</Button></div>}{editable&&!evaluating&&<Button variant="danger" onClick={()=>{if(window.confirm('Delete checkpoint and its connected edges?')){modify(removeNode(definition,selected));setSelected('')}}}>Delete checkpoint</Button>}</>}
        {tab==='configure'&&edge&&<EdgeFields edge={edge} definition={definition} editable={editable&&!editLocked} change={modify}/>}
        {tab==='configure'&&!node&&!edge&&<State title="Select a checkpoint or connection"/>}
        {tab==='records'&&<><h2 className="font-semibold">Version</h2><p className="text-muted text-xs break-all">{server.id}</p><Badge value={server.lifecycle}/><p>Revision counter: {server.version}</p><VersionOperations workflowId={workflowId} server={server} command={setCommand}/></>}
        </div></>}
      </aside>
    </div>
    {recoveryOpen&&recovery&&<Dialog open closable={false} title="Recover workflow changes" onClose={()=>{}} footer={<><Button onClick={()=>{setRecoveryOpen(false);setRecovery(null)}}>Discard recovery</Button><Button variant="primary" disabled={recovery.baseVersion!==baseline.version||remoteAdvanced||(!editable&&!(server.lifecycle==='PUBLISHED'&&can('workflow.staffing_manage')&&recovery.staffing))} onClick={()=>{invalidatePreview();setDefinition(recovery.definition);setPositions(recovery.positions);if(recovery.staffing){setSelected(recovery.staffing.key);setTab('configure');setPendingStaffing(true);setPendingStaffingData(recovery.staffing)}setRecoveryOpen(false);setRecovery(null)}}>Recover changes</Button></>}><p>{recovery.baseVersion===baseline.version?'Unsaved work from this session is available.':'The server revision has changed since this recovery was saved. It cannot be applied automatically.'}</p></Dialog>}
    {resultsOpen&&<Dialog open title="Validation results" wide onClose={()=>setResultsOpen(false)}><div className="grid max-h-[65dvh] gap-3 overflow-auto">{evaluating&&<State title="Validating" loading/>}<ErrorLine error={error}/>{preview&&<><Badge value={preview.valid?'VALID':'ERROR'}/>{preview.workload&&<div className="grid grid-cols-2 gap-2"><div className="rounded border border-line p-3"><p className="text-xs text-muted">Instances</p><strong>{preview.workload.instances}</strong></div><div className="rounded border border-line p-3"><p className="text-xs text-muted">Recipient records</p><strong>{preview.workload.recipientRecords}</strong></div></div>}{preview.diagnostics.map((d,i)=><button key={i} className="current-diagnostic" data-severity={d.severity} onClick={()=>{const key=Object.values(d.references||{}).flatMap(v=>Array.isArray(v)?v:[v]).find(v=>typeof v==='string'&&(definition.nodes.some(n=>n.checkpoint.key===v)||definition.edges.some(e=>e.key===v)));if(typeof key==='string'){setSelected(key);setTab('configure');setCollapsed(false);setFocusTarget({key});setResultsOpen(false)}}}><strong>{humanize(d.severity)} · {humanize(d.code)}</strong><span>{d.explanation}</span></button>)}{!preview.diagnostics.length&&<p className="text-success">No diagnostics returned.</p>}</>}</div></Dialog>}
    {blocker.state==='blocked'&&!saveOpen&&!saving&&!command&&!recoveryOpen&&protectLeave&&<Dialog open title="Unsaved workflow changes" onClose={()=>blocker.reset()} footer={<><Button onClick={()=>blocker.reset()}>Stay here</Button><Button variant="danger" onClick={()=>{clearRecovery();blocker.proceed()}}>Discard and leave</Button><Button variant="primary" disabled={!editable||!dirty||!!shapeError||uncertain||remoteAdvanced||editLocked||pendingStaffing} onClick={()=>{setLeaveAfterSave(true);setSaveOpen(true)}}>Save and leave</Button></>}><p>Your changes have not been saved.</p>{pendingStaffing&&<p>Apply or cancel staffing changes before saving.</p>}{shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}</Dialog>}
    {saveOpen&&<Dialog open title="Save draft" onClose={()=>{if(!saving){setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}} footer={<><Button disabled={saving} onClick={()=>{setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}>Cancel</Button><Button variant="primary" loading={saving} disabled={!editable||!dirty||!mode||!!shapeError||uncertain||remoteAdvanced||pendingStaffing||saving||mode==='REQUIRED'&&!reason.trim()} onClick={()=>void save()}>Save</Button></>}><div className="grid gap-3">{!mode&&<Loading error={policy.error} retry={()=>void policy.refetch()}/>} {mode&&mode!=='OFF'&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason (optional)'} value={reason} maxLength={1000} disabled={saving} onChange={e=>setReason(e.target.value)}/>} {shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}<ErrorLine error={saveError}/></div></Dialog>}
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} onClose={()=>{setCommand(null);if(blocker.state==='blocked')blocker.reset()}} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </div>
}
function NodeFields({node,workflowId,versionId,checkpointId,editable,apply,rename,endRename,staffing,pending,pendingData,initialStaffing,navigationBlocked}:{node:GraphNode;workflowId:string;versionId:string;checkpointId?:string;editable:boolean;apply:(n:GraphNode)=>void;rename:(value:string)=>void;endRename:()=>void;staffing?: (users:string[])=>void;pending:(value:boolean)=>void;pendingData:(value:StaffingRecovery|null)=>void;initialStaffing:StaffingRecovery|null;navigationBlocked:boolean}) {
  const [staffingDraft,setStaffingDraft]=useState(node)
  const [open,setOpen]=useState(!!initialStaffing)
  const draft=staffing?staffingDraft:node
  const {system,can}=useAuthority()
  const roleNames=useData<Paged<Role>>('/workflows/'+workflowId+'/versions/'+versionId+'/staffing/roles',{page:0,size:100},!system&&can('workflow.edit_draft')&&editable&&!!draft.requiredRoleId)
  const roleName=roleNames.data?.items.find(r=>r.id===draft.requiredRoleId)?.displayName
  const priorPending=!!staffing&&JSON.stringify(staffingDraft.occupants)!==JSON.stringify(node.occupants)
  const change=(patch:Partial<GraphNode>)=>{if(editable)apply({...draft,...patch});else setStaffingDraft(old=>({...old,...patch}))}
  return <div className="grid gap-3"><h2 className="font-semibold">{labels[node.checkpoint.type]}</h2><Input label="Name" error={!draft.label.trim()?'Name is required.':undefined} value={draft.label} maxLength={250} disabled={!editable} onChange={e=>rename(e.target.value)} onBlur={endRename}/>
  {isStaffed(node.checkpoint.type)&&<div className="grid gap-2"><h3 className="font-semibold">Staffing</h3><p className="text-xs">Required role: {draft.requiredRoleId?(roleName||'Selected role (name unavailable)'):'Not selected'}</p><p className="text-xs">Occupants: {draft.occupants.length || 'None'}</p>{(editable||staffing)&&<Button onClick={()=>setOpen(true)}>{staffing?'Replace staffing':'Configure staffing'}</Button>}{priorPending&&<Button onClick={()=>{setStaffingDraft(node);pending(false);pendingData(null)}}>Discard staffing changes</Button>}</div>}
  {node.checkpoint.type==='HUMAN'&&<><div className="grid gap-1"><span className="font-medium">Actions</span>{actions.map(a=><label key={a} className="flex items-center gap-2"><input type="checkbox" disabled={!editable} checked={draft.checkpoint.actions.includes(a)} onChange={e=>change({checkpoint:{...draft.checkpoint,actions:e.target.checked?[...draft.checkpoint.actions,a]:draft.checkpoint.actions.filter(v=>v!==a)}})}/>{humanize(a)}</label>)}</div><label className="flex gap-2"><input type="checkbox" checked={draft.editingEnabled} disabled={!editable} onChange={e=>change({editingEnabled:e.target.checked})}/> Enable content editing</label></>}
  {isDelivery(node.checkpoint.type)&&<><Select label="Reference" disabled={!editable} value={draft.referenceMode||''} onChange={e=>change({referenceMode:(e.target.value||null) as GraphNode['referenceMode']})}>{node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<option value="">Notification only</option>}<option value="SNAPSHOT">Fixed snapshot</option><option value="LIVE">Live reference</option></Select><Select label="Acknowledgement" disabled={!editable} value={draft.acknowledgementMode||'INFORMATIONAL'} onChange={e=>change({acknowledgementMode:e.target.value as GraphNode['acknowledgementMode']})}><option value="INFORMATIONAL">Informational</option><option value="PERSONAL">Personal</option></Select></>}
  {node.checkpoint.type==='PASSIVE_DELIVERY'&&<Input label="Recipient limit" type="number" min={0} max={100} value={draft.checkpoint.recipientLimit} disabled={!editable} onChange={e=>change({checkpoint:{...draft.checkpoint,recipientLimit:Number(e.target.value)}})}/>}
  {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<Textarea label="Recipient selector (JSON)" value={draft.recipientSelector||''} rows={4} disabled={!editable} onChange={e=>change({recipientSelector:e.target.value})} helperText="Supported: originatingCreator, actualParticipants, accountIds, roleIds"/>}
  {open&&<StaffingDialog node={draft} workflowId={workflowId} versionId={versionId} checkpointId={checkpointId} editable={editable} hidden={navigationBlocked} priorPending={priorPending} initial={initialStaffing} pending={pending} pendingData={pendingData} close={()=>setOpen(false)} commit={(role,occupants)=>{if(editable){apply({...node,requiredRoleId:role,occupants});pending(false);pendingData(null)}else{setStaffingDraft({...draft,occupants});pending(true);staffing?.(occupants)}setOpen(false)}}/>}
  </div>
}
function StaffingDialog({node,workflowId,versionId,checkpointId,editable,hidden,priorPending,initial,pending,pendingData,close,commit}:{node:GraphNode;workflowId:string;versionId:string;checkpointId?:string;editable:boolean;hidden:boolean;priorPending:boolean;initial:StaffingRecovery|null;pending:(v:boolean)=>void;pendingData:(v:StaffingRecovery|null)=>void;close:()=>void;commit:(role:string|null,occupants:string[])=>void}) {
  const {system,can}=useAuthority(),allowed=!system&&can('workflow.staffing_manage')
  const [role,setRole]=useState(initial?.roleId??node.requiredRoleId),[occupants,setOccupants]=useState(initial?.occupants??node.occupants)
  const [search,setSearch]=useState(''),[page,setPage]=useState(0),[roleSearch,setRoleSearch]=useState(''),[rolePage,setRolePage]=useState(0)
  const [names,setNames]=useState<Record<string,string>>({})
  const path='/workflows/'+workflowId+'/versions/'+versionId+'/staffing'
  const roles=useData<Paged<Role>>(path+'/roles',{search:roleSearch||undefined,page:rolePage,size:20},!system&&editable)
  const users=useData<Paged<Employee>>(path+'/choices',{checkpointId:editable?undefined:checkpointId,roleId:editable?role||undefined:undefined,type:editable?node.checkpoint.type:undefined,actions:editable?node.checkpoint.actions.join(',')||undefined:undefined,editing:editable?node.editingEnabled:undefined,search:search.trim()||undefined,page,size:20},allowed&&!!role&&(editable||!!checkpointId))
  const changed=role!==node.requiredRoleId||JSON.stringify(occupants)!==JSON.stringify(node.occupants)
  function update(nextRole:string|null,nextOccupants:string[]){setRole(nextRole);setOccupants(nextOccupants);const changed=nextRole!==node.requiredRoleId||JSON.stringify(nextOccupants)!==JSON.stringify(node.occupants);pending(changed||priorPending);pendingData(changed||priorPending?{key:node.checkpoint.key,roleId:nextRole,occupants:nextOccupants}:null)}
  function cancel(){if(changed&&!window.confirm('Discard staffing changes?'))return;pending(priorPending);pendingData(priorPending?{key:node.checkpoint.key,roleId:node.requiredRoleId,occupants:node.occupants}:null);close()}
  return <Dialog open={!hidden} title={editable?'Configure staffing':'Replace staffing'} width={800} onClose={cancel} footer={<><Button onClick={cancel}>Cancel</Button><Button variant="primary" disabled={!role||!changed||(!allowed&&(!editable||occupants.length>0||node.occupants.length>0))} onClick={()=>commit(role,occupants)}>{editable?'Apply staffing':'Continue'}</Button></>}>
    <div className="grid gap-3">{editable?<SearchableSelect label="Required role" value={role||''} options={(roles.data?.items||[]).map(r=>({id:r.id,label:r.displayName}))} search={roleSearch} onSearch={v=>{setRoleSearch(v);setRolePage(0)}} onChange={id=>{if(id===role)return;if(occupants.length&&!window.confirm('Changing role removes the selected occupants. Continue?'))return;update(id||null,[]);setPage(0)}} page={rolePage} totalPages={roles.data?.totalPages||0} onPage={setRolePage} loading={roles.isPending} error={!!roles.error}/>:<p>Required role is fixed for a published checkpoint.</p>}
      <div className="flex items-center justify-between"><strong>Occupants</strong><span>{occupants.length} selected</span></div><Input label="Search employees" hideLabel placeholder="Search employees" value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
      {!role?<p className="text-muted">Select a role first.</p>:!allowed?null:users.isPending||users.error?<Loading error={users.error} retry={()=>void users.refetch()}/>:<><div className="grid max-h-60 overflow-auto">{users.data?.items.map(u=><Checkbox key={u.id} disabled={occupants.length>=100&&!occupants.includes(u.id)} checked={occupants.includes(u.id)} onChange={e=>{setNames(old=>({...old,[u.id]:u.displayName}));update(role,e.target.checked?[...occupants,u.id]:occupants.filter(id=>id!==u.id))}}><span>{u.displayName}</span><span className="ml-2 text-xs text-muted">{u.username} - {u.unitName}</span></Checkbox>)}{!users.data?.items.length&&<p className="text-muted">No matching employees.</p>}</div><div className="flex items-center justify-end gap-2"><Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><span>{page+1} / {Math.max(1,users.data?.totalPages||0)}</span><Button disabled={page+1>=(users.data?.totalPages||0)} onClick={()=>setPage(p=>p+1)}>Next</Button></div></>}
      {!!occupants.length&&<div className="grid gap-1"><strong>Selected</strong>{occupants.map(id=><div key={id} className="flex items-center justify-between gap-2"><span>{names[id]||users.data?.items.find(u=>u.id===id)?.displayName||'Unavailable employee'}</span><Button size="compact" onClick={()=>update(role,occupants.filter(value=>value!==id))}>Remove</Button></div>)}</div>}
      {!allowed&&<p role="alert" className="text-warning">You do not have permission to manage staffing.</p>}
      <p className="text-xs text-muted">The server checks eligibility and coverage when staffing is saved.</p>
    </div>
  </Dialog>
}

function EdgeFields({edge,definition,editable,change}:{edge:Edge;definition:Definition;editable:boolean;change:(d:Definition)=>void}) {
  const source=definition.nodes.find(n=>n.checkpoint.key===edge.source),target=definition.nodes.find(n=>n.checkpoint.key===edge.destination)
  return <div className="grid gap-3"><h2 className="font-semibold">Connection</h2><p>{source?.label} → {target?.label}</p>{source?.checkpoint.actions.map(a=>{const signal=signals[a],checked=edge.signals.includes(signal),primary=definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===signal);return <div key={signal} className="grid gap-2 rounded border border-line p-2"><label className="flex gap-2"><input type="checkbox" disabled={!editable} checked={checked} onChange={e=>{const next=e.target.checked?[...edge.signals,signal]:edge.signals.filter(s=>s!==signal);if(!next.length){if(window.confirm('Removing the last signal deletes this connection. Continue?'))change(removeEdge(definition,edge.key));return}change(changeSignals(definition,edge,next))}}/>{humanize(signal)}</label>{checked&&(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END')&&<label className="flex gap-2 pl-5 text-xs"><input type="checkbox" disabled={!editable} checked={primary} onChange={e=>change(setPrimary(definition,edge,signal,e.target.checked))}/> Continue original Letter</label>}{checked&&!primary&&target?.checkpoint.type==='HUMAN'&&<p className="pl-5 text-xs text-muted">Derived Letter</p>}</div>})}{editable&&<Button variant="danger" onClick={()=>change(removeEdge(definition,edge.key))}>Delete connection</Button>}</div>
}
function VersionOperations({workflowId,server,command}:{workflowId:string;server:VersionDefinition;command:(c:PendingCommand)=>void}) {
  const {system,can}=useAuthority()
  const path='/workflows/'+workflowId+'/versions/'+server.id
  const operations=useData<Impact>(path+'/operations',undefined,!system&&can('workflow.execution_inspect'))
  const versions=useData<Version[]>('/workflows/'+workflowId+'/versions',{page:0,size:100})
  const v=versions.data?.find(x=>x.id===server.id)
  if(server.lifecycle!=='PUBLISHED'||system)return null
  return <div className="grid gap-2">{operations.data&&<p>{operations.data.activeInstances} active instances · {operations.data.pendingDispatches} pending dispatches</p>}{v&&can('workflow.suspend_resume')&&<Button onClick={()=>command({title:v.suspended?'Resume version':'Suspend version',operation:'workflow.suspend_resume',perform:reason=>post(path+'/suspension',{expectedVersion:server.version,enabled:!v.suspended,reason})})}>{v.suspended?'Resume':'Suspend'} version</Button>}{v&&can('workflow.admission_manage')&&<Button onClick={()=>command({title:v.sourceAdmission?'Close source admission':'Open source admission',operation:'workflow.admission_manage',perform:reason=>put(path+'/resubmission-admission',{expectedVersion:server.version,enabled:!v.sourceAdmission,reason})})}>{v.sourceAdmission?'Close':'Open'} source admission</Button>}{can('workflow.retire')&&<Button variant="danger" onClick={()=>command({title:'Retire version',operation:'workflow.retire',perform:reason=>post(path+'/retire',{expectedVersion:server.version,reason})})}>Retire version</Button>}</div>
}
