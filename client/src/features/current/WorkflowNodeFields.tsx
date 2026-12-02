import { App, Checkbox, Modal, Select, Steps, Table, Tag } from 'antd'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, ChoiceField, Input, Textarea } from '../../components/ui'
import { Badge, ErrorLine, get, humanize, useAuthority, useData } from './shared'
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
  apply:(node:GraphNode,done?:()=>void)=>void;rename:(value:string)=>void;endRename:()=>void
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
    {isDelivery(node.checkpoint.type)&&<>
      <ChoiceField label="Reference" disabled={!writable} value={node.referenceMode||''} onChange={value=>change({referenceMode:(value||null) as GraphNode['referenceMode']})} options={[...(node.checkpoint.type==='WORKFLOW_NOTIFICATION'?[{value:'',label:'Notification only'}]:[]),{value:'SNAPSHOT',label:'Fixed snapshot'},{value:'LIVE',label:'Live reference'}]}/>
      <ChoiceField label="Acknowledgement" disabled={!writable} value={node.acknowledgementMode||'INFORMATIONAL'} onChange={value=>change({acknowledgementMode:value as GraphNode['acknowledgementMode']})} options={[{value:'INFORMATIONAL',label:'Informational'},{value:'PERSONAL',label:'Personal'}]}/>
    </>}
    {node.checkpoint.type==='PASSIVE_DELIVERY'&&<Input label="Recipient limit" type="number" min={0} max={100} value={node.checkpoint.recipientLimit} disabled={!writable} onChange={e=>change({checkpoint:{...node.checkpoint,recipientLimit:Number(e.target.value)}})}/>}
    {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<Textarea label="Recipient selector (JSON)" value={node.recipientSelector||''} rows={4} disabled={!writable} onChange={e=>change({recipientSelector:e.target.value})} helperText="Supported: originatingCreator, actualParticipants, accountIds, roleIds"/>}
    {open&&(editable||replace)&&<StaffingDialog node={node} workflowId={workflowId} versionId={versionId} checkpointId={checkpointId} editable={editable} locked={locked} hidden={navigationBlocked} initial={pendingData} assigned={assigned} knownNames={knownNames}
      updatePending={setPendingData} close={()=>setOpen(false)} commit={(selection,names)=>{
        rememberNames(names)
        if(editable)apply({...node,requiredRoleId:selection.roleId,occupants:selection.occupants,checkpoint:{...node.checkpoint,actions:selection.actions||node.checkpoint.actions},editingEnabled:selection.editingEnabled??node.editingEnabled},()=>{setPendingData(null);setOpen(false)})
        else{setPendingData(selection);replace?.(selection.occupants);setOpen(false)}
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
  const {modal}=App.useApp()
  const [step,setStep]=useState(editable?0:1)
  const [role,setRole]=useState(initial?initial.roleId:node.requiredRoleId)
  const [occupants,setOccupants]=useState(initial?initial.occupants:node.occupants)
  const [selectedActions,setSelectedActions]=useState(initial?.actions||node.checkpoint.actions)
  const [editing,setEditing]=useState(initial?.editingEnabled??node.editingEnabled)
  const [search,setSearch]=useState(''),[page,setPage]=useState(0),[roleSearch,setRoleSearch]=useState(''),[rolePage,setRolePage]=useState(0)
  const [eligibility,setEligibility]=useState('all'),[sort,setSort]=useState('name'),[direction,setDirection]=useState('ASC')
  const [chosen,setChosen]=useState<Record<string,string>>({})
  const path='/workflows/'+workflowId+'/versions/'+versionId+'/staffing'
  const params=editable?{roleId:role||undefined,type:node.checkpoint.type,actions:selectedActions.join(',')||undefined,editing}:{checkpointId}
  const validActions=node.checkpoint.type!=='HUMAN'||selectedActions.length>0
  const roles=useData<Paged<StaffingRole>>(path+'/roles',{type:node.checkpoint.type,actions:selectedActions.join(',')||undefined,editing,search:roleSearch||undefined,page:rolePage,size:20},!system&&editable&&validActions)
  const users=useData<Paged<StaffingChoice>>(path+'/choices',{...params,includeIneligible:true,eligibility,sort,direction,search:search.trim()||undefined,page,size:20},allowed&&!!role&&(editable||!!checkpointId)&&validActions)
  const names={...knownNames,...chosen}
  for(const item of roles.error?[]:roles.data?.items||[])names[item.id]=item.displayName
  for(const item of users.error?[]:users.data?.items||[])names[item.id]=item.displayName
  const missingRole=role&&!names[role]?[role]:[]
  const missingUsers=occupants.filter(id=>!names[id])
  const roleLookup=useSelectedNames(path+'/roles',{},missingRole,!system&&editable)
  const userLookup=useSelectedNames(path+'/choices',params,missingUsers,allowed&&!!role&&(editable||!!checkpointId)&&validActions)
  const resolved={...names,...(roleLookup.error?{}:roleLookup.data),...(userLookup.error?{}:userLookup.data)}
  const changed=role!==node.requiredRoleId||!sameIds(occupants,node.occupants)||!sameIds(selectedActions,node.checkpoint.actions)||editing!==node.editingEnabled
  const roleError=editable&&!!roles.error
  function update(nextRole:string|null,nextOccupants:string[],nextActions=selectedActions,nextEditing=editing){
    setRole(nextRole);setOccupants(nextOccupants)
    setSelectedActions(nextActions);setEditing(nextEditing)
    updatePending(nextRole!==node.requiredRoleId||!sameIds(nextOccupants,node.occupants)||!sameIds(nextActions,node.checkpoint.actions)||nextEditing!==node.editingEnabled?{key:node.checkpoint.key,roleId:nextRole,occupants:nextOccupants,actions:nextActions,editingEnabled:nextEditing}:null)
  }
  function cancel(){
    if(changed){modal.confirm({title:'Discard staffing changes?',onOk:()=>{updatePending(null);close()}});return}
    updatePending(null);close()
  }
  const canApply=(!!role||editable&&occupants.length===0)&&changed&&!locked&&!roleError&&(allowed||editable&&occupants.length===0&&node.occupants.length===0)
  return <Modal open={!hidden} title={editable?'Configure staffing':'Replace staffing'} width="80vw" centered onCancel={cancel} mask={{closable:false}} styles={{body:{height:'calc(80vh - 140px)',overflowY:'auto'}}} footer={<div className="flex items-center gap-4"><Steps className="flex-1" size="small" current={step} items={[{title:'Role'},{title:'Employees'}]}/><Button onClick={cancel}>Cancel</Button>{editable&&step===1&&<Button onClick={()=>setStep(0)}>Back</Button>}{step===0?<Button variant="primary" onClick={()=>setStep(1)}>Next</Button>:<Button variant="primary" disabled={!canApply} onClick={()=>{
    const selectedNames:Record<string,string>={}
    for(const id of [role,...occupants])if(id&&resolved[id])selectedNames[id]=resolved[id]
    commit({key:node.checkpoint.key,roleId:role,occupants,actions:selectedActions,editingEnabled:editing},selectedNames)
  }}>{editable?'Apply staffing':'Continue'}</Button>}</div>}>
    {step===0?<div className="grid gap-3">
      <Input label="Search roles" value={roleSearch} onChange={e=>{setRoleSearch(e.target.value);setRolePage(0)}}/>
      {!validActions&&<p role="alert" className="text-warning">Choose an action in the employee step before checking role availability.</p>}
      <ErrorLine error={roles.error}/>
      <Table<StaffingRole> rowKey="id" size="small" loading={roles.isFetching} dataSource={roles.data?.items||[]} pagination={{current:rolePage+1,pageSize:20,total:roles.data?.totalItems||0,onChange:p=>setRolePage(p-1),showSizeChanger:false}} rowSelection={{type:'radio',selectedRowKeys:role?[role]:[],getCheckboxProps:r=>({disabled:locked||!r.active}),onChange:(_,rows)=>{
        const next=rows[0];if(!next||next.id===role)return
        const select=()=>{setChosen(old=>({...old,[next.id]:next.displayName}));update(next.id,[]);setPage(0)}
        if(occupants.length)modal.confirm({title:'Changing role removes the selected occupants. Continue?',onOk:select});else select()
      }}} columns={[
        {title:'Role',dataIndex:'displayName'},
        {title:'Availability',render:(_,r)=><Badge value={!r.active?'INACTIVE':!allowed?'RESTRICTED':r.eligibleCount?'AVAILABLE':'UNAVAILABLE'}/>},
        {title:'Eligible employees',render:(_,r)=>allowed?r.eligibleCount:'Restricted'},
        {title:'Units',render:(_,r)=>allowed?r.units.map(u=><Tag key={u.id}>{u.name} ({u.count})</Tag>):'Restricted'}
      ]}/>
    </div>:<div className="grid gap-3">
      <p>Required role: <strong>{role?resolved[role]||'Name not resolved':'Not selected'}</strong></p>
      {node.checkpoint.type==='HUMAN'&&<div className="flex flex-wrap items-center gap-3"><strong>Actions</strong>{actions.map(a=><Checkbox key={a} disabled={!editable||locked} checked={selectedActions.includes(a)} onChange={e=>update(role,occupants,e.target.checked?[...selectedActions,a]:selectedActions.filter(v=>v!==a))}>{humanize(a)}</Checkbox>)}<Checkbox checked={editing} disabled={!editable||locked} onChange={e=>update(role,occupants,selectedActions,e.target.checked)}>Enable content editing</Checkbox></div>}
      <ErrorLine error={roleLookup.error||userLookup.error}/>
      <Input label="Search employees" value={search} disabled={!allowed||locked} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
      <div className="flex flex-wrap gap-2"><Select aria-label="Eligibility" value={eligibility} onChange={v=>{setEligibility(v);setPage(0)}} options={[{value:'all',label:'All availability'},{value:'eligible',label:'Eligible'},{value:'ineligible',label:'Ineligible'}]}/><Select aria-label="Sort employees" value={sort} onChange={v=>{setSort(v);setPage(0)}} options={[{value:'name',label:'Name'},{value:'username',label:'Username'},{value:'unit',label:'Unit'}]}/><Select aria-label="Sort direction" value={direction} onChange={v=>{setDirection(v);setPage(0)}} options={[{value:'ASC',label:'Ascending'},{value:'DESC',label:'Descending'}]}/></div>
      {!allowed?<p role="alert" className="text-warning">You do not have permission to manage staffing.</p>:<>
        <ErrorLine error={users.error}/>
        <Table<StaffingChoice> rowKey="id" size="small" loading={users.isFetching} dataSource={users.data?.items||[]} pagination={{current:page+1,pageSize:20,total:users.data?.totalItems||0,onChange:p=>setPage(p-1),showSizeChanger:false}} rowSelection={{selectedRowKeys:occupants,preserveSelectedRowKeys:true,getCheckboxProps:u=>({disabled:locked||(!u.eligible&&!occupants.includes(u.id))||occupants.length>=100&&!occupants.includes(u.id)}),onSelect:(u,selected)=>{setChosen(old=>({...old,[u.id]:u.displayName}));update(role,selected?[...occupants,u.id]:occupants.filter(id=>id!==u.id))},onSelectAll:(selected,_,changedRows)=>{setChosen(old=>({...old,...Object.fromEntries(changedRows.map(u=>[u.id,u.displayName]))}));const ids=new Set(changedRows.map(u=>u.id));update(role,selected?[...new Set([...occupants,...ids])].slice(0,100):occupants.filter(id=>!ids.has(id)))}}} columns={[
          {title:'Employee',render:(_,u)=><><strong>{u.displayName}</strong><div className="text-xs text-muted">{u.username}</div></>},
          {title:'Unit',dataIndex:'unitName'},
          {title:'Availability',render:(_,u)=><><Badge value={u.eligible?'AVAILABLE':'INELIGIBLE'}/>{u.reasons.map(reason=><div className="text-xs" key={reason}>{reason}</div>)}</>},
          {title:'Letter permissions',render:(_,u)=><><span>{u.capabilities.map(humanize).join(', ')||'None'}</span>{!u.fullCapabilitiesVisible&&<div className="text-xs text-muted">Required permissions shown</div>}</>}
        ]}/>
      </>}
      {!!occupants.length&&<div className="grid gap-1"><strong>{occupants.length} selected</strong>{occupants.map(id=>{
        const current=users.data?.items.find(u=>u.id===id)
        const saved=assigned?.roleId===role&&sameIds(selectedActions,node.checkpoint.actions)&&editing===node.editingEnabled?assigned.occupants.find(o=>o.id===id):undefined
        return <div key={id} className="flex items-center justify-between gap-2"><span>{resolved[id]||'Name not resolved'} {(current?!current.eligible:saved&&!saved.eligible)&&<Badge value="INELIGIBLE"/>}</span><Button size="compact" disabled={locked||!allowed} onClick={()=>update(role,occupants.filter(value=>value!==id))}>Remove</Button></div>
      })}</div>}
      <p className="text-xs text-muted">The server checks eligibility and coverage when staffing is saved.</p>
    </div>}
  </Modal>
}
