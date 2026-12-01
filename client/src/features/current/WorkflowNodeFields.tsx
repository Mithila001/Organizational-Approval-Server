import { Checkbox } from 'antd'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { SearchableSelect } from '../../components/SearchableSelect'
import { Button, ChoiceField, Input, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Badge, ErrorLine, get, humanize, Loading, useAuthority, useData } from './shared'
import { isDelivery, isStaffed, labels } from './graphModel'
import type { Action, GraphNode, Paged, StaffingChoice, StaffingLabels, StaffingRole } from './contracts'
import type { StaffingRecovery } from './workflowRecovery'

const actions:Action[]=['SUBMIT','VERIFY','APPROVE','REJECT']
function sameIds(a:string[],b:string[]){return a.length===b.length&&a.every(id=>b.includes(id))}

// Only missing selected IDs are resolved, using the existing scoped choice endpoint.
// Stop at the first response's bounded page count or once every requested label is found.
function useSelectedNames(path:string,params:object,ids:string[],enabled:boolean) {
  const {profile}=useAuthority()
  const wanted=[...new Set(ids)].sort()
  return useQuery({
    queryKey:['current',profile?.id,path,'selected-labels',params,wanted],
    enabled:!!profile&&enabled&&wanted.length>0,
    staleTime:0,
    queryFn:async({signal})=>{
      const missing=new Set(wanted),names:Record<string,string>={}
      let limit=1
      for(let page=0;page<limit&&missing.size;page++){
        const result=await get<Paged<StaffingRole>>(path,{...params,page,size:100},signal)
        if(page===0)limit=Math.max(1,result.totalPages)
        for(const item of result.items)if(missing.delete(item.id))names[item.id]=item.displayName
        if(page+1>=result.totalPages)break
      }
      return names
    }
  })
}

interface NodeFieldsProps {
  node:GraphNode;workflowId:string;versionId:string;checkpointId?:string
  editable:boolean;locked:boolean;assigned?:StaffingLabels;knownNames:Record<string,string>
  rememberNames:(names:Record<string,string>)=>void
  apply:(node:GraphNode)=>void;rename:(value:string)=>void;endRename:()=>void
  replace?:(users:string[])=>void
  pendingData:StaffingRecovery|null;setPendingData:(value:StaffingRecovery|null)=>void
  navigationBlocked:boolean
}

