import { EmptyState } from '../../components/EmptyState'
import { Empty } from 'antd'
import { TableSkeleton } from '../../components/DataTable'
import { App, Checkbox, Input as AntInput, Modal, Select, Steps, Table, Tag, Tooltip } from 'antd'
import { ArrowDown, ArrowUp, CircleHelp, RotateCcw, Search, X } from 'lucide-react'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Button, ChoiceField, IconButton, Input, StatusBadge } from '../../components/ui'
import { RecipientFields } from './RecipientFields'
import { Pagination } from '../../components/Pagination'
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
    {node.checkpoint.type==='WORKFLOW_NOTIFICATION'&&<RecipientFields value={node.recipientSelector} workflowId={workflowId} versionId={versionId} editable={editable} disabled={!writable} knownNames={knownNames} onChange={value=>change({recipientSelector:value})}/>}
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
  const viewSelected=step===2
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
    enabled:choicesEnabled&&step>0&&selectedIds.length>0,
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
  function updateRequirements(nextActions:Action[],nextEditing=editing){
    if(!editable||locked)return
    update(role,occupants,nextActions,nextEditing);setRolePage(0);setPage(0)
  }
  function removeOccupant(id:string){
    if(!locked&&allowed)update(role,occupants.filter(value=>value!==id))
  }
  function resetFilters(){setSearch('');setUnitSearch('');setUnitQuery('');setUnitPage(0);setEligibility('all');setSort('name');setDirection('ASC');setPage(0)}
  function selectOccupant(u:StaffingChoice,selected:boolean){
    if(locked||(!selected&&!occupants.includes(u.id))||(selected&&(!u.eligible||occupants.length>=limit)))return
    setChosen(old=>({...old,[u.id]:u.displayName}))
    update(role,selected?[...new Set([...occupants,u.id])]:occupants.filter(id=>id!==u.id))
  }
  const permissions=requiredPermissions(type,selectedActions,editing)
  const readable=(key:string)=>humanize(key.replace(/^letter\./,''))
  const roleName=role?names[role]||'Name unavailable':'Not selected'
  const selectedDetails=occupants.map(id=>{
    const current=choicesEnabled&&selectedCheck.isSuccess?selectedCheck.data.find(u=>u.id===id):undefined
    const invalid=!selectionChecking&&(!validActions||(choicesEnabled&&selectedCheck.isSuccess&&!current?.eligible))
    return {id,name:names[id]||'Assigned employee',current,invalid,reason:invalid?(current?.reasons.join('; ')||'Unavailable for current requirements'):''}
  })
  const invalidCount=selectedDetails.filter(item=>item.invalid).length
  const hasChoices=allowed&&!!role&&validActions
  const filtersChanged=!!(search||unitSearch||unitQuery||unitPage||eligibility!=='all'||sort!=='name'||direction!=='ASC')
  const applyStaffing=()=>{
    if(!canApply)return
    const selectedNames:Record<string,string>={}
    for(const id of [role,...occupants])if(id&&names[id])selectedNames[id]=names[id]
    commit({key:node.checkpoint.key,roleId:role,occupants,actions:selectedActions,editingEnabled:editing},selectedNames)
  }
  const requirements=<section className="staffing-requirements" aria-label="Staffing requirements">
    <div className="staffing-requirement-role">
      <span className="staffing-field-label">Required role</span>
      <strong className="staffing-role-name">{roleName}</strong>
      {!editable&&<span className="text-xs text-muted">Fixed for this version</span>}
    </div>
    <div className="staffing-requirement-actions">
      <span className="staffing-field-label">Actions</span>
      {type==='HUMAN'&&editable&&!viewSelected?<div className="staffing-actions" role="group" aria-label="Checkpoint actions">
        {actions.map(a=><Checkbox key={a} disabled={locked} checked={selectedActions.includes(a)} onChange={e=>updateRequirements(e.target.checked?[...selectedActions,a]:selectedActions.filter(v=>v!==a))}>{humanize(a)}</Checkbox>)}
        <Checkbox checked={editing} disabled={locked} onChange={e=>updateRequirements(selectedActions,e.target.checked)}>Content editing</Checkbox>
      </div>:<p className="staffing-action-summary">{selectedActions.map(humanize).join(', ')||'No human actions'}{editing?' · Content editing':''}</p>}
    </div>
    <div className="staffing-requirement-permissions">
      <span className="staffing-field-label">Required permissions</span>
      <div className="staffing-permissions">{permissions.map(permission=><Tag key={permission}>{readable(permission)}</Tag>)}</div>
    </div>
  </section>
  return <Modal className="staffing-dialog" open={!hidden}
    title={<div className="staffing-title"><span>{editable?'Configure staffing':'Replace staffing'}</span><span className="staffing-title-context" title={node.label}>{node.label||labels[type]}{node.label&&node.label!==labels[type]?' · '+labels[type]:''}</span></div>}
    width="clamp(min(760px, calc(100vw - 32px)), 80vw, 1600px)" centered onCancel={cancel} mask={{closable:false}}
    footer={<div className="staffing-footer">
      <div className="staffing-footer-summary">{step===0?<><span className="text-muted">Selected role</span><strong>{roleName}</strong></>:<><strong>{occupants.length} / {limit} selected</strong>{selectionChecking?<span className="sr-only" role="status">Checking eligibility…</span>:invalidCount>0?<span className="text-danger">{invalidCount} need review</span>:null}</>}</div>
      <div className="staffing-steps-cell"><Steps className="staffing-steps" size="small" current={editable?step:step-1} items={[...(editable?[{title:'Requirements & role'}]:[]),{title:'Configure occupants'},{title:'Review selection'}]}/></div>
      <div className="staffing-navigation">
        {(editable||viewSelected)&&<Button disabled={step===0||locked} onClick={()=>setStep(step-1)}>Previous</Button>}
        {step===0?<Button variant="primary" disabled={!role||locked||!roleValid} onClick={()=>{setPage(0);setStep(1)}}>Next</Button>:step===1?<Button variant="primary" onClick={()=>setStep(2)}>Next</Button>:<Button variant="primary" disabled={!canApply} onClick={applyStaffing}>{editable?'Apply staffing':'Continue'}</Button>}
      </div>
    </div>}>
    {step===0?<div className="staffing-step">
      {requirements}
      <div className="staffing-list-heading">
        <h2>Select role</h2>
        <Tooltip title="Active roles with no eligible employees can still be selected in unfinished drafts." trigger={['hover','focus']}><button type="button" className="current-node-help" aria-label="Help with role eligibility"><CircleHelp size={16}/></button></Tooltip>
      </div>
      <div className="staffing-role-toolbar">
        <div className="staffing-role-search"><AntInput aria-label="Search roles" placeholder="Search roles" prefix={<Search size={15}/>} allowClear value={roleSearch} maxLength={250} onChange={e=>{setRoleSearch(e.target.value);setRolePage(0)}}/></div>
        <Button variant="ghost" disabled={!roleSearch} onClick={()=>{setRoleSearch('');setRolePage(0)}}><RotateCcw size={15}/> Reset</Button>
        {role&&<Button className="staffing-clear-role" disabled={locked} onClick={()=>chooseRole(null)}>Clear role</Button>}
      </div>
      {!validActions&&<p className="staffing-notice text-warning" role="status">Eligibility counts are provisional until at least one action is selected.</p>}
      <ErrorLine error={roles.error||selectedRole.error}/>
      {!!(roles.error||selectedRole.error)&&<Button className="self-start" onClick={()=>{void roles.refetch();if(role)void selectedRole.refetch()}}>Retry</Button>}
      <div className="staffing-list">
        <div className="staffing-table-region" role="region" aria-label="Available roles" tabIndex={0}>
          {roles.isFetching?<TableSkeleton/>:<Table<StaffingRole> className="staffing-table staffing-role-table" rowKey="id" size="small" dataSource={roles.error?[]:roles.data?.items||[]} locale={{emptyText:<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No matching roles"/>}}
            pagination={false} tableLayout="fixed"
            onRow={r=>({className:locked||!r.active?'staffing-row-disabled':'staffing-row-selectable',onClick:e=>{if(!(e.target as HTMLElement).closest('input, button, label'))chooseRole(r)}})}
            rowSelection={{columnWidth:40,type:'radio',selectedRowKeys:role?[role]:[],getCheckboxProps:r=>({disabled:locked||!r.active}),onChange:(_,rows)=>{const next=rows[0];if(next&&next.id!==role)chooseRole(next)}}} columns={[
              {title:'Role',dataIndex:'displayName',width:'29%',render:(name:string)=><span className="staffing-row-name">{name}</span>},
              {title:'Eligibility',width:'22%',render:(_,r)=>!r.active?<Badge value="INACTIVE"/>:!allowed?<Badge value="RESTRICTED"/>:r.eligibleCount>0?<StatusBadge tone="success">{r.eligibleCount} eligible</StatusBadge>:<span className="text-muted">0 eligible</span>},
              {title:'Available units',render:(_,r)=>allowed?(r.units.length?<div className="staffing-unit-list">{r.units.map(unit=><span key={unit.id}>{unit.name} <span className="text-muted">({unit.count})</span></span>)}</div>:'—'):'—'},
            ]}/>}
        </div>
        <Pagination page={rolePage} pageSize={20} totalPages={roles.data?.totalPages||0} totalItems={roles.data?.totalItems||0} onChange={setRolePage} disabled={roles.isFetching||!!roles.error}/>
      </div>
      <p className="staffing-footnote">Active roles may be selected without occupants in unfinished drafts.</p>
    </div>:<div className="staffing-step">
      {requirements}
      {!validActions&&<p role="alert" className="staffing-notice text-warning">Select at least one action to assign employees. Unfinished drafts may remain unstaffed.</p>}
      {!role&&<p className="staffing-notice text-warning">No role selected. You can leave this checkpoint unstaffed in a draft.</p>}
      {editable&&!!role&&!selectedRole.isFetching&&selectedRole.data?.active===false&&<p role="alert" className="staffing-notice text-danger">Select an active role before applying.</p>}
      <ErrorLine error={selectedRole.error||selectedCheck.error}/>
      {!!(selectedRole.error||selectedCheck.error)&&<div className="flex flex-wrap gap-2">{!!selectedRole.error&&<Button onClick={()=>void selectedRole.refetch()}>Retry role check</Button>}{!!selectedCheck.error&&<Button onClick={()=>void selectedCheck.refetch()}>Recheck selected employees</Button>}</div>}
      <div className="staffing-list-heading"><h2>{viewSelected?'Selected employees':'Employees'}</h2>
        {!viewSelected&&hasChoices&&users.isSuccess&&<span className="text-xs text-muted">{users.data.totalItems} matching employee{users.data.totalItems===1?'':'s'}</span>}
      </div>
      {hasChoices&&!viewSelected&&<div className="staffing-filter-toolbar">
        <div className="staffing-employee-search"><AntInput aria-label="Search employees" placeholder="Search employees" prefix={<Search size={15}/>} allowClear value={search} maxLength={250} onChange={e=>{setSearch(e.target.value);setPage(0)}}/></div>
        <div className="staffing-unit-filter"><SearchableSelect label="Filter by unit" hideLabel placeholder="All units" allowClear value={unitSearch} options={[...new Set((units.data?.items||[]).map(u=>u.unitName))].map(name=>({id:name,label:name}))} search={unitQuery} onSearch={v=>{setUnitQuery(v);setUnitPage(0)}} onChange={v=>{setUnitSearch(v);setPage(0)}} page={unitPage} totalPages={units.data?.totalPages||0} onPage={setUnitPage} onRetry={()=>void units.refetch()} loading={units.isFetching} error={!!units.error} selectedLabel={unitSearch}/></div>
        <Select className="staffing-eligibility-filter" aria-label="Eligibility" value={eligibility} onChange={v=>{setEligibility(v);setPage(0)}} options={[{value:'all',label:'All eligibility'},{value:'eligible',label:'Eligible'},{value:'ineligible',label:'Ineligible'}]}/>
        <div className="staffing-sort"><Select aria-label="Sort employees" value={sort} onChange={v=>{setSort(v);setPage(0)}} options={[{value:'name',label:'Name'},{value:'username',label:'Username'},{value:'unit',label:'Unit'}]}/>
          <IconButton variant="secondary" label={direction==='ASC'?'Sort ascending (switch to descending)':'Sort descending (switch to ascending)'} onClick={()=>{setDirection(value=>value==='ASC'?'DESC':'ASC');setPage(0)}}>{direction==='ASC'?<ArrowUp size={16}/>:<ArrowDown size={16}/>}</IconButton>
        </div>
        <Button variant="ghost" disabled={!filtersChanged} onClick={resetFilters}><RotateCcw size={15}/> Reset filters</Button>
      </div>}
      {!viewSelected&&<section className="staffing-selection" aria-label="Selected occupants">
        <div className="staffing-selection-count" aria-live="polite" aria-atomic="true"><strong>{occupants.length} / {limit} selected</strong>{invalidCount>0&&<span className="text-danger">{invalidCount} need review</span>}{selectionChecking&&<span className="text-muted">Checking…</span>}</div>
        <div className="staffing-selection-preview">
          {!occupants.length&&<span className="text-muted">No employees selected</span>}
          {selectedDetails.slice(0,2).map(item=><Tag key={item.id} className="staffing-selected-tag" color={item.invalid?'error':undefined} title={item.reason?item.name+': '+item.reason:item.name} closable={!locked&&allowed} onClose={e=>{e.preventDefault();removeOccupant(item.id)}}><span>{item.name}</span></Tag>)}
          {occupants.length>2&&<span className="text-muted">+{occupants.length-2} more</span>}
        </div>
        <Button variant="ghost" className="staffing-view-selected" onClick={()=>setStep(2)}>View selected</Button>
      </section>}
      {occupants.length>limit&&<p role="alert" className="staffing-notice text-danger">Remove {occupants.length-limit} occupants to meet the limit.</p>}
      {coverageRequired&&!occupants.length&&<p role="alert" className="staffing-notice text-danger">This operational checkpoint needs at least one eligible occupant.</p>}
      {editable&&type!=='PASSIVE_DELIVERY'&&!occupants.length&&<p className="staffing-notice text-warning">Staffing is required before publication.</p>}
      {!editable&&assigned?.coverageRequired===undefined&&!occupants.length&&type!=='PASSIVE_DELIVERY'&&<p className="staffing-notice text-warning">The server will check operational coverage before saving.</p>}
      {!selectionChecking&&occupants.length>0&&!selectionValid&&<p role="alert" className="staffing-notice text-danger">Review unavailable selections before applying.</p>}
      {viewSelected?<div className="staffing-list">
        <div className="staffing-table-region staffing-selected-region" role="region" aria-label="All selected employees" tabIndex={0}>
          {selectedDetails.length?<ul className="staffing-selected-list">{selectedDetails.map(item=><li key={item.id}>
            <div className="staffing-selected-identity"><strong>{item.name}</strong>{item.current&&<span className="text-xs text-muted">{item.current.unitName}</span>}{item.invalid&&<p className="text-xs text-danger">{item.reason}</p>}</div>
            <div className="staffing-selected-status">{item.invalid?<Badge value="INELIGIBLE"/>:selectionChecking?<span className="text-xs text-muted">Checking…</span>:selectedCheck.isSuccess&&item.current?.eligible?<Badge value="AVAILABLE"/>:<span className="text-xs text-muted">{selectedCheck.isError?'Check failed':'Not checked'}</span>}</div>
            {!locked&&allowed&&<IconButton label={'Remove '+item.name} onClick={()=>removeOccupant(item.id)}><X size={16}/></IconButton>}
          </li>)}</ul>:<EmptyState size="compact" title="No employees selected" action={<Button onClick={()=>setStep(1)}>Browse employees</Button>}/>}
        </div>
      </div>:hasChoices?<div className="staffing-list">
        <ErrorLine error={users.error}/>
        {!!users.error&&<Button className="self-start" onClick={()=>void users.refetch()}>Retry</Button>}
        <div className="staffing-table-region" role="region" aria-label="Employee results" tabIndex={0}>
          {users.isFetching?<TableSkeleton/>:<Table<StaffingChoice> className="staffing-table staffing-employee-table" rowKey="id" size="small" dataSource={users.error?[]:users.data?.items||[]} tableLayout="fixed" pagination={false}
            locale={{emptyText:<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={search||unitSearch||eligibility!=='all'?'No matching visible employees':'No visible employees meet the current staffing criteria'}/>}}
            onRow={u=>({className:locked||!occupants.includes(u.id)&&(!u.eligible||occupants.length>=limit)?'staffing-row-disabled':'staffing-row-selectable',onClick:e=>{if(!(e.target as HTMLElement).closest('input, button, label'))selectOccupant(u,!occupants.includes(u.id))}})}
            rowSelection={{columnWidth:40,selectedRowKeys:occupants,preserveSelectedRowKeys:true,hideSelectAll:true,getCheckboxProps:u=>({disabled:locked||(!occupants.includes(u.id)&&(!u.eligible||occupants.length>=limit))}),onSelect:(u,selected)=>selectOccupant(u,selected)}} columns={[
              {title:'Employee',width:'27%',render:(_,u)=><div className="staffing-employee-name"><strong>{u.displayName}</strong><span>{u.username}</span></div>},
              {title:'Unit',dataIndex:'unitName',width:'25%'},
              {title:'Eligibility',width:'21%',render:(_,u)=><div className="staffing-eligibility"><Badge value={u.eligible?'AVAILABLE':'INELIGIBLE'}/>{u.reasons.length>0&&<div className="text-xs text-muted">{u.reasons.map(reason=><div key={reason}>{reason}</div>)}</div>}</div>},
              {title:'Letter permissions',render:(_,u)=><div className="staffing-capabilities">{u.capabilities.length?u.capabilities.map(readable).join(' · '):'None'}{!u.fullCapabilitiesVisible&&<div className="text-xs text-muted">Other permissions not disclosed</div>}</div>},
            ]}/>}
        </div>
        <Pagination page={page} pageSize={20} totalPages={users.data?.totalPages||0} totalItems={users.data?.totalItems||0} onChange={setPage} disabled={users.isFetching||!!users.error}/>
      </div>:<div className="staffing-empty"><EmptyState size="compact" title={!allowed?'Staffing permission required':!role?'No role selected':'No actions selected'} description={!allowed?'You do not have permission to assign employees.':!role?'Choose a required role to list candidates.':'Configure the required actions to list candidates.'} action={editable&&allowed&&!role?<Button disabled={locked} onClick={()=>setStep(0)}>Select role</Button>:undefined}/></div>}
      {!viewSelected&&hasChoices&&<div className="staffing-footnote flex items-center gap-1">Results respect your staffing and directory permissions. <Tooltip title="If an employee is missing, check the role, actions and account availability with an authorized administrator." trigger={['hover','focus']}><button type="button" className="current-node-help" aria-label="Help with employee visibility"><CircleHelp size={14}/></button></Tooltip></div>}
    </div>}
  </Modal>
}
