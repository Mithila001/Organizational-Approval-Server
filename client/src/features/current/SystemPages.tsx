import { fieldProblem, getApiProblem, LocalError } from '../../api/client'
import { EmptyState } from '../../components/EmptyState'
import { Checkbox, ConfigProvider, Radio, Switch, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { useState } from 'react'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelHeader, ChoiceField, Textarea } from '../../components/ui'
import { useAuth } from '../../auth/AuthContext'
import { WorkspacePreferencePanel } from './WorkspacePreferencePanel'
import { toast } from '../../components/toastStore'
import { Badge, CommandDialog, dateTime, ErrorLine, humanize, Loading, PagedTable, patch, post, put, useData, useList, useRefresh } from './shared'
import type { Paged, Readiness, ReasonMode, Setup } from './contracts'
import type { FieldDefinition, FieldType, ProfileField } from './ProfilePages'
import { normalizeProfileFieldKey } from './profileFieldKey'

type Policies={policyRevision:number;operations:Record<string,ReasonMode>}
type Metric<T>={status:string;value:T|null;reason:string|null}
type Overview={runtime:{applicationVersion:Metric<string>;environment:string;organizationName:string;demoDesignation:boolean;setupState:string;startedAt:string};readiness:Record<string,string>;limits:Record<string,number>;counts:Metric<Record<string,number>>;storage:Record<string,Metric<number>>;metricsAsOf:string;lastBackupAt:Metric<string>;activity:{requests:number;successful:number;clientErrors:number;serverErrors:number;averageMillis:Metric<number>;warnings:Metric<number>;errors:Metric<number>};resources:{uptimeSeconds:number;heapUsedBytes:number;heapMaxBytes:number;processCpu:Metric<number>};backup:{state:string;lastAutomaticAt:Metric<string>;overdue:Metric<boolean>}}
type ResetStatus={operationId:string|null;state:string;step:string|null;failureCode:string|null;updatedAt:string|null;requiresFreshLogin:boolean}
type Prepared={token:string;confirmation:string;environment:string;expectedVersion:number;expiresAt:string;operationId:string|null;organizationName:string|null}
export function SystemOverviewPage(){
  const data=useData<Overview>('/system/overview')
  if(data.isPending||data.error)return <><PageHeader title="System overview"/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  const d=data.data
  if(!d)return <EmptyState size="page" title="System overview unavailable"/>
  const runtime=d.runtime
  return <><PageHeader title="System overview" actions={<Button onClick={()=>void data.refetch()}>Refresh</Button>}/><div className="grid gap-4">
    <Panel><PanelBody className="flex flex-wrap items-center justify-between gap-3"><div><h2 className="text-xl font-semibold">{runtime.organizationName||'Organization not configured'}</h2><p className="text-muted">{runtime.environment} · {runtime.demoDesignation?'Demo designation':'Standard organization'}</p></div><Badge value={runtime.setupState}/></PanelBody></Panel>
    <div className="ui-panel-grid"><Panel><PanelHeader title="Runtime"/><PanelBody className="grid gap-3"><DefinitionRows rows={[['Application version',runtime.applicationVersion.value||runtime.applicationVersion.status],['Started',dateTime(runtime.startedAt)],['Last backup',d.lastBackupAt.value?dateTime(d.lastBackupAt.value):'Unavailable'],['Last backup operation',d.backup.state],['Last automatic backup',d.backup.lastAutomaticAt.value?dateTime(d.backup.lastAutomaticAt.value):'Unavailable'],['Automatic backup overdue',d.backup.overdue.value===null?'Schedule unknown':d.backup.overdue.value?'Yes':'No'],['Environment',runtime.environment]]}/></PanelBody></Panel>
    <Panel><PanelHeader title="Readiness"/><PanelBody className="grid gap-3">{Object.entries(d.readiness).map(([k,v])=><div key={k} className="flex justify-between items-center"><span>{humanize(k)}</span><Badge value={v}/></div>)}</PanelBody></Panel></div>
    <div className="ui-panel-grid"><Panel><PanelHeader title="API activity since server startup"/><PanelBody><DefinitionRows rows={[
      ['Requests',String(d.activity.requests)],['Successful',String(d.activity.successful)],
      ['Client errors',String(d.activity.clientErrors)],['Server errors',String(d.activity.serverErrors)],
      ['Average response',d.activity.averageMillis.value===null?'Unavailable':d.activity.averageMillis.value.toFixed(1)+' ms'],
      ['Warnings',d.activity.warnings.value===null?'Unavailable':String(d.activity.warnings.value)],
      ['Errors',d.activity.errors.value===null?'Unavailable':String(d.activity.errors.value)]
    ]}/></PanelBody></Panel>
    <Panel><PanelHeader title="Process since server startup"/><PanelBody><DefinitionRows rows={[
      ['Uptime',Math.floor(d.resources.uptimeSeconds/60)+' min'],['Heap used',formatBytes(d.resources.heapUsedBytes)],
      ['Heap limit',d.resources.heapMaxBytes<0?'Unavailable':formatBytes(d.resources.heapMaxBytes)],
      ['Process CPU',d.resources.processCpu.value===null?'Unavailable':(d.resources.processCpu.value*100).toFixed(1)+'%']
    ]}/></PanelBody></Panel></div>
    <Panel><PanelHeader title="Organization records"/><PanelBody>{d.counts.value?<div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">{Object.entries(d.counts.value).map(([k,v])=><div key={k} className="rounded border border-line p-3"><p className="text-xs text-muted">{splitCamel(k)}</p><p className="text-2xl font-semibold tabular-nums">{v.toLocaleString()}</p></div>)}</div>:<p className="text-muted">{d.counts.reason||d.counts.status}</p>}</PanelBody></Panel>
    <div className="ui-panel-grid"><Panel><PanelHeader title="Storage"/><PanelBody className="grid gap-3">{Object.entries(d.storage).map(([k,v])=><div key={k} className="flex justify-between gap-2"><span>{splitCamel(k)}</span><span>{v.value===null?v.reason||v.status:formatBytes(v.value)}</span></div>)}</PanelBody></Panel><Panel><PanelHeader title="Effective limits"/><PanelBody className="grid gap-2"><DefinitionRows rows={Object.entries(d.limits).map(([k,v])=>[splitCamel(k),k.endsWith('Bytes')?formatBytes(v):k.endsWith('Seconds')?v+' s':String(v)])}/></PanelBody></Panel></div>
    <div className="flex flex-wrap items-center justify-between gap-2"><p className="text-xs text-muted">Metrics as of {dateTime(d.metricsAsOf)}</p><ButtonLink to="/system/setup">Organization setup</ButtonLink></div>
  </div></>
}
function splitCamel(v:string){return humanize(v.replace(/([a-z])([A-Z])/g,'$1 $2'))}
function formatBytes(n:number){return n>=1073741824?(n/1073741824).toFixed(2)+' GB':n>=1048576?(n/1048576).toFixed(2)+' MB':n.toLocaleString()+' bytes'}
function DefinitionRows({rows}:{rows:[string,string][]}){return <dl className="grid gap-2">{rows.map(([k,v])=><div key={k} className="flex justify-between gap-3 border-b border-line pb-2"><dt className="text-muted">{k}</dt><dd className="text-right font-medium">{v}</dd></div>)}</dl>}
export function SetupPage(){
  const data=useData<Setup>('/system/setup')
  if(data.isPending||(!data.data&&data.error))return <><PageHeader title="Organization setup"/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  return data.data?<SetupEditor setup={data.data}/>:<EmptyState size="page" title="Setup unavailable"/>
}
function SetupEditor({setup}:{setup:Setup}){
  const refresh=useRefresh()
  const [name,setName]=useState(setup.organizationName||''),[demo,setDemo]=useState(setup.demoDesignation),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null),[finalize,setFinalize]=useState(false)
  const [baseline,setBaseline]=useState(setup.version)
  const [uncertain,setUncertain]=useState(false)
  const stale=setup.version>baseline
  const readiness=useData<Readiness>('/system/setup/readiness')
  const initializing=setup.state==='INITIALIZING'
  return <><PageHeader title="Organization setup" actions={<Badge value={setup.state}/>}/><div className="ui-panel-grid">
    <Panel><PanelHeader title="Organization"/><PanelBody className="grid gap-3"><Input label="Organization name" maxLength={250} value={name} disabled={!initializing||busy} onChange={e=>setName(e.target.value)}/><Checkbox checked={demo} disabled={!initializing||busy} onChange={e=>setDemo(e.target.checked)}>Demo designation</Checkbox><ErrorLine error={error}/>{stale&&!uncertain&&<div role="alert">Review the current organization settings and your entries. <Button onClick={()=>setBaseline(setup.version)}>Keep entries</Button></div>}{uncertain&&<p role="alert">The result is uncertain. Review the current settings before saving again.</p>}{initializing&&<Button variant="primary" loading={busy} disabled={uncertain||stale||!name.trim()||(name===setup.organizationName&&demo===setup.demoDesignation)} onClick={async()=>{setBusy(true);setError(null);try{const saved=await patch<Setup>('/system/setup/organization',{expectedVersion:baseline,name:name.trim(),demoDesignation:demo});setBaseline(saved.version);await refresh();toast.success('Organization saved')}catch(e){setError(e);const status=getApiProblem(e).status;if(!status||status>=500||status===408)setUncertain(true);await refresh()}finally{setBusy(false)}}}>Save</Button>}</PanelBody></Panel>
    <Panel><PanelHeader title="Configuration"/><PanelBody className="grid gap-2"><ButtonLink to="/units">Units</ButtonLink><ButtonLink to="/roles">Roles & permissions</ButtonLink><ButtonLink to="/system/profile-fields">Profile fields</ButtonLink><ButtonLink to="/system/policies">Reason policies</ButtonLink></PanelBody></Panel>
    <Panel className="md:col-span-2"><PanelHeader title="Readiness" actions={<Button onClick={()=>void readiness.refetch()}>Refresh</Button>}/><PanelBody className="grid gap-3">{readiness.isPending||readiness.error?<Loading error={readiness.error} retry={()=>void readiness.refetch()}/>:readiness.data&&<><Badge value={readiness.data.ready?'READY':'NOT_READY'}/>{readiness.data.issues.map((issue,i)=><div key={i} className="border-b border-line pb-2"><p className="font-medium">{humanize(issue.code)}</p><p className="text-xs text-muted">{issue.field||issue.detail||issue.message||issue.explanation}</p></div>)}{initializing&&<Button variant="primary" disabled={!readiness.data.ready} onClick={()=>setFinalize(true)}>Finalize setup</Button>}</>}</PanelBody></Panel>
  </div>{finalize&&<CommandDialog title="Finalize organization setup" operation="system.setup.finalize" onClose={()=>setFinalize(false)} perform={async reason=>{await post('/system/setup/finalize',{expectedVersion:setup.version,reason});window.location.assign('/')}}><p>Activates the organization and enables ordinary account provisioning and workflow operations.</p></CommandDialog>}</>
}
const reasonPolicyHelp: Partial<Record<string, { label: string; description: string }>> = {
  "workflow.suspend_resume": { label: "Suspend / resume", description: "Pause or resume execution of a workflow or a specific version." },
  "workflow.admission_manage": { label: "Manage admission", description: "Open or close new Letter submissions or resubmissions into a source version. Existing work can continue." },
  "workflow.edit_draft": { label: "Edit draft", description: "Save changes to a draft workflow definition before publication." },
  "workflow.publish": { label: "Publish", description: "Publish a draft as a workflow version. The published definition cannot be structurally edited." },
  "workflow.staffing_manage": { label: "Manage staffing", description: "Change which employees are assigned to the checkpoints of a workflow version." },
  "workflow.retire": { label: "Retire version", description: "Retire a workflow version after source resubmission is closed and unfinished work is resolved." },
  "letter.reject": { label: "Reject", description: "Record a rejection at a checkpoint. Depending on the workflow, this may route the Letter for correction or end its approval process." },
  "letter.submit": { label: "Submit", description: "Submit a Letter into a workflow or perform an allowed Submit action at a checkpoint." },
  "letter.approve": { label: "Approve", description: "Record approval at an assigned checkpoint. The configured workflow determines whether this is the final decision." },
  "letter.verify": { label: "Verify", description: "Confirm that a Letter has been reviewed and record any permitted edits when verifying it." },
  "letter.acknowledge": { label: "Acknowledge", description: "Confirm receipt of a delivered Letter or outcome. Acknowledgement does not block finalization." },
  "system.profile_field.update": { label: "Update profile fields", description: "Create, edit, publish, retire or reactivate custom employee profile field definitions." },
  "system.setup.finalize": { label: "Finalize setup", description: "Activate the organization after setup validation, enabling ordinary accounts and workflow operations." },
  "system.role.permissions": { label: "Role permissions", description: "Change the default permissions granted to employees through a role." },
  "system.scope.update": { label: "Administrative scope", description: "Change which organizational units or workflows an employee is allowed to administer." },
  "system.factory_reset": { label: "Factory reset", description: "Erase organization-owned data and return to initial setup. The protected Super User and deployment configuration remain." },
  "system.workflow.terminate": { label: "Terminate workflow", description: "Permanently stop unfinished execution in a workflow or version while preserving completed outcomes and history." },
  "system.role.update": { label: "Update role", description: "Change an existing role's name or active status." },
  "system.policy.update": { label: "Update reason policies", description: "Change these reason settings. Saving changes follows the currently saved reason policy." },
  "system.delegation.update": { label: "Update delegation", description: "Change which roles or accounts an administrator may manage and which permissions they may grant or remove." },
  "user.role_change": { label: "Change role", description: "Move an employee to a different role, changing their inherited permissions and administrative authority." },
  "user.enable": { label: "Enable account", description: "Restore an eligible disabled or suspended employee account to active status." },
  "user.permission_override": { label: "Permission override", description: "Allow, deny or restore inheritance of an individual employee's permission." },
  "user.transfer": { label: "Transfer unit", description: "Move an employee to another organizational unit." },
  "user.disable": { label: "Disable account", description: "Deactivate an employee account while retaining its records and history." },
  "user.credentials_reset": { label: "Reset password", description: "Issue a temporary password for another employee and require them to change it at their next sign-in." },
  "user.emergency_suspend": { label: "Emergency suspension", description: "Immediately block an employee's access, even if their absence interrupts workflow coverage." },
}