export function NodeFields({node,workflowId,versionId,checkpointId,editable,locked,assigned,knownNames,rememberNames,apply,rename,endRename,replace,pendingData,setPendingData,navigationBlocked}:NodeFieldsProps) {
  const [open,setOpen]=useState(!!pendingData)
  const writable=editable&&!locked&&!open
  const roleName=node.requiredRoleId?knownNames[node.requiredRoleId]:undefined
  const retained=assigned?.roleId===node.requiredRoleId?assigned?.occupants.filter(o=>!o.eligible&&node.occupants.includes(o.id))||[]:[]
  const change=(patch:Partial<GraphNode>)=>{if(writable)apply({...node,...patch})}
  return <div className="grid gap-3">
    <h2 className="font-semibold">{labels[node.checkpoint.type]}</h2>
    <Input label="Name" error={!node.label.trim()?'Name is required.':undefined} value={node.label} maxLength={250} disabled={!writable} onChange={e=>rename(e.target.value)} onBlur={endRename}/>
    {isStaffed(node.checkpoint.type)&&<div className="grid gap-2">
      <h3 className="font-semibold">Staffing</h3>
      <p className="text-xs">Required role: {node.requiredRoleId?(roleName||'Name not resolved'):'Not selected'}</p>
      <p className="text-xs">Occupants: {node.occupants.length||'None'}</p>
      {node.occupants.length>0&&<ul className="grid max-h-28 gap-1 overflow-y-auto text-xs">
        {node.occupants.map(id=><li key={id} className="flex flex-wrap items-center justify-between gap-1"><span>{knownNames[id]||'Name not resolved'}</span>{retained.some(o=>o.id===id)&&<Badge value="INELIGIBLE"/>}</li>)}
      </ul>}
      {retained.length>0&&<p className="text-xs text-warning">{retained.length} retained assignment{retained.length===1?'':'s'} ineligible in the saved configuration.</p>}
      {(editable||replace)&&<Button disabled={locked} onClick={()=>setOpen(true)}>{replace?'Replace staffing':'Configure staffing'}</Button>}
      {pendingData&&!open&&<div className="grid gap-2 rounded border border-warning p-2">
        <p className="text-xs">Pending staffing: {pendingData.occupants.length} selected</p>
        {replace&&<Button variant="primary" disabled={locked} onClick={()=>replace(pendingData.occupants)}>Continue replacement</Button>}
        <Button disabled={locked} onClick={()=>setPendingData(null)}>Discard staffing changes</Button>
      </div>}
    </div>}
    {node.checkpoint.type==='HUMAN'&&<>
      <div className="grid gap-1"><span className="font-medium">Actions</span>{actions.map(a=><Checkbox key={a} disabled={!writable} checked={node.checkpoint.actions.includes(a)} onChange={e=>change({checkpoint:{...node.checkpoint,actions:e.target.checked?[...node.checkpoint.actions,a]:node.checkpoint.actions.filter(v=>v!==a)}})}>{humanize(a)}</Checkbox>)}</div>
      <Checkbox checked={node.editingEnabled} disabled={!writable} onChange={e=>change({editingEnabled:e.target.checked})}>Enable content editing</Checkbox>
    </>}
    {isDelivery(node.checkpoint.type)&&<>
      <ChoiceField label="Reference" disabled={!writable} value={node.referenceMode||''} onChange={value=>change({referenceMode:(value||null) as GraphNode['referenceMode']})} options={[...(node.checkpoint.type==='WORKFLOW_NOTIFICATION'?[{value:'',label:'Notification only'}]:[]),{value:'SNAPSHOT',label:'Fixed snapshot'},{value:'LIVE',label:'Live reference'}]}/>
      <ChoiceField label="Acknowledgement" disabled={!writable} value={node.acknowledgementMode||'INFORMATIONAL'} onChange={value=>change({acknowledgementMode:value as GraphNode['acknowledgementMode']})} options={[{value:'INFORMATIONAL',label:'Informational'},{value:'PERSONAL',label:'Personal'}]}/>
    </>}
    {node.checkpoint.type==='PASSIVE_DELIVERY'&&<Input label="Recipient limit" type="number" min={0} max={100} value={node.checkpoint.recipientLimit} disabled={!writable} onChange={e=>change({checkpoint:{...node.checkpoint,recipientLimit:Number(e.target.value)}})}/>}
    {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<Textarea label="Recipient selector (JSON)" value={node.recipientSelector||''} rows={4} disabled={!writable} onChange={e=>change({recipientSelector:e.target.value})} helperText="Supported: originatingCreator, actualParticipants, accountIds, roleIds"/>}
    {open&&(editable||replace)&&<StaffingDialog node={node} workflowId={workflowId} versionId={versionId} checkpointId={checkpointId} editable={editable} locked={locked} hidden={navigationBlocked} initial={pendingData} assigned={assigned} knownNames={knownNames}
      updatePending={setPendingData} close={()=>setOpen(false)} commit={(selection,names)=>{
        rememberNames(names)
        if(editable){apply({...node,requiredRoleId:selection.roleId,occupants:selection.occupants});setPendingData(null)}
        else{setPendingData(selection);replace?.(selection.occupants)}
        setOpen(false)
      }}/>}
  </div>
}

interface StaffingDialogProps {
  node:GraphNode;workflowId:string;versionId:string;checkpointId?:string;editable:boolean;locked:boolean;hidden:boolean
  initial:StaffingRecovery|null;assigned?:StaffingLabels;knownNames:Record<string,string>
  updatePending:(value:StaffingRecovery|null)=>void;close:()=>void
  commit:(value:StaffingRecovery,names:Record<string,string>)=>void
}

