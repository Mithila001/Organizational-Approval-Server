import { SearchableSelect } from '../../components/SearchableSelect'
import { useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Plus, Redo2, Undo2, PanelRightClose, PanelRightOpen } from 'lucide-react'
import { Button, ButtonLink, IconButton, Input, PageHeader, Panel, PanelBody, PanelHeader, Select, State, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, humanize, Loading, PagedTable, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import { GraphCanvas } from './GraphCanvas'
import { autoLayout, changeSignals, connectionError, isActionable, isDelivery, isStaffed, labels, makeNode, newKey, nodeTypes, removeEdge, removeNode, setPrimary, signals } from './graphModel'
import type { Positions } from './graphModel'
import type { Action, CheckpointType, Definition, Edge, Employee, GraphNode, Paged, Preview, Role, Signal, Version, VersionDefinition, Workflow } from './contracts'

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
    <PagedTable list={list} data={data.data} headings={['Name','Admission','Execution','Current version','']} render={w=><><td className="font-semibold">{w.name}</td><td><Badge value={w.mode}/></td><td><Badge value={w.terminated?'TERMINATED':w.suspended?'SUSPENDED':'ACTIVE'}/></td><td>{w.currentVersionId?'Published':'Not published'}</td><td><Button size="compact" onClick={()=>setSelected(w)}>Manage</Button></td></>} rowKey={w=>w.id} error={data.error} pending={data.isPending} retry={()=>void data.refetch()}/>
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
  const data=useData<VersionDefinition>('/workflows/'+workflowId+'/versions/'+versionId)
  const catalogue=useData<Paged<Workflow>>('/workflows',{search:name||undefined,page:0,size:100})
  const workflow=catalogue.data?.items.find(w=>w.id===workflowId)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Version unavailable"/>
  return <Designer key={versionId+':'+data.data.version} server={data.data} workflowId={workflowId} workflow={workflow} name={name}/>
}
function Designer({server,workflowId,workflow,name}:{server:VersionDefinition;workflowId:string;workflow?:Workflow;name:string}) {
  const {system,can}=useAuthority()
  const editable=!system&&server.lifecycle==='DRAFT'&&can('workflow.edit_draft')
  const [definition,setDefinition]=useState<Definition>(server.definition)
  const [positions,setPositions]=useState<Positions>(()=>autoLayout(server.definition))
  const [past,setPast]=useState<Definition[]>([]),[future,setFuture]=useState<Definition[]>([])
  const [selected,setSelected]=useState('')
  const [tab,setTab]=useState<'build'|'configure'|'evaluate'|'records'>('build')
  const [collapsed,setCollapsed]=useState(false)
  const [preview,setPreview]=useState<Preview|null>(null),[evaluating,setEvaluating]=useState(false),[error,setError]=useState<unknown>(null)
  const [command,setCommand]=useState<PendingCommand|null>(null)
  const [newDestination,setNewDestination]=useState('')
  const [newSignal,setNewSignal]=useState<Signal|' ' >(' ')
  const [localError,setLocalError]=useState('')
  const base='/workflows/'+workflowId,versionPath=base+'/versions/'+server.id
  const node=definition.nodes.find(n=>n.checkpoint.key===selected)
  const edge=definition.edges.find(e=>e.key===selected)
  const dirty=JSON.stringify(definition)!==JSON.stringify(server.definition)
  const [formRevision,setFormRevision]=useState(0)
  function modify(next:Definition){if(!editable)return;setPast(old=>[...old.slice(-39),definition]);setFuture([]);setDefinition(next);setPreview(null);setLocalError('');setFormRevision(n=>n+1)}
  function add(type:CheckpointType){const n=makeNode(type);modify({...definition,nodes:[...definition.nodes,n]});setSelected(n.checkpoint.key);setTab('configure')}
  function updateNode(next:GraphNode){const old=definition.nodes.find(n=>n.checkpoint.key===next.checkpoint.key);if(!old)return;const changed=old.checkpoint.actions.join()!==next.checkpoint.actions.join();const edges=changed?definition.edges.map(e=>e.source===next.checkpoint.key?{...e,signals:e.signals.filter(s=>next.checkpoint.actions.some(a=>signals[a]===s))}:e):definition.edges;modify({...definition,nodes:definition.nodes.map(n=>n.checkpoint.key===next.checkpoint.key?next:n),edges,primaryRoutes:definition.primaryRoutes.filter(p=>edges.some(e=>e.key===p.edgeKey&&e.signals.includes(p.route.signal)))})}
  function undo(){const previous=past.at(-1);if(!previous)return;setFuture(f=>[definition,...f]);setPast(p=>p.slice(0,-1));setDefinition(previous);setPreview(null);setFormRevision(n=>n+1)}
  function redo(){const next=future[0];if(!next)return;setPast(p=>[...p,definition]);setFuture(f=>f.slice(1));setDefinition(next);setPreview(null);setFormRevision(n=>n+1)}
  async function evaluate(){setEvaluating(true);setError(null);setPreview(null);setTab('evaluate');try{setPreview(await post<Preview>(base+'/validate',definition))}catch(e){setError(e)}finally{setEvaluating(false)}}
  function connect(){if(!node||!newDestination||newSignal===' ')return;const message=connectionError(definition,node.checkpoint.key,newDestination);if(message){setLocalError(message);return}const e:Edge={key:newKey('edge'),source:node.checkpoint.key,destination:newDestination,signals:[newSignal]};modify({...definition,edges:[...definition.edges,e]});setSelected(e.key);setNewDestination('');setNewSignal(' ')}
  return <div className="current-designer">
    <PageHeader title={workflow?.name||name||'Workflow designer'} actions={<><Badge value={server.lifecycle}/>{dirty&&<span className="text-xs font-medium text-warning">Unsaved</span>}<ButtonLink to="/workflows">Workflows</ButtonLink>{!system&&can('workflow.validate')&&<Button loading={evaluating} onClick={()=>void evaluate()}>Validate</Button>}{editable&&<Button variant="primary" disabled={!dirty||evaluating} onClick={()=>setCommand({title:'Save draft',operation:'workflow.edit_draft',perform:reason=>put(versionPath+'/definition',{expectedVersion:server.version,definition,reason})})}>Save</Button>}{editable&&can('workflow.publish')&&<Button variant="success" disabled={dirty||!workflow||evaluating} onClick={()=>setCommand({title:'Publish version',operation:'workflow.publish',description:'The server revalidates the saved graph and staffing. Existing instances retain their pinned version.',perform:reason=>post(versionPath+'/publish',{expectedDraftVersion:server.version,expectedWorkflowVersion:workflow!.version,reason})})}>Publish</Button>}</>}/>
    <div className="current-designer-body" data-panel-closed={collapsed}>
      <GraphCanvas definition={definition} positions={positions} onPosition={(key,p)=>setPositions(old=>({...old,[key]:p}))} onLayout={()=>setPositions(autoLayout(definition))} selected={selected} onSelect={key=>{setSelected(key);setTab('configure');setCollapsed(false);setNewDestination('');setNewSignal(' ');setLocalError('')}} editable={!evaluating} preview={preview}/>
      <aside className="current-designer-panel"><header className="current-designer-panel-header"><div className="flex items-center gap-1"><IconButton label={collapsed?'Open control panel':'Collapse control panel'} onClick={()=>setCollapsed(c=>!c)}>{collapsed?<PanelRightOpen size={17}/>:<PanelRightClose size={17}/>}</IconButton>{!collapsed&&editable&&<><IconButton label="Undo" disabled={!past.length||evaluating} onClick={undo}><Undo2 size={16}/></IconButton><IconButton label="Redo" disabled={!future.length||evaluating} onClick={redo}><Redo2 size={16}/></IconButton></>}</div></header>
        {!collapsed&&<><div className="current-designer-tabs">{(['build','configure','evaluate','records'] as const).map(t=><button key={t} data-active={tab===t} onClick={()=>setTab(t)}>{humanize(t)}</button>)}</div><div className="current-designer-controls">
        {tab==='build'&&<><h2 className="font-semibold">Checkpoints</h2>{nodeTypes.map(t=><Button key={t} className="justify-start" disabled={!editable||evaluating||definition.nodes.length>=100} onClick={()=>add(t)}><Plus size={15}/>{labels[t]}</Button>)}<hr className="border-line"/><Select label="History policy" disabled={!editable||evaluating} value={definition.historyPolicy} onChange={e=>modify({...definition,historyPolicy:e.target.value as Definition['historyPolicy']})}><option value="PARTICIPANT_REVISIONS">Participant revisions</option><option value="FULL_COMMITTED_HISTORY">Full committed history</option></Select><Select label="Resubmission policy" value={definition.resubmissionPolicy} disabled={!editable||evaluating} onChange={e=>modify({...definition,resubmissionPolicy:e.target.value as Definition['resubmissionPolicy']})}><option value="CURRENT">Current version</option><option value="SOURCE">Source version</option></Select></>}
        {tab==='configure'&&node&&<><NodeFields key={selected+':'+formRevision} node={node} editable={editable&&!evaluating} apply={updateNode} staffing={!editable&&!system&&server.lifecycle==='PUBLISHED'&&can('workflow.staffing_manage')&&isStaffed(node.checkpoint.type)?users=>setCommand({title:'Replace staffing',operation:'workflow.staffing_manage',perform:reason=>put(versionPath+'/checkpoints/'+server.checkpointIds[node.checkpoint.key]+'/staffing',{expectedVersion:server.version,userIds:users,reason})}):undefined}/>{editable&&!evaluating&&isActionable(node.checkpoint.type)&&<div className="grid gap-2 border-t border-line pt-3"><h3 className="font-semibold">Add connection</h3><Select label="Destination" value={newDestination} onChange={e=>setNewDestination(e.target.value)}><option value="">Select checkpoint</option>{definition.nodes.filter(n=>n.checkpoint.key!==selected&&n.checkpoint.type!=='ENTRY').map(n=><option key={n.checkpoint.key} value={n.checkpoint.key}>{n.label}</option>)}</Select><Select label="Signal" value={newSignal} onChange={e=>setNewSignal(e.target.value as Signal|' ')}><option value=" ">Select signal</option>{node.checkpoint.actions.map(a=><option key={a} value={signals[a]}>{humanize(signals[a])}</option>)}</Select>{localError&&<p role="alert" className="text-danger">{localError}</p>}<Button disabled={!newDestination||newSignal===' '} onClick={connect}>Connect</Button></div>}{editable&&!evaluating&&<Button variant="danger" onClick={()=>{if(window.confirm('Delete checkpoint and its connected edges?')){modify(removeNode(definition,selected));setSelected('')}}}>Delete checkpoint</Button>}</>}
        {tab==='configure'&&edge&&<EdgeFields edge={edge} definition={definition} editable={editable&&!evaluating} change={modify}/>}
        {tab==='configure'&&!node&&!edge&&<State title="Select a checkpoint or connection"/>}
        {tab==='evaluate'&&<><h2 className="font-semibold">Validation</h2><Button disabled={system||!can('workflow.validate')} loading={evaluating} onClick={()=>void evaluate()}>Validate candidate</Button><ErrorLine error={error}/>{preview&&<><Badge value={preview.valid?'VALID':'ERROR'}/>{preview.workload&&<div className="grid grid-cols-2 gap-2"><div className="rounded border border-line p-3"><p className="text-xs text-muted">Instances</p><strong>{preview.workload.instances}</strong></div><div className="rounded border border-line p-3"><p className="text-xs text-muted">Recipient records</p><strong>{preview.workload.recipientRecords}</strong></div></div>}{preview.diagnostics.map((d,i)=><button key={i} className="current-diagnostic" data-severity={d.severity} onClick={()=>{const key=Object.values(d.references||{}).find(v=>typeof v==='string'&&(definition.nodes.some(n=>n.checkpoint.key===v)||definition.edges.some(e=>e.key===v)));if(typeof key==='string')setSelected(key)}}><strong>{humanize(d.severity)} · {humanize(d.code)}</strong><span>{d.explanation}</span></button>)}{!preview.diagnostics.length&&<p className="text-success">No diagnostics returned.</p>}</>}<p className="text-xs text-muted">The server returns validation diagnostics and workload estimates, not an execution trace.</p></>}
        {tab==='records'&&<><h2 className="font-semibold">Version</h2><p className="text-muted text-xs break-all">{server.id}</p><Badge value={server.lifecycle}/><p>Revision counter: {server.version}</p><VersionOperations workflowId={workflowId} server={server} command={setCommand}/></>}
        </div></>}
      </aside>
    </div>
    {command&&<CommandDialog title={command.title} operation={command.operation} danger={command.danger} onClose={()=>setCommand(null)} perform={command.perform}>{command.description&&<p>{command.description}</p>}</CommandDialog>}
  </div>
}
function NodeFields({node,editable,apply,staffing}:{node:GraphNode;editable:boolean;apply:(n:GraphNode)=>void;staffing?: (users:string[])=>void}) {
  const [draft,setDraft]=useState(node)
  const [occupants,setOccupants]=useState(node.occupants.join(', '))
  const [search,setSearch]=useState('')
  const [lookup,setLookup]=useState('')
  const [roleSearch,setRoleSearch]=useState(''),[rolePage,setRolePage]=useState(0)
  const {system,can}=useAuthority()
  const roleChoices=useData<Paged<Role>>('/roles/choices',{operation:'READ',search:roleSearch||undefined,page:rolePage,size:20},!system&&can('user.read')&&editable&&isStaffed(node.checkpoint.type))
  const users=useData<Paged<Employee>>('/users',{roleId:draft.requiredRoleId||undefined,search:lookup||undefined,status:'ACTIVE',page:0,size:20},(editable||!!staffing)&&can('user.read')&&!!draft.requiredRoleId)
  const occupantIds=occupants.split(/[\s,]+/).filter(Boolean)
  const validUuid=(id:string)=>/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)
  const valid=!!draft.label.trim()&&(!isStaffed(node.checkpoint.type)||!!draft.requiredRoleId&&validUuid(draft.requiredRoleId))&&occupantIds.every(validUuid)&&occupantIds.length===new Set(occupantIds).size&&occupantIds.length<=100&&draft.checkpoint.actions.length>=(isActionable(node.checkpoint.type)?1:0)
  const change=(patch:Partial<GraphNode>)=>setDraft(old=>({...old,...patch}))
  return <div className="grid gap-3"><h2 className="font-semibold">{labels[node.checkpoint.type]}</h2><Input label="Name" value={draft.label} maxLength={250} disabled={!editable} onChange={e=>change({label:e.target.value})}/>
  {isStaffed(node.checkpoint.type)&&<>
    {editable&&can('user.read')&&<SearchableSelect label="Role choices" value={draft.requiredRoleId||''} options={(roleChoices.data?.items||[]).map(r=>({id:r.id,label:r.displayName}))} search={roleSearch} onSearch={v=>{setRoleSearch(v);setRolePage(0)}} onChange={id=>{change({requiredRoleId:id||null});setOccupants('')}} page={rolePage} totalPages={roleChoices.data?.totalPages||0} onPage={setRolePage} loading={roleChoices.isPending} error={!!roleChoices.error}/>}
    <Input label="Required role ID" value={draft.requiredRoleId||''} disabled={!editable} onChange={e=>{change({requiredRoleId:e.target.value||null});setOccupants('')}}/>
    {(editable||staffing)&&can('user.read')&&<><div className="flex items-end gap-2"><Input label="Find occupants" value={search} onChange={e=>setSearch(e.target.value)}/><Button onClick={()=>setLookup(search)}>Search</Button></div>{users.error&&<ErrorLine error={users.error}/>}<div className="max-h-40 overflow-auto rounded border border-line p-2">{users.data?.items.map(u=><label key={u.id} className="flex items-center gap-2 py-1"><input type="checkbox" checked={occupantIds.includes(u.id)} onChange={e=>setOccupants((e.target.checked?[...occupantIds,u.id]:occupantIds.filter(id=>id!==u.id)).join(', '))}/>{u.displayName}</label>)}</div></>}
    <Textarea label="Occupant IDs" rows={3} value={occupants} disabled={!editable&&!staffing} onChange={e=>setOccupants(e.target.value)} helperText="Comma-separated account IDs"/>
  </>}
  {node.checkpoint.type==='HUMAN'&&<><div className="grid gap-1"><span className="font-medium">Actions</span>{actions.map(a=><label key={a} className="flex items-center gap-2"><input type="checkbox" disabled={!editable} checked={draft.checkpoint.actions.includes(a)} onChange={e=>change({checkpoint:{...draft.checkpoint,actions:e.target.checked?[...draft.checkpoint.actions,a]:draft.checkpoint.actions.filter(v=>v!==a)}})}/>{humanize(a)}</label>)}</div><label className="flex gap-2"><input type="checkbox" checked={draft.editingEnabled} disabled={!editable} onChange={e=>change({editingEnabled:e.target.checked})}/> Enable content editing</label></>}
  {isDelivery(node.checkpoint.type)&&<><Select label="Reference" disabled={!editable} value={draft.referenceMode||''} onChange={e=>change({referenceMode:(e.target.value||null) as GraphNode['referenceMode']})}>{node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<option value="">Notification only</option>}<option value="SNAPSHOT">Fixed snapshot</option><option value="LIVE">Live reference</option></Select><Select label="Acknowledgement" disabled={!editable} value={draft.acknowledgementMode||'INFORMATIONAL'} onChange={e=>change({acknowledgementMode:e.target.value as GraphNode['acknowledgementMode']})}><option value="INFORMATIONAL">Informational</option><option value="PERSONAL">Personal</option></Select></>}
  {node.checkpoint.type==='PASSIVE_DELIVERY'&&<Input label="Recipient limit" type="number" min={0} max={100} value={draft.checkpoint.recipientLimit} disabled={!editable} onChange={e=>change({checkpoint:{...draft.checkpoint,recipientLimit:Number(e.target.value)}})}/>}
  {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<Textarea label="Recipient selector (JSON)" value={draft.recipientSelector||''} rows={4} disabled={!editable} onChange={e=>change({recipientSelector:e.target.value})} helperText="Supported: originatingCreator, actualParticipants, accountIds, roleIds"/>}
  {editable&&<Button variant="primary" disabled={!valid} onClick={()=>apply({...draft,occupants:occupantIds})}>Apply configuration</Button>}{staffing&&<Button variant="primary" disabled={!occupantIds.every(validUuid)} onClick={()=>staffing(occupantIds)}>Replace staffing</Button>}
  </div>
}
function EdgeFields({edge,definition,editable,change}:{edge:Edge;definition:Definition;editable:boolean;change:(d:Definition)=>void}) {
  const source=definition.nodes.find(n=>n.checkpoint.key===edge.source),target=definition.nodes.find(n=>n.checkpoint.key===edge.destination)
  return <div className="grid gap-3"><h2 className="font-semibold">Connection</h2><p>{source?.label} → {target?.label}</p>{source?.checkpoint.actions.map(a=>{const signal=signals[a],checked=edge.signals.includes(signal),primary=definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===signal);return <div key={signal} className="grid gap-2 rounded border border-line p-2"><label className="flex gap-2"><input type="checkbox" disabled={!editable} checked={checked} onChange={e=>change(changeSignals(definition,edge,e.target.checked?[...edge.signals,signal]:edge.signals.filter(s=>s!==signal)))}/>{humanize(signal)}</label>{checked&&(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END')&&<label className="flex gap-2 pl-5 text-xs"><input type="checkbox" disabled={!editable} checked={primary} onChange={e=>change(setPrimary(definition,edge,signal,e.target.checked))}/> Continue original Letter</label>}{checked&&!primary&&target?.checkpoint.type==='HUMAN'&&<p className="pl-5 text-xs text-muted">Derived Letter</p>}</div>})}{editable&&<Button variant="danger" onClick={()=>change(removeEdge(definition,edge.key))}>Delete connection</Button>}</div>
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
