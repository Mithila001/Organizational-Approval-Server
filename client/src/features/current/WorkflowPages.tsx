import { DataTable } from '../../components/UnifiedDataTable'
import { LocalError } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { TableSkeleton } from '../../components/UnifiedDataTable'
import { App, Checkbox, Modal, Segmented } from 'antd'
import { NodeFields } from './WorkflowNodeFields'
import { recipientSelectorError } from './recipientSelectorModel'
import { useCallback, useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useBeforeUnload, useBlocker, useNavigate, useParams } from 'react-router-dom'
import { getApiProblem } from '../../api/client'
import { Plus, Redo2, Undo2, PanelRightClose, PanelRightOpen, CircleAlert, TriangleAlert } from 'lucide-react'
import { Button, IconButton, Input, PageHeader, Panel, PanelBody, PanelHeader, ChoiceField, State, StatusBadge, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, get, humanize, Loading, PagedTable, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import { GraphCanvas } from './GraphCanvas'
import { parseWorkflowRecovery, restoreWorkflowPositions, restoreWorkflowEdgeLayouts } from './workflowRecovery'
import { definitionsEqual, incomingRevision } from './workflowRevision'
import type { StaffingRecovery, WorkflowRecovery } from './workflowRecovery'
import { diagnosticTarget, autoLayout, availableSignals, changeSignals, connectionError, groupLayout, isActionable, isStaffed, labels, makeNode, MAX_NODES, newKey, nodeHeight, nodeWidth, reconcileEdgeLayouts, reconnectEdge, removeEdge, removeNodes, setPrimary, signals } from './graphModel'
import type { EdgeLayout, EdgeSide, EdgeLayouts, Position, Positions } from './graphModel'
import type { CheckpointType, Definition, Edge, GraphNode, Metadata, Paged, Preview, Signal, Version, VersionDefinition, Workflow } from './contracts'

type CanvasSnapshot={definition:Definition;positions:Positions;edges:EdgeLayouts}
type CanvasDialog=
  |{kind:'signals';snapshot:Definition;source:string;destination:string;chosen:Signal[]}
  |{kind:'confirm';snapshot:Definition;next:Definition;title:string;description:string;selectedKey?:string;danger?:boolean}
type Created={workflowId:string;versionId:string}
type Impact={version:number;activeInstances:number;pendingDispatches:number}
type PendingCommand={title:string;operation?:string;perform:(reason?:string)=>Promise<unknown>;danger?:boolean;description?:string}

export function WorkflowList() {
  const {profile,system,can}=useAuthority()
  const inFlight=useRef(false)
  const list=useList(),navigate=useNavigate(),refresh=useRefresh()
  const data=useData<Paged<Workflow>>('/workflows',{search:list.search||undefined,page:list.page,size:list.size})
  const [create,setCreate]=useState(false),[name,setName]=useState(''),[error,setError]=useState<unknown>(null),[busy,setBusy]=useState(false)
  const [selected,setSelected]=useState<Workflow|null>(null)
  const chosen=data.data?.items.find(w=>w.id===selected?.id)||selected
  const allowCreate=!system&&can('workflow.create')&&profile?.administrativeScope?.workflowMode==='ALL_WORKFLOWS'
  return <>
    <PageHeader title="Workflows" actions={!system&&can('workflow.create')&&(allowCreate?<Button variant="primary" onClick={()=>{setName('');setCreate(true)}}><Plus size={16}/> New workflow</Button>:<span className="grid gap-1"><Button variant="primary" disabled><Plus size={16}/> New workflow</Button><span className="text-xs text-muted">All Workflows administrative scope is required.</span></span>)}/>
    <PagedTable list={list} data={data.data}  columns={[{title:"Name",render:w=><span className="font-semibold">{w.name}</span>},{title:"Admission",render:w=><><Badge value={w.mode}/></>},{title:"Execution",render:w=><><Badge value={w.terminated?'TERMINATED':w.suspended?'SUSPENDED':'ACTIVE'}/></>},{title:"Current version",render:w=><>{w.currentVersionId?'Published':'Not published'}</>},{title:"",render:w=><><Button size="compact" onClick={()=>setSelected(w)}>Manage</Button></>}]} rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()}/>
    {chosen&&<div className="mt-4"><WorkflowVersions key={chosen.id} workflow={chosen} close={()=>setSelected(null)}/></div>}
    {create&&<Dialog open title="New workflow" onClose={()=>{if(!busy)setCreate(false)}} footer={<><Button onClick={()=>setCreate(false)} disabled={busy}>Cancel</Button><Button variant="primary" loading={busy} disabled={!name.trim()} type="submit" form="new-workflow-form">Create</Button></>}><form id="new-workflow-form" className="grid gap-3" onSubmit={async event=>{event.preventDefault();if(inFlight.current||!name.trim())return;inFlight.current=true;setBusy(true);setError(null);try{const d=await post<Created>('/workflows',{name:name.trim()});await refresh();navigate('/workflows/'+d.workflowId+'/versions/'+d.versionId);setCreate(false)}catch(e){setError(e)}finally{inFlight.current=false;setBusy(false)}}}><Input label="Name" value={name} maxLength={250} onChange={e=>setName(e.target.value)}/><ErrorLine error={error}/></form></Dialog>}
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
    {!system&&(versions.error?<Loading error={versions.error} retry={()=>void versions.refetch()}/>:versions.isPending?<TableSkeleton/>:<><DataTable<Version> label="Workflow versions" rowKey="id" rows={versions.data||[]} scroll={{x:versions.data?.length?'max-content':true}} emptyText="No versions found" columns={[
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
  if(!data.data)return <EmptyState size="page" title="Version unavailable"/>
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
  const [edgeLayouts,setEdgeLayouts]=useState<EdgeLayouts>(()=>{
    try{return restoreWorkflowEdgeLayouts(localStorage.getItem(layoutKey),server.definition)}catch{return {}}
  })
  useEffect(()=>{
    try{
      const raw=localStorage.getItem(layoutKey)
      const stored=restoreWorkflowPositions(raw,autoLayout(baseline.definition))
      const saved=Object.fromEntries(baseline.definition.nodes.map(n=>[n.checkpoint.key,positions[n.checkpoint.key]||stored[n.checkpoint.key]]))
      const previousEdges=restoreWorkflowEdgeLayouts(raw,baseline.definition)
      const confirmedEdges=reconcileEdgeLayouts(edgeLayouts,baseline.definition)
      for(const edge of baseline.definition.edges){
        if(!definition.edges.some(e=>e.key===edge.key&&e.source===edge.source&&e.destination===edge.destination)&&previousEdges[edge.key])confirmedEdges[edge.key]=previousEdges[edge.key]
      }
      localStorage.setItem(layoutKey,JSON.stringify({schema:2,positions:saved,edges:confirmedEdges}))
    }catch{/* Storage may be unavailable. */}
  },[layoutKey,baseline.definition,definition.edges,positions,edgeLayouts])
  const [past,setPast]=useState<CanvasSnapshot[]>([]),[future,setFuture]=useState<CanvasSnapshot[]>([])
  const [selection,setSelection]=useState<string[]>([])
  const selected=selection.length===1?selection[0]:''
  const setSelected=(key:string)=>setSelection(key?[key]:[])
  const [canvasDialog,setCanvasDialog]=useState<CanvasDialog|null>(null)
  const nameSequence=useRef<Partial<Record<CheckpointType,number>>>({})
  const [tab,setTab]=useState<'policies'|'configure'|'records'>('policies')
  const [collapsed,setCollapsed]=useState(false)
  const [resultsOpen,setResultsOpen]=useState(false)
  const [focusTarget,setFocusTarget]=useState<{key:string}|null>(null)
  const [preview,setPreview]=useState<Preview|null>(null),[evaluating,setEvaluating]=useState(false),[error,setError]=useState<unknown>(null)
  const [previewDefinition,setPreviewDefinition]=useState<Definition|null>(null)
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
  const baseLocked=saving||evaluating||!!command||saveOpen||recoveryOpen
  const editLocked=baseLocked||!!canvasDialog
  const canEditBase=editable&&!baseLocked&&!uncertain&&!remoteAdvanced
  const canEditCanvas=canEditBase&&!pendingStaffing&&!canvasDialog
  const canMoveCanvas=!editLocked&&!pendingStaffing&&!uncertain&&!remoteAdvanced
  const live=useRef({definition,canEditBase,canMoveCanvas,canvasDialog,pendingStaffing,positions,edgeLayouts})
  live.current={definition,canEditBase,canMoveCanvas,canvasDialog,pendingStaffing,positions,edgeLayouts}
  const canReplaceStaffing=!system&&server.lifecycle==='PUBLISHED'&&can('workflow.staffing_manage')
  const canRecover=editable||canReplaceStaffing
  const recoveryNode=baseline.definition.nodes.find(n=>n.checkpoint.key===recovery?.staffing?.key)
  const recoveryAllowed=!!recovery&&recovery.baseVersion===baseline.version&&!remoteAdvanced&&(editable||(canReplaceStaffing&&!!recovery.staffing&&!!recoveryNode&&isStaffed(recoveryNode.checkpoint.type)&&recoveryNode.requiredRoleId===recovery.staffing.roleId&&definitionsEqual(recovery.definition,baseline.definition)))
  const invalidatePreview=useCallback(()=>{
    validationEpoch.current+=1
    validationInFlight.current=false
    setEvaluating(false);setPreview(null);setPreviewDefinition(null);setError(null);setResultsOpen(false)
  },[])
  const adoptServer=useCallback((next:VersionDefinition)=>{
    invalidatePreview()
    setBaseline(next);setDefinition(next.definition);setPast([]);setFuture([])
    setPositions(previous=>{const defaults=autoLayout(next.definition);return Object.fromEntries(next.definition.nodes.map(n=>[n.checkpoint.key,previous[n.checkpoint.key]||defaults[n.checkpoint.key]]))})
    setEdgeLayouts(previous=>reconcileEdgeLayouts(previous,next.definition))
    setSelection(keys=>keys.filter(key=>next.definition.nodes.some(n=>n.checkpoint.key===key)||next.definition.edges.some(e=>e.key===key)))
    setCanvasDialog(null)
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
      setSaveError((previous:unknown)=>previous||new LocalError('A newer server revision is available. Local changes have been retained.'))
      return
    }
    adoptServer(server)
  },[server,baseline.version,dirty,pendingStaffing,uncertain,saving,command,adoptServer,invalidatePreview])
  useEffect(()=>{
    try{
      if(!canRecover){sessionStorage.removeItem(recoveryKey);return}
      if(recoveryOpen)return
      if(dirty||uncertain||pendingStaffing)sessionStorage.setItem(recoveryKey,JSON.stringify({schema:1,baseVersion:baseline.version,definition,positions,edgeLayouts,staffing:pendingStaffingData||undefined}))
      else sessionStorage.removeItem(recoveryKey)
    }catch{/* Browser storage may be unavailable. */}
  },[canRecover,recoveryOpen,dirty,uncertain,pendingStaffing,pendingStaffingData,recoveryKey,baseline.version,definition,positions,edgeLayouts])
  useEffect(()=>{if(!canRecover){setRecovery(null);setRecoveryOpen(false)}},[canRecover])
  const protectLeave=dirty||saving||pendingStaffing||uncertain||(canRecover&&recoveryOpen)||!!command
  const blocker=useBlocker(protectLeave)
  useBeforeUnload(e=>{if(protectLeave){e.preventDefault();e.returnValue=''}})
  useEffect(()=>{
    if(blocker.state==='blocked'&&!protectLeave)blocker.reset()
  },[blocker,protectLeave])
  useEffect(()=>{
    if(blocker.state==='blocked'&&canvasDialog)setCanvasDialog(null)
  },[blocker.state,canvasDialog])
  function clearRecovery(){try{sessionStorage.removeItem(recoveryKey)}catch{/* Storage may be unavailable. */}}
  const mode=policy.data?.operations['workflow.edit_draft']
  const invalidRecipient=definition.nodes.find(n=>n.checkpoint.type==='WORKFLOW_NOTIFICATION'&&recipientSelectorError(n.recipientSelector))
  const shapeError=definition.nodes.some(n=>!n.label.trim()) ? 'Every checkpoint needs a name.' : definition.edges.some(e=>!e.signals.length) ? 'Every connection needs at least one signal.' : invalidRecipient ? invalidRecipient.label+': '+recipientSelectorError(invalidRecipient.recipientSelector) : ''
  async function save(){
    if(!editable||saveInFlight.current||saving||uncertain||remoteAdvanced||pendingStaffing||!!command||!!canvasDialog||evaluating||!dirty||shapeError||!mode||mode==='REQUIRED'&&!reason.trim())return
    saveInFlight.current=true
    setSaving(true);setSaveError(null)
    const snapshot=definition
    try {
      const revision=await put<number>(versionPath+'/definition',{expectedVersion:baseline.version,definition:snapshot,reason:mode==='OFF'?undefined:reason.trim()||undefined})
      setBaseline({...baseline,version:revision,definition:snapshot});clearRecovery();setSaveOpen(false);setReason('');invalidatePreview()
      let canLeave=true
      try {const confirmed=await get<VersionDefinition>(versionPath);if(confirmed.version===revision){setBaseline(confirmed);setDefinition(confirmed.definition);queryClient.setQueryData(['current',profile?.id,versionPath,undefined],confirmed)}else if(confirmed.version>revision){canLeave=false;setUncertain(true);setConflict(confirmed);setSaveError(new LocalError('The draft changed again after this save. Review the latest version.'))}else{setUncertain(true);setSaveError(new LocalError('Save succeeded, but the refreshed version was older. Refresh before publishing.'))}} catch {setSaveError(new LocalError('Save succeeded, but refreshing the version failed. Reload before publishing.'));setUncertain(true)}
      void refresh()
      if(leaveAfterSave && blocker.state==='blocked' && canLeave)blocker.proceed()
    } catch(e){
      setSaveError(e)
      const status=getApiProblem(e).status
      if(status===409||!status||status>=500){setUncertain(true);try{const latest=await get<VersionDefinition>(versionPath);if(latest.version>=baseline.version)setConflict(latest)}catch{/* Keep retry blocked until the authoritative version can be read. */}void refresh()}
      else if([401,403,404].includes(status))void refresh()
    } finally {saveInFlight.current=false;setSaving(false);setLeaveAfterSave(false)}
  }
  function snapshot():CanvasSnapshot{return {definition,positions,edges:edgeLayouts}}
  function recordHistory(coalesce=false){
    if(!coalesce)setPast(old=>[...old.slice(-39),snapshot()])
    setFuture([])
  }
  function reconcileSelection(next:Definition){
    setSelection(keys=>keys.filter(key=>next.nodes.some(n=>n.checkpoint.key===key)||next.edges.some(e=>e.key===key)))
  }
  function modify(next:Definition,coalesce=false,nextPositions?:Positions,fromDialog=false,staffing=false):boolean{
    const current=live.current
    if(current.definition!==definition||!current.canEditBase||saveInFlight.current||(!fromDialog&&current.canvasDialog)||(!staffing&&current.pendingStaffing))return false
    if(definitionsEqual(next,definition))return true
    recordHistory(coalesce)
    const points=nextPositions||current.positions
    const defaults=autoLayout(next)
    setPositions(Object.fromEntries(next.nodes.map(n=>[n.checkpoint.key,points[n.checkpoint.key]||defaults[n.checkpoint.key]])))
    setEdgeLayouts(reconcileEdgeLayouts(current.edgeLayouts,next))
    setDefinition(next);reconcileSelection(next);invalidatePreview();setLocalError('')
    return true
  }
  function changeLayout(nextPositions:Positions,nextEdges:EdgeLayouts){
    if(!canMoveCanvas||saveInFlight.current)return
    if(JSON.stringify(nextPositions)===JSON.stringify(positions)&&JSON.stringify(nextEdges)===JSON.stringify(edgeLayouts))return
    renaming.current=false;recordHistory();setPositions(nextPositions);setEdgeLayouts(reconcileEdgeLayouts(nextEdges,definition))
  }
  function arrange(){
    if(!canMoveCanvas)return
    const apply=()=>{
      const current=live.current
      if(!current.canMoveCanvas||current.definition!==definition||current.positions!==positions||current.edgeLayouts!==edgeLayouts)return
      changeLayout(autoLayout(definition),{})
    }
    if(Object.keys(edgeLayouts).length)modal.confirm({title:'Auto layout?',content:'This resets custom connection routes and labels. You can undo the layout.',onOk:apply})
    else apply()
  }
  function selectCanvas(keys:string[]){
    if(!canMoveCanvas)return
    const valid=keys.filter(key=>definition.nodes.some(n=>n.checkpoint.key===key)||definition.edges.some(e=>e.key===key))
    renaming.current=false;setSelection(valid);setTab('configure')
    setNewDestination('');setNewSignal(' ');setLocalError('')
  }
  function add(type:CheckpointType,position?:Position){
    if(!canEditCanvas||saveInFlight.current||definition.nodes.length>=MAX_NODES)return
    const n=makeNode(type,definition.nodes,nameSequence.current[type]||1)
    nameSequence.current[type]=Number(n.label.slice(labels[type].length+1))+1
    const next={...definition,nodes:[...definition.nodes,n]}
    let point=position
    if(!point){
      const occupied=Object.values(positions)
      for(let row=0;row<MAX_NODES&&!point;row++)for(let col=0;col<4&&!point;col++){
        const candidate={x:32+col*288,y:32+row*128}
        if(!occupied.some(o=>Math.abs(o.x-candidate.x)<nodeWidth+16&&Math.abs(o.y-candidate.y)<nodeHeight+16))point=candidate
      }
    }
    if(modify(next,false,{...positions,[n.checkpoint.key]:point||autoLayout(next)[n.checkpoint.key]})){
      setSelected(n.checkpoint.key);setTab('configure')
    }
  }
  function updateNode(next:GraphNode,coalesce=false,done?:()=>void){
    if(!canEditBase||canvasDialog||saveInFlight.current)return
    const old=definition.nodes.find(n=>n.checkpoint.key===next.checkpoint.key);if(!old)return
    const changed=old.checkpoint.actions.join()!==next.checkpoint.actions.join()
    const apply=()=>{
      if(live.current.definition!==definition||!live.current.canEditBase||live.current.canvasDialog){setLocalError('The draft changed. Review the checkpoint and try again.');return}
      const edges=changed?definition.edges.map(e=>e.source===next.checkpoint.key?{...e,signals:e.signals.filter(s=>next.checkpoint.actions.some(a=>signals[a]===s))}:e).filter(e=>e.signals.length):definition.edges
      if(modify({...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===next.checkpoint.key?next:n),edges,primaryRoutes:definition.primaryRoutes.filter(p=>edges.some(e=>e.key===p.edgeKey&&e.signals.includes(p.route.signal)))},coalesce,undefined,false,true))done?.()
    }
    if(changed&&definition.edges.some(e=>e.source===next.checkpoint.key&&e.signals.some(s=>!next.checkpoint.actions.some(a=>signals[a]===s))))modal.confirm({title:'Remove action?',content:'This also removes its connection signals and continuing routes.',onOk:apply})
    else apply()
  }
  function canRestore(state:CanvasSnapshot|undefined){
    return !!state&&canMoveCanvas&&!saveInFlight.current&&(editable||definitionsEqual(state.definition,definition))
  }
  function restoreHistory(state:CanvasSnapshot){
    const structural=!definitionsEqual(state.definition,definition)
    if(structural){setDefinition(state.definition);reconcileSelection(state.definition);invalidatePreview()}
    setPositions(state.positions);setEdgeLayouts(reconcileEdgeLayouts(state.edges,structural?state.definition:definition))
    renaming.current=false;setLocalError('')
  }
  function undo(){
    const previous=past.at(-1);if(!previous||!canRestore(previous))return
    setFuture(f=>[snapshot(),...f]);setPast(p=>p.slice(0,-1));restoreHistory(previous)
  }
  function redo(){
    const next=future[0];if(!next||!canRestore(next))return
    setPast(p=>[...p.slice(-39),snapshot()]);setFuture(f=>f.slice(1));restoreHistory(next)
  }
  function createConnection(source:string,destination:string,chosen:Signal[],fromDialog=false){
    if(!canEditBase||pendingStaffing||(!fromDialog&&canvasDialog)||saveInFlight.current)return
    const problem=connectionError(definition,source,destination,chosen)
    if(problem){setLocalError(problem);return}
    const edge:Edge={key:newKey('edge'),source,destination,signals:chosen}
    if(modify({...definition,edges:[...definition.edges,edge]},false,undefined,fromDialog)){
      setSelected(edge.key);setTab('configure');setNewDestination('');setNewSignal(' ')
    }
  }
  function requestConnection(source:string,destination:string){
    if(!canEditCanvas||saveInFlight.current)return
    const problem=connectionError(definition,source,destination)
    if(problem){setLocalError(problem);return}
    const choices=availableSignals(definition,source)
    if(choices.length===1)createConnection(source,destination,choices)
    else {setLocalError('');setCanvasDialog({kind:'signals',snapshot:definition,source,destination,chosen:[]})}
  }
  function requestChange(next:Definition,title?:string,description='',danger=false,selectedKey?:string){
    if(!canEditCanvas||saveInFlight.current)return
    if(title)setCanvasDialog({kind:'confirm',snapshot:definition,next,title,description,danger,selectedKey})
    else if(modify(next)&&selectedKey)setSelected(selectedKey)
  }
  function requestReconnect(key:string,source:string,destination:string){
    if(!canEditCanvas||saveInFlight.current)return
    const current=definition.edges.find(e=>e.key===key);if(!current||current.source===source&&current.destination===destination)return
    const problem=connectionError(definition,source,destination,current.signals,current.key)
    if(problem){setLocalError(problem);return}
    const next=reconnectEdge(definition,current,source,destination)
    const removesPrimary=next.primaryRoutes.length<definition.primaryRoutes.length
    requestChange(next,removesPrimary?'Reconnect and remove continuing routes?':undefined,removesPrimary?'The original continuing-route assignments no longer apply. Configure the new route explicitly.':'',false,key)
  }
  function requestDelete(keys=selection){
    if(!canEditCanvas||saveInFlight.current||!keys.length)return
    const nodes=keys.filter(key=>definition.nodes.some(n=>n.checkpoint.key===key))
    const edges=keys.filter(key=>definition.edges.some(e=>e.key===key))
    let next=removeNodes(definition,nodes)
    for(const key of edges)next=removeEdge(next,key)
    const count=definition.edges.length-next.edges.length
    if(!nodes.length&&!count)return
    requestChange(next,nodes.length?'Delete '+nodes.length+' checkpoint'+(nodes.length===1?'':'s')+'?':'Delete connection?',count?'This removes '+count+' connection'+(count===1?'':'s')+' and any associated continuing routes.':'The selected checkpoints will be removed.',true)
  }
  function applyCanvasDialog(){
    const dialog=canvasDialog
    if(!dialog)return
    if(dialog.snapshot!==definition||!canEditBase||pendingStaffing||saveInFlight.current){setCanvasDialog(null);setLocalError('The workflow changed or is locked. Try the action again.');return}
    if(dialog.kind==='signals'){
      const problem=connectionError(definition,dialog.source,dialog.destination,dialog.chosen)
      if(problem){setLocalError(problem);return}
      createConnection(dialog.source,dialog.destination,dialog.chosen,true)
    }else if(modify(dialog.next,false,undefined,true)&&dialog.selectedKey)setSelected(dialog.selectedKey)
    setCanvasDialog(null)
  }
  async function evaluate(){
    if(validationInFlight.current||saving||saveInFlight.current||pendingStaffing||command||canvasDialog||remoteAdvanced||uncertain)return
    const epoch=++validationEpoch.current
    validationInFlight.current=true
    const snapshot=definition
    setEvaluating(true);setError(null);setPreview(null);setResultsOpen(false)
    try{const result=await post<Preview>(base+'/validate',snapshot);if(epoch===validationEpoch.current){setPreview(result);setPreviewDefinition(snapshot)}}
    catch(e){if(epoch===validationEpoch.current)setError(e)}
    finally{if(epoch===validationEpoch.current){validationInFlight.current=false;setEvaluating(false)}}
  }
  function connect(){if(canEditCanvas&&node&&newDestination&&newSignal!==' ')createConnection(node.checkpoint.key,newDestination,[newSignal])}
  const dialogError=canvasDialog?.kind==='signals'?connectionError(definition,canvasDialog.source,canvasDialog.destination,canvasDialog.chosen):''

  return <div className="current-designer">
    <PageHeader breadcrumbs={[{label:"Workflows",to:"/workflows"},{label:"Designer"}]} title={server.workflowName||'Workflow designer'} actions={<div className="designer-header-actions">
      <Badge value={server.lifecycle}/>
      {(recoveryOpen||conflict||uncertain||saveError||pendingStaffing)&&<span className="text-xs text-muted" role="status">{recoveryOpen?'Recovery available':conflict?'Version conflict':uncertain?'Review server version':saveError?'Save failed':'Unsaved changes'}</span>}
      <div className="designer-header-commands">
        {!system&&can('workflow.validate')&&<><span className="text-xs text-muted" role="status">{evaluating?'Validating':error?'Validation failed':''}</span><Button variant={preview?.valid?'success':'secondary'} loading={evaluating} disabled={pendingStaffing||saving||!!command||!!canvasDialog||remoteAdvanced||uncertain} onClick={()=>void evaluate()}>Validate</Button></>}
        {editable&&<Button variant="primary" className={!dirty&&!pendingStaffing&&!saveError&&!uncertain&&!conflict?'designer-saved':''} loading={saving} disabled={editLocked||uncertain||remoteAdvanced||pendingStaffing||!dirty} onClick={()=>{setSaveError(null);setLeaveAfterSave(false);setSaveOpen(true)}}>{!dirty&&!pendingStaffing&&!saveError&&!uncertain&&!conflict?'Saved':'Save'}</Button>}
        {editable&&can('workflow.publish')&&<span title={!preview?.valid?(can('workflow.validate')?'Validate to publish':'Validation permission required to publish'):undefined}><Button variant="success" disabled={!preview?.valid||dirty||pendingStaffing||!Number.isInteger(server.workflowVersion)||editLocked||uncertain||remoteAdvanced} onClick={()=>setCommand({title:'Publish version',operation:'workflow.publish',description:'The server revalidates the saved graph and staffing. Existing instances retain their pinned version.',perform:async reason=>{try{return await post(versionPath+'/publish',{expectedDraftVersion:baseline.version,expectedWorkflowVersion:server.workflowVersion,reason})}catch(e){const problem=getApiProblem(e);if(problem.status===400&&Array.isArray(problem.diagnostics)){setPreview({valid:false,workload:null,diagnostics:problem.diagnostics});setPreviewDefinition(baseline.definition);setResultsOpen(false)}throw e}}})}>Publish</Button></span>}
      </div>
    </div>}/>
    {localError&&<div role="alert" className="text-xs text-danger mb-2">{localError}</div>}
    <ErrorLine error={saveError}/>{uncertain&&<div role="alert" className="flex flex-wrap items-center gap-2 rounded border border-warning p-2">The server version must be reviewed before another save. {conflict&&conflict.version===baseline.version&&definitionsEqual(conflict.definition,baseline.definition)&&<Button onClick={()=>{setUncertain(false);setConflict(null);setSaveError(null)}}>Keep edits and allow retry</Button>} {conflict&&<Button onClick={()=>{adoptServer(conflict);setConflict(null);setUncertain(false);setSaveError(null);setPendingStaffingData(null);clearRecovery()}}>{definitionsEqual(conflict.definition,definition)&&!pendingStaffing?'Confirm current server version':'Discard local changes and load server version'}</Button>}<Button onClick={async()=>{try{const latest=await get<VersionDefinition>(versionPath);if(latest.version>=baseline.version)setConflict(latest);else setSaveError(new LocalError('The refreshed version is older than the confirmed revision.'))}catch(e){setSaveError(e)}}}>Refresh server version</Button></div>}
    {(!!preview?.diagnostics.length||!!error)&&<Panel className="designer-problems mb-3">
      <PanelHeader title="Problems" actions={<div className="designer-problem-actions">{preview&&<>{(['ERROR','WARNING'] as const).map(severity=>{const count=preview.diagnostics.filter(d=>d.severity===severity).length;return <StatusBadge key={severity} tone={count?(severity==='ERROR'?'danger':'warning'):'neutral'}><span className="designer-problem-count">{severity==='ERROR'?<CircleAlert size={15}/>:<TriangleAlert size={15}/>}<strong>{count}</strong> {severity==='ERROR'?(count===1?'error':'errors'):(count===1?'warning':'warnings')}</span></StatusBadge>})}</>}<Button size="compact" onClick={()=>setResultsOpen(true)}>View details</Button></div>}/>
    </Panel>}
    <Modal open={resultsOpen} title="Problems" onCancel={()=>setResultsOpen(false)} footer={null} width="80vw" centered styles={{body:{height:'calc(80vh - 100px)',overflowY:'auto'}}} destroyOnHidden>
      <div className="grid gap-2">
        {evaluating&&<State title="Validating" loading/>}<ErrorLine error={error}/>{!evaluating&&!preview&&!error&&<p className="text-xs text-muted">The definition has changed. Validate again to refresh the problems.</p>}{!!error&&!evaluating&&<Button onClick={()=>void evaluate()}>Retry validation</Button>}
        {preview?.valid&&<p className="text-success text-sm">Workflow is valid.</p>}
        {preview?.workload&&<p className="text-sm">Design estimate: maximum {preview.workload.instances} Letter instances · {preview.workload.recipientRecords} recipient records.</p>}
        {preview?.diagnostics.map((d,i)=>{
          const evaluated=previewDefinition||definition
          const keys=[...new Set((d.targets||[]).map(target=>diagnosticTarget(evaluated,target)?.key).filter((key):key is string=>!!key))]
          const occupantId=d.targets?.find(target=>target.occupantId)?.occupantId
          const signal=d.targets?.find(target=>target.signal)?.signal
          const occupant=typeof occupantId==='string'?knownNames[occupantId]||'Selected occupant':null
          return <div key={i} className="current-diagnostic" data-severity={d.severity}>
            <strong>{humanize(d.severity)} · {d.title}</strong><span>{d.explanation}</span>
            {occupant&&<span>Employee: {occupant}</span>}
            {signal&&<span>Action signal: {humanize(signal)}</span>}
            <details><summary className="text-xs text-muted">Diagnostic details</summary><span className="text-xs text-muted">{d.code}</span></details>
            {!!keys.length&&<div className="flex flex-wrap gap-2">{keys.map(key=><Button key={key} size="compact" variant="ghost" disabled={editLocked||pendingStaffing||!definition.nodes.some(n=>n.checkpoint.key===key)||!evaluated.nodes.some(n=>n.checkpoint.key===key)} onClick={()=>{setSelected(key);setCollapsed(false);setTab('configure');setFocusTarget({key});setResultsOpen(false)}}>Locate {evaluated.nodes.find(n=>n.checkpoint.key===key)?.label||'connection'}</Button>)}</div>}
          </div>
        })}
      </div>
    </Modal>
    <div className="current-designer-body" data-panel-closed={collapsed}>
      <GraphCanvas definition={definition} positions={positions} edgeLayouts={edgeLayouts} selection={selection} onSelect={selectCanvas}
        onLayoutChange={changeLayout} onLayout={arrange} editable={canEditCanvas} movable={canMoveCanvas}
        preview={preview} onAdd={add} focusTarget={focusTarget} onConnect={requestConnection} onReconnect={requestReconnect}
        onDelete={()=>requestDelete()} onUndo={undo} onRedo={redo}/>
      <aside className="current-designer-panel"><header className="current-designer-panel-header"><div className="flex items-center gap-1"><IconButton label={collapsed?'Open control panel':'Collapse control panel'} disabled={pendingStaffing} onClick={()=>setCollapsed(c=>!c)}>{collapsed?<PanelRightOpen size={17}/>:<PanelRightClose size={17}/>}</IconButton>{!collapsed&&<><IconButton label="Undo" disabled={!canRestore(past.at(-1))} onClick={undo}><Undo2 size={16}/></IconButton><IconButton label="Redo" disabled={!canRestore(future[0])} onClick={redo}><Redo2 size={16}/></IconButton></>}</div></header>
        {!collapsed&&<><div className="p-2"><Segmented block size="small" value={tab} disabled={pendingStaffing||editLocked} options={(['configure','policies','records'] as const).map(value=>({value,label:humanize(value)}))} onChange={value=>setTab(value)}/></div><div className="current-designer-controls">
        {tab==='policies'&&<><ChoiceField label="History policy" hint="Controls which committed revisions authorized participants can read for this Letter. Existing access rules still apply." disabled={!editable||editLocked} value={definition.historyPolicy} onChange={value=>modify({...definition,historyPolicy:value as Definition['historyPolicy']})} options={[{"value":"PARTICIPANT_REVISIONS","label":"Participant revisions"},{"value":"FULL_COMMITTED_HISTORY","label":"Full committed history"}]}/><ChoiceField label="Resubmission policy" hint="Determines whether an eligible resubmission uses the current or source workflow version. The source version must remain operational, valid and open; there is no automatic fallback." value={definition.resubmissionPolicy} disabled={!editable||editLocked} onChange={value=>modify({...definition,resubmissionPolicy:value as Definition['resubmissionPolicy']})} options={[{"value":"CURRENT","label":"Current version"},{"value":"SOURCE","label":"Source version"}]}/></>}
        {tab==='configure'&&node&&<>
          <NodeFields key={selected+':'+(server.lifecycle==='PUBLISHED'?baseline.version:'')}
            node={node} workflowId={workflowId} versionId={server.id}
            checkpointId={baseline.checkpointIds[node.checkpoint.key]}
            editable={editable} locked={editLocked||uncertain||remoteAdvanced}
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
                invalidatePreview();setDefinition(next);setBaseline({...baseline,version:result.version,definition:next});setPendingStaffingData(null);setPast([]);setFuture([])
                try{
                  const confirmed=await get<VersionDefinition>(versionPath)
                  if(confirmed.version===result.version){setDefinition(confirmed.definition);setBaseline(confirmed);queryClient.setQueryData(['current',profile?.id,versionPath,undefined],confirmed)}
                  else{if(confirmed.version>result.version)setConflict(confirmed);setUncertain(true)}
                }catch{setUncertain(true);setSaveError(new LocalError('Staffing was saved, but the version could not be refreshed.'))}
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
          {canEditCanvas&&isActionable(node.checkpoint.type)&&<div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Add connection</h3>
            <ChoiceField label="Destination" value={newDestination} onChange={setNewDestination} options={[{value:'',label:'Select checkpoint'},...definition.nodes.filter(n=>!connectionError(definition,selected,n.checkpoint.key)).map(n=>({value:n.checkpoint.key,label:n.label}))]}/>
            <ChoiceField label="Signal" value={newSignal} onChange={value=>setNewSignal(value as Signal|' ')} options={[{value:' ',label:'Select signal'},...node.checkpoint.actions.map(a=>({value:signals[a],label:humanize(signals[a])}))]}/>
            <Button variant="primary" disabled={!newDestination||newSignal===' '} onClick={connect}>Connect</Button>
          </div>}
          {canEditCanvas&&<Button variant="danger" onClick={()=>requestDelete([selected])}>Delete checkpoint</Button>}
        </>}
        {tab==='configure'&&edge&&<EdgeFields edge={edge} definition={definition} editable={canEditCanvas} change={requestChange} onError={setLocalError}
          onDelete={()=>requestDelete([edge.key])} onReconnect={(source,destination)=>requestReconnect(edge.key,source,destination)}
          movable={canMoveCanvas} layout={edgeLayouts[edge.key]} setSide={(endpoint,side)=>{const layout={...edgeLayouts[edge.key],source:edge.source,destination:edge.destination,[endpoint]:side||undefined};delete layout.segment;delete layout.axis;delete layout.delta;changeLayout(positions,{...edgeLayouts,[edge.key]:layout})}} resetLayout={()=>{const next={...edgeLayouts};delete next[edge.key];changeLayout(positions,next)}}/>}
        {tab==='configure'&&selection.length>1&&<div className="grid gap-3">
          <h2 className="font-semibold">{selection.length} checkpoints selected</h2>
          <div className="grid grid-cols-2 gap-2">{([['left','Align left'],['right','Align right'],['top','Align top'],['bottom','Align bottom'],['centerX','Center X'],['centerY','Center Y'],['distributeX','Distribute X'],['distributeY','Distribute Y']] as const).map(([operation,label])=><Button key={operation} size="compact" disabled={!canMoveCanvas||operation.startsWith('distribute')&&selection.length<3} onClick={()=>changeLayout(groupLayout(positions,selection,operation),edgeLayouts)}>{label}</Button>)}</div>
          {canEditCanvas&&<Button variant="danger" onClick={()=>requestDelete()}>Delete selected</Button>}
        </div>}
        {tab==='configure'&&!node&&!edge&&selection.length<=1&&<EmptyState size="compact" title="Select a checkpoint or connection"/>}
        {tab==='records'&&<><h2 className="font-semibold">Version</h2><p className="text-muted text-xs break-all">{server.id}</p><Badge value={server.lifecycle}/><p>Revision counter: {server.version}</p><VersionOperations workflowId={workflowId} server={server} command={setCommand} locked={editLocked||pendingStaffing||uncertain||remoteAdvanced}/></>}
        </div></>}
      </aside>
    </div>
    {canvasDialog&&<Dialog open title={canvasDialog.kind==='signals'?'Connection signals':canvasDialog.title} onClose={()=>setCanvasDialog(null)} footer={<><Button onClick={()=>setCanvasDialog(null)}>Cancel</Button><Button variant={canvasDialog.kind==='confirm'&&canvasDialog.danger?'danger':'primary'} disabled={!canEditBase||pendingStaffing||canvasDialog.snapshot!==definition||!!dialogError} onClick={applyCanvasDialog}>{canvasDialog.kind==='signals'?'Connect':'Confirm'}</Button></>}>
      {canvasDialog.kind==='signals'?<div className="grid gap-3"><p>{definition.nodes.find(n=>n.checkpoint.key===canvasDialog.source)?.label} → {definition.nodes.find(n=>n.checkpoint.key===canvasDialog.destination)?.label}</p>
        {availableSignals(definition,canvasDialog.source).map(signal=><Checkbox key={signal} checked={canvasDialog.chosen.includes(signal)} onChange={e=>setCanvasDialog(previous=>previous?.kind==='signals'?{...previous,chosen:e.target.checked?[...previous.chosen,signal]:previous.chosen.filter(s=>s!==signal)}:previous)}>{humanize(signal)}</Checkbox>)}
        {!!canvasDialog.chosen.length&&dialogError&&<p role="alert" className="text-danger text-xs">{dialogError}</p>}
      </div>:<p>{canvasDialog.description}</p>}
    </Dialog>}
    {canRecover&&recoveryOpen&&recovery&&<Dialog open closable={false} title="Recover workflow changes" onClose={()=>{}} footer={<><Button onClick={()=>{setRecoveryOpen(false);setRecovery(null)}}>Discard recovery</Button><Button variant="primary" disabled={!recoveryAllowed} onClick={()=>{if(!recoveryAllowed)return;invalidatePreview();if(editable)setDefinition(recovery.definition);setPositions(recovery.positions);setEdgeLayouts(reconcileEdgeLayouts(recovery.edgeLayouts||edgeLayouts,recovery.definition));if(recovery.staffing){setSelected(recovery.staffing.key);setTab('configure');setPendingStaffingData(recovery.staffing)}setRecoveryOpen(false);setRecovery(null)}}>Recover changes</Button></>}><p>{recoveryAllowed?'Unsaved work from this session is available.':'This recovery cannot be applied to the current server revision or with the current permissions.'}</p></Dialog>}

    {blocker.state==='blocked'&&!canvasDialog&&!saveOpen&&!saving&&!command&&!recoveryOpen&&protectLeave&&<Dialog open title="Unsaved workflow changes" onClose={()=>blocker.reset()} footer={<><Button onClick={()=>blocker.reset()}>Stay here</Button><Button variant="danger" onClick={()=>{clearRecovery();blocker.proceed()}}>Discard and leave</Button><Button variant="primary" disabled={!editable||!dirty||!!shapeError||uncertain||remoteAdvanced||editLocked||pendingStaffing} onClick={()=>{setLeaveAfterSave(true);setSaveOpen(true)}}>Save and leave</Button></>}><p>Your changes have not been saved.</p>{pendingStaffing&&<p>Apply or cancel staffing changes before saving.</p>}{shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}</Dialog>}
    {saveOpen&&<Dialog open title="Save draft" closable={!saving} onClose={()=>{if(!saving){setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}} footer={<><Button disabled={saving} onClick={()=>{setSaveOpen(false);setLeaveAfterSave(false);setReason('');if(blocker.state==='blocked')blocker.reset()}}>Cancel</Button><Button variant="primary" loading={saving} disabled={!editable||!dirty||!mode||!!shapeError||uncertain||remoteAdvanced||pendingStaffing||saving||mode==='REQUIRED'&&!reason.trim()} onClick={()=>void save()}>Save</Button></>}><div className="grid gap-3">{!mode&&<Loading error={policy.error} retry={()=>void policy.refetch()}/>} {mode&&mode!=='OFF'&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason (optional)'} value={reason} maxLength={1000} disabled={saving} onChange={e=>setReason(e.target.value)}/>} {shapeError&&<p role="alert" className="text-danger">{shapeError}</p>}<ErrorLine error={saveError}/></div></Dialog>}
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} valid={!uncertain&&!remoteAdvanced} blockAmbiguous onClose={()=>{setCommand(null);if(blocker.state==='blocked')blocker.reset()}} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </div>
}
function EdgeFields({edge,definition,editable,change,onError,onDelete,onReconnect,movable,layout,setSide,resetLayout}:{edge:Edge;definition:Definition;editable:boolean;change:(d:Definition,title?:string,description?:string)=>void;onError:(message:string)=>void;onDelete:()=>void;onReconnect:(source:string,destination:string)=>void;movable:boolean;layout?:EdgeLayout;setSide:(endpoint:'sourceSide'|'destinationSide',side:EdgeSide|'')=>void;resetLayout:()=>void}) {
  const source=definition.nodes.find(n=>n.checkpoint.key===edge.source),target=definition.nodes.find(n=>n.checkpoint.key===edge.destination)
  const sourceOptions=definition.nodes.filter(n=>n.checkpoint.key===edge.source||!connectionError(definition,n.checkpoint.key,edge.destination,edge.signals,edge.key)).map(n=>({value:n.checkpoint.key,label:n.label}))
  const targetOptions=definition.nodes.filter(n=>n.checkpoint.key===edge.destination||!connectionError(definition,edge.source,n.checkpoint.key,edge.signals,edge.key)).map(n=>({value:n.checkpoint.key,label:n.label}))
  return <div className="grid gap-3">
    <h2 className="font-semibold">Connection</h2>
    <ChoiceField label="Exit side" disabled={!movable} value={layout?.sourceSide||''} onChange={value=>setSide('sourceSide',value as EdgeSide|'')} options={['','top','right','bottom','left'].map(value=>({value,label:value?humanize(value):'Auto'}))}/>
    <ChoiceField label="Entry side" disabled={!movable} value={layout?.destinationSide||''} onChange={value=>setSide('destinationSide',value as EdgeSide|'')} options={['','top','right','bottom','left'].map(value=>({value,label:value?humanize(value):'Auto'}))}/>
    {editable?<><ChoiceField label="Source" value={edge.source} options={sourceOptions} popupMatchSelectWidth={false} onChange={value=>onReconnect(value,edge.destination)}/><ChoiceField label="Destination" value={edge.destination} options={targetOptions} popupMatchSelectWidth={false} onChange={value=>onReconnect(edge.source,value)}/></>:<p>{source?.label} → {target?.label}</p>}
    {source?.checkpoint.actions.map(a=>{
      const signal=signals[a],checked=edge.signals.includes(signal),primary=definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===signal)
      return <div key={signal} className="grid gap-2 rounded border border-line p-2"><Checkbox disabled={!editable} checked={checked} onChange={e=>{
        const next=e.target.checked?[...edge.signals,signal]:edge.signals.filter(s=>s!==signal)
        if(!next.length){onDelete();return}
        const problem=connectionError(definition,edge.source,edge.destination,next,edge.key)
        if(problem){onError(problem);return}
        change(changeSignals(definition,edge,next))
      }}>{humanize(signal)}</Checkbox>
      {checked&&(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END')&&<Checkbox className="pl-5 text-xs" disabled={!editable} checked={primary} onChange={e=>{
        const replace=e.target.checked&&definition.primaryRoutes.some(p=>p.route.checkpoint===edge.source&&p.route.signal===signal&&p.edgeKey!==edge.key)
        change(setPrimary(definition,edge,signal,e.target.checked),replace?'Replace continuing route?':undefined,replace?'This action will continue the original Letter through the selected connection instead.':'')
      }}>Continue original Letter</Checkbox>}
      {checked&&!primary&&target?.checkpoint.type==='HUMAN'&&<p className="pl-5 text-xs text-muted">Derived Letter</p>}
      {checked&&!primary&&target?.checkpoint.type==='END'&&<p className="pl-5 text-xs text-warning">End requires a continuing route</p>}
      </div>
    })}
    <Button size="compact" disabled={!movable||!layout} onClick={resetLayout}>Reset routing and label</Button>
    {editable&&<Button variant="danger" onClick={onDelete}>Delete connection</Button>}
  </div>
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
