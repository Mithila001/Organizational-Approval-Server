import { useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelHeader, Select, State, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, CommandDialog, ErrorLine, humanize, Loading, PagedTable, patch, post, put, RecordLink, useAuthority, useData, useList, useRefresh } from './shared'
import type { Employee, Paged, Role, Unit } from './contracts'
import { FieldInput, fieldValue, ProfilePanel } from './ProfilePages'
import type { ProfileField, Scalar } from './ProfilePages'
import { toast } from '../../components/toastStore'

type Permission={key:string;ordinarilyDelegable:boolean}
type AccountOperation='CREATE'|'ROLE_TARGET'|'ROLE_DESTINATION'|'READ'|'PROFILE_EDIT'|'TRANSFER'|'OVERRIDE'|'RESET'|'DISABLE'|'ENABLE'|'SUSPEND'
const slots:AccountOperation[]=['CREATE','ROLE_TARGET','ROLE_DESTINATION','READ','PROFILE_EDIT','TRANSFER','OVERRIDE','RESET','DISABLE','ENABLE','SUSPEND']
const effects=['ALLOW','DENY','INHERIT'] as const
function RolePicker({value,change,operation,label='Role'}:{value:string;change:(id:string)=>void;operation:AccountOperation;label?:string}) {
  const [search,setSearch]=useState(''),[page,setPage]=useState(0)
  const data=useData<Paged<Role>>('/roles/choices',{operation,search:search||undefined,page,size:20})
  return <div className="grid gap-2"><Input label={'Find '+label.toLowerCase()} value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/><Select label={label} value={value} onChange={e=>change(e.target.value)}><option value="">Select role</option>{value&&!data.data?.items.some(r=>r.id===value)&&<option value={value}>Selected role</option>}{data.data?.items.map(r=><option key={r.id} value={r.id}>{r.displayName}</option>)}</Select>{data.error&&<ErrorLine error={data.error}/>}<div className="flex gap-2"><Button size="compact" disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><Button size="compact" disabled={!data.data||page+1>=data.data.totalPages} onClick={()=>setPage(p=>p+1)}>Next</Button></div></div>
}
function UnitPicker({value,change,operation}:{value:string;change:(id:string)=>void;operation:AccountOperation}) {
  const [search,setSearch]=useState(''),[page,setPage]=useState(0)
  const data=useData<Paged<Unit>>('/units',{operation,search:search||undefined,page,size:20})
  return <div className="grid gap-2"><Input label="Find unit" value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/><Select label="Unit" value={value} onChange={e=>change(e.target.value)}><option value="">Select unit</option>{value&&!data.data?.items.some(r=>r.id===value)&&<option value={value}>Selected unit</option>}{data.data?.items.map(u=><option key={u.id} value={u.id}>{u.name}</option>)}</Select>{data.error&&<ErrorLine error={data.error}/>}<div className="flex gap-2"><Button size="compact" disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><Button size="compact" disabled={!data.data||page+1>=data.data.totalPages} onClick={()=>setPage(p=>p+1)}>Next</Button></div></div>
}
export function EmployeesPage() {
  const {can}=useAuthority(),list=useList()
  const [status,setStatus]=useState(''),[incomplete,setIncomplete]=useState(false)
  const data=useData<Paged<Employee>>('/users',{search:list.search||undefined,page:list.page,size:list.size,status:status||undefined,profileIncomplete:incomplete||undefined},can('user.read'))
  return <><PageHeader title="Employees" actions={can('user.create')&&<ButtonLink variant="primary" to="/users/new">New employee</ButtonLink>}/>{!can('user.read')?<State title="Employee list unavailable"/>:<PagedTable list={list} data={data.data} headings={['Employee','Role','Unit','Status','']} rowKey={u=>u.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} filters={<><label>Status<select className="ui-field" value={status} onChange={e=>{setStatus(e.target.value);list.setPage(0)}}><option value="">All</option><option>ACTIVE</option><option>DISABLED</option><option>SUSPENDED</option></select></label><label className="flex items-center gap-2"><input type="checkbox" checked={incomplete} onChange={e=>{setIncomplete(e.target.checked);list.setPage(0)}}/> Incomplete profile</label></>} render={u=><><td><RecordLink url={'/users/'+u.id}>{u.displayName}</RecordLink><p className="text-xs text-muted">{u.username}</p></td><td>{u.roleName}</td><td>{u.unitName}</td><td><Badge value={u.status}/>{u.mustChangePassword&&<p className="text-xs text-muted">Password change required</p>}</td><td><RecordLink url={'/users/'+u.id}>Details</RecordLink></td></>}/>}</>
}
export function NewEmployeePage() {
  const navigate=useNavigate(),refresh=useRefresh()
  const [username,setUsername]=useState(''),[displayName,setDisplayName]=useState(''),[password,setPassword]=useState(''),[roleId,setRoleId]=useState(''),[unitId,setUnitId]=useState('')
  const fields=useData<ProfileField[]>('/users/profile-fields',{roleId,unitId},!!roleId&&!!unitId)
  const [values,setValues]=useState<Record<string,string>>({}),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  return <><PageHeader title="New employee" actions={<ButtonLink to="/users">Employees</ButtonLink>}/><Panel className="max-w-4xl"><PanelBody><form className="grid gap-4" onSubmit={async e=>{e.preventDefault();setBusy(true);setError(null);try{const profileValues:Record<string,Scalar>={};for(const field of fields.data||[])if(Object.hasOwn(values,field.id))profileValues[field.id]=fieldValue(field.definition,values[field.id]);const user=await post<Employee>('/users',{username:username.trim(),displayName:displayName.trim(),temporaryPassword:password,roleId,unitId,profileValues});setPassword('');await refresh();toast.success('Employee created');navigate('/users/'+user.id)}catch(e){setError(e)}finally{setBusy(false)}}}>
    <div className="grid gap-3 sm:grid-cols-2"><Input label="Username" required maxLength={128} autoComplete="off" value={username} onChange={e=>setUsername(e.target.value)}/><Input label="Display name" required maxLength={250} value={displayName} onChange={e=>setDisplayName(e.target.value)}/><RolePicker value={roleId} operation="CREATE" change={id=>{setRoleId(id);setValues({})}}/><UnitPicker value={unitId} operation="CREATE" change={id=>{setUnitId(id);setValues({})}}/><Input label="Temporary password" type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={password} onChange={e=>setPassword(e.target.value)}/></div>
    {roleId&&unitId&&(fields.isPending||fields.error?<Loading error={fields.error} retry={()=>void fields.refetch()}/>:!!fields.data?.length&&<div className="grid gap-3 border-t border-line pt-3 sm:grid-cols-2">{fields.data.map(f=><FieldInput key={f.id} field={f} value={values[f.id]||''} change={value=>setValues(old=>({...old,[f.id]:value}))}/>)}</div>)}<ErrorLine error={error}/><div className="flex justify-end"><Button type="submit" variant="primary" loading={busy} disabled={!roleId||!unitId||!fields.data}>Create employee</Button></div>
  </form></PanelBody></Panel></>
}
export function EmployeePage() {
  const {userId=''}=useParams()
  const data=useData<Employee>('/users/'+userId)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Employee unavailable"/>
  return <EmployeeDetail key={data.data.id+':'+data.data.version} user={data.data}/>
}
function EmployeeDetail({user:u}:{user:Employee}) {
  const {system,can}=useAuthority()
  const [command,setCommand]=useState(''),[choice,setChoice]=useState(''),[permission,setPermission]=useState(''),[effect,setEffect]=useState('INHERIT')
  const path='/users/'+u.id
  const actionSpecs:Record<string,{title:string;operation:string;route:string;danger?:boolean}>={
    role:{title:'Change role',operation:'user.role_change',route:'change-role'},unit:{title:'Transfer unit',operation:'user.transfer',route:'transfer-unit'},disable:{title:'Disable account',operation:'user.disable',route:'disable',danger:true},enable:{title:'Enable account',operation:'user.enable',route:'enable'},suspend:{title:'Emergency suspension',operation:'user.emergency_suspend',route:'emergency-suspend',danger:true},reset:{title:'Reset password',operation:'user.credentials_reset',route:'reset-password'},override:{title:'Permission override',operation:'user.permission_override',route:'permission-overrides'}
  }
  const spec=actionSpecs[command]
  const permissions=useData<Permission[]>('/permissions',undefined,command==='override'&&system)
  function start(key:string){setChoice('');setPermission('');setEffect('INHERIT');setCommand(key)}
  return <><PageHeader title={u.displayName} actions={<><Badge value={u.status}/><ButtonLink to="/users">Employees</ButtonLink></>}/><div className="current-split">
    <div className="grid gap-4"><ProfilePanel path={path+'/profile'}/></div><div className="grid gap-4"><Panel><PanelHeader title="Account"/><PanelBody className="grid gap-2"><p className="text-xs text-muted">Username</p><p>{u.username}</p><p className="text-xs text-muted">Role</p><p>{u.roleName}</p><p className="text-xs text-muted">Unit</p><p>{u.unitName}</p><p className="text-xs text-muted break-all">{u.id}</p></PanelBody></Panel><Panel><PanelHeader title="Account actions"/><PanelBody className="grid gap-2">{Object.entries(actionSpecs).filter(([key,s])=>can(s.operation)&&(key==='enable'?u.status!=='ACTIVE':key==='disable'||key==='suspend'?u.status==='ACTIVE':true)).map(([key,s])=><Button key={key} variant={s.danger?'danger':'secondary'} onClick={()=>start(key)}>{s.title}</Button>)}{system&&<><Button onClick={()=>start('delegation')}>Replace delegation</Button><Button onClick={()=>start('scope')}>Replace administrative scope</Button></>}</PanelBody></Panel></div>
  </div>
  {spec&&<CommandDialog title={spec.title} operation={spec.operation} danger={spec.danger} valid={command==='role'||command==='unit'?!!choice:command==='reset'?choice.length>=12:command==='override'?!!permission.trim():true} onClose={()=>setCommand('')} perform={reason=>{
    const data={expectedVersion:u.version,reason}
    if(command==='override')return patch(path+'/permission-overrides',{...data,changes:[{permissionKey:permission.trim(),effect}]})
    return post(path+'/'+spec.route,{...data,...(command==='role'?{roleId:choice}:command==='unit'?{unitId:choice}:command==='reset'?{temporaryPassword:choice}:{})})
  }}>{command==='role'&&<RolePicker label="Destination role" operation="ROLE_DESTINATION" value={choice} change={setChoice}/>} {command==='unit'&&<UnitPicker operation="TRANSFER" value={choice} change={setChoice}/>} {command==='reset'&&<Input label="Temporary password" type="password" minLength={12} maxLength={128} value={choice} onChange={e=>setChoice(e.target.value)} autoComplete="new-password"/>}{command==='override'&&<>{system?<Select label="Permission" value={permission} onChange={e=>setPermission(e.target.value)}><option value="">Select permission</option>{permissions.data?.map(p=><option key={p.key}>{p.key}</option>)}</Select>:<Input label="Delegated permission key" value={permission} onChange={e=>setPermission(e.target.value)}/>}<Select label="Effect" value={effect} onChange={e=>setEffect(e.target.value)}>{effects.map(e=><option key={e}>{e}</option>)}</Select></>}</CommandDialog>}
  {command==='scope'&&<ScopeDialog path={path} version={u.version} close={()=>setCommand('')}/>}
  {command==='delegation'&&<DelegationDialog path={path} version={u.version} individual close={()=>setCommand('')}/>}
  </>
}
export function UnitsPage() {
  const {can}=useAuthority(),list=useList(),refresh=useRefresh()
  const data=useData<Paged<Unit>>('/units',{search:list.search||undefined,page:list.page,size:list.size})
  const [editing,setEditing]=useState<Unit|null>(null),[open,setOpen]=useState(false),[name,setName]=useState(''),[active,setActive]=useState(true),[busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  function start(u:Unit|null){setEditing(u);setName(u?.name||'');setActive(u?.active??true);setError(null);setOpen(true)}
  return <><PageHeader title="Units" actions={can('unit.manage')&&<Button variant="primary" onClick={()=>start(null)}>New unit</Button>}/><PagedTable list={list} data={data.data} headings={['Name','Status','']} rowKey={u=>u.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} render={u=><><td>{u.name}</td><td><Badge value={u.active?'ACTIVE':'INACTIVE'}/></td><td>{can('unit.manage')&&<Button size="compact" onClick={()=>start(u)}>Edit</Button>}</td></>}/>
    {open&&<Dialog open title={editing?'Edit unit':'New unit'} onClose={()=>{if(!busy)setOpen(false)}} footer={<><Button onClick={()=>setOpen(false)} disabled={busy}>Cancel</Button><Button variant="primary" loading={busy} disabled={!name.trim()} onClick={async()=>{setBusy(true);setError(null);try{if(editing)await patch('/units/'+editing.id,{expectedVersion:editing.version,name:name.trim(),active});else await post('/units',{name:name.trim()});await refresh();setOpen(false);toast.success('Unit saved')}catch(e){setError(e)}finally{setBusy(false)}}}>Save</Button></>}><div className="grid gap-3"><Input label="Name" value={name} maxLength={250} onChange={e=>setName(e.target.value)}/>{editing&&<label className="flex gap-2"><input type="checkbox" checked={active} onChange={e=>setActive(e.target.checked)}/>Active</label>}<ErrorLine error={error}/></div></Dialog>}</>
}
export function RolesPage() {
  const list=useList(),refresh=useRefresh()
  const data=useData<Paged<Role>>('/roles',{search:list.search||undefined,page:list.page,size:list.size})
  const [selected,setSelected]=useState<Role|null>(null),[open,setOpen]=useState(false),[name,setName]=useState(''),[key,setKey]=useState(''),[error,setError]=useState<unknown>(null),[busy,setBusy]=useState(false)
  const role=data.data?.items.find(r=>r.id===selected?.id)||selected
  return <><PageHeader title="Roles & Permissions" actions={<Button variant="primary" onClick={()=>{setName('');setKey('');setError(null);setOpen(true)}}>New role</Button>}/><PagedTable list={list} data={data.data} headings={['Role','Key','Status','']} rowKey={r=>r.id} pending={data.isPending} error={data.error} retry={()=>void data.refetch()} render={r=><><td>{r.displayName}</td><td>{r.key}</td><td><Badge value={r.active?'ACTIVE':'INACTIVE'}/></td><td><Button size="compact" onClick={()=>setSelected(r)}>Configure</Button></td></>}/>
  {role&&<div className="mt-4"><RoleDetail key={role.id+':'+role.version} role={role} close={()=>setSelected(null)}/></div>}
  {open&&<Dialog open title="New role" onClose={()=>{if(!busy)setOpen(false)}} footer={<><Button onClick={()=>setOpen(false)} disabled={busy}>Cancel</Button><Button loading={busy} variant="primary" disabled={!key.trim()||!name.trim()} onClick={async()=>{setBusy(true);setError(null);try{await post('/roles',{key:key.trim(),displayName:name.trim()});await refresh();setOpen(false);toast.success('Role created')}catch(e){setError(e)}finally{setBusy(false)}}}>Create</Button></>}><div className="grid gap-3"><Input label="Key" value={key} maxLength={100} onChange={e=>setKey(e.target.value)}/><Input label="Display name" value={name} maxLength={250} onChange={e=>setName(e.target.value)}/><ErrorLine error={error}/></div></Dialog>}</>
}
function RoleDetail({role,close}:{role:Role;close:()=>void}) {
  const path='/roles/'+role.id
  const data=useData<string[]>(path+'/permissions'),catalogue=useData<Permission[]>('/permissions')
  const [command,setCommand]=useState(''),[name,setName]=useState(role.displayName),[active,setActive]=useState(role.active)
  return <Panel><PanelHeader title={role.displayName} actions={<Button onClick={close}>Close</Button>}/><PanelBody className="grid gap-4"><div className="flex flex-wrap gap-2"><Button onClick={()=>setCommand('role')}>Edit role</Button><Button onClick={()=>setCommand('delegation')}>Replace delegation</Button></div>{data.isPending||catalogue.isPending||data.error||catalogue.error?<Loading error={data.error||catalogue.error} retry={()=>{void data.refetch();void catalogue.refetch()}}/>:data.data&&catalogue.data&&<RolePermissions key={role.version+':'+data.data.join(',')} role={role} current={data.data} catalogue={catalogue.data}/>}</PanelBody>
  {command==='role'&&<CommandDialog title="Update role" operation="system.role.update" valid={!!name.trim()} onClose={()=>setCommand('')} perform={reason=>patch(path,{expectedVersion:role.version,displayName:name.trim(),active,reason})}><Input label="Display name" value={name} onChange={e=>setName(e.target.value)}/><label className="flex gap-2"><input type="checkbox" checked={active} onChange={e=>setActive(e.target.checked)}/> Active</label></CommandDialog>}{command==='delegation'&&<DelegationDialog path={path} version={role.version} close={()=>setCommand('')}/>}</Panel>
}
function RolePermissions({role,current,catalogue}:{role:Role;current:string[];catalogue:Permission[]}) {
  const [selected,setSelected]=useState(current),[confirm,setConfirm]=useState(false)
  const changed=selected.slice().sort().join()!==current.slice().sort().join()
  return <div className="grid gap-3"><div className="grid gap-2 md:grid-cols-2 xl:grid-cols-3">{catalogue.map(p=><label key={p.key} className="flex items-center gap-2 rounded border border-line p-2"><input type="checkbox" checked={selected.includes(p.key)} onChange={e=>setSelected(old=>e.target.checked?[...old,p.key]:old.filter(k=>k!==p.key))}/>{p.key}</label>)}</div><Button variant="primary" disabled={!changed} onClick={()=>setConfirm(true)}>Save permissions</Button>{confirm&&<CommandDialog title="Replace role permissions" operation="system.role.permissions" onClose={()=>setConfirm(false)} perform={reason=>put('/roles/'+role.id+'/permissions',{expectedVersion:role.version,permissionKeys:selected,reason})}><p>Individual permission overrides are retained.</p></CommandDialog>}</div>
}
function ScopeDialog({path,version,close}:{path:string;version:number;close:()=>void}) {
  const [unitMode,setUnitMode]=useState('OWN_UNIT'),[workflowMode,setWorkflowMode]=useState('SELECTED_WORKFLOWS'),[units,setUnits]=useState(''),[workflows,setWorkflows]=useState(''),[confirm,setConfirm]=useState(false)
  return <CommandDialog title="Replace administrative scope" operation="system.scope.update" onClose={close} valid={confirm} perform={reason=>put(path+'/administrative-scope',{expectedVersion:version,unitMode,workflowMode,unitIds:unitMode==='OWN_AND_SELECTED'?units.split(/[\s,]+/).filter(Boolean):[],workflowIds:workflowMode==='SELECTED_WORKFLOWS'?workflows.split(/[\s,]+/).filter(Boolean):[],reason})}>
  <p className="text-warning">This replaces the complete scope. The current scope is not exposed by the account summary API.</p><Select label="Unit scope" value={unitMode} onChange={e=>setUnitMode(e.target.value)}>{['OWN_UNIT','OWN_AND_SELECTED','ALL_UNITS'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</Select>{unitMode==='OWN_AND_SELECTED'&&<Textarea label="Additional unit IDs" value={units} onChange={e=>setUnits(e.target.value)}/>}<Select label="Workflow scope" value={workflowMode} onChange={e=>setWorkflowMode(e.target.value)}>{['SELECTED_WORKFLOWS','ALL_WORKFLOWS'].map(s=><option key={s} value={s}>{humanize(s)}</option>)}</Select>{workflowMode==='SELECTED_WORKFLOWS'&&<Textarea label="Workflow IDs" value={workflows} onChange={e=>setWorkflows(e.target.value)}/>}<label className="flex gap-2"><input type="checkbox" checked={confirm} onChange={e=>setConfirm(e.target.checked)}/> Replace existing scope</label></CommandDialog>
}
type TargetRule={slot:AccountOperation;roleId:string;effect:string}
type Rule={key:string;effect:string}
function DelegationDialog({path,version,individual=false,close}:{path:string;version:number;individual?:boolean;close:()=>void}) {
  const [targets,setTargets]=useState<TargetRule[]>([]),[permissions,setPermissions]=useState<Rule[]>([]),[confirm,setConfirm]=useState(false)
  const catalogue=useData<Permission[]>('/permissions')
  const valid=confirm&&targets.every(t=>!!t.roleId.trim())&&permissions.every(p=>!!p.key)
  return <CommandDialog title="Replace delegation" operation="system.delegation.update" onClose={close} valid={valid} perform={reason=>put(path+'/delegation',{expectedVersion:version,targets,permissions,reason})}>
    <p className="text-warning">This replaces all delegation rules. Existing rules cannot be loaded from the current API. Include every rule to retain.</p>
    <h3 className="font-semibold">Role targets</h3>{targets.map((t,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><Select label="Operation" value={t.slot} onChange={e=>setTargets(old=>old.map((v,j)=>i===j?{...v,slot:e.target.value as AccountOperation}:v))}>{slots.map(s=><option key={s}>{s}</option>)}</Select><Input label="Role ID" value={t.roleId} onChange={e=>setTargets(old=>old.map((v,j)=>i===j?{...v,roleId:e.target.value}:v))}/>{individual&&<Select label="Effect" value={t.effect} onChange={e=>setTargets(old=>old.map((v,j)=>i===j?{...v,effect:e.target.value}:v))}>{effects.map(s=><option key={s}>{s}</option>)}</Select>}<Button onClick={()=>setTargets(old=>old.filter((_,j)=>j!==i))}>Remove</Button></div>)}<Button onClick={()=>setTargets(old=>[...old,{slot:'READ',roleId:'',effect:'ALLOW'}])}>Add target rule</Button>
    <h3 className="font-semibold">Delegated permissions</h3>{permissions.map((p,i)=><div key={i} className="grid gap-2 rounded border border-line p-2"><Select label="Permission" value={p.key} onChange={e=>setPermissions(old=>old.map((v,j)=>i===j?{...v,key:e.target.value}:v))}><option value="">Choose permission</option>{catalogue.data?.filter(p=>p.ordinarilyDelegable).map(p=><option key={p.key}>{p.key}</option>)}</Select>{individual&&<Select label="Effect" value={p.effect} onChange={e=>setPermissions(old=>old.map((v,j)=>i===j?{...v,effect:e.target.value}:v))}>{effects.map(s=><option key={s}>{s}</option>)}</Select>}<Button onClick={()=>setPermissions(old=>old.filter((_,j)=>j!==i))}>Remove</Button></div>)}<Button onClick={()=>setPermissions(old=>[...old,{key:'',effect:'ALLOW'}])}>Add permission rule</Button><label className="flex gap-2"><input type="checkbox" checked={confirm} onChange={e=>setConfirm(e.target.checked)}/> Replace all existing rules</label>
  </CommandDialog>
}
