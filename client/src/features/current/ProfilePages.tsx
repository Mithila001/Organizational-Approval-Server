import { LocalError } from '../../api/client'
import { useState } from 'react'
import { createPortal } from 'react-dom'
import { PasswordChange } from '../../auth/AuthPages'
import { api, fieldProblem, getApiProblem } from '../../api/client'
import { Button, Input, PageHeader, Panel, PanelBody, PanelHeader, ChoiceField, Textarea } from '../../components/ui'
import { Badge, downloadPrivate, ErrorLine, humanize, Loading, patch, useAuthority, useData, useRefresh } from './shared'
import { toast } from '../../components/toastStore'
import { useConfirm } from '../../components/useConfirm'

export type FieldType='SHORT_TEXT'|'LONG_TEXT'|'NUMBER'|'DATE'|'EMAIL'|'PHONE'|'BOOLEAN'|'SINGLE_SELECT'
export interface FieldDefinition {key:string;label:string;helpText:string|null;type:FieldType;required:boolean;allRoles:boolean;roleIds:string[];employeeVisible:boolean;employeeEditable:boolean;displayOrder:number;minimum:number|null;maximum:number|null;options:{key:string;label:string;active:boolean}[]}
export interface ProfileField {id:string;definition:FieldDefinition;state:string;version:number}
export interface FieldValue {field:ProfileField;value:string|number|boolean|null;editable:boolean;retained:boolean}
export interface EmployeeProfile {userId:string;displayName:string;version:number;fields:FieldValue[];missingRequiredFieldIds:string[];photoPresent:boolean}
export type Scalar=string|number|boolean|null
export function fieldValue(definition:FieldDefinition,value:string):Scalar {
  if(value==='')return null
  if(definition.type==='BOOLEAN')return value==='true'
  if(definition.type==='NUMBER'){
    if(!/^-?\d+(\.\d+)?$/.test(value))throw new LocalError('Enter a valid decimal number.')
    const number=Number(value)
    // Do not silently round a user's exact value in the browser.
    if(!Number.isFinite(number)||value.replace(/[^0-9]/g,'').replace(/^0+/,'').length>15)throw new LocalError('This editor supports up to 15 significant digits. Use a smaller value or the exact API client.')
    return number
  }
  return value
}
export function FieldInput({field,value,change,disabled=false,error}:{field:ProfileField;value:string;change:(v:string)=>void;disabled?:boolean;error?:string}) {
  const d=field.definition
  const common={label:d.label,required:d.required,value,disabled,error,hint:d.helpText||undefined}
  if(d.type==='BOOLEAN')return <ChoiceField {...common} onChange={change} options={[{"value":"","label":"Not set"},{"value":"true","label":"Yes"},{"value":"false","label":"No"}]}/>
  if(d.type==='SINGLE_SELECT')return <ChoiceField {...common} onChange={change} options={[{value:'',label:'Not set'},...d.options.filter(o=>o.active||o.key===value).map(o=>({value:o.key,label:o.label+(o.active?'':' (retired)'),disabled:!o.active}))]}/>
  if(d.type==='LONG_TEXT')return <Textarea {...common} rows={4} maxLength={4000} onChange={e=>change(e.target.value)}/>
  return <Input {...common} type={d.type==='DATE'?'date':d.type==='EMAIL'?'email':d.type==='PHONE'?'tel':'text'} inputMode={d.type==='NUMBER'?'decimal':undefined} maxLength={250} onChange={e=>change(e.target.value)}/>
}
export function AccountPage() {
  const {profile,system}=useAuthority()
  const [passwordOpen,setPasswordOpen]=useState(false)
  return <><PageHeader title="Account" actions={<Button onClick={()=>setPasswordOpen(true)}>Change password</Button>}/><Panel className="mb-4"><PanelBody className="flex items-center gap-4"><span className="grid size-12 shrink-0 place-items-center rounded-full bg-primary-soft font-bold text-primary">{profile?.displayName?.split(/\s+/).slice(0,2).map(n=>n[0]).join('')}</span><div><h2 className="font-semibold text-lg">{profile?.displayName}</h2><p className="text-muted">{profile?.username} · {system?'Super User':[profile?.roleName,profile?.unitName].filter(Boolean).join(' · ')}</p></div></PanelBody></Panel>{!system&&<ProfilePanel path="/me/profile" self/>}{passwordOpen&&<PasswordChange onClose={()=>setPasswordOpen(false)}/>}</>
}
export function ProfilePanel({path,self=false,saveTarget}:{path:string;self?:boolean;saveTarget?:HTMLElement|null}) {
  const data=useData<EmployeeProfile>(path)
  if(!data.data&&(data.isPending||data.error))return <Panel><Loading error={data.error} retry={()=>void data.refetch()}/></Panel>
  if(!data.data)return null
  return <>{data.error&&<div className="mb-2"><ErrorLine error={data.error}/><Button onClick={()=>void data.refetch()}>Retry refresh</Button></div>}<ProfileEditor key={data.data.userId} path={path} profile={data.data} self={self} saveTarget={saveTarget}/></>
}
function ProfileEditor({path,profile,self,saveTarget}:{path:string;profile:EmployeeProfile;self:boolean;saveTarget?:HTMLElement|null}) {
  const confirm=useConfirm()
  const refresh=useRefresh(),{can}=useAuthority()
  const editable=self||can('user.profile_edit')
  const [name,setName]=useState(profile.displayName)
  const [changes,setChanges]=useState<Record<string,string>>({})
  const [baseVersion,setBaseVersion]=useState(profile.version)
  const stale=profile.version>baseVersion
  const [busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  const [uncertain,setUncertain]=useState(false)
  async function save(){if(stale||busy||uncertain)return;setBusy(true);setError(null);try{const values:Record<string,Scalar>={};for(const f of profile.fields)if(f.editable&&Object.hasOwn(changes,f.field.id))values[f.field.id]=fieldValue(f.field.definition,changes[f.field.id]);const saved=await patch<EmployeeProfile>(path,{expectedVersion:baseVersion,...(name!==profile.displayName?{displayName:name}:{}),profileValues:values});setBaseVersion(saved.version);setChanges({});setName(saved.displayName);await refresh();toast.success('Profile saved')}catch(e){setError(e);const problem=getApiProblem(e);if(!(e instanceof LocalError)&&(!problem.status||problem.status>=500||problem.status===408))setUncertain(true);if(problem.code==='STALE_VERSION')await refresh()}finally{setBusy(false)}}
  async function photo(file:File|null){
    if(busy||uncertain)return
    setBusy(true);setError(null)
    try{
      if(file){
        const form=new FormData()
        form.append('file',file)
        await api.post(path+'/photo',form,{params:{expectedVersion:profile.version},timeout:90000})
      }else await api.delete(path+'/photo',{params:{expectedVersion:profile.version}})
      await refresh()
      toast.success(file?'Photo saved':'Photo removed')
    }catch(e){
      setError(e)
      const {code,status}=getApiProblem(e)
      if(code!=='SCANNER_UNAVAILABLE'&&(!status||status>=500||status===408))setUncertain(true)
    }finally{setBusy(false)}
  }
  return <Panel><PanelHeader title="Employee profile"/><PanelBody className="grid gap-4">
    {stale&&<div role="alert" className="rounded bg-warning-soft p-3 text-warning">The profile changed. Review your entries against the current profile. <Button onClick={()=>setBaseVersion(profile.version)}>Keep entries and review</Button></div>}
    {uncertain&&<p role="alert" className="text-warning">The result is uncertain. Review the current profile before saving again.</p>}
    {!!profile.missingRequiredFieldIds.length&&<div className="rounded bg-warning-soft p-3 text-warning">{profile.missingRequiredFieldIds.length} required profile field(s) missing.</div>}
    <div className="grid items-start gap-3 sm:grid-cols-2"><Input label="Display name" error={fieldProblem(error,'displayName')} maxLength={250} value={name} disabled={!editable||busy} onChange={e=>setName(e.target.value)}/>{profile.fields.map(f=><FieldInput key={f.field.id} field={f.field} error={editable&&f.editable?(fieldProblem(error,'profileValues.'+f.field.id)||(getApiProblem(error).fieldIds?.includes(f.field.id)?'This field requires attention.':undefined)):undefined} value={changes[f.field.id]??String(f.value??'')} disabled={!editable||!f.editable||busy} change={v=>setChanges(old=>({...old,[f.field.id]:v}))}/>)}</div>
    <div className="flex flex-wrap items-end gap-2 border-t border-line pt-3">{profile.photoPresent&&<Button onClick={async()=>{try{await downloadPrivate(path+'/photo','profile-photo')}catch(e){setError(e)}}}>Download photo</Button>}{editable&&<><label className="grid gap-1 text-xs text-muted">Replace photo<input type="file" className="ui-field" accept="image/png,image/jpeg" disabled={busy||uncertain} onChange={e=>{if(e.target.files?.[0])void photo(e.target.files[0]);e.target.value=''}}/></label>{profile.photoPresent&&<Button variant="danger" disabled={busy} onClick={async()=>{if(await confirm('Remove profile photograph?'))void photo(null)}}>Remove photo</Button>}</>}</div>
    <ErrorLine error={error}/>{editable&&(saveTarget?createPortal(<Button variant="primary" loading={busy} disabled={uncertain||stale||!name.trim()||(!Object.keys(changes).length&&name===profile.displayName)} onClick={()=>void save()}>Save profile</Button>,saveTarget):self&&<div className="flex justify-end"><Button variant="primary" loading={busy} disabled={uncertain||stale||!name.trim()||(!Object.keys(changes).length&&name===profile.displayName)} onClick={()=>void save()}>Save profile</Button></div>)}
  </PanelBody></Panel>
}
export function FieldState({state}:{state:string}){return <Badge value={humanize(state).toUpperCase()}/>}