function StaffingDialog({node,workflowId,versionId,checkpointId,editable,locked,hidden,initial,assigned,knownNames,updatePending,close,commit}:StaffingDialogProps) {
  const {system,can}=useAuthority(),allowed=!system&&can('workflow.staffing_manage')
  const [role,setRole]=useState(initial?initial.roleId:node.requiredRoleId)
  const [occupants,setOccupants]=useState(initial?initial.occupants:node.occupants)
  const [search,setSearch]=useState(''),[page,setPage]=useState(0),[roleSearch,setRoleSearch]=useState(''),[rolePage,setRolePage]=useState(0)
  const [chosen,setChosen]=useState<Record<string,string>>({})
  const path='/workflows/'+workflowId+'/versions/'+versionId+'/staffing'
  const params=editable?{roleId:role||undefined,type:node.checkpoint.type,actions:node.checkpoint.actions.join(',')||undefined,editing:node.editingEnabled}:{checkpointId}
  const roles=useData<Paged<StaffingRole>>(path+'/roles',{search:roleSearch||undefined,page:rolePage,size:20},!system&&editable)
  const users=useData<Paged<StaffingChoice>>(path+'/choices',{...params,search:search.trim()||undefined,page,size:20},allowed&&!!role&&(editable||!!checkpointId))
  const names={...knownNames,...chosen}
  for(const item of roles.error?[]:roles.data?.items||[])names[item.id]=item.displayName
  for(const item of users.error?[]:users.data?.items||[])names[item.id]=item.displayName
  const missingRole=role&&!names[role]?[role]:[]
  const missingUsers=occupants.filter(id=>!names[id])
  const roleLookup=useSelectedNames(path+'/roles',{},missingRole,!system&&editable)
  const userLookup=useSelectedNames(path+'/choices',params,missingUsers,allowed&&!!role&&(editable||!!checkpointId))
  const resolved={...names,...(roleLookup.error?{}:roleLookup.data),...(userLookup.error?{}:userLookup.data)}
  const changed=role!==node.requiredRoleId||!sameIds(occupants,node.occupants)
  const roleError=editable&&!!roles.error
  function update(nextRole:string|null,nextOccupants:string[]){
    setRole(nextRole);setOccupants(nextOccupants)
    updatePending(nextRole!==node.requiredRoleId||!sameIds(nextOccupants,node.occupants)?{key:node.checkpoint.key,roleId:nextRole,occupants:nextOccupants}:null)
  }
  function cancel(){
    if(changed&&!window.confirm('Discard staffing changes?'))return
    updatePending(null);close()
  }
  const canApply=!!role&&changed&&!locked&&!roleError&&(allowed||editable&&occupants.length===0&&node.occupants.length===0)
  return <Dialog open={!hidden} title={editable?'Configure staffing':'Replace staffing'} width={800} onClose={cancel} footer={<>
    <Button onClick={cancel}>Cancel</Button>
    <Button variant="primary" disabled={!canApply} onClick={()=>{
      const selectedNames:Record<string,string>={}
      for(const id of [role!,...occupants])if(resolved[id])selectedNames[id]=resolved[id]
      commit({key:node.checkpoint.key,roleId:role,occupants},selectedNames)
    }}>{editable?'Apply staffing':'Continue'}</Button>
  </>}>
    <div className="grid max-h-[65dvh] gap-3 overflow-auto pr-1">
      {editable?<SearchableSelect label="Required role" value={role||''} selectedLabel={role?resolved[role]:undefined}
        options={(roles.data?.items||[]).map(r=>({id:r.id,label:r.displayName}))} search={roleSearch}
        onSearch={v=>{setRoleSearch(v);setRolePage(0)}} onChange={id=>{
          if(locked||id===role)return
          if(occupants.length&&!window.confirm('Changing role removes the selected occupants. Continue?'))return
          if(resolved[id])setChosen(old=>({...old,[id]:resolved[id]}))
          update(id||null,[]);setPage(0)
        }} page={rolePage} totalPages={roles.data?.totalPages||0} onPage={setRolePage} loading={roles.isPending} error={roleError}
      />:<p>Required role: <strong>{role?resolved[role]||'Name not resolved':'Not selected'}</strong> (fixed)</p>}
      <ErrorLine error={roleLookup.error||userLookup.error}/>
      <div className="flex items-center justify-between"><strong>Occupants</strong><span>{occupants.length} selected</span></div>
      <Input label="Search employees" hideLabel placeholder="Search employees" value={search} disabled={!allowed||locked} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
      {!role?<p className="text-muted">Select a role first.</p>:!allowed?null:users.isPending||users.error?<Loading error={users.error} retry={()=>void users.refetch()}/>:<>
        <div className="grid max-h-60 gap-1 overflow-auto">{users.data?.items.map(u=><Checkbox key={u.id} disabled={locked||occupants.length>=100&&!occupants.includes(u.id)} checked={occupants.includes(u.id)} onChange={e=>{
          setChosen(old=>({...old,[u.id]:u.displayName}))
          update(role,e.target.checked?[...occupants,u.id]:occupants.filter(id=>id!==u.id))
        }}><span>{u.displayName}</span><span className="ml-2 text-xs text-muted">{u.username} · {u.unitName}</span></Checkbox>)}
          {!users.data?.items.length&&<p className="text-muted">No matching eligible employees.</p>}
        </div>
        <div className="flex items-center justify-end gap-2"><Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><span>{page+1} / {Math.max(1,users.data?.totalPages||0)}</span><Button disabled={page+1>=(users.data?.totalPages||0)} onClick={()=>setPage(p=>p+1)}>Next</Button></div>
      </>}
      {!!occupants.length&&<div className="grid gap-1"><strong>Selected</strong>{occupants.map(id=>{
        const retained=assigned?.roleId===role?assigned?.occupants.find(o=>o.id===id):undefined
        const current=users.data?.items.some(u=>u.id===id)||!!userLookup.data?.[id]
        return <div key={id} className="flex flex-wrap items-center justify-between gap-2 rounded border border-line p-2">
          <span>{resolved[id]||(userLookup.isFetching?'Resolving name…':'Name not resolved')}</span>
          <div className="flex items-center gap-2">
            {retained&&!retained.eligible&&!current&&<Badge value="INELIGIBLE"/>}
            <Button size="compact" disabled={locked||!allowed} onClick={()=>update(role,occupants.filter(value=>value!==id))}>Remove</Button>
          </div>
        </div>
      })}</div>}
      {!allowed&&<p role="alert" className="text-warning">You do not have permission to manage staffing.</p>}
      <p className="text-xs text-muted">The server checks eligibility and coverage when staffing is saved.</p>
    </div>
  </Dialog>
}
