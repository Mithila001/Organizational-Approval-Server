import { ConfigProvider, Radio } from 'antd'
import { useState } from 'react'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelHeader, Select, State, Textarea } from '../../components/ui'
import { useAuth } from '../../auth/AuthContext'
import { toast } from '../../components/toastStore'
import { Badge, CommandDialog, dateTime, ErrorLine, humanize, Loading, PagedTable, patch, post, put, useData, useList, useRefresh } from './shared'
import type { Paged, Readiness, ReasonMode, Setup } from './contracts'
import type { FieldDefinition, FieldType, ProfileField } from './ProfilePages'

type Policies={policyRevision:number;operations:Record<string,ReasonMode>}
type Metric<T>={status:string;value:T|null;reason:string|null}
type Overview={runtime:{applicationVersion:Metric<string>;environment:string;organizationName:string;demoDesignation:boolean;setupState:string;startedAt:string};readiness:Record<string,string>;limits:Record<string,number>;counts:Metric<Record<string,number>>;storage:Record<string,Metric<number>>;metricsAsOf:string;lastBackupAt:Metric<string>}
type ResetStatus={operationId:string|null;state:string;step:string|null;failureCode:string|null;updatedAt:string|null;requiresFreshLogin:boolean}
type Prepared={token:string;confirmation:string;environment:string;expectedVersion:number;expiresAt:string;operationId:string|null;organizationName:string|null}
export function SystemOverviewPage(){
  const data=useData<Overview>('/system/overview')
  if(data.isPending||data.error)return <><PageHeader title="System overview"/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  const d=data.data
  if(!d)return <State title="System overview unavailable"/>
  const runtime=d.runtime
  return <><PageHeader title="System overview" actions={<Button onClick={()=>void data.refetch()}>Refresh</Button>}/><div className="grid gap-4">
    <Panel><PanelBody className="flex flex-wrap items-center justify-between gap-3"><div><h2 className="text-xl font-semibold">{runtime.organizationName||'Organization not configured'}</h2><p className="text-muted">{runtime.environment} · {runtime.demoDesignation?'Demo designation':'Standard organization'}</p></div><Badge value={runtime.setupState}/></PanelBody></Panel>
    <div className="ui-panel-grid"><Panel><PanelHeader title="Runtime"/><PanelBody className="grid gap-3"><DefinitionRows rows={[['Application version',runtime.applicationVersion.value||runtime.applicationVersion.status],['Started',dateTime(runtime.startedAt)],['Last backup',d.lastBackupAt.value?dateTime(d.lastBackupAt.value):d.lastBackupAt.status],['Environment',runtime.environment]]}/></PanelBody></Panel>
    <Panel><PanelHeader title="Readiness"/><PanelBody className="grid gap-3">{Object.entries(d.readiness).map(([k,v])=><div key={k} className="flex justify-between items-center"><span>{humanize(k)}</span><Badge value={v}/></div>)}</PanelBody></Panel></div>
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
  if(data.isPending||data.error)return <><PageHeader title="Organization setup"/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  return data.data?<SetupEditor key={data.data.version} setup={data.data}/>:<State title="Setup unavailable"/>
}
function SetupEditor({setup}:{setup:Setup}){
  const refresh=useRefresh()
  const [name,setName]=useState(setup.organizationName||''),[demo,setDemo]=useState(setup.demoDesignation),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null),[finalize,setFinalize]=useState(false)
  const readiness=useData<Readiness>('/system/setup/readiness')
  const initializing=setup.state==='INITIALIZING'
  return <><PageHeader title="Organization setup" actions={<Badge value={setup.state}/>}/><div className="ui-panel-grid">
    <Panel><PanelHeader title="Organization"/><PanelBody className="grid gap-3"><Input label="Organization name" maxLength={250} value={name} disabled={!initializing||busy} onChange={e=>setName(e.target.value)}/><label className="flex gap-2"><input type="checkbox" checked={demo} disabled={!initializing||busy} onChange={e=>setDemo(e.target.checked)}/> Demo designation</label><ErrorLine error={error}/>{initializing&&<Button variant="primary" loading={busy} disabled={!name.trim()||(name===setup.organizationName&&demo===setup.demoDesignation)} onClick={async()=>{setBusy(true);setError(null);try{await patch('/system/setup/organization',{expectedVersion:setup.version,name:name.trim(),demoDesignation:demo});await refresh();toast.success('Organization saved')}catch(e){setError(e)}finally{setBusy(false)}}}>Save</Button>}</PanelBody></Panel>
    <Panel><PanelHeader title="Configuration"/><PanelBody className="grid gap-2"><ButtonLink to="/units">Units</ButtonLink><ButtonLink to="/roles">Roles & permissions</ButtonLink><ButtonLink to="/system/profile-fields">Profile fields</ButtonLink><ButtonLink to="/system/policies">Reason policies</ButtonLink></PanelBody></Panel>
    <Panel className="md:col-span-2"><PanelHeader title="Readiness" actions={<Button onClick={()=>void readiness.refetch()}>Refresh</Button>}/><PanelBody className="grid gap-3">{readiness.isPending||readiness.error?<Loading error={readiness.error} retry={()=>void readiness.refetch()}/>:readiness.data&&<><Badge value={readiness.data.ready?'READY':'NOT_READY'}/>{readiness.data.issues.map((issue,i)=><div key={i} className="border-b border-line pb-2"><p className="font-medium">{humanize(issue.code)}</p><p className="text-xs text-muted">{issue.field||issue.detail||issue.message||issue.explanation}</p></div>)}{initializing&&<Button variant="primary" disabled={!readiness.data.ready} onClick={()=>setFinalize(true)}>Finalize setup</Button>}</>}</PanelBody></Panel>
  </div>{finalize&&<CommandDialog title="Finalize organization setup" operation="system.setup.finalize" onClose={()=>setFinalize(false)} perform={async reason=>{await post('/system/setup/finalize',{expectedVersion:setup.version,reason});window.location.assign('/')}}><p>Activates the organization and enables ordinary account provisioning and workflow operations.</p></CommandDialog>}</>
}
export function ReasonPoliciesPage(){
  const data=useData<Policies>('/system/reason-policies')
  if(data.isPending||data.error)return <><PageHeader title="Reason policies"/><Loading error={data.error} retry={()=>void data.refetch()}/></>
  return data.data?<PolicyEditor key={data.data.policyRevision} policy={data.data}/>:null
}
function PolicyEditor({policy}:{policy:Policies}){
  const [operations,setOperations]=useState(policy.operations),[confirm,setConfirm]=useState(false)
  const groups=Array.from(new Set(Object.keys(operations).map(k=>k.split('.')[0])))
  const dirty=JSON.stringify(operations)!==JSON.stringify(policy.operations)
  return <><PageHeader title="Reason policies" actions={<Button variant="primary" disabled={!dirty} onClick={()=>setConfirm(true)}>Save policies</Button>}/><div className="ui-panel-grid">{groups.map(g=><Panel key={g}><PanelHeader title={humanize(g)}/><PanelBody className="grid gap-2">{Object.keys(operations).filter(k=>k.startsWith(g+'.')).map(k=><div key={k} className="flex flex-wrap items-center justify-between gap-3 border-b border-line py-2"><span id={'policy-'+k}>{humanize(k.slice(g.length+1))}</span><ConfigProvider theme={{components:{Radio:{buttonSolidCheckedBg:operations[k]==='REQUIRED'?'var(--ui-warning)':operations[k]==='OPTIONAL'?'var(--ui-primary)':'var(--ui-muted)',buttonSolidCheckedHoverBg:operations[k]==='REQUIRED'?'var(--ui-warning)':operations[k]==='OPTIONAL'?'var(--ui-primary)':'var(--ui-muted)',buttonSolidCheckedColor:'var(--ui-on-primary)'}}}}><Radio.Group aria-labelledby={'policy-'+k} optionType="button" buttonStyle="solid" value={operations[k]} onChange={e=>setOperations(old=>({...old,[k]:e.target.value as ReasonMode}))} options={[{label:'Required',value:'REQUIRED'},{label:'Optional',value:'OPTIONAL'},{label:'Off',value:'OFF'}]}/></ConfigProvider></div>)}</PanelBody></Panel>)}</div>
  {confirm&&<CommandDialog title="Update reason policies" operation="system.policy.update" onClose={()=>setConfirm(false)} perform={reason=>put('/system/reason-policies',{expectedPolicyRevision:policy.policyRevision,operations,reason})}/>}</>
}
const fieldTypes:FieldType[]=['SHORT_TEXT','LONG_TEXT','NUMBER','DATE','EMAIL','PHONE','BOOLEAN','SINGLE_SELECT']
const blankField:FieldDefinition={key:'',label:'',helpText:null,type:'SHORT_TEXT',required:false,allRoles:true,roleIds:[],employeeVisible:true,employeeEditable:true,displayOrder:0,minimum:null,maximum:null,options:[]}
export function ProfileFieldsPage(){
  const list=useList()
  const [state,setState]=useState(''),[selected,setSelected]=useState<ProfileField|null|undefined>(undefined)
  const data=useData<Paged<ProfileField>>('/system/profile-fields',{search:list.search||undefined,page:list.page,size:list.size,state:state||undefined})
  const field=selected?data.data?.items.find(x=>x.id===selected.id)||selected:selected
  return <><PageHeader title="Profile fields" actions={<Button variant="primary" onClick={()=>setSelected(null)}>New field</Button>}/><PagedTable list={list} data={data.data}  rowKey={f=>f.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} filters={<label onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>Status<select className="ui-field" value={state} onChange={e=>{setState(e.target.value);list.setPage(0)}}><option value="">All</option><option>DRAFT</option><option>PUBLISHED</option><option>RETIRED</option></select></label>} columns={[{title:"Field",render:f=><>{f.definition.label}<p className="text-xs text-muted">{f.definition.key}</p></>},{title:"Type",render:f=><>{humanize(f.definition.type)}</>},{title:"Required",render:f=><>{f.definition.required?'Yes':'No'}</>},{title:"Status",render:f=><><Badge value={f.state}/></>},{title:"",render:f=><><Button size="compact" onClick={()=>setSelected(f)}>Configure</Button></>}]}/>
    {selected!==undefined&&<FieldEditor key={field?.id+':'+field?.version} field={field||null} close={()=>setSelected(undefined)}/>}</>
}
function FieldEditor({field,close}:{field:ProfileField|null;close:()=>void}){
  const [d,setD]=useState<FieldDefinition>(field?.definition||blankField),[transition,setTransition]=useState('')
  const stable=!!field&&field.state!=='DRAFT'
  const update=(v:Partial<FieldDefinition>)=>setD(old=>({...old,...v}))
  const valid=!!d.label.trim()&&/^[a-z][a-z0-9_]{0,63}$/.test(d.key)&&(!d.employeeEditable||d.employeeVisible)&&(d.allRoles||d.roleIds.length>0)
  return <CommandDialog title={transition?humanize(transition)+' profile field':field?'Update profile field':'New profile field'} operation="system.profile_field.update" valid={transition?true:valid} onClose={close} perform={reason=>transition&&field?post('/system/profile-fields/'+field.id+'/'+transition,{expectedVersion:field.version,reason}):field?put('/system/profile-fields/'+field.id,{expectedVersion:field.version,definition:d,reason}):post('/system/profile-fields',{definition:d,reason})}>
  {transition?<p>Confirm {transition} for {field?.definition.label}.</p>:<><div className="grid gap-3 sm:grid-cols-2"><Input label="Key" value={d.key} disabled={stable} maxLength={64} onChange={e=>update({key:e.target.value})}/><Input label="Label" value={d.label} maxLength={250} onChange={e=>update({label:e.target.value})}/><Select label="Type" value={d.type} disabled={stable} onChange={e=>update({type:e.target.value as FieldType,options:[],minimum:null,maximum:null})}>{fieldTypes.map(t=><option key={t} value={t}>{humanize(t)}</option>)}</Select><Input label="Display order" type="number" min={0} max={10000} value={d.displayOrder} onChange={e=>update({displayOrder:Number(e.target.value)})}/></div>
  <Textarea label="Help text" rows={2} value={d.helpText||''} onChange={e=>update({helpText:e.target.value||null})}/>
  <div className="grid gap-2 sm:grid-cols-2">{(['required','employeeVisible','employeeEditable','allRoles'] as const).map(k=><label key={k} className="flex items-center gap-2"><input type="checkbox" checked={d[k]} onChange={e=>update(k==='employeeVisible'&&!e.target.checked?{employeeVisible:false,employeeEditable:false}:{[k]:e.target.checked})}/>{splitCamel(k)}</label>)}</div>
  {!d.allRoles&&<Textarea label="Applicable role IDs" value={d.roleIds.join(', ')} rows={2} onChange={e=>update({roleIds:e.target.value.split(/[\s,]+/).filter(Boolean)})}/>}
  {d.type==='NUMBER'&&<div className="grid grid-cols-2 gap-2"><Input label="Minimum" type="number" value={d.minimum??''} onChange={e=>update({minimum:e.target.value===''?null:Number(e.target.value)})}/><Input label="Maximum" type="number" value={d.maximum??''} onChange={e=>update({maximum:e.target.value===''?null:Number(e.target.value)})}/></div>}
  {d.type==='SINGLE_SELECT'&&<><h3 className="font-semibold">Options</h3>{d.options.map((o,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><Input label="Key" value={o.key} disabled={stable&&!!field?.definition.options.some(p=>p.key===o.key)} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,key:e.target.value}:v)})}/><Input label="Label" value={o.label} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,label:e.target.value}:v)})}/><label className="flex gap-2"><input type="checkbox" checked={o.active} onChange={e=>update({options:d.options.map((v,j)=>j===i?{...v,active:e.target.checked}:v)})}/> Active</label>{!stable&&<Button onClick={()=>update({options:d.options.filter((_,j)=>j!==i)})}>Remove</Button>}</div>)}<Button onClick={()=>update({options:[...d.options,{key:'',label:'',active:true}]})}>Add option</Button></>}
  {field&&<div className="flex flex-wrap gap-2 border-t border-line pt-2">{field.state==='DRAFT'&&<Button onClick={()=>setTransition('publish')}>Publish</Button>}{field.state==='PUBLISHED'&&<Button variant="danger" onClick={()=>setTransition('retire')}>Retire</Button>}{field.state==='RETIRED'&&<Button onClick={()=>setTransition('reactivate')}>Reactivate</Button>}</div>}</>}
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
  {!recovering&&!mode&&<Loading error={policies.error} retry={()=>void policies.refetch()}/>}<div className="flex justify-end gap-2"><Button disabled={busy} onClick={()=>{setPrepared(null);setReason('');setConfirmation('')}}>Cancel</Button><Button variant="danger" loading={busy} disabled={confirmation!==prepared.confirmation||(!recovering&&!mode)||(mode==='REQUIRED'&&!reason.trim())||Date.now()>=new Date(prepared.expiresAt).getTime()} onClick={async()=>{setBusy(true);setError(null);try{const result=await post<ResetStatus>(path+(recovering?'/resume':''),{token:prepared.token,confirmation,expectedVersion:prepared.expectedVersion,reason:mode==='OFF'?undefined:reason.trim()||undefined});setPrepared(null);setRelogin(true);if(result.failureCode)setError(new Error(result.failureCode))}catch(e){setError(e);setPrepared(null);setRelogin(true)}finally{setBusy(false)}}}>{recovering?'Resume reset':'Confirm factory reset'}</Button></div></>}
  {relogin&&<div className="grid gap-2"><p>Sign in again to check the operation status before attempting any further action.</p><Button variant="primary" onClick={()=>void signOut().catch(()=>window.location.assign('/login'))}>Sign in again</Button></div>}<ErrorLine error={error}/>
  </PanelBody></Panel></>
}
export function SettingsPage(){
  const data=useData<{inAppEnabled:boolean}>('/me/notification-preferences')
  const refresh=useRefresh()
  const [busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  return <><PageHeader title="Settings"/><Panel className="max-w-3xl"><PanelHeader title="Notifications"/><PanelBody className="grid gap-3">{data.isPending||data.error?<Loading error={data.error} retry={()=>void data.refetch()}/>:data.data&&<label className="ui-setting-row"><span>Optional in-app notifications</span><input type="checkbox" role="switch" className="sr-only" checked={data.data.inAppEnabled} disabled={busy} onChange={async e=>{setBusy(true);setError(null);try{await put('/me/notification-preferences',{inAppEnabled:e.target.checked});await refresh();toast.success('Preference saved')}catch(err){setError(err)}finally{setBusy(false)}}}/><span className="ui-switch-track" aria-hidden="true"/></label>}<p className="text-xs text-muted">Required delivery receipts and personal acknowledgement obligations are unaffected.</p><ErrorLine error={error}/></PanelBody></Panel></>
}
