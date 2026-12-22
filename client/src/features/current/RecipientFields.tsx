import { Checkbox, Modal, Select, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { useState } from 'react'
import { useInfiniteQuery, useQueries, useQuery } from '@tanstack/react-query'
import { Button } from '../../components/ui'
import { ErrorLine, get, humanize, useAuthority } from './shared'
import { readStaffingRoles } from './staffingModel'
import { MAX_RECIPIENT_SELECTION, readRecipientSelector, recipientSelectorError, writeRecipientSelector } from './recipientSelectorModel'
import type { RecipientSelector } from './recipientSelectorModel'
import type { Employee, Paged } from './contracts'

type Option = { value: string; label: string }
type RecipientIdentity = Pick<Employee,'id'|'displayName'|'username'|'status'>
interface Props {
  value: string | null
  workflowId: string
  versionId: string
  editable: boolean
  disabled: boolean
  knownNames: Record<string, string>
  onChange: (value: string) => void
}

function employeeLabel(employee: RecipientIdentity) {
  return employee.displayName + ' · ' + employee.username +
    (employee.status !== 'ACTIVE' ? ' (' + humanize(employee.status) + ')' : '')
}

function fallback(kind: string, id: string) {
  return kind + ' name unavailable (' + id.slice(-6) + ')'
}

function mergeOptions(available: Option[], selected: string[], label: (id: string) => string): Option[] {
  const options = new Map(available.map(option => [option.value, option]))
  for (const id of selected) if (!options.has(id)) options.set(id, { value: id, label: label(id) })
  return [...options.values()]
}

function summarize(selector: RecipientSelector) {
  return [
    ...(selector.originatingCreator?['Original creator']:[]),
    ...(selector.actualParticipants?['Actual participants']:[]),
    ...(selector.roleIds?.length?[selector.roleIds.length+' role'+(selector.roleIds.length===1?'':'s')]:[]),
    ...(selector.accountIds?.length?[selector.accountIds.length+' employee'+(selector.accountIds.length===1?'':'s')]:[]),
  ].join(' · ')||'No recipients configured'
}

export function RecipientFields({value,workflowId,versionId,editable,disabled,knownNames,onChange}:Props) {
  const {profile,can}=useAuthority()
  const parsed=readRecipientSelector(value)
  const selector=parsed??{}
  const [roleOpen,setRoleOpen]=useState(false)
  const [employeeOpen,setEmployeeOpen]=useState(false)
  const [search,setSearch]=useState('')
  const [open,setOpen]=useState(false)
  const [draft,setDraft]=useState<RecipientSelector>(selector)
  const [baseValue,setBaseValue]=useState(value)
  const working=open&&editable?draft:selector
  const roleIds=working.roleIds??[]
  const accountIds=working.accountIds??[]
  const rolesEnabled=roleIds.length>0||roleOpen
  const employeesEnabled=accountIds.length>0||employeeOpen
  const stale=open&&editable&&value!==baseValue
  const writable=editable&&!disabled&&!stale
  const canDiscover=open&&!!profile&&!!parsed&&writable
  const rolePath='/workflows/'+workflowId+'/versions/'+versionId+'/staffing/roles'
  const recipientPath='/workflows/'+workflowId+'/versions/'+versionId+'/recipient-choices'
  const authorityKey=[profile?.id,profile?.administrativeScope,profile?.capabilities]
  function show() {
    setDraft(selector)
    setBaseValue(value)
    setRoleOpen(!!selector.roleIds?.length)
    setEmployeeOpen(!!selector.accountIds?.length)
    setSearch('')
    setOpen(true)
  }
  function close() {
    setOpen(false)
    setRoleOpen(false)
    setEmployeeOpen(false)
    setSearch('')
  }
  const roles=useQuery({
    queryKey:['current',...authorityKey,rolePath,'recipient-roles'],
    enabled:canDiscover&&rolesEnabled,
    retry:false,
    queryFn:async({signal})=>{
      const result:Option[]=[]
      let totalPages=1
      for(let page=0;page<totalPages;page++){
        const response=readStaffingRoles(await get<unknown>(rolePath,{page,size:100},signal))
        totalPages=response.totalPages
        for(const role of response.items) result.push({value:role.id,label:role.displayName})
      }
      return result
    },
  })
  const employees=useInfiniteQuery({
    queryKey:['current',...authorityKey,recipientPath,'search',search],
    enabled:canDiscover&&employeesEnabled,
    initialPageParam:0,
    queryFn:({pageParam,signal})=>get<Paged<RecipientIdentity>>(recipientPath,{page:pageParam,size:30,search:search||undefined},signal),
    getNextPageParam:last=>last.page+1<last.totalPages?last.page+1:undefined,
    retry:false,
  })
  const employeeOptions=(canDiscover?employees.data?.pages??[]:[]).flatMap(page=>(page.items??[]).map(employee=>({value:employee.id,label:employeeLabel(employee)})))
  const listedIds=new Set(employeeOptions.map(option=>option.value))
  const missingIds=accountIds.filter(id=>!listedIds.has(id)).sort()
  // Selected-ID resolution is exact and uses the same draft and unit authorization.
  const selectedDetails=useQuery({
    queryKey:['current',...authorityKey,recipientPath,'selected',missingIds],
    queryFn:({signal})=>get<Paged<RecipientIdentity>>(recipientPath,{page:0,size:MAX_RECIPIENT_SELECTION,selectedIds:missingIds.join(',')},signal),
    enabled:canDiscover&&missingIds.length>0,
    retry:false,
  })
  const resolved=new Map((canDiscover&&selectedDetails.isSuccess?selectedDetails.data.items:[]).map(item=>[item.id,employeeLabel(item)] as const))
  const roleOptions=mergeOptions(canDiscover?roles.data??[]:[],roleIds,id=>knownNames[id]??fallback('Role',id))
  const accountOptions=mergeOptions(employeeOptions,accountIds,id=>resolved.get(id)??fallback('Employee',id))
  // Read-only inspection uses already visible names and existing individually
  // authorized employee-detail reads, never draft discovery.
  const inspectedAccounts=useQueries({
    queries:!editable&&open&&!!profile&&can('user.read')?accountIds.filter(id=>!knownNames[id]).map(id=>({
      queryKey:['current',...authorityKey,'recipient-inspect',id],
      queryFn:({signal}:{signal:AbortSignal})=>get<RecipientIdentity>('/users/'+id,undefined,signal),
      retry:false,
    })):[],
  })
  const inspectedNames=new Map(inspectedAccounts.flatMap(result=>result.isSuccess&&!result.isFetching?[[result.data.id,employeeLabel(result.data)] as const]:[]))
  const change=(patch:Partial<RecipientSelector>)=>{
    if(writable&&parsed)setDraft(current=>({...current,...patch}))
  }
  const draftValue=writeRecipientSelector(draft)
  const unavailable=canDiscover&&missingIds.length>0&&selectedDetails.isSuccess&&!selectedDetails.isFetching&&missingIds.some(id=>!resolved.has(id))
  const error=stale?'The saved configuration changed. Close and reopen to review it.':
    rolesEnabled&&!roleIds.length?'Select at least one role or turn off that source.':
    employeesEnabled&&!accountIds.length?'Select at least one employee or turn off that source.':
    unavailable?'Some selected employees are unavailable or outside your authorized scope. Remove those selections before applying.':
    recipientSelectorError(draftValue)
  const apply=()=>{
    if(!writable||error||!parsed)return
    onChange(draftValue)
    close()
  }
  return <div className="grid gap-2 border-t border-line pt-3">
    <div className="flex items-center gap-1">
      <h3 className="font-semibold">Recipients</h3>
      <Tooltip title="Combine recipient sources. Employees matching multiple sources receive only one notification per delivery. The audience is resolved when the notification is sent." trigger={['hover','focus']}>
        <button type="button" className="current-node-help" aria-label="About notification recipients"><CircleHelp size={16}/></button>
      </Tooltip>
    </div>
    {!parsed?<div className="grid gap-2">
      <p className="text-xs text-danger" role="alert">The saved recipient configuration cannot be displayed. Reset it to configure recipients again.</p>
      {editable&&!disabled&&<Button onClick={()=>onChange(writeRecipientSelector({originatingCreator:true}))}>Reset to original creator</Button>}
    </div>:<>
      <div className="flex items-center justify-between gap-3"><p className="min-w-0 text-xs text-muted">{summarize(selector)}</p><Button disabled={editable&&disabled} onClick={show}>{editable?'Configure recipients':'View recipients'}</Button></div>
      {recipientSelectorError(value)&&<p role="alert" className="text-xs text-danger">{recipientSelectorError(value)}</p>}
      <Modal title={editable?'Configure notification recipients':'Notification recipients'} open={open} onCancel={close} onOk={apply} okText="Apply" cancelText="Cancel" okButtonProps={{disabled:!writable||!!error}} footer={editable?undefined:<Button onClick={close}>Close</Button>} destroyOnHidden>
      {!editable?<div className="grid gap-3">
        <p className="text-sm">{summarize(selector)}</p>
        {!!roleIds.length&&<div><h3 className="font-medium">Staff assigned by role</h3><ul className="mt-1 max-h-40 overflow-auto">{roleIds.map(id=><li key={id}>{knownNames[id]??fallback('Role',id)}</li>)}</ul></div>}
        {!!accountIds.length&&<div><h3 className="font-medium">Specific employees</h3><ul className="mt-1 max-h-40 overflow-auto">{accountIds.map(id=><li key={id}>{knownNames[id]??inspectedNames.get(id)??fallback('Employee',id)}</li>)}</ul></div>}
        {inspectedAccounts.some(result=>result.isFetching)&&<p role="status" className="text-xs text-muted">Resolving permitted employee names…</p>}
        <p className="text-xs text-muted">This configuration is read-only. Names not visible with your current access are shown as unavailable.</p>
      </div>:<><div className="grid gap-3">
        <div>
          <Checkbox disabled={!writable} checked={!!working.originatingCreator} onChange={e=>change({originatingCreator:e.target.checked?true:undefined})}>Original creator</Checkbox>
          <p className="ml-6 text-xs text-muted">The employee who originally created the Letter.</p>
        </div>
        <div>
          <Checkbox disabled={!writable} checked={!!working.actualParticipants} onChange={e=>change({actualParticipants:e.target.checked?true:undefined})}>Actual participants</Checkbox>
          <p className="ml-6 text-xs text-muted">Employees who have acted on this Letter.</p>
        </div>
        <div className="grid gap-1">
          <Checkbox disabled={!writable} checked={rolesEnabled} onChange={e=>{setRoleOpen(e.target.checked);if(!e.target.checked&&roleIds.length)change({roleIds:undefined})}}>Staff assigned by role</Checkbox>
          <p className="ml-6 text-xs text-muted">Employees assigned to matching roles in this workflow version.</p>
          {rolesEnabled&&<div className="ml-6 grid gap-1 min-w-0">
            <Select<string[],Option> className="w-full" aria-label="Recipient roles" mode="multiple" showSearch optionFilterProp="label" maxCount={MAX_RECIPIENT_SELECTION} maxTagCount={2} disabled={!writable} value={roleIds} options={roleOptions} placeholder="Select roles" loading={roles.isFetching} onChange={ids=>change({roleIds:ids})} notFoundContent={roles.isFetching?'Loading roles…':'No roles found'}/>
            {canDiscover&&!!roles.error&&<><ErrorLine error={roles.error}/><Button size="compact" onClick={()=>void roles.refetch()}>Retry roles</Button></>}
            {!roleIds.length&&writable&&<p className="text-xs text-muted">Select roles to include this recipient source.</p>}
          </div>}
        </div>
        <div className="grid gap-1">
          <Checkbox disabled={!writable} checked={employeesEnabled} onChange={e=>{setEmployeeOpen(e.target.checked);if(!e.target.checked&&accountIds.length)change({accountIds:undefined})}}>Specific employees</Checkbox>
          <p className="ml-6 text-xs text-muted">Individually selected employee accounts.</p>
          {!canDiscover&&open&&<p className="ml-6 text-xs text-muted">Recipient discovery is unavailable while editing is locked.</p>}
          {employeesEnabled&&<div className="ml-6 grid gap-1 min-w-0">
            <Select<string[],Option> className="w-full" aria-label="Notification employees" mode="multiple" showSearch filterOption={false} maxCount={MAX_RECIPIENT_SELECTION} maxTagCount={2} disabled={!writable} value={accountIds} options={accountOptions} placeholder="Search employees" loading={employees.isFetching} onSearch={term=>setSearch(term.slice(0,250))} onChange={ids=>change({accountIds:ids})} onPopupScroll={e=>{const target=e.currentTarget;if(target.scrollHeight-target.scrollTop-target.clientHeight<24&&employees.hasNextPage&&!employees.isFetching)void employees.fetchNextPage()}} notFoundContent={!canDiscover?'Recipient discovery unavailable':employees.isFetching?'Searching…':'No authorized employees found'}/>
            {canDiscover&&employees.hasNextPage&&<Button size="compact" loading={employees.isFetchingNextPage} onClick={()=>void employees.fetchNextPage()}>Load more employees</Button>}
            {canDiscover&&!!employees.error&&<><ErrorLine error={employees.error}/><Button size="compact" onClick={()=>void employees.refetch()}>Retry employees</Button></>}
            {canDiscover&&missingIds.length>0&&!!selectedDetails.error&&<><ErrorLine error={selectedDetails.error}/><Button size="compact" onClick={()=>void selectedDetails.refetch()}>Retry selected employees</Button></>}
            {!accountIds.length&&writable&&<p className="text-xs text-muted">Select employees to include this recipient source.</p>}
          </div>}
        </div>
      </div>
      {error&&<p role="alert" className="text-xs text-danger">{error}</p>}
      <p className="text-xs text-muted">Up to 100 recipients. Availability and permissions are checked at delivery.</p>
      </>}
      </Modal>
    </>}
  </div>
}
