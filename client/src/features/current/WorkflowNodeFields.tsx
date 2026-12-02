import { App, Checkbox, Modal, Select, Steps, Table, Tag, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, ChoiceField, Input, Textarea } from '../../components/ui'
import { SearchableSelect } from '../../components/SearchableSelect'
import { Badge, ErrorLine, get, humanize, useAuthority } from './shared'
import { checkedSelection, invalidSelectedIds, readStaffingChoices, readStaffingRoles, requiredPermissions, staffingLimit } from './staffingModel'
import { isDelivery, isStaffed, labels, nodeDescriptions } from './graphModel'
import type { Action, GraphNode, StaffingChoice, StaffingLabels, StaffingRole } from './contracts'
import type { StaffingRecovery } from './workflowRecovery'

const actions:Action[]=['SUBMIT','VERIFY','APPROVE','REJECT']
function sameIds(a:string[],b:string[]){return a.length===b.length&&a.every(id=>b.includes(id))}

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
  const {can}=useAuthority()
  const {modal}=App.useApp()
  const mayConfigure=editable&&(!node.occupants.length||can('workflow.staffing_manage'))
  const [open,setOpen]=useState(!!pendingData)
  const writable=editable&&!locked&&!open
  const roleName=node.requiredRoleId?knownNames[node.requiredRoleId]:undefined
  const retained=assigned?.roleId===node.requiredRoleId?assigned?.occupants.filter(o=>!o.eligible&&node.occupants.includes(o.id))||[]:[]
  const change=(patch:Partial<GraphNode>)=>{if(writable)apply({...node,...patch})}
  return <div className="grid gap-3">
    <div className="flex items-center gap-2"><h2 className="font-semibold">{labels[node.checkpoint.type]}</h2><Tooltip title={nodeDescriptions[node.checkpoint.type]} trigger={['hover','focus']}><button type="button" className="current-node-help" aria-label={'About '+labels[node.checkpoint.type]}><CircleHelp size={16}/></button></Tooltip></div>
    <Input label="Name" error={!node.label.trim()?'Name is required.':undefined} value={node.label} maxLength={250} disabled={!writable} onChange={e=>rename(e.target.value)} onBlur={endRename}/>
    {isStaffed(node.checkpoint.type)&&<div className="grid gap-2">
      <h3 className="font-semibold">Staffing</h3>
      <p className="text-xs">Required role: {node.requiredRoleId?(roleName||'Name not resolved'):'Not selected'}</p>
      <p className="text-xs">Occupants: {node.occupants.length||'None'}</p>
      {node.occupants.length>0&&<ul className="grid max-h-28 gap-1 overflow-y-auto text-xs">
        {node.occupants.map(id=><li key={id} className="flex flex-wrap items-center justify-between gap-1"><span>{knownNames[id]||'Name not resolved'}</span>{retained.some(o=>o.id===id)&&<Badge value="INELIGIBLE"/>}</li>)}
      </ul>}
      {retained.length>0&&<p className="text-xs text-warning">{retained.length} retained assignment{retained.length===1?'':'s'} ineligible in the saved configuration.</p>}
      {(mayConfigure||replace)&&<Button disabled={locked} onClick={()=>setOpen(true)}>{replace?'Replace staffing':'Configure staffing'}</Button>}
      {editable&&!mayConfigure&&<p className="text-xs text-muted">Staffing permission is required to change these assignments.</p>}
      {node.checkpoint.type==='HUMAN'&&<p className="text-xs text-muted">Actions: {node.checkpoint.actions.map(humanize).join(', ')||'Not selected'}{node.editingEnabled?' · Content editing':''}</p>}
      {pendingData&&!open&&<div className="grid gap-2 rounded border border-warning p-2">
        <p className="text-xs">Pending staffing: {pendingData.occupants.length} selected</p>
        {replace&&<Button variant="primary" disabled={locked} onClick={()=>replace(pendingData.occupants)}>Continue replacement</Button>}
        <Button disabled={locked} onClick={()=>modal.confirm({title:'Discard staffing changes?',content:'Your pending staffing changes will be lost.',okText:'Discard',okButtonProps:{danger:true},cancelText:'Keep editing',onOk:()=>setPendingData(null)})}>Discard staffing changes</Button>
      </div>}
    </div>}
    {isDelivery(node.checkpoint.type)&&<>
      <ChoiceField label="Reference" disabled={!writable} value={node.referenceMode||''} onChange={value=>change({referenceMode:(value||null) as GraphNode['referenceMode']})} options={[...(node.checkpoint.type==='WORKFLOW_NOTIFICATION'?[{value:'',label:'Notification only'}]:[]),{value:'SNAPSHOT',label:'Fixed snapshot'},{value:'LIVE',label:'Live reference'}]}/>
      <ChoiceField label="Acknowledgement" disabled={!writable} value={node.acknowledgementMode||'INFORMATIONAL'} onChange={value=>change({acknowledgementMode:value as GraphNode['acknowledgementMode']})} options={[{value:'INFORMATIONAL',label:'Informational'},{value:'PERSONAL',label:'Personal'}]}/>
    </>}
    {node.checkpoint.type==='PASSIVE_DELIVERY'&&<Input label="Recipient limit" type="number" min={0} max={100} value={node.checkpoint.recipientLimit} disabled={!writable} onChange={e=>change({checkpoint:{...node.checkpoint,recipientLimit:Number(e.target.value)}})}/>}
    {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<Textarea label="Recipient selector (JSON)" value={node.recipientSelector||''} rows={4} disabled={!writable} onChange={e=>change({recipientSelector:e.target.value})} helperText="Supported: originatingCreator, actualParticipants, accountIds, roleIds"/>}
    {open&&(mayConfigure||replace)&&<StaffingDialog node={node} workflowId={workflowId} versionId={versionId} checkpointId={checkpointId} editable={editable} locked={locked} hidden={navigationBlocked} initial={pendingData} assigned={assigned} knownNames={knownNames}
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
  const {profile,system,can}=useAuthority(),allowed=!system&&can('workflow.staffing_manage')
  const {modal}=App.useApp()
  const [step,setStep]=useState(editable?0:1)
  const [role,setRole]=useState(initial?initial.roleId:node.requiredRoleId)
  const [occupants,setOccupants]=useState(initial?initial.occupants:node.occupants)
  const [selectedActions,setSelectedActions]=useState(initial?.actions||node.checkpoint.actions)
  const [editing,setEditing]=useState(initial?.editingEnabled??node.editingEnabled)
  const [search,setSearch]=useState(''),[unitSearch,setUnitSearch]=useState(''),[unitQuery,setUnitQuery]=useState(''),[unitPage,setUnitPage]=useState(0)
  const [page,setPage]=useState(0),[roleSearch,setRoleSearch]=useState(''),[rolePage,setRolePage]=useState(0)
  const [eligibility,setEligibility]=useState('all'),[sort,setSort]=useState('name'),[direction,setDirection]=useState('ASC')
  const [chosen,setChosen]=useState<Record<string,string>>({})
  const path='/workflows/'+workflowId+'/versions/'+versionId+'/staffing'
  const type=node.checkpoint.type
  const prospective={type,actions:selectedActions.join(',')||undefined,editing}
  const params=editable?{...prospective,roleId:role||undefined}:{checkpointId}
  const validActions=type!=='HUMAN'||selectedActions.length>0
  const limit=staffingLimit(type,node.checkpoint.recipientLimit)
  const coverageRequired=!editable&&assigned?.coverageRequired===true
  const enabled=!!profile&&!system
  const roleParams={...prospective,search:roleSearch.trim()||undefined,page:rolePage,size:20}
  const roles=useQuery({
    queryKey:['current',profile?.id,path+'/roles','checked',roleParams],
    queryFn:async({signal})=>readStaffingRoles(await get<unknown>(path+'/roles',roleParams,signal)),
    enabled:enabled&&editable&&step===0,retry:false,
  })
  const selectedRole=useQuery({
    queryKey:['current',profile?.id,path+'/roles','selected',prospective,role],
    enabled:enabled&&editable&&!!role,retry:false,
    queryFn:async({signal})=>{
      let totalPages=1
      for(let p=0;p<totalPages;p++){
        const result=readStaffingRoles(await get<unknown>(path+'/roles',{...prospective,page:p,size:100},signal))
        if(p===0)totalPages=result.totalPages
        const match=result.items.find(r=>r.id===role)
        if(match)return match
      }
      return null
    },
  })
  const choicesEnabled=enabled&&allowed&&!!role&&(editable||!!checkpointId)&&validActions
  const choiceParams={...params,includeIneligible:true,eligibility,sort,direction,search:search.trim()||undefined,unitSearch:unitSearch.trim()||undefined,page,size:20}
  const users=useQuery({
    queryKey:['current',profile?.id,path+'/choices','checked',choiceParams],
    queryFn:async({signal})=>readStaffingChoices(await get<unknown>(path+'/choices',choiceParams,signal)),
    enabled:choicesEnabled&&step===1,retry:false,
  })
  const units=useQuery({
    queryKey:['current',profile?.id,path+'/choices','units',params,unitQuery,unitPage],
    queryFn:async({signal})=>readStaffingChoices(await get<unknown>(path+'/choices',{...params,includeIneligible:true,unitSearch:unitQuery.trim()||undefined,page:unitPage,size:100},signal)),
    enabled:choicesEnabled&&step===1,retry:false,
  })
  const selectedIds=[...new Set(occupants)].sort()
  const selectedCheck=useQuery({
    queryKey:['current',profile?.id,path+'/choices','selected',params,selectedIds],
    queryFn:async({signal})=>checkedSelection(await get<unknown>(path+'/choices',{
      ...params,includeIneligible:true,selectedIds:selectedIds.join(','),page:0,size:100,
    },signal),selectedIds),
    enabled:choicesEnabled&&step===1&&selectedIds.length>0,
    retry:false,staleTime:0,
  })
  const names={...knownNames,...chosen}
  for(const item of roles.data?.items||[])names[item.id]=item.displayName
  if(selectedRole.data)names[selectedRole.data.id]=selectedRole.data.displayName
  for(const item of users.data?.items||[])names[item.id]=item.displayName
  for(const item of selectedCheck.data||[])names[item.id]=item.displayName
  const changed=role!==node.requiredRoleId||!sameIds(occupants,node.occupants)||!sameIds(selectedActions,node.checkpoint.actions)||editing!==node.editingEnabled
  const invalidIds=invalidSelectedIds(occupants,selectedCheck.data||[])
  const selectionChecking=occupants.length>0&&choicesEnabled&&(selectedCheck.isPending||selectedCheck.isFetching)
  const selectionValid=occupants.length===0||(choicesEnabled&&selectedCheck.isSuccess&&!selectedCheck.isFetching&&invalidIds.length===0)
  const roleValid=!editable||(!role&&occupants.length===0)||(selectedRole.isSuccess&&!selectedRole.isFetching&&selectedRole.data?.active===true)
  const canApply=changed&&!locked&&roleValid&&selectionValid&&occupants.length<=limit&&(!coverageRequired||occupants.length>0)&&
    (allowed||editable&&occupants.length===0&&node.occupants.length===0)&&(editable||!!checkpointId)
  function update(nextRole:string|null,nextOccupants:string[],nextActions=selectedActions,nextEditing=editing){
    setRole(nextRole);setOccupants(nextOccupants);setSelectedActions(nextActions);setEditing(nextEditing)
    updatePending(nextRole!==node.requiredRoleId||!sameIds(nextOccupants,node.occupants)||!sameIds(nextActions,node.checkpoint.actions)||nextEditing!==node.editingEnabled?{key:node.checkpoint.key,roleId:nextRole,occupants:nextOccupants,actions:nextActions,editingEnabled:nextEditing}:null)
  }
  function cancel(){
    if(changed){modal.confirm({title:'Discard staffing changes?',content:'Your changes to the role, actions and occupants will be lost.',okText:'Discard',okButtonProps:{danger:true},cancelText:'Keep editing',onOk:()=>{updatePending(null);close()}});return}
    updatePending(null);close()
  }
  function chooseRole(next:StaffingRole|null){
    if(locked||next?.active===false||next?.id===role)return
    const select=()=>{
      if(next)setChosen(old=>({...old,[next.id]:next.displayName}))
      update(next?.id||null,[]);setPage(0)
      if(!next)setStep(1)
    }
    if(occupants.length)modal.confirm({title:'Change required role?',content:'Changing the role clears the selected occupants.',okText:'Change role',onOk:select})
    else select()
  }
  function resetFilters(){setSearch('');setUnitSearch('');setUnitQuery('');setUnitPage(0);setEligibility('all');setSort('name');setDirection('ASC');setPage(0)}
  function selectOccupant(u:StaffingChoice,selected:boolean){
    if(locked||(!selected&&!occupants.includes(u.id))||(selected&&(!u.eligible||occupants.length>=limit)))return
    setChosen(old=>({...old,[u.id]:u.displayName}))
    update(role,selected?[...new Set([...occupants,u.id])]:occupants.filter(id=>id!==u.id))
  }
  const permissions=requiredPermissions(type,selectedActions,editing)
  const readable=(key:string)=>humanize(key.replace(/^letter\./,''))
  return <Modal className="staffing-dialog" open={!hidden} title={editable?'Configure staffing':'Replace staffing'} width="80vw" centered onCancel={cancel} mask={{closable:false}} styles={{body:{height:'calc(80dvh - 140px)',overflowY:'auto'}}}
    footer={<div className="staffing-footer border-t border-line pt-3"><Steps className="staffing-steps" size="small" current={step} items={[{title:'Select role'},{title:'Configure occupants'}]}/><div className="staffing-navigation">{editable&&<Button disabled={step===0||locked} onClick={()=>setStep(0)}>Previous</Button>}{step===0?<Button variant="primary" disabled={!role||locked||!roleValid} onClick={()=>{setPage(0);setStep(1)}}>Next</Button>:<Button variant="primary" disabled={!canApply} onClick={()=>{
      const selectedNames:Record<string,string>={}
      for(const id of [role,...occupants])if(id&&names[id])selectedNames[id]=names[id]
      commit({key:node.checkpoint.key,roleId:role,occupants,actions:selectedActions,editingEnabled:editing},selectedNames)
    }}>{editable?'Apply staffing':'Continue'}</Button>}</div></div>}>
    {step===0?<div className="grid gap-3">
      <div className="flex flex-wrap items-end gap-2"><div className="min-w-48 flex-1"><Input label="Search roles" value={roleSearch} maxLength={250} onChange={e=>{setRoleSearch(e.target.value);setRolePage(0)}}/></div><Button onClick={()=>{setRoleSearch('');setRolePage(0)}}>Reset</Button>{role&&<Button disabled={locked} onClick={()=>chooseRole(null)}>Clear role</Button>}</div>
      {!validActions&&<p className="text-xs text-warning">Counts are provisional until at least one Human action is selected.</p>}
      <p className="text-xs text-muted">Active roles without eligible candidates can be used in unfinished drafts.</p>
      <ErrorLine error={roles.error||selectedRole.error}/>
      {!!(roles.error||selectedRole.error)&&<Button onClick={()=>{void roles.refetch();if(role)void selectedRole.refetch()}}>Retry</Button>}
      <Table<StaffingRole> rowKey="id" size="small" loading={roles.isFetching} dataSource={roles.error?[]:roles.data?.items||[]} locale={{emptyText:'No matching roles'}}
        pagination={{current:rolePage+1,pageSize:20,total:roles.data?.totalItems||0,onChange:p=>setRolePage(p-1),showSizeChanger:false}}
        onRow={r=>({onClick:e=>{if(!(e.target as HTMLElement).closest('input, button, label'))chooseRole(r)}})}
        rowSelection={{type:'radio',selectedRowKeys:role?[role]:[],getCheckboxProps:r=>({disabled:locked||!r.active}),onChange:(_,rows)=>{const next=rows[0];if(next&&next.id!==role)chooseRole(next)}}} columns={[
          {title:'Role',dataIndex:'displayName'},
          {title:'Availability',render:(_,r)=><Badge value={!r.active?'INACTIVE':!allowed?'RESTRICTED':r.eligibleCount>0?'AVAILABLE':'NO ELIGIBLE EMPLOYEES'}/>},
          {title:'Eligible employees',render:(_,r)=>allowed?r.eligibleCount:'—'},
          {title:'Available units',render:(_,r)=>allowed?(r.units.length?r.units.map(u=><Tag key={u.id}>{u.name} ({u.count})</Tag>):'—'):'—'},
        ]}/>
    </div>:<div className="grid gap-3">
      <div className="staffing-requirements"><div><span>Required role: <strong>{role?names[role]||'Name unavailable':'Not selected'}</strong>{!editable?' (fixed)':''}</span>
      <div className="flex flex-wrap items-center gap-1 text-xs"><span className="text-muted mr-1">Required permissions:</span>{permissions.map(p=><Tag key={p}>{readable(p)}</Tag>)}</div></div></div>
      <div className="flex flex-wrap items-center gap-3">{type==='HUMAN'&&<><strong>Actions</strong>{actions.map(a=><Checkbox key={a} disabled={!editable||locked} checked={selectedActions.includes(a)} onChange={e=>{update(role,occupants,e.target.checked?[...selectedActions,a]:selectedActions.filter(v=>v!==a));setPage(0)}}>{humanize(a)}</Checkbox>)}<Checkbox checked={editing} disabled={!editable||locked} onChange={e=>{update(role,occupants,selectedActions,e.target.checked);setPage(0)}}>Content editing</Checkbox></>}
      </div>
      {!validActions&&<p role="alert" className="text-warning text-xs">Select at least one action to assign employees. Unfinished drafts may remain unstaffed.</p>}
      {!role&&<p className="text-xs text-warning">No role selected. You can leave this checkpoint unstaffed in a draft.</p>}
      {editable&&!!role&&!selectedRole.isFetching&&selectedRole.data?.active===false&&<p role="alert" className="text-danger text-xs">Select an active role before applying.</p>}
      <ErrorLine error={selectedRole.error||selectedCheck.error}/>
      {!!selectedCheck.error&&<Button onClick={()=>void selectedCheck.refetch()}>Recheck selected employees</Button>}
      <div>
        <section className="min-w-0 grid content-start gap-3">
          <div className="flex flex-wrap items-center gap-2 text-xs"><strong>Selected: {occupants.length} / {limit}</strong>
            {occupants.map(id=>{const current=selectedCheck.data?.find(u=>u.id===id);const invalid=!selectionChecking&&(!validActions||(selectedCheck.isSuccess&&!current?.eligible));return <Tag key={id} color={invalid?'error':undefined} closable={!locked&&allowed} onClose={()=>update(role,occupants.filter(value=>value!==id))}>{names[id]||'Assigned employee'}{invalid?' ? '+(current?.reasons.join('; ')||'Unavailable for current requirements'):''}</Tag>})}
          </div>
          <span className="sr-only" aria-live="polite">{selectionChecking?'Checking selected employees':''}</span>
          {occupants.length>limit&&<p role="alert" className="text-danger text-xs">Remove {occupants.length-limit} occupants to meet the limit.</p>}
          {coverageRequired&&!occupants.length&&<p role="alert" className="text-danger text-xs">This operational checkpoint needs at least one eligible occupant.</p>}
          {editable&&type!=='PASSIVE_DELIVERY'&&!occupants.length&&<p className="text-xs text-warning">Staffing is required before publication.</p>}
          {!editable&&assigned?.coverageRequired===undefined&&!occupants.length&&type!=='PASSIVE_DELIVERY'&&<p className="text-xs text-warning">The server will check operational coverage before saving.</p>}
          {!selectionChecking&&occupants.length>0&&!selectionValid&&<p role="alert" className="text-xs text-danger">Review unavailable selections before applying.</p>}
          {allowed&&role&&validActions?<><div className="grid gap-2">
            <div className="grid grid-cols-2 gap-2"><Input label="Search employees" value={search} maxLength={250} onChange={e=>{setSearch(e.target.value);setPage(0)}}/><SearchableSelect label="Filter by unit" value={unitSearch} options={[...new Set((units.data?.items||[]).map(u=>u.unitName))].map(name=>({id:name,label:name}))} search={unitQuery} onSearch={v=>{setUnitQuery(v);setUnitPage(0)}} onChange={v=>{setUnitSearch(v);setPage(0)}} page={unitPage} totalPages={units.data?.totalPages||0} onPage={setUnitPage} loading={units.isFetching} error={!!units.error} selectedLabel={unitSearch}/></div>
            <div className="flex flex-wrap items-center gap-2"><Select aria-label="Eligibility" value={eligibility} onChange={v=>{setEligibility(v);setPage(0)}} options={[{value:'all',label:'All visible employees'},{value:'eligible',label:'Eligible'},{value:'ineligible',label:'Ineligible'}]}/><Select aria-label="Sort employees" value={sort} onChange={v=>{setSort(v);setPage(0)}} options={[{value:'name',label:'Name'},{value:'username',label:'Username'},{value:'unit',label:'Unit'}]}/><Select aria-label="Sort direction" value={direction} onChange={v=>{setDirection(v);setPage(0)}} options={[{value:'ASC',label:'Ascending'},{value:'DESC',label:'Descending'}]}/><Button variant="danger" onClick={resetFilters}>Reset filters</Button></div>
          </div>
          <ErrorLine error={users.error}/>
          {!!users.error&&<Button onClick={()=>void users.refetch()}>Retry</Button>}
          <Table<StaffingChoice> rowKey="id" size="small" loading={users.isFetching} dataSource={users.error?[]:users.data?.items||[]} scroll={{x:'max-content'}}
            locale={{emptyText:search||unitSearch||eligibility!=='all'?'No matching visible employees':'No visible employees meet the current staffing criteria'}}
            pagination={{current:page+1,pageSize:20,total:users.data?.totalItems||0,onChange:p=>setPage(p-1),showSizeChanger:false}}
            onRow={u=>({onClick:e=>{if(!(e.target as HTMLElement).closest('input, button, label'))selectOccupant(u,!occupants.includes(u.id))}})}
            rowSelection={{selectedRowKeys:occupants,preserveSelectedRowKeys:true,hideSelectAll:true,getCheckboxProps:u=>({disabled:locked||(!occupants.includes(u.id)&&(!u.eligible||occupants.length>=limit))}),onSelect:(u,selected)=>selectOccupant(u,selected)}} columns={[
              {title:'Employee',render:(_,u)=><><strong>{u.displayName}</strong><div className="text-xs text-muted">{u.username}</div></>},
              {title:'Unit',dataIndex:'unitName'},
              {title:'Eligibility',render:(_,u)=><Badge value={u.eligible?'AVAILABLE':'INELIGIBLE'}/>},
              ...((users.data?.items||[]).some(u=>u.reasons.length>0)?[{title:'Reason',render:(_:unknown,u:StaffingChoice)=><div className="text-xs max-w-64 whitespace-normal">{u.reasons.map(reason=><div key={reason}>{reason}</div>)}</div>}]:[]),
              {title:'Letter permissions',render:(_,u)=><div className="max-w-64 whitespace-normal">{u.capabilities.length?u.capabilities.map(p=><Tag key={p}>{readable(p)}</Tag>):'None'}{!u.fullCapabilitiesVisible&&<div className="text-xs text-muted">Other permissions not disclosed</div>}</div>},
            ]}/>
          <p className="text-xs text-muted">Only eligible candidates and employee records you are authorized to inspect are shown. If someone is missing, check the role, actions and account availability with an authorized administrator.</p>
          </>:<p className="text-xs text-muted">{!allowed?'You do not have permission to assign employees.':!role?'Choose a required role to list candidates.':'Configure the required actions to list candidates.'}</p>}
        </section>
      </div>
    </div>}
  </Modal>
}