function PolicyHelp({ label, description }: { label: string; description: string }) {
  return <Tooltip title={description} placement="top" trigger={['hover', 'focus']} mouseEnterDelay={0.2} styles={{ root: { maxWidth: 320 } }}>
    <button type="button" className="inline-flex size-6 shrink-0 cursor-help items-center justify-center rounded-sm text-muted hover:text-primary focus-visible:text-primary" aria-label={`Help: ${label}`}>
      <CircleHelp size={16} aria-hidden="true" />
    </button>
  </Tooltip>
}

const reasonPoliciesTitle = <span className="inline-flex items-center gap-1">Reason policies<PolicyHelp label="Reason policies" description="Choose whether a written reason is required, optional or not accepted (Off) for each action. These settings apply across the organization and do not change permissions, audit logging or confirmation requirements."/></span>

export function ReasonPoliciesPage(){
  const data=useData<Policies>('/system/reason-policies')
  if(data.isPending||data.error)return <><PageHeader title={reasonPoliciesTitle}/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  return data.data?<PolicyEditor key={data.data.policyRevision} policy={data.data}/>:null
}
function PolicyEditor({policy}:{policy:Policies}){
  const [operations,setOperations]=useState(policy.operations),[confirm,setConfirm]=useState(false)
  const groups=Array.from(new Set(Object.keys(operations).map(k=>k.split('.')[0])))
  const dirty=JSON.stringify(operations)!==JSON.stringify(policy.operations)
  return <>
    <PageHeader title={reasonPoliciesTitle} actions={<Button variant="primary" disabled={!dirty} onClick={()=>setConfirm(true)}>Save policies</Button>}/>
    <div className="ui-panel-grid">
      {groups.map(g=><Panel key={g}>
        <PanelHeader title={humanize(g)}/>
        <PanelBody className="grid gap-2">
          {Object.keys(operations).filter(k=>k.startsWith(g+'.')).map(k=>{
            const help=reasonPolicyHelp[k]
            const label=help?.label??humanize(k.slice(g.length+1))
            return <div key={k} className="flex flex-wrap items-center justify-between gap-3 border-b border-line py-2">
              <div className="flex min-w-0 items-center gap-1">
                <span id={'policy-'+k}>{label}</span>
                {help&&<PolicyHelp label={label} description={help.description}/>}
              </div>
              <ConfigProvider theme={{components:{Radio:{buttonSolidCheckedBg:operations[k]==='REQUIRED'?'var(--ui-warning)':operations[k]==='OPTIONAL'?'var(--ui-primary-action)':'var(--ui-muted)',buttonSolidCheckedHoverBg:operations[k]==='REQUIRED'?'var(--ui-warning)':operations[k]==='OPTIONAL'?'var(--ui-primary-action)':'var(--ui-muted)',buttonSolidCheckedColor:operations[k]==='OPTIONAL'?'var(--ui-on-primary)':'var(--ui-on-foreground)'}}}}>
                <Radio.Group aria-labelledby={'policy-'+k} optionType="button" buttonStyle="solid" value={operations[k]} onChange={e=>setOperations(old=>({...old,[k]:e.target.value as ReasonMode}))} options={[{label:'Required',value:'REQUIRED'},{label:'Optional',value:'OPTIONAL'},{label:'Off',value:'OFF'}]}/>
              </ConfigProvider>
            </div>
          })}
        </PanelBody>
      </Panel>)}
    </div>
    {confirm&&<CommandDialog title="Update reason policies" operation="system.policy.update" onClose={()=>setConfirm(false)} perform={reason=>put('/system/reason-policies',{expectedPolicyRevision:policy.policyRevision,operations,reason})}/>}
  </>
}
const fieldTypes:FieldType[]=['SHORT_TEXT','LONG_TEXT','NUMBER','DATE','EMAIL','PHONE','BOOLEAN','SINGLE_SELECT']
const blankField:FieldDefinition={key:'',label:'',helpText:null,type:'SHORT_TEXT',required:false,allRoles:true,roleIds:[],employeeVisible:true,employeeEditable:true,displayOrder:0,minimum:null,maximum:null,options:[]}
export function ProfileFieldsPage(){
  const list=useList()
  const [state,setState]=useState(''),[selected,setSelected]=useState<ProfileField|null|undefined>(undefined)
  const data=useData<Paged<ProfileField>>('/system/profile-fields',{search:list.search||undefined,page:list.page,size:list.size,state:state||undefined})
  const field=selected?data.data?.items.find(x=>x.id===selected.id)||selected:selected
  return <><PageHeader title="Profile fields" actions={<Button variant="primary" onClick={()=>setSelected(null)}>New field</Button>}/><PagedTable list={list} data={data.data}  rowKey={f=>f.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} onResetFilters={()=>setState('')} filters={<ChoiceField label="Status" value={state} onChange={value=>{setState(value);list.setPage(0)}} options={[{value:'',label:'All'},...["DRAFT","PUBLISHED","RETIRED"].map(s=>({value:s,label:humanize(s)}))]}/>} columns={[{title:"Field",render:f=><>{f.definition.label}<p className="text-xs text-muted">{f.definition.key}</p></>},{title:"Type",render:f=><>{humanize(f.definition.type)}</>},{title:"Required",render:f=><>{f.definition.required?'Yes':'No'}</>},{title:"Status",render:f=><><Badge value={f.state}/></>},{title:"",render:f=><><Button size="compact" onClick={()=>setSelected(f)}>Configure</Button></>}]}/>
    {selected!==undefined&&<FieldEditor key={field?.id||'new'} field={field||null} close={()=>setSelected(undefined)}/>}</>
}
function FieldEditor({field,close}:{field:ProfileField|null;close:()=>void}){
  const [d,setD]=useState<FieldDefinition>(field?.definition||blankField),[transition,setTransition]=useState('')
  const [keyError,setKeyError]=useState('')
  const stable=!!field&&field.state!=='DRAFT'
  const update=(v:Partial<FieldDefinition>)=>setD(old=>({...old,...v}))
  const orderValid=Number.isInteger(d.displayOrder)&&d.displayOrder>=0&&d.displayOrder<=10000
  const boundsValid=d.minimum===null||d.maximum===null||d.minimum<=d.maximum
  const optionsValid=d.type!=='SINGLE_SELECT'||(d.options.length>0&&d.options.length<=100&&d.options.some(o=>o.active)&&d.options.every(o=>/^[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}$/.test(o.key)&&!!o.label.trim())&&new Set(d.options.map(o=>o.key)).size===d.options.length)
  const rolesValid=d.allRoles||d.roleIds.length>0&&d.roleIds.length<=1000&&d.roleIds.every(id=>/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id))
  const valid=!!d.label.trim()&&/^[a-z][a-z0-9_]{0,63}$/.test(d.key)&&(!d.employeeEditable||d.employeeVisible)&&rolesValid&&orderValid&&boundsValid&&optionsValid
  return <CommandDialog title={transition?humanize(transition)+' profile field':field?'Update profile field':'New profile field'} operation="system.profile_field.update" valid={transition?true:valid} onClose={close} perform={reason=>transition&&field?post('/system/profile-fields/'+field.id+'/'+transition,{expectedVersion:field.version,reason}):field?put('/system/profile-fields/'+field.id,{expectedVersion:field.version,definition:d,reason}):post('/system/profile-fields',{definition:d,reason})}>
  {(error)=>(transition?<p>Confirm {transition} for {field?.definition.label}.</p>:<><div className="grid gap-3 sm:grid-cols-2"><Input label="Key" hint="Letters become lowercase. Start with a letter; use only letters, numbers, and underscores. Maximum 64 characters. The key cannot change after publication." value={d.key} disabled={stable} maxLength={64} error={keyError||fieldProblem(error,'definition.key')} onChange={e=>{const key=normalizeProfileFieldKey(e.target.value);update({key});setKeyError(key&&!/^[a-z][a-z0-9_]{0,63}$/.test(key)?'Use lowercase letters, numbers, and underscores, starting with a letter.':'')}}/><Input label="Label" hint="The name shown to users. Maximum 250 characters." value={d.label} maxLength={250} error={fieldProblem(error,'definition.label')} onChange={e=>update({label:e.target.value})}/><ChoiceField label="Type" hint="Choose the kind of value employees will enter. The type cannot change after publication." value={d.type} disabled={stable} error={fieldProblem(error,'definition.type')} onChange={value=>update({type:value as FieldType,options:[],minimum:null,maximum:null})} options={fieldTypes.map(t=>({value:t,label:humanize(t)}))}/><Input label="Display order" hint="Fields are ordered by this number, from 0 to 10000." type="number" min={0} max={10000} value={d.displayOrder} error={!orderValid?'Enter a whole number from 0 to 10000.':fieldProblem(error,'definition.displayOrder')} onChange={e=>update({displayOrder:e.target.value===''?NaN:Number(e.target.value)})}/></div>
  <Textarea label="Help text" hint="Optional guidance shown to employees for this field. Maximum 1000 characters." rows={2} maxLength={1000} value={d.helpText||''} error={fieldProblem(error,'definition.helpText')} onChange={e=>update({helpText:e.target.value||null})}/>
  <div className="grid gap-2 sm:grid-cols-2">{(['required','employeeVisible','employeeEditable','allRoles'] as const).map(k=><Checkbox key={k} checked={d[k]} onChange={e=>update(k==='employeeVisible'&&!e.target.checked?{employeeVisible:false,employeeEditable:false}:k==='allRoles'&&e.target.checked?{allRoles:true,roleIds:[]}:{[k]:e.target.checked})}>{splitCamel(k)}</Checkbox>)}{fieldProblem(error,'definition.employeeEditable')&&<p role="alert" className="text-xs text-danger">{fieldProblem(error,'definition.employeeEditable')}</p>}</div>
  {!d.allRoles&&<Textarea label="Applicable role IDs" hint="Enter active role IDs separated by commas or spaces." error={!rolesValid?'Enter at least one valid role ID.':fieldProblem(error,'definition.roleIds')} value={d.roleIds.join(', ')} rows={2} onChange={e=>update({roleIds:e.target.value.split(/[\s,]+/).filter(Boolean)})}/>}
  {d.type==='NUMBER'&&<div className="grid grid-cols-2 gap-2"><Input label="Minimum" hint="Optional lower limit for values." type="number" value={d.minimum??''} error={fieldProblem(error,'definition.minimum')} onChange={e=>update({minimum:e.target.value===''?null:Number(e.target.value)})}/><Input label="Maximum" hint="Optional upper limit; must be at least the minimum." error={!boundsValid?'Maximum must be at least the minimum.':fieldProblem(error,'definition.maximum')} type="number" value={d.maximum??''} onChange={e=>update({maximum:e.target.value===''?null:Number(e.target.value)})}/></div>}
  {d.type==='SINGLE_SELECT'&&<><h3 className="font-semibold">Options</h3>{!optionsValid&&<p className="text-xs text-danger" role="alert">Add at least one active option with a unique key and a label.</p>}{fieldProblem(error,'definition.options')&&<p role="alert" className="text-xs text-danger">{fieldProblem(error,'definition.options')}</p>}{d.options.map((o,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><Input label="Key" hint="Start with a letter or number; use letters, numbers, underscores, or hyphens. Maximum 64 characters. Keys must be unique." value={o.key} maxLength={64} disabled={stable&&!!field?.definition.options.some(p=>p.key===o.key)} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,key:e.target.value.replace(/[^a-zA-Z0-9_-]/g,'').replace(/^[^a-zA-Z0-9]+/,'')}:v)})}/><Input label="Label" value={o.label} maxLength={250} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,label:e.target.value}:v)})}/>{fieldProblem(error,'definition.options['+i+']')&&<p role="alert" className="text-xs text-danger">{fieldProblem(error,'definition.options['+i+']')}</p>}<Checkbox checked={o.active} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,active:e.target.checked}:v)})}>Active</Checkbox>{!stable&&<Button onClick={()=>update({options:d.options.filter((_,j)=>j!==i)})}>Remove</Button>}</div>)}<Button disabled={d.options.length>=100} onClick={()=>update({options:[...d.options,{key:'',label:'',active:true}]})}>Add option</Button></>}
  {field&&<div className="flex flex-wrap gap-2 border-t border-line pt-2">{field.state==='DRAFT'&&<Button onClick={()=>setTransition('publish')}>Publish</Button>}{field.state==='PUBLISHED'&&<Button variant="danger" onClick={()=>setTransition('retire')}>Retire</Button>}{field.state==='RETIRED'&&<Button onClick={()=>setTransition('reactivate')}>Reactivate</Button>}</div>}</>)}
  </CommandDialog>
}
export function FactoryResetPage(){
  const {profile,signOut}=useAuth()
  const path='/system/factory-reset',status=useData<ResetStatus>(path+'/status')
  const recovering=profile?.setupState==='RESETTING'||profile?.setupState==='RESET_FAILED'
  const policies=useData<Policies>('/system/reason-policies',undefined,!recovering)
  const mode=policies.data?.operations['system.factory_reset']
  const [password,setPassword]=useState(''),[prepared,setPrepared]=useState<Prepared|null>(null),[confirmation,setConfirmation]=useState(''),[reason,setReason]=useState(''),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null),[relogin,setRelogin]=useState(false)
  return <><PageHeader title={recovering?'Factory reset recovery':'Factory reset'}/><Panel className="max-w-3xl"><PanelHeader title="Protected operation" actions={<Button onClick={()=>void status.refetch()}>Refresh status</Button>}/><PanelBody className="grid gap-4">
  {status.isPending||status.error?<Loading error={status.error} retry={()=>void status.refetch()}/>:status.data&&<DefinitionRows rows={[['State',humanize(status.data.state)],['Step',humanize(status.data.step)],['Last updated',dateTime(status.data.updatedAt)],['Failure',status.data.failureCode||'—']]}/>}
  <div className="rounded border border-danger bg-danger-soft p-3 text-danger">Factory reset removes organization-owned accounts, workflows, Letters, media and policies. The protected Super User and deployment configuration remain. This is irreversible.</div>
  {!relogin&&!prepared&&<><Input label="Current password" type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)}/><Button variant="danger" loading={busy} disabled={!password||status.isPending||!!status.error||(recovering&&!status.data?.operationId)} onClick={async()=>{setBusy(true);setError(null);try{const data=await post<Prepared>(path+(recovering?'/resume-prepare':'/prepare'),{password,...(recovering?{operationId:status.data?.operationId}:{})});setPassword('');setPrepared(data);setReason('');setConfirmation('')}catch(e){setError(e)}finally{setBusy(false)}}}>{recovering?'Prepare recovery':'Prepare reset'}</Button></>}
  {prepared&&!relogin&&<><DefinitionRows rows={[['Organization',prepared.organizationName||'—'],['Environment',prepared.environment],['Expires',dateTime(prepared.expiresAt)]]}/><p>Type this exact confirmation phrase:</p><code className="rounded bg-muted-surface p-3 break-all">{prepared.confirmation}</code><Input label="Confirmation" value={confirmation} onChange={e=>setConfirmation(e.target.value)}/>{(mode!=='OFF'||recovering)&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason'} maxLength={1000} value={reason} onChange={e=>setReason(e.target.value)} helperText={recovering?'Enter a reason if required by the current server policy.':''}/>}
  {!recovering&&!mode&&<Loading error={policies.error} retry={()=>void policies.refetch()}/>}<div className="flex justify-end gap-2"><Button disabled={busy} onClick={()=>{setPrepared(null);setReason('');setConfirmation('')}}>Cancel</Button><Button variant="danger" loading={busy} disabled={confirmation!==prepared.confirmation||(!recovering&&!mode)||(mode==='REQUIRED'&&!reason.trim())||Date.now()>=new Date(prepared.expiresAt).getTime()} onClick={async()=>{setBusy(true);setError(null);try{const result=await post<ResetStatus>(path+(recovering?'/resume':''),{token:prepared.token,confirmation,expectedVersion:prepared.expectedVersion,reason:mode==='OFF'?undefined:reason.trim()||undefined});setPrepared(null);setRelogin(true);if(result.failureCode)setError(new LocalError('The reset process reported '+humanize(result.failureCode)+'.'))}catch(e){setError(e);setPrepared(null);setRelogin(true)}finally{setBusy(false)}}}>{recovering?'Resume reset':'Confirm factory reset'}</Button></div></>}
  {relogin&&<div className="grid gap-2"><p>Sign in again to check the operation status before attempting any further action.</p><Button variant="primary" onClick={()=>void signOut().catch(()=>window.location.assign('/login'))}>Sign in again</Button></div>}<ErrorLine error={error}/>
  </PanelBody></Panel></>
}
export function SettingsPage(){
  const data=useData<{inAppEnabled:boolean}>('/me/notification-preferences')
  const refresh=useRefresh()
  const [busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  return <><PageHeader title="Settings"/><div className="grid gap-4 xl:grid-cols-2"><WorkspacePreferencePanel/><Panel><PanelHeader title="Notifications"/><PanelBody className="grid gap-3">{data.isPending||data.error?<Loading error={data.error} retry={()=>void data.refetch()}/>:data.data&&<div className="ui-setting-row"><span>Optional in-app notifications</span><Switch aria-label="Optional in-app notifications" checked={data.data.inAppEnabled} loading={busy} disabled={busy} onChange={async checked=>{setBusy(true);setError(null);try{await put('/me/notification-preferences',{inAppEnabled:checked});await refresh();toast.success('Preference saved')}catch(err){setError(err)}finally{setBusy(false)}}}/></div>}<p className="text-xs text-muted">Required delivery receipts and personal acknowledgement obligations are unaffected.</p><ErrorLine error={error}/></PanelBody></Panel></div></>
}
