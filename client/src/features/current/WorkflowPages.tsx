import { App, Checkbox, Segmented, Table } from 'antd'
import { NodeFields } from './WorkflowNodeFields'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useBeforeUnload, useBlocker, useNavigate, useParams } from 'react-router-dom'
import { getApiProblem } from '../../api/client'
import { Plus, Redo2, Undo2, PanelRightClose, PanelRightOpen } from 'lucide-react'
import { Button, ButtonLink, IconButton, Input, PageHeader, Panel, PanelBody, PanelHeader, ChoiceField, State, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, get, humanize, Loading, PagedTable, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import { GraphCanvas } from './GraphCanvas'
import { parseWorkflowRecovery, restoreWorkflowPositions } from './workflowRecovery'
import { definitionsEqual, incomingRevision } from './workflowRevision'
import type { StaffingRecovery, WorkflowRecovery } from './workflowRecovery'
import { autoLayout, changeSignals, connectionError, isActionable, isStaffed, makeNode, newKey, removeEdge, removeNode, setPrimary, signals } from './graphModel'
import type { Positions } from './graphModel'
import type { CheckpointType, Definition, Edge, GraphNode, Metadata, Paged, Preview, Signal, Version, VersionDefinition, Workflow } from './contracts'

type Created={workflowId:string;versionId:string}
type Impact={version:number;activeInstances:number;pendingDispatches:number}
type PendingCommand={title:string;operation?:string;perform:(reason?:string)=>Promise<unknown>;danger?:boolean;description?:string}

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
    {create&&<Dialog open title="New workflow" onClose={()=>{if(!busy)setCreate(false)}} footer={<><Button onClick={()=>setCreate(false)} disabled={busy}>Cancel</Button><Button variant="primary" loading={busy} disabled={!name.trim()} onClick={async()=>{setBusy(true);setError(null);try{const d=await post<Created>('/workflows',{name:name.trim()});await refresh();navigate('/workflows/'+d.workflowId+'/versions/'+d.versionId);setCreate(false)}catch(e){setError(e)}finally{setBusy(false)}}}>Create</Button></>}><div className="grid gap-3"><Input label="Name" value={name} maxLength={250} onChange={e=>setName(e.target.value)}/><ErrorLine error={error}/></div></Dialog>}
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
  const editUrl=(id:string)=>base+'/versions/'+id
  return <Panel><PanelHeader title={w.name} actions={<Button onClick={close}>Close</Button>}/><PanelBody className="grid gap-4">
    <div className="flex flex-wrap gap-2">
      {!system&&can('workflow.edit_draft')&&!w.terminated&&<Button variant="primary" onClick={()=>setCommand({title:'Create draft version',operation:'workflow.edit_draft',description:'The current graph is copied without staffing. Published instances remain on their original version.',perform:async reason=>{const d=await post<Created>(base+'/versions',{sourceVersionId:w.currentVersionId||undefined,reason});navigate(editUrl(d.versionId))}})}>New version</Button>}
      {!system&&can('workflow.admission_manage')&&!w.terminated&&<Button onClick={()=>setCommand({title:w.mode==='OPEN'?'Close admission':'Open admission',operation:'workflow.admission_manage',perform:reason=>put(base+'/admission',{expectedVersion:w.version,enabled:w.mode!=='OPEN',reason})})}>{w.mode==='OPEN'?'Close admission':'Open admission'}</Button>}
      {!system&&can('workflow.suspend_resume')&&!w.terminated&&<Button onClick={()=>setCommand({title:w.suspended?'Resume workflow':'Suspend workflow',operation:'workflow.suspend_resume',perform:reason=>post(base+'/suspension',{expectedVersion:w.version,enabled:!w.suspended,reason})})}>{w.suspended?'Resume':'Suspend'}</Button>}
      {system&&!w.terminated&&<Button variant="danger" onClick={()=>setImpactOpen(true)}>Termination impact</Button>}
    </div>
    {!system&&(versions.isPending||versions.error?<Loading error={versions.error} retry={()=>void versions.refetch()}/>:<><Table<Version> size="small" rowKey="id" pagination={false} dataSource={versions.data||[]} scroll={{x:'max-content'}} locale={{emptyText:'No versions found'}} columns={[
      {title:'Version',key:'number',render:(_,v)=>`v${v.number}${v.id===w.currentVersionId?' · Current':''}`},
      {title:'Lifecycle',key:'lifecycle',render:(_,v)=><Badge value={v.lifecycle}/>},
      {title:'Source admission',key:'admission',render:(_,v)=>v.sourceAdmission?'Open':'Closed'},
      {title:'Execution',key:'execution',render:(_,v)=>v.suspended?'Suspended':'Available'},
      {title:'',key:'action',render:(_,v)=><RecordLink url={editUrl(v.id)}>{v.lifecycle==='DRAFT'?'Design':'Inspect'}</RecordLink>}
    ]}/><div className="flex justify-end gap-2"><Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><Button disabled={(versions.data?.length||0)<20} onClick={()=>setPage(p=>p+1)}>Next</Button></div></>)}
    {system&&impactOpen&&<Panel><PanelHeader title="Termination impact"/><PanelBody className="grid gap-3">{impact.isPending||impact.error?<Loading error={impact.error} retry={()=>void impact.refetch()}/>:impact.data&&<><p>{impact.data.activeInstances} active instances · {impact.data.pendingDispatches} pending dispatches</p><Button variant="danger" onClick={()=>setCommand({title:'Terminate workflow',operation:'system.workflow.terminate',danger:true,description:'Unfinished execution is terminated. Committed history and receipts are retained.',perform:reason=>post(base+'/terminate',{expectedVersion:impact.data!.version,confirm:true,reason})})}>Terminate</Button></>}</PanelBody></Panel>}
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} onClose={()=>setCommand(null)} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </PanelBody></Panel>
}
export function WorkflowEditorPage() {
  const {workflowId='',versionId=''}=useParams()
  const {profile}=useAuthority()
  const path='/workflows/'+workflowId+'/versions/'+versionId
  const data=useQuery({queryKey:['current',profile?.id,path,undefined],queryFn:({signal})=>get<VersionDefinition>(path,undefined,signal),enabled:!!profile,staleTime:0,refetchOnMount:'always'})
  const denied=[401,403,404].includes(getApiProblem(data.error).status||0)
  useEffect(()=>{if(denied)try{
    sessionStorage.removeItem('oas-workflow-recovery:'+profile?.id+':'+workflowId+':'+versionId)
    localStorage.removeItem('oas-workflow-layout:'+profile?.id+':'+workflowId+':'+versionId)
  }catch{/* Storage may be unavailable. */}},[denied,profile?.id,workflowId,versionId])
  if(denied)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(data.isFetching&&!data.isFetchedAfterMount)return <Loading/>
  if(!data.data&&(data.isPending||data.error))return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Version unavailable"/>
  return <Designer key={profile?.id+':'+workflowId+':'+versionId} server={data.data} workflowId={workflowId}/>
}
function Designer({server,workflowId}:{server:VersionDefinition;workflowId:string}) {
  const {system,can,profile}=useAuthority()
  const {modal}=App.useApp()
  const editable=!system&&server.lifecycle==='DRAFT'&&can('workflow.edit_draft')
  const recoveryKey='oas-workflow-recovery:'+profile?.id+':'+workflowId+':'+server.id
  const [recovery,setRecovery]=useState<WorkflowRecovery|null>(()=>{try{return parseWorkflowRecovery(sessionStorage.getItem(recoveryKey))}catch{return null}})
  const [recoveryOpen,setRecoveryOpen]=useState(!!recovery)
  const [baseline,setBaseline]=useState(server)
  const [definition,setDefinition]=useState<Definition>(server.definition)
  const [saveOpen,setSaveOpen]=useState(false),[saving,setSaving]=useState(false),[saveError,setSaveError]=useState<unknown>(null),[conflict,setConflict]=useState<VersionDefinition|null>(null),[uncertain,setUncertain]=useState(false),[leaveAfterSave,setLeaveAfterSave]=useState(false),[reason,setReason]=useState('')
  const policy=useData<Metadata>('/me/runtime-metadata',undefined,saveOpen)
  const refresh=useRefresh()
  const queryClient=useQueryClient()
  const layoutKey='oas-workflow-layout:'+profile?.id+':'+workflowId+':'+server.id
  const [positions,setPositions]=useState<Positions>(()=>{
    const defaults=autoLayout(server.definition)
    try{return restoreWorkflowPositions(localStorage.getItem(layoutKey),defaults)}catch{return defaults}
  })
  useEffect(()=>{
    try{
      const saved=Object.fromEntries(baseline.definition.nodes
        .filter(n=>positions[n.checkpoint.key]).map(n=>[n.checkpoint.key,positions[n.checkpoint.key]]))
      localStorage.setItem(layoutKey,JSON.stringify(saved))
    }catch{/* Storage may be unavailable. */}
  },[layoutKey,baseline.definition,positions])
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
  const [pendingStaffingData,setPendingStaffingData]=useState<StaffingRecovery|null>(null)
  const pendingStaffing=!!pendingStaffingData
  const [chosenNames,setChosenNames]=useState<Record<string,string>>({})
  const knownNames={...chosenNames}
  for(const entry of Object.values(server.staffingLabels||{})){
    if(entry.roleId&&entry.roleName)knownNames[entry.roleId]=entry.roleName
    for(const occupant of entry.occupants||[])if(occupant.displayName)knownNames[occupant.id]=occupant.displayName
  }
  const rememberNames=(names:Record<string,string>)=>setChosenNames(previous=>({...previous,...names}))
  const renaming=useRef(false)
  const saveInFlight=useRef(false)
  const validationEpoch=useRef(0)
  const validationInFlight=useRef(false)
  const base='/workflows/'+workflowId,versionPath=base+'/versions/'+server.id
  const node=definition.nodes.find(n=>n.checkpoint.key===selected)
  const edge=definition.edges.find(e=>e.key===selected)
  const dirty=!definitionsEqual(definition,baseline.definition)
  const remoteAdvanced=server.version>baseline.version
  const editLocked=saving||evaluating||!!command||saveOpen||recoveryOpen
  const canReplaceStaffing=!system&&server.lifecycle==='PUBLISHED'&&can('workflow.staffing_manage')
  const canRecover=editable||canReplaceStaffing
  const recoveryNode=baseline.definition.nodes.find(n=>n.checkpoint.key===recovery?.staffing?.key)
  const recoveryAllowed=!!recovery&&recovery.baseVersion===baseline.version&&!remoteAdvanced&&(editable||(canReplaceStaffing&&!!recovery.staffing&&!!recoveryNode&&isStaffed(recoveryNode.checkpoint.type)&&recoveryNode.requiredRoleId===recovery.staffing.roleId&&definitionsEqual(recovery.definition,baseline.definition)))
  const invalidatePreview=useCallback(()=>{
    validationEpoch.current+=1
    validationInFlight.current=false
    setEvaluating(false);setPreview(null);setError(null)
  },[])
  const adoptServer=useCallback((next:VersionDefinition)=>{
    invalidatePreview()
    setBaseline(next);setDefinition(next.definition);setPast([]);setFuture([])
    setPositions(previous=>{const defaults=autoLayout(next.definition);return Object.fromEntries(next.definition.nodes.map(n=>[n.checkpoint.key,previous[n.checkpoint.key]||defaults[n.checkpoint.key]]))})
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
  useEffect(()=>{
    try{
      if(!canRecover){sessionStorage.removeItem(recoveryKey);return}
      if(recoveryOpen)return
      if(dirty||uncertain||pendingStaffing)sessionStorage.setItem(recoveryKey,JSON.stringify({schema:1,baseVersion:baseline.version,definition,positions,staffing:pendingStaffingData||undefined}))
      else sessionStorage.removeItem(recoveryKey)
    }catch{/* Browser storage may be unavailable. */}
  },[canRecover,recoveryOpen,dirty,uncertain,pendingStaffing,pendingStaffingData,recoveryKey,baseline.version,definition,positions])
  useEffect(()=>{if(!canRecover){setRecovery(null);setRecoveryOpen(false)}},[canRecover])
  const protectLeave=dirty||saving||pendingStaffing||uncertain||(canRecover&&recoveryOpen)||!!command
  const blocker=useBlocker(protectLeave)
  useBeforeUnload(e=>{if(protectLeave){e.preventDefault();e.returnValue=''}})
  useEffect(()=>{
    if(blocker.state==='blocked'&&!protectLeave)blocker.reset()
  },[blocker,protectLeave])
  function clearRecovery(){try{sessionStorage.removeItem(recoveryKey)}catch{/* Storage may be unavailable. */}}
  const mode=policy.data?.operations['workflow.edit_draft']
  const shapeError=definition.nodes.some(n=>!n.label.trim()) ? 'Every checkpoint needs a name.' : definition.edges.some(e=>!e.signals.length) ? 'Every connection needs at least one signal.' : ''
  async function save(){
    if(!editable||saveInFlight.current||saving||uncertain||remoteAdvanced||pendingStaffing||!!command||evaluating||!dirty||shapeError||!mode||mode==='REQUIRED'&&!reason.trim())return
    saveInFlight.current=true
    setSaving(true);setSaveError(null)
    const snapshot=definition
    try {
      const revision=await put<number>(versionPath+'/definition',{expectedVersion:baseline.version,definition:snapshot,reason:mode==='OFF'?undefined:reason.trim()||undefined})
      setBaseline({...baseline,version:revision,definition:snapshot});clearRecovery();setSaveOpen(false);setReason('');invalidatePreview()
      let canLeave=true
      try {const confirmed=await get<VersionDefinition>(versionPath);if(confirmed.version===revision){setBaseline(confirmed);setDefinition(confirmed.definition);queryClient.setQueryData(['current',profile?.id,versionPath,undefined],confirmed)}else if(confirmed.version>revision){canLeave=false;setUncertain(true);setConflict(confirmed);setSaveError(new Error('The draft changed again after this save. Review the latest version.'))}else{setUncertain(true);setSaveError(new Error('Save succeeded, but the refreshed version was older. Refresh before publishing.'))}} catch {setSaveError(new Error('Save succeeded, but refreshing the version failed. Reload before publishing.'));setUncertain(true)}
      void refresh()
      if(leaveAfterSave && blocker.state==='blocked' && canLeave)blocker.proceed()
    } catch(e){
      setSaveError(e)
      const status=getApiProblem(e).status
      if(status===409||!status||status>=500){setUncertain(true);try{const latest=await get<VersionDefinition>(versionPath);if(latest.version>=baseline.version)setConflict(latest)}catch{/* Keep retry blocked until the authoritative version can be read. */}void refresh()}
      else if([401,403,404].includes(status))void refresh()
    } finally {saveInFlight.current=false;setSaving(false);setLeaveAfterSave(false)}
  }
  function modify(next:Definition,coalesce=false){if(!editable||editLocked||saveInFlight.current)return;if(!coalesce)setPast(old=>[...old.slice(-39),definition]);setFuture([]);setDefinition(next);if(selected&&!next.nodes.some(n=>n.checkpoint.key===selected)&&!next.edges.some(e=>e.key===selected))setSelected('');invalidatePreview();setLocalError('')}
  function add(type:CheckpointType,position?:{x:number;y:number}){if(!editable||editLocked||pendingStaffing||saveInFlight.current||definition.nodes.length>=100)return;const n=makeNode(type);const next={...definition,nodes:[...definition.nodes,n]};setPositions(old=>({...old,[n.checkpoint.key]:position||autoLayout(next)[n.checkpoint.key]}));modify(next);setSelected(n.checkpoint.key);setTab('configure')}
  function updateNode(next:GraphNode,coalesce=false,done?:()=>void){if(!editable||editLocked||saveInFlight.current)return;const old=definition.nodes.find(n=>n.checkpoint.key===next.checkpoint.key);if(!old)return;const changed=old.checkpoint.actions.join()!==next.checkpoint.actions.join();const apply=()=>{const edges=changed?definition.edges.map(e=>e.source===next.checkpoint.key?{...e,signals:e.signals.filter(s=>next.checkpoint.actions.some(a=>signals[a]===s))}:e).filter(e=>e.signals.length):definition.edges;modify({...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===next.checkpoint.key?next:n),edges,primaryRoutes:definition.primaryRoutes.filter(p=>edges.some(e=>e.key===p.edgeKey&&e.signals.includes(p.route.signal)))},coalesce);done?.()};if(changed&&definition.edges.some(e=>e.source===next.checkpoint.key&&e.signals.some(s=>!next.checkpoint.actions.some(a=>signals[a]===s))))modal.confirm({title:'Remove action?',content:'This also removes its connection signals and continuing routes.',onOk:apply});else apply()}
  function undo(){if(!editable||editLocked||pendingStaffing||saveInFlight.current)return;const previous=past.at(-1);if(!previous)return;setFuture(f=>[definition,...f]);setPast(p=>p.slice(0,-1));setDefinition(previous);if(!previous.nodes.some(n=>n.checkpoint.key===selected)&&!previous.edges.some(e=>e.key===selected))setSelected('');invalidatePreview()}
  function redo(){if(!editable||editLocked||pendingStaffing||saveInFlight.current)return;const next=future[0];if(!next)return;setPast(p=>[...p,definition]);setFuture(f=>f.slice(1));setDefinition(next);if(!next.nodes.some(n=>n.checkpoint.key===selected)&&!next.edges.some(e=>e.key===selected))setSelected('');invalidatePreview()}
  async function evaluate(){
    if(validationInFlight.current||saving||saveInFlight.current||pendingStaffing||command||remoteAdvanced||uncertain)return
    const epoch=++validationEpoch.current
    validationInFlight.current=true
    const snapshot=definition
    setEvaluating(true);setError(null);setPreview(null);setResultsOpen(true)
    try{const result=await post<Preview>(base+'/validate',snapshot);if(epoch===validationEpoch.current)setPreview(result)}
    catch(e){if(epoch===validationEpoch.current)setError(e)}
    finally{if(epoch===validationEpoch.current){validationInFlight.current=false;setEvaluating(false)}}
  }
  function connect(){if(!editable||editLocked||pendingStaffing||saveInFlight.current||!node||!newDestination||newSignal===' ')return;const message=connectionError(definition,node.checkpoint.key,newDestination);if(message){setLocalError(message);return}const e:Edge={key:newKey('edge'),source:node.checkpoint.key,destination:newDestination,signals:[newSignal]};modify({...definition,edges:[...definition.edges,e]});setSelected(e.key);setNewDestination('');setNewSignal(' ')}
  return <div className="current-designer" data-problems-open={resultsOpen}>
    <PageHeader title={server.workflowName||'Workflow designer'} actions={<><Badge value={server.lifecycle}/><span className="text-xs font-medium">{saving?'Saving...':recoveryOpen?'Recovery available':conflict?'Version conflict':uncertain?'Review server version':saveError?'Save failed':dirty||pendingStaffing?'Unsaved changes':'Saved'}</span><ButtonLink to="/workflows">Workflows</ButtonLink>{!system&&can('workflow.validate')&&<Button loading={evaluating} disabled={pendingStaffing||saving||!!command||remoteAdvanced||uncertain} onClick={()=>void evaluate()}>Validate</Button>}{editable&&<Button variant="primary" disabled={editLocked||uncertain||remoteAdvanced||pendingStaffing||!dirty} onClick={()=>{setSaveError(null);setLeaveAfterSave(false);setSaveOpen(true)}}>Save</Button>}{editable&&can('workflow.publish')&&<Button variant="success" disabled={dirty||pendingStaffing||!Number.isInteger(server.workflowVersion)||editLocked||uncertain||remoteAdvanced} onClick={()=>setCommand({title:'Publish version',operation:'workflow.publish',description:'The server revalidates the saved graph and staffing. Existing instances retain their pinned version.',perform:async reason=>{try{return await post(versionPath+'/publish',{expectedDraftVersion:baseline.version,expectedWorkflowVersion:server.workflowVersion,reason})}catch(e){const problem=getApiProblem(e);if(problem.status===400&&problem.code){const refs=Object.fromEntries(Object.entries(problem).filter(([key])=>['checkpoint','checkpoints','edge','occupantId','signal'].includes(key)));setPreview({valid:false,workload:null,diagnostics:[{code:problem.code,severity:'ERROR',explanation:problem.detail||'Publishing validation failed.',references:refs}]});setResultsOpen(true)}throw e}}})}>Publish</Button>}</>}/>
    <ErrorLine error={saveError}/>{uncertain&&<div role="alert" className="flex flex-wrap items-center gap-2 rounded border border-warning p-2">The server version must be reviewed before another save. {conflict&&conflict.version===baseline.version&&definitionsEqual(conflict.definition,baseline.definition)&&<Button onClick={()=>{setUncertain(false);setConflict(null);setSaveError(null)}}>Keep edits and allow retry</Button>} {conflict&&<Button onClick={()=>{adoptServer(conflict);setConflict(null);setUncertain(false);setSaveError(null);setPendingStaffingData(null);clearRecovery()}}>{definitionsEqual(conflict.definition,definition)&&!pendingStaffing?'Confirm current server version':'Discard local changes and load server version'}</Button>}<Button onClick={async()=>{try{const latest=await get<VersionDefinition>(versionPath);if(latest.version>=baseline.version)setConflict(latest);else setSaveError(new Error('The refreshed version is older than the confirmed revision.'))}catch(e){setSaveError(e)}}}>Refresh server version</Button></div>}
    {(resultsOpen||!!preview||!!error)&&<Panel className="mb-3">
      <PanelHeader title="Problems" actions={<div className="flex items-center gap-2">{preview&&<><span className="text-xs text-danger">{preview.diagnostics.filter(d=>d.severity==='ERROR').length} errors</span><span className="text-xs text-warning">{preview.diagnostics.filter(d=>d.severity==='WARNING').length} warnings</span><Badge value={preview.valid?'VALID':'ERROR'}/></>}<Button variant="ghost" size="compact" onClick={()=>setResultsOpen(v=>!v)} aria-expanded={resultsOpen}>{resultsOpen?'Collapse':'Expand'}</Button></div>}/>
      {resultsOpen&&<PanelBody className="grid max-h-52 gap-2 overflow-auto">
        {evaluating&&<State title="Validating" loading/>}<ErrorLine error={error}/>{!evaluating&&!preview&&!error&&<p className="text-xs text-muted">The definition has changed. Validate again to refresh the problems.</p>}{!!error&&!evaluating&&<Button onClick={()=>void evaluate()}>Retry validation</Button>}
        {preview?.valid&&<p className="text-success text-sm">Workflow is valid. {preview.workload&&<>Maximum {preview.workload.instances} Letter instances · {preview.workload.recipientRecords} recipient records.</>}</p>}
        {preview?.diagnostics.map((d,i)=>{
          const references=Object.values(d.references||{}).flatMap(v=>Array.isArray(v)?v:[v])
          const keys=[...new Set(references.filter((v):v is string=>typeof v==='string'&&(definition.nodes.some(n=>n.checkpoint.key===v)||definition.edges.some(e=>e.key===v))))]
          const occupantId=d.references?.occupantId
          const occupant=typeof occupantId==='string'?knownNames[occupantId]||'Selected occupant':null
          return <div key={i} className="current-diagnostic" data-severity={d.severity}>
            <strong>{humanize(d.severity)} · {humanize(d.code)}</strong>
            {occupant&&<span>Employee: {occupant}</span>}
            {typeof d.references?.signal==='string'&&<span>Action signal: {humanize(d.references.signal)}</span>}
            <span>{d.explanation}</span>
            {!!keys.length&&<div className="flex flex-wrap gap-2">{keys.map(key=><Button key={key} size="compact" variant="ghost" disabled={editLocked||pendingStaffing} onClick={()=>{setSelected(key);setTab('configure');setCollapsed(false);setFocusTarget({key})}}>Locate {definition.nodes.find(n=>n.checkpoint.key===key)?.label||'connection'}</Button>)}</div>}
          </div>
        })}
      </PanelBody>}
    </Panel>}
    <div className="current-designer-body" data-panel-closed={collapsed}>
      <GraphCanvas definition={definition} positions={positions} onPosition={(key,p)=>setPositions(old=>({...old,[key]:p}))} onLayout={()=>setPositions(autoLayout(definition))} selected={selected} onSelect={key=>{if(pendingStaffing||editLocked)return;renaming.current=false;setSelected(key);setTab('configure');setCollapsed(false);setNewDestination('');setNewSignal(' ');setLocalError('')}} editable={editable&&!editLocked&&!pendingStaffing} movable={!editLocked&&!pendingStaffing} preview={preview} onAdd={add} focusTarget={focusTarget}/>
      <aside className="current-designer-panel"><header className="current-designer-panel-header"><div className="flex items-center gap-1"><IconButton label={collapsed?'Open control panel':'Collapse control panel'} disabled={pendingStaffing} onClick={()=>setCollapsed(c=>!c)}>{collapsed?<PanelRightOpen size={17}/>:<PanelRightClose size={17}/>}</IconButton>{!collapsed&&editable&&<><IconButton label="Undo" disabled={!past.length||editLocked||pendingStaffing} onClick={undo}><Undo2 size={16}/></IconButton><IconButton label="Redo" disabled={!future.length||editLocked||pendingStaffing} onClick={redo}><Redo2 size={16}/></IconButton></>}</div></header>
        {!collapsed&&<><div className="p-2"><Segmented block size="small" value={tab} disabled={pendingStaffing||editLocked} options={(['configure','policies','records'] as const).map(value=>({value,label:humanize(value)}))} onChange={value=>setTab(value)}/></div><div className="current-designer-controls">
        {tab==='policies'&&<><ChoiceField label="History policy" hint="Controls which committed revisions authorized participants can read for this Letter. Existing access rules still apply." disabled={!editable||editLocked} value={definition.historyPolicy} onChange={value=>modify({...definition,historyPolicy:value as Definition['historyPolicy']})} options={[{"value":"PARTICIPANT_REVISIONS","label":"Participant revisions"},{"value":"FULL_COMMITTED_HISTORY","label":"Full committed history"}]}/><ChoiceField label="Resubmission policy" hint="Determines whether an eligible resubmission uses the current or source workflow version. The source version must remain operational, valid and open; there is no automatic fallback." value={definition.resubmissionPolicy} disabled={!editable||editLocked} onChange={value=>modify({...definition,resubmissionPolicy:value as Definition['resubmissionPolicy']})} options={[{"value":"CURRENT","label":"Current version"},{"value":"SOURCE","label":"Source version"}]}/></>}
        {tab==='configure'&&node&&<>
          <NodeFields key={selected+':'+(server.lifecycle==='PUBLISHED'?baseline.version:'')}
            node={node} workflowId={workflowId} workflowName={server.workflowName||'Workflow'} versionId={server.id}
            checkpointId={baseline.checkpointIds[node.checkpoint.key]}
            editable={editable} locked={editLocked||(!editable&&(uncertain||remoteAdvanced))}
            assigned={server.staffingLabels?.[node.checkpoint.key]} knownNames={knownNames} rememberNames={rememberNames}
            apply={(next,done)=>updateNode(next,false,done)} rename={value=>{updateNode({...node,label:value},renaming.current);renaming.current=true}} endRename={()=>{renaming.current=false}}
            pendingData={pendingStaffingData?.key===selected?pendingStaffingData:null} setPendingData={setPendingStaffingData}
            navigationBlocked={blocker.state==='blocked'}
            replace={canReplaceStaffing&&isStaffed(node.checkpoint.type)&&!!baseline.checkpointIds[node.checkpoint.key]?users=>{
              if(editLocked||uncertain||remoteAdvanced)return
              setCommand({title:'Replace staffing',operation:'workflow.staffing_manage',perform:async reason=>{
                let result:{version:number}
                try{result=await put<{version:number}>(versionPath+'/checkpoints/'+baseline.checkpointIds[node.checkpoint.key]+'/staffing',{expectedVersion:baseline.version,userIds:users,reason})}
                catch(e){
                  const status=getApiProblem(e).status
                  if(status===409||!status||status>=500){setUncertain(true);try{const latest=await get<VersionDefinition>(versionPath);if(latest.version>=baseline.version)setConflict(latest)}catch{/* Keep pending changes until server can be read. */}}
                  throw e
                }
                const next={...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===node.checkpoint.key?{...n,occupants:users}:n)}
                invalidatePreview();setDefinition(next);setBaseline({...baseline,version:result.version,definition:next});setPendingStaffingData(null)
                try{
                  const confirmed=await get<VersionDefinition>(versionPath)
                  if(confirmed.version===result.version){setDefinition(confirmed.definition);setBaseline(confirmed);queryClient.setQueryData(['current',profile?.id,versionPath,undefined],confirmed)}
                  else{if(confirmed.version>result.version)setConflict(confirmed);setUncertain(true)}
                }catch{setUncertain(true);setSaveError(new Error('Staffing was saved, but the version could not be refreshed.'))}
                return result
              }})
            }:undefined}/>
          <div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Connections</h3>
            {definition.edges.filter(e=>e.source===node.checkpoint.key).length===0?<p className="text-xs text-muted">No outgoing connections</p>:definition.edges.filter(e=>e.source===node.checkpoint.key).map(e=>{
              const destination=definition.nodes.find(n=>n.checkpoint.key===e.destination)
              return <button key={e.key} type="button" disabled={pendingStaffing||editLocked} className="grid gap-1 rounded border border-line p-2 text-left hover:bg-hover" onClick={()=>{setSelected(e.key);setFocusTarget({key:e.key})}}>
                <span className="font-medium">{destination?.label||'Unavailable checkpoint'}</span>
                <span className="text-xs text-muted">{e.signals.map(signal=>{
                  const continuing=definition.primaryRoutes.some(p=>p.edgeKey===e.key&&p.route.signal===signal)
                  return humanize(signal)+(continuing?' · Continuing original':destination?.checkpoint.type==='HUMAN'?' · Derived Letter':'')
                }).join(' / ')}</span>
              </button>
            })}
          </div>
          {editable&&!editLocked&&!pendingStaffing&&isActionable(node.checkpoint.type)&&<div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Add connection</h3>
            <ChoiceField label="Destination" value={newDestination} onChange={setNewDestination} options={[{value:'',label:'Select checkpoint'},...definition.nodes.filter(n=>!connectionError(definition,selected,n.checkpoint.key)).map(n=>({value:n.checkpoint.key,label:n.label}))]}/>
            <ChoiceField label="Signal" value={newSignal} onChange={value=>setNewSignal(value as Signal|' ')} options={[{value:' ',label:'Select signal'},...node.checkpoint.actions.map(a=>({value:signals[a],label:humanize(signals[a])}))]}/>
            {localError&&<p role="alert" className="text-danger">{localError}</p>}
            <Button variant="primary" disabled={!newDestination||newSignal===' '} onClick={connect}>Connect</Button>
          </div>}
          {editable&&!editLocked&&!pendingStaffing&&<Button variant="danger" onClick={()=>modal.confirm({title:'Delete checkpoint and its connected edges?',onOk:()=>{modify(removeNode(definition,selected));setSelected('')}})}>Delete checkpoint</Button>}
        </>}
        {tab==='configure'&&edge&&<EdgeFields edge={edge} definition={definition} editable={editable&&!editLocked} change={modify}/>}
        {tab==='configure'&&!node&&!edge&&<State title="Select a checkpoint or connection"/>}
        {tab==='records'&&<><h2 className="font-semibold">Version</h2><p className="text-muted text-xs break-all">{server.id}</p><Badge value={server.lifecycle}/><p>Revision counter: {server.version}</p><VersionOperations workflowId={workflowId} server={server} command={setCommand} locked={editLocked||pendingStaffing||uncertain||remoteAdvanced}/></>}
        </div></>}
      </aside>
    </div>
    {canRecover&&recoveryOpen&&recovery&&<Dialog open closable={false} title="Recover workflow changes" onClose={()=>{}} footer={<><Button onClick={()=>{setRecoveryOpen(false);setRecovery(null)}}>Discard recovery</Button><Button variant="primary" disabled={!recoveryAllowed} onClick={()=>{if(!recoveryAllowed)return;invalidatePreview();if(editable)setDefinition(recovery.definition);setPositions(recovery.positions);if(recovery.staffing){setSelected(recovery.staffing.key);setTab('configure');setPendingStaffingData(recovery.staffing)}setRecoveryOpen(false);setRecovery(null)}}>Recover changes</Button></>}><p>{recoveryAllowed?'Unsaved work from this session is available.':'This recovery cannot be applied to the current server revision or with the current permissions.'}</p></Dialog>}

    {blocker.state==='blocked'&&!saveOpen&&!saving&&!command&&!recoveryOpen&&protectLeave&&<Dialog open title="Unsaved workflow changes" onClose={()=>blocker.reset()} footer={<><Button onClick={()=>blocker.reset()}>Stay here</Button><Button variant="danger" onClick={()=>{clearRecovery();blocker.proceed()}}>Discard and leave</Button><Button variant="primary" disabled={!editable||!dirty||!!shapeError||uncertain||remoteAdvanced||editLocked||pendingStaffing} onClick={()=>{setLeaveAfterSave(true);setSaveOpen(true)}}>Save and leave</Button></>}><p>Your changes have not been saved.</p>{pendingStaffing&&<p>Apply or cancel staffing changes before saving.</p>}{shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}</Dialog>}
    {saveOpen&&<Dialog open title="Save draft" closable={!saving} onClose={()=>{if(!saving){setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}} footer={<><Button disabled={saving} onClick={()=>{setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}>Cancel</Button><Button variant="primary" loading={saving} disabled={!editable||!dirty||!mode||!!shapeError||uncertain||remoteAdvanced||pendingStaffing||saving||mode==='REQUIRED'&&!reason.trim()} onClick={()=>void save()}>Save</Button></>}><div className="grid gap-3">{!mode&&<Loading error={policy.error} retry={()=>void policy.refetch()}/>} {mode&&mode!=='OFF'&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason (optional)'} value={reason} maxLength={1000} disabled={saving} onChange={e=>setReason(e.target.value)}/>} {shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}<ErrorLine error={saveError}/></div></Dialog>}
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} valid={!uncertain&&!remoteAdvanced} blockAmbiguous onClose={()=>{setCommand(null);if(blocker.state==='blocked')blocker.reset()}} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </div>
}
function EdgeFields({edge,definition,editable,change}:{edge:Edge;definition:Definition;editable:boolean;change:(d:Definition)=>void}) {
  const {modal}=App.useApp()
  const source=definition.nodes.find(n=>n.checkpoint.key===edge.source),target=definition.nodes.find(n=>n.checkpoint.key===edge.destination)
  return <div className="grid gap-3"><h2 className="font-semibold">Connection</h2><p>{source?.label} → {target?.label}</p>{source?.checkpoint.actions.map(a=>{const signal=signals[a],checked=edge.signals.includes(signal),primary=definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===signal);return <div key={signal} className="grid gap-2 rounded border border-line p-2"><Checkbox disabled={!editable} checked={checked} onChange={e=>{const next=e.target.checked?[...edge.signals,signal]:edge.signals.filter(s=>s!==signal);if(!next.length){modal.confirm({title:'Removing the last signal deletes this connection. Continue?',onOk:()=>change(removeEdge(definition,edge.key))});return}change(changeSignals(definition,edge,next))}}>{humanize(signal)}</Checkbox>{checked&&(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END')&&<Checkbox className="pl-5 text-xs" disabled={!editable} checked={primary} onChange={e=>change(setPrimary(definition,edge,signal,e.target.checked))}>Continue original Letter</Checkbox>}{checked&&!primary&&target?.checkpoint.type==='HUMAN'&&<p className="pl-5 text-xs text-muted">Derived Letter</p>}</div>})}{editable&&<Button variant="danger" onClick={()=>change(removeEdge(definition,edge.key))}>Delete connection</Button>}</div>
}
function VersionOperations({workflowId,server,command,locked}:{workflowId:string;server:VersionDefinition;command:(c:PendingCommand)=>void;locked:boolean}) {
  const {system,can}=useAuthority()
  const path='/workflows/'+workflowId+'/versions/'+server.id
  const operations=useData<Impact>(path+'/operations',undefined,!system&&can('workflow.execution_inspect'))
  const versions=useData<Version[]>('/workflows/'+workflowId+'/versions',{page:0,size:100})
  const v=versions.data?.find(x=>x.id===server.id)
  if(server.lifecycle!=='PUBLISHED'||system)return null
  return <div className="grid gap-2">{operations.data&&<p>{operations.data.activeInstances} active instances · {operations.data.pendingDispatches} pending dispatches</p>}{v&&can('workflow.suspend_resume')&&<Button disabled={locked} onClick={()=>command({title:v.suspended?'Resume version':'Suspend version',operation:'workflow.suspend_resume',perform:reason=>post(path+'/suspension',{expectedVersion:server.version,enabled:!v.suspended,reason})})}>{v.suspended?'Resume':'Suspend'} version</Button>}{v&&can('workflow.admission_manage')&&<Button disabled={locked} onClick={()=>command({title:v.sourceAdmission?'Close source admission':'Open source admission',operation:'workflow.admission_manage',perform:reason=>put(path+'/resubmission-admission',{expectedVersion:server.version,enabled:!v.sourceAdmission,reason})})}>{v.sourceAdmission?'Close':'Open'} source admission</Button>}{can('workflow.retire')&&<Button variant="danger" disabled={locked} onClick={()=>command({title:'Retire version',operation:'workflow.retire',perform:reason=>post(path+'/retire',{expectedVersion:server.version,reason})})}>Retire version</Button>}</div>
}
