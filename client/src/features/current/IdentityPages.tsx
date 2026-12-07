import { EmptyState } from '../../components/EmptyState'
import { Checkbox, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useAuth } from '../../auth/AuthContext'
import { fieldProblem, getApiProblem, LocalError } from '../../api/client'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelHeader, ChoiceField, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, get, humanize, Loading, PagedTable, patch, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import type { Employee, Paged, Role, Unit } from './contracts'
import { FieldInput, fieldValue, ProfilePanel } from './ProfilePages'
import type { ProfileField, Scalar } from './ProfilePages'
import { toast } from '../../components/toastStore'
import { normalizeRoleKey } from './roleKey'

type Permission={key:string;ordinarilyDelegable:boolean}
type AccountOperation='CREATE'|'ROLE_TARGET'|'ROLE_DESTINATION'|'READ'|'PROFILE_EDIT'|'TRANSFER'|'OVERRIDE'|'RESET'|'DISABLE'|'ENABLE'|'SUSPEND'
const slots:AccountOperation[]=['CREATE','ROLE_TARGET','ROLE_DESTINATION','READ','PROFILE_EDIT','TRANSFER','OVERRIDE','RESET','DISABLE','ENABLE','SUSPEND']
const effects=['ALLOW','DENY','INHERIT'] as const
const permissionHelp:Record<string,string>={
  'audit.read':'View audit events within the permitted context.',
  'letter.read':'Read Letters the employee is authorized to access.',
  'letter.create':'Create Letters in an eligible workflow.',
  'letter.edit':'Edit Letters when the workflow and current assignment permit it.',
  'letter.delete_draft':'Delete eligible draft Letters.',
  'letter.submit':'Submit eligible Letters into a workflow.',
  'letter.resubmit':'Resubmit eligible returned Letters.',
  'letter.verify':'Verify a Letter at an assigned checkpoint. Verification alone does not approve it.',
  'letter.approve':'Approve a Letter at an assigned checkpoint. Approval becomes final when the configured route reaches its end.',
  'letter.reject':'Reject Letters when the assigned checkpoint permits it.',
  'letter.acknowledge':'Acknowledge eligible Letter deliveries.',
  'unit.read':'View organizational units within authorized scope.',
  'unit.manage':'Manage organizational units, subject to server authorization.',
  'user.read':'View employees within permitted target roles and unit scope.',
  'user.create':'Create employees in permitted destination roles and units.',
  'user.profile_edit':'Edit employee profiles within permitted targets and scope.',
  'user.role_change':'Change employee roles within permitted source and destination restrictions.',
  'user.transfer':'Transfer employees between permitted units.',
  'user.permission_override':'Manage permitted individual permission overrides for eligible employees.',
  'user.credentials_reset':'Reset credentials for eligible employees.',
  'user.disable':'Disable eligible employee accounts.',
  'user.enable':'Enable eligible employee accounts.',
  'user.emergency_suspend':'Immediately suspend eligible employee accounts, even if workflow coverage is affected.',
  'workflow.create':'Create workflows within authorized scope.',
  'workflow.read_config':'View workflow configuration within authorized scope.',
  'workflow.edit_draft':'Edit draft workflow definitions within authorized scope.',
  'workflow.validate':'Validate workflow definitions within authorized scope.',
  'workflow.publish':'Publish eligible workflow versions within authorized scope.',
  'workflow.retire':'Retire eligible workflows within authorized scope.',
  'workflow.staffing_manage':'Manage workflow staffing within authorized scope.',
  'workflow.admission_manage':'Manage admissions to workflows within authorized scope.',
  'workflow.execution_inspect':'Inspect workflow execution metadata within authorized scope.',
  'workflow.suspend_resume':'Suspend or resume workflows within authorized scope.',
}
function SettingHelp({label,description}:{label:string;description:string}) {
  return <Tooltip title={description} trigger={['hover','focus','click']}><button type="button" className="ui-field-hint" aria-label={'Help for '+label}><CircleHelp size={15} aria-hidden="true"/></button></Tooltip>
}
function RolePicker({value,change,operation,label='Role',allowClear=false}:{value:string;change:(id:string)=>void;operation:AccountOperation;label?:string;allowClear?:boolean}) {
  const [search,setSearch]=useState(''),[page,setPage]=useState(0)
  const data=useData<Paged<Role>>('/roles/choices',{operation,search:search||undefined,page,size:20})
  return <SearchableSelect label={label} value={value} allowClear={allowClear} options={(data.data?.items||[]).map(r=>({id:r.id,label:r.displayName}))} search={search} onSearch={v=>{setSearch(v);setPage(0)}} onChange={change} page={page} totalPages={data.data?.totalPages||0} onPage={setPage} onRetry={()=>void data.refetch()} loading={data.isFetching} error={!!data.error}/>
}
function UnitPicker({value,change,operation,allowClear=false}:{value:string;change:(id:string)=>void;operation:AccountOperation;allowClear?:boolean}) {
  const [search,setSearch]=useState(''),[page,setPage]=useState(0)
  const data=useData<Paged<Unit>>('/units',{operation,search:search||undefined,page,size:20})
  return <SearchableSelect label="Unit" value={value} allowClear={allowClear} options={(data.data?.items||[]).map(u=>({id:u.id,label:u.name}))} search={search} onSearch={v=>{setSearch(v);setPage(0)}} onChange={change} page={page} totalPages={data.data?.totalPages||0} onPage={setPage} onRetry={()=>void data.refetch()} loading={data.isFetching} error={!!data.error}/>
}
export function EmployeesPage() {
  const {can}=useAuthority(),list=useList()
  const [status,setStatus]=useState(''),[incomplete,setIncomplete]=useState(false),[roleId,setRoleId]=useState(''),[unitId,setUnitId]=useState('')
  const data=useData<Paged<Employee>>('/users',{search:list.search||undefined,page:list.page,size:list.size,status:status||undefined,roleId:roleId||undefined,unitId:unitId||undefined,profileIncomplete:incomplete||undefined},can('user.read'))
  return <><PageHeader title="Employees" actions={can('user.create')&&<ButtonLink variant="primary" to="/users/new">New employee</ButtonLink>}/>{!can('user.read')?<EmptyState size="page" title="Employee list unavailable"/>:<div className="employee-table"><PagedTable list={list} data={data.data}  rowKey={u=>u.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} onResetFilters={()=>{setStatus('');setIncomplete(false);setRoleId('');setUnitId('')}} filters={<><RolePicker operation="READ" allowClear value={roleId} change={value=>{setRoleId(value);list.setPage(0)}}/><UnitPicker operation="READ" allowClear value={unitId} change={value=>{setUnitId(value);list.setPage(0)}}/><ChoiceField label="Status" value={status} onChange={value=>{setStatus(value);list.setPage(0)}} options={[{value:'',label:'All'},...["ACTIVE","DISABLED","SUSPENDED"].map(s=>({value:s,label:humanize(s)}))]}/><Checkbox checked={incomplete} onChange={e=>{setIncomplete(e.target.checked);list.setPage(0)}}>Incomplete profile</Checkbox></>} columns={[{title:"Employee",render:u=><RecordLink url={'/users/'+u.id}>{u.displayName}</RecordLink>},{title:"Role",render:u=><>{u.roleName}</>},{title:"Unit",render:u=><>{u.unitName}</>},{title:"Status",render:u=><><Badge value={u.status}/>{u.mustChangePassword&&<p className="text-xs text-muted">Password change required</p>}</>},{title:"",render:u=><><RecordLink url={'/users/'+u.id}>Details</RecordLink></>}]}/></div>}</>
}
export function NewEmployeePage() {
  const navigate=useNavigate(),refresh=useRefresh()
  const [username,setUsername]=useState(''),[displayName,setDisplayName]=useState(''),[password,setPassword]=useState(''),[roleId,setRoleId]=useState(''),[unitId,setUnitId]=useState('')
  const fields=useData<ProfileField[]>('/users/profile-fields',{roleId,unitId},!!roleId&&!!unitId)
  const [values,setValues]=useState<Record<string,string>>({}),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  const inFlight=useRef(false)
  const [uncertain,setUncertain]=useState(false)
  const usernameValid=/^[A-Za-z][A-Za-z0-9]{0,127}$/.test(username)
  const usernameError=username&&!usernameValid?'Start with a letter; use only ASCII letters and digits.':undefined
  const message=(field:string)=>fieldProblem(error,field)
  return <><PageHeader title="New employee" actions={<ButtonLink to="/users">Employees</ButtonLink>}/><Panel className="max-w-4xl"><PanelBody><form className="grid gap-4" onSubmit={async e=>{e.preventDefault();if(inFlight.current||uncertain||!usernameValid||!roleId||!unitId||!fields.data)return;inFlight.current=true;setBusy(true);setError(null);try{const profileValues:Record<string,Scalar>={};for(const field of fields.data||[])if(Object.hasOwn(values,field.id))profileValues[field.id]=fieldValue(field.definition,values[field.id]);const user=await post<Employee>('/users',{username,displayName:displayName.trim(),temporaryPassword:password,roleId,unitId,profileValues});setPassword('');await refresh();toast.success('Employee created');navigate('/users/'+user.id)}catch(e){setError(e);const status=getApiProblem(e).status;if(!(e instanceof LocalError)&&(!status||status>=500||status===408))setUncertain(true)}finally{inFlight.current=false;setBusy(false)}}}>
    <div className="grid gap-3"><h2 className="font-semibold">Account</h2><div className="grid gap-3 sm:grid-cols-2"><Input label="Username" hint="Start with a letter; use 1–128 ASCII letters and digits, with no spaces or punctuation." error={usernameError||message('username')} required maxLength={128} pattern="[A-Za-z][A-Za-z0-9]{0,127}" autoComplete="off" data-bwignore="true" value={username} onChange={e=>{setUsername(e.target.value);setError(null)}}/><Input label="Display name" error={message('displayName')} required maxLength={250} value={displayName} onChange={e=>{setDisplayName(e.target.value);setError(null)}}/><Input label="Temporary password" error={message('temporaryPassword')} hint="Use at least 12 characters." data-bwignore="true" type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={password} onChange={e=>{setPassword(e.target.value);setError(null)}}/></div></div><div className="grid gap-3 border-t border-line pt-3"><h2 className="font-semibold">Role and unit</h2><div className="grid gap-3 sm:grid-cols-2"><RolePicker value={roleId} operation="CREATE" change={id=>{setRoleId(id);setValues({})}}/><UnitPicker value={unitId} operation="CREATE" change={id=>{setUnitId(id);setValues({})}}/></div>{(!roleId||!unitId)&&<p className="text-xs text-muted">Choose a role and unit to load profile fields.</p>}</div>
    {roleId&&unitId&&(fields.isPending||fields.error?<Loading error={fields.error} retry={()=>void fields.refetch()}/>:!!fields.data?.length&&<div className="grid gap-3 border-t border-line pt-3 sm:grid-cols-2">{fields.data.map(f=><FieldInput key={f.id} field={f} error={message('profileValues.'+f.id)} value={values[f.id]||''} change={value=>setValues(old=>({...old,[f.id]:value}))}/>)}</div>)}<ErrorLine error={error}/>{uncertain&&<p role="alert">The result is uncertain. Review the current records before submitting again.</p>}<div className="flex justify-end"><Button type="submit" variant="primary" loading={busy} disabled={uncertain||!usernameValid||!roleId||!unitId||!fields.data}>Create employee</Button></div>
  </form></PanelBody></Panel></>
}
export function EmployeePage() {
  const {userId=''}=useParams()
  const data=useData<Employee>('/users/'+userId)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <EmptyState size="page" title="Employee unavailable"/>
  return <EmployeeDetail key={data.data.id} user={data.data}/>
}
function EmployeeDetail({user:u}:{user:Employee}) {
  const {system,can}=useAuthority()
  const [saveTarget,setSaveTarget]=useState<HTMLElement|null>(null)
  const [command,setCommand]=useState(''),[choice,setChoice]=useState(''),[permission,setPermission]=useState(''),[effect,setEffect]=useState('INHERIT')
  const path='/users/'+u.id
  const actionSpecs:Record<string,{title:string;operation:string;route:string;danger?:boolean}>={
    role:{title:'Change role',operation:'user.role_change',route:'change-role'},unit:{title:'Transfer unit',operation:'user.transfer',route:'transfer-unit'},disable:{title:'Disable account',operation:'user.disable',route:'disable',danger:true},enable:{title:'Enable account',operation:'user.enable',route:'enable'},suspend:{title:'Emergency suspension',operation:'user.emergency_suspend',route:'emergency-suspend',danger:true},reset:{title:'Reset password',operation:'user.credentials_reset',route:'reset-password'},override:{title:'Permission override',operation:'user.permission_override',route:'permission-overrides'}
  }
  const spec=actionSpecs[command]
  const permissions=useData<Permission[]>('/permissions',undefined,command==='override'&&system)
  const rolePermissions=useData<string[]>('/roles/'+u.roleId+'/permissions',undefined,system)
  function start(key:string){setChoice('');setPermission('');setEffect('INHERIT');setCommand(key)}
  return <><PageHeader title={<span className="flex flex-wrap items-center gap-2">{u.displayName}<Badge value={u.status}/></span>} actions={<span ref={setSaveTarget}/>}/><div className="grid gap-4">
    <Panel><PanelHeader title="Account"/><PanelBody className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">{[['Username',u.username],['Role',u.roleName],['Unit',u.unitName],['Account ID',u.id]].map(([label,value])=><div key={label} className="min-w-0"><p className="text-xs text-muted">{label}</p><p className="break-words">{value}</p></div>)}</PanelBody></Panel>
    <div className="current-split"><ProfilePanel path={path+'/profile'} saveTarget={saveTarget}/><Panel><PanelHeader title="Account actions"/><PanelBody className="grid gap-4">{([['Role and unit',['role','unit']],['Permissions',['override']],['Sensitive account actions',['reset','enable','disable','suspend']]] as [string,string[]][]).map(([title,keys])=>{const actions=keys.filter(key=>{const s=actionSpecs[key];return can(s.operation)&&(key==='enable'?u.status!=='ACTIVE':key==='disable'||key==='suspend'?u.status==='ACTIVE':true)});return actions.length>0&&<div key={title} className="grid gap-2"><h3 className="text-xs font-semibold text-muted">{title}</h3>{actions.map(key=><Button key={key} variant={actionSpecs[key].danger?'danger':'secondary'} onClick={()=>start(key)}>{actionSpecs[key].title}</Button>)}</div>})}{system&&<div className="grid gap-2"><h3 className="text-xs font-semibold text-muted">Administration</h3><Button onClick={()=>start('delegation')}>Replace delegation</Button><Button onClick={()=>start('scope')}>Replace administrative scope</Button></div>}</PanelBody></Panel></div>
    {system&&<Panel><PanelHeader title="Permissions"/><PanelBody className="grid gap-4 sm:grid-cols-2"><div><h3 className="font-semibold">Role permissions</h3>{rolePermissions.isPending||rolePermissions.error?<Loading error={rolePermissions.error} retry={()=>void rolePermissions.refetch()}/>:rolePermissions.data?.length?<ul className="mt-2 grid gap-1">{rolePermissions.data.map(key=><li key={key}>{key}</li>)}</ul>:<p className="mt-2 text-muted">No role permissions.</p>}</div><div><h3 className="font-semibold">Individual overrides</h3><p className="mt-2 text-muted">Current overrides are not available from the server.</p></div></PanelBody></Panel>}
  </div>
  {spec&&<CommandDialog title={spec.title} operation={spec.operation} danger={spec.danger} valid={command==='role'||command==='unit'?!!choice:command==='reset'?choice.length>=12:command==='override'?!!permission.trim():true} onClose={()=>setCommand('')} perform={reason=>{
    const data={expectedVersion:u.version,reason}
    if(command==='override')return patch(path+'/permission-overrides',{...data,changes:[{permissionKey:permission.trim(),effect}]})
    return post(path+'/'+spec.route,{...data,...(command==='role'?{roleId:choice}:command==='unit'?{unitId:choice}:command==='reset'?{temporaryPassword:choice}:{})})
  }}>{command==='role'&&<RolePicker label="Destination role" operation="ROLE_DESTINATION" value={choice} change={setChoice}/>} {command==='unit'&&<UnitPicker operation="TRANSFER" value={choice} change={setChoice}/>} {command==='reset'&&<Input label="Temporary password" data-bwignore="true" type="password" minLength={12} maxLength={128} value={choice} onChange={e=>setChoice(e.target.value)} autoComplete="new-password"/>}{command==='override'&&<>{system?<ChoiceField label="Permission" value={permission} onChange={setPermission} options={[{value:'',label:'Select permission'},...(permissions.data||[]).map(p=>({value:p.key,label:p.key}))]}/>:<Input label="Delegated permission key" value={permission} onChange={e=>setPermission(e.target.value)}/>}<ChoiceField label="Effect" value={effect} onChange={setEffect} options={effects.map(e=>({value:e,label:e}))}/></>}</CommandDialog>}
  {command==='scope'&&<ScopeDialog path={path} version={u.version} close={()=>setCommand('')}/>}
  {command==='delegation'&&<DelegationDialog path={path} version={u.version} individual close={()=>setCommand('')}/>}
  </>
}
export function UnitsPage() {
  const {can}=useAuthority(),list=useList(),refresh=useRefresh()
  const inFlight=useRef(false)
  const [uncertain,setUncertain]=useState(false)
  const data=useData<Paged<Unit>>('/units',{search:list.search||undefined,page:list.page,size:list.size})
  const [editing,setEditing]=useState<Unit|null>(null),[open,setOpen]=useState(false),[name,setName]=useState(''),[active,setActive]=useState(true),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  function start(u:Unit|null){setEditing(u);setName(u?.name||'');setActive(u?.active??true);setError(null);setOpen(true)}
  return <><PageHeader title="Units" actions={can('unit.manage')&&<Button variant="primary" onClick={()=>start(null)}>New unit</Button>}/><PagedTable list={list} data={data.data}  rowKey={u=>u.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} columns={[{title:"Name",render:u=><>{u.name}</>},{title:"Status",render:u=><><Badge value={u.active?'ACTIVE':'INACTIVE'}/></>},{title:"",render:u=><>{can('unit.manage')&&<Button size="compact" onClick={()=>start(u)}>Edit</Button>}</>}]}/>
    {open&&<Dialog open title={editing?'Edit unit':'New unit'} onClose={()=>{if(!busy)setOpen(false)}} footer={<><Button onClick={()=>setOpen(false)} disabled={busy}>Cancel</Button><Button variant="primary" loading={busy} disabled={uncertain||!name.trim()} type="submit" form="unit-form">Save</Button></>}><form id="unit-form" className="grid gap-3" onSubmit={async event=>{event.preventDefault();if(inFlight.current||uncertain||!name.trim())return;inFlight.current=true;setBusy(true);setError(null);try{if(editing)await patch('/units/'+editing.id,{expectedVersion:editing.version,name:name.trim(),active});else await post('/units',{name:name.trim()});await refresh();setOpen(false);toast.success('Unit saved')}catch(e){setError(e);const status=getApiProblem(e).status;if(!(e instanceof LocalError)&&(!status||status>=500||status===408))setUncertain(true)}finally{inFlight.current=false;setBusy(false)}}}><Input label="Name" value={name} maxLength={250} error={fieldProblem(error,'name')} onChange={e=>setName(e.target.value)}/>{editing&&<Checkbox checked={active} onChange={e=>setActive(e.target.checked)}>Active</Checkbox>}<ErrorLine error={error}/>{uncertain&&<p role="alert">The result is uncertain. Review the current records before submitting again.</p>}</form></Dialog>}</>
}
export function RolesPage() {
  const location=useLocation(),navigate=useNavigate(),list=useList(location.state?.roleList),refresh=useRefresh()
  const inFlight=useRef(false)
  const [uncertain,setUncertain]=useState(false)
  const data=useData<Paged<Role>>('/roles',{search:list.search||undefined,page:list.page,size:list.size})
  const [open,setOpen]=useState(false),[name,setName]=useState(''),[key,setKey]=useState(''),[error,setError]=useState<unknown>(null),[busy,setBusy]=useState(false)
  const [keyNotice,setKeyNotice]=useState('')
  function configure(role:Role,created=false){navigate('/roles/'+encodeURIComponent(role.key),{state:{roleList:{search:list.search,page:list.page,size:list.size},created}})}
  return <><PageHeader title="Roles & Permissions" actions={<Button variant="primary" onClick={()=>{setName('');setKey('');setKeyNotice('');setError(null);setOpen(true)}}>New role</Button>}/><PagedTable list={list} data={data.data}  rowKey={r=>r.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} columns={[{title:"Role",render:r=><>{r.displayName}</>},{title:"Key",render:r=><>{r.key}</>},{title:"Status",render:r=><><Badge value={r.active?'ACTIVE':'INACTIVE'}/></>},{title:"",render:r=><><Button size="compact" onClick={()=>configure(r)}>Configure</Button></>}]}/>
  {open&&<Dialog open title="New role" onClose={()=>{if(!busy)setOpen(false)}} footer={<><Button onClick={()=>setOpen(false)} disabled={busy}>Cancel</Button><Button loading={busy} variant="primary" disabled={uncertain||!(/^[a-z][a-z0-9_]{0,99}$/.test(key))||key==='super_user'||!name.trim()} type="submit" form="new-role-form">Create and configure</Button></>}><form id="new-role-form" className="grid gap-3" onSubmit={async event=>{event.preventDefault();if(inFlight.current||uncertain||!(/^[a-z][a-z0-9_]{0,99}$/.test(key))||key==='super_user'||!name.trim())return;inFlight.current=true;setBusy(true);setError(null);try{const role=await post<Role>('/roles',{key,displayName:name.trim()});await refresh();setOpen(false);toast.success('Role created');configure(role,true)}catch(e){setError(e);const status=getApiProblem(e).status;if(!(e instanceof LocalError)&&(!status||status>=500||status===408))setUncertain(true)}finally{inFlight.current=false;setBusy(false)}}}><Input label="Key" hint="Letters are stored lowercase. Start with a letter; use lowercase letters, numbers, and underscores. Maximum 100 characters. super_user is reserved." value={key} maxLength={100} error={key==='super_user'?'super_user is reserved.':keyNotice||fieldProblem(error,'key')} onChange={e=>{const value=e.target.value;const valid=normalizeRoleKey(value);setKey(valid);setKeyNotice(valid&&!/^[a-z][a-z0-9_]{0,99}$/.test(valid)?'Use lowercase letters, numbers, and underscores, starting with a letter.':'')}}/><Input label="Display name" value={name} maxLength={250} error={fieldProblem(error,'displayName')} onChange={e=>setName(e.target.value)}/><ErrorLine error={error}/>{uncertain&&<p role="alert">The result is uncertain. Review the current records before submitting again.</p>}</form></Dialog>}</>
}
export function RolePage() {
  const {roleKey=''}=useParams(),navigate=useNavigate(),location=useLocation()
  const {profile}=useAuth()
  const data=useQuery({queryKey:['current',profile?.id,'role-by-key',roleKey],enabled:!!profile&&!!roleKey,queryFn:async({signal})=>{
    let totalPages=1
    for(let page=0;page<totalPages;page++){
      const result=await get<Paged<Role>>('/roles',{search:roleKey,size:100,page},signal)
      const found=result.items.find(item=>item.key===roleKey)
      if(found)return found
      totalPages=result.totalPages
    }
    return null
  }})
  const role=data.data
  const close=()=>navigate('/roles',{state:{roleList:location.state?.roleList}})
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!role)return <EmptyState size="page" title="Role unavailable" action={<Button onClick={close}>Roles &amp; Permissions</Button>}/>
  return <><PageHeader title="Role configuration" actions={<Button onClick={close}>Roles &amp; Permissions</Button>}/>{location.state?.created&&<p className="mb-3">Role created. Review its permissions and delegation.</p>}<RoleDetail key={role.id} role={role} close={close} created={!!location.state?.created}/></>
}
function RoleDetail({role,close,created=false}:{role:Role;close:()=>void;created?:boolean}) {
  const path='/roles/'+role.id
  const data=useData<string[]>(path+'/permissions'),catalogue=useData<Permission[]>('/permissions')
  const [command,setCommand]=useState(''),[name,setName]=useState(role.displayName),[active,setActive]=useState(role.active)
  return <Panel><PanelHeader title={role.displayName} actions={<Button onClick={close}>Close</Button>}/><PanelBody className="grid gap-4"><div className="flex items-center gap-2"><span>{role.key}</span><Badge value={role.active?'ACTIVE':'INACTIVE'}/></div><div className="flex flex-wrap gap-2"><Button onClick={()=>setCommand('role')}>Edit role</Button><Button onClick={()=>setCommand('delegation')}>Replace delegation</Button>{created&&data.data?.length===0&&<Button onClick={close}>Finish without permissions</Button>}</div>{data.isPending||catalogue.isPending||data.error||catalogue.error?<Loading error={data.error||catalogue.error} retry={()=>{void data.refetch();void catalogue.refetch()}}/>:data.data&&catalogue.data&&<RolePermissions key={role.version+':'+data.data.join(',')} role={role} current={data.data} catalogue={catalogue.data}/>}</PanelBody>
  {command==='role'&&<CommandDialog title="Update role" operation="system.role.update" valid={!!name.trim()} onClose={()=>setCommand('')} perform={reason=>patch(path,{expectedVersion:role.version,displayName:name.trim(),active,reason})}>{error=><><Input label="Display name" hint="The role name shown to users. Changing it does not change the role key." value={name} error={fieldProblem(error,'displayName')} onChange={e=>setName(e.target.value)}/><div className="flex items-center gap-1"><Checkbox checked={active} onChange={e=>setActive(e.target.checked)}>Active</Checkbox><SettingHelp label="Active role" description="Inactive roles cannot be selected for new assignments. Deactivation is blocked if active accounts use this role or required workflow coverage would be lost."/></div></>}</CommandDialog>}{command==='delegation'&&<DelegationDialog path={path} version={role.version} close={()=>setCommand('')}/>}</Panel>
}
function RolePermissions({role,current,catalogue}:{role:Role;current:string[];catalogue:Permission[]}) {
  const [selected,setSelected]=useState(current),[confirm,setConfirm]=useState(false)
  const changed=selected.slice().sort().join()!==current.slice().sort().join()
  const groups:Record<string,string>={letter:'Letters',user:'Employees',workflow:'Workflows',unit:'Units',audit:'Audit',system:'System',role:'Roles'}
  const groupFor=(key:string)=>groups[key.split('.')[0]]||'Other'
  return <div className="grid gap-3"><div className="flex items-center gap-1"><span className="font-semibold">Role permissions</span><SettingHelp label="Role permissions" description="Selected permissions are role defaults. Individual overrides, scope, assignments and other server checks still apply. Workflow creation also requires All Workflows administrative scope for an ordinary account. Super Users manage protected configuration rather than create ordinary workflows."/></div>{!current.length&&<p className="text-muted">This role currently has no permissions.</p>}<div className="grid items-start gap-4 md:grid-cols-2 xl:grid-cols-3">{Array.from(new Set(catalogue.map(p=>groupFor(p.key)))).map(group=><fieldset key={group} className="grid gap-2 border-t border-line pt-2"><legend className="font-semibold">{group}</legend>{catalogue.filter(p=>groupFor(p.key)===group).map(p=><div key={p.key} className="flex items-start gap-1"><Checkbox checked={selected.includes(p.key)} onChange={e=>setSelected(old=>e.target.checked?[...old,p.key]:old.filter(k=>k!==p.key))}>{humanize(p.key.split('.').slice(1).join('.')||p.key)}</Checkbox><SettingHelp label={group+' '+humanize(p.key.split('.').slice(1).join('.')||p.key)} description={permissionHelp[p.key]||'Access remains subject to server authorization.'}/></div>)}</fieldset>)}</div><Button variant="primary" disabled={!changed} onClick={()=>setConfirm(true)}>Save permissions</Button>{confirm&&<CommandDialog title="Replace role permissions" operation="system.role.permissions" onClose={()=>setConfirm(false)} perform={reason=>put('/roles/'+role.id+'/permissions',{expectedVersion:role.version,permissionKeys:selected,reason})}><p>Individual permission overrides are retained.</p></CommandDialog>}</div>
}
function ScopeDialog({path,version,close}:{path:string;version:number;close:()=>void}) {
  const [unitMode,setUnitMode]=useState('OWN_UNIT'),[workflowMode,setWorkflowMode]=useState('SELECTED_WORKFLOWS'),[units,setUnits]=useState(''),[workflows,setWorkflows]=useState(''),[confirm,setConfirm]=useState(false)
  return <CommandDialog title="Replace administrative scope" operation="system.scope.update" onClose={close} valid={confirm} perform={reason=>put(path+'/administrative-scope',{expectedVersion:version,unitMode,workflowMode,unitIds:unitMode==='OWN_AND_SELECTED'?units.split(/[\s,]+/).filter(Boolean):[],workflowIds:workflowMode==='SELECTED_WORKFLOWS'?workflows.split(/[\s,]+/).filter(Boolean):[],reason})}>
  <p className="text-warning">This replaces the complete scope. The current scope is not exposed by the account summary API.</p><ChoiceField label="Unit scope" value={unitMode} onChange={setUnitMode} options={['OWN_UNIT','OWN_AND_SELECTED','ALL_UNITS'].map(s=>({value:s,label:humanize(s)}))}/>{unitMode==='OWN_AND_SELECTED'&&<Textarea label="Additional unit IDs" value={units} onChange={e=>setUnits(e.target.value)}/>}<ChoiceField label="Workflow scope" hint="All Workflows includes existing and future workflows. Creating workflows requires this scope and the workflow creation permission." value={workflowMode} onChange={setWorkflowMode} options={['SELECTED_WORKFLOWS','ALL_WORKFLOWS'].map(s=>({value:s,label:humanize(s)}))}/>{workflowMode==='SELECTED_WORKFLOWS'&&<Textarea label="Workflow IDs" value={workflows} onChange={e=>setWorkflows(e.target.value)}/>}<Checkbox checked={confirm} onChange={e=>setConfirm(e.target.checked)}>Replace existing scope</Checkbox></CommandDialog>
}
type TargetRule={slot:AccountOperation;roleId:string;effect:string}
type Rule={key:string;effect:string}
function DelegationDialog({path,version,individual=false,close}:{path:string;version:number;individual?:boolean;close:()=>void}) {
  const [targets,setTargets]=useState<TargetRule[]>([]),[permissions,setPermissions]=useState<Rule[]>([]),[confirm,setConfirm]=useState(false)
  const catalogue=useData<Permission[]>('/permissions')
  const valid=confirm&&targets.every(t=>!!t.roleId.trim())&&permissions.every(p=>!!p.key)
  return <CommandDialog title="Replace delegation" operation="system.delegation.update" onClose={close} valid={valid} perform={reason=>put(path+'/delegation',{expectedVersion:version,targets,permissions,reason})}>
    <p className="text-warning">This replaces all delegation rules. Existing rules cannot be loaded from the current API. Include every rule to retain.</p>
    <div className="flex items-center gap-1"><h3 className="font-semibold">Role targets</h3><SettingHelp label="Role targets" description="Choose which roles can be targeted for each employee operation. The corresponding capability and unit scope are also required."/></div>{targets.map((t,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><ChoiceField label="Operation" hint="The employee action this target restriction applies to. Role change has separate source and destination operations." value={t.slot} onChange={value=>setTargets(old=>old.map((v,j)=>i===j?{...v,slot:value as AccountOperation}:v))} options={slots.map(s=>({value:s,label:s}))}/><Input label="Role ID" hint="The ID of the role permitted as a target or destination for this operation." value={t.roleId} onChange={e=>setTargets(old=>old.map((v,j)=>i===j?{...v,roleId:e.target.value}:v))}/>{individual&&<ChoiceField label="Effect" hint="Allow adds the rule, deny blocks it, and inherit uses the role default." value={t.effect} onChange={value=>setTargets(old=>old.map((v,j)=>i===j?{...v,effect:value}:v))} options={effects.map(s=>({value:s,label:s}))}/>}<Button onClick={()=>setTargets(old=>old.filter((_,j)=>j!==i))}>Remove</Button></div>)}<Button onClick={()=>setTargets(old=>[...old,{slot:'READ',roleId:'',effect:'ALLOW'}])}>Add target rule</Button>
    <div className="flex items-center gap-1"><h3 className="font-semibold">Delegated permissions</h3><SettingHelp label="Delegated permissions" description="Choose which eligible permissions may be granted or removed as individual overrides. Having a permission alone does not grant authority to delegate it."/></div>{permissions.map((p,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><ChoiceField label="Permission" hint="Select an eligible permission that can be delegated through individual overrides." value={p.key} onChange={value=>setPermissions(old=>old.map((v,j)=>i===j?{...v,key:value}:v))} options={[{value:'',label:'Choose permission'},...(catalogue.data||[]).filter(p=>p.ordinarilyDelegable).map(p=>({value:p.key,label:p.key}))]}/>{individual&&<ChoiceField label="Effect" hint="Allow adds the rule, deny blocks it, and inherit uses the role default." value={p.effect} onChange={value=>setPermissions(old=>old.map((v,j)=>i===j?{...v,effect:value}:v))} options={effects.map(s=>({value:s,label:s}))}/>}<Button onClick={()=>setPermissions(old=>old.filter((_,j)=>j!==i))}>Remove</Button></div>)}<Button onClick={()=>setPermissions(old=>[...old,{key:'',effect:'ALLOW'}])}>Add permission rule</Button><Checkbox checked={confirm} onChange={e=>setConfirm(e.target.checked)}>Replace all existing rules</Checkbox>
  </CommandDialog>
}
