import { Checkbox, Modal, Select, Tooltip } from 'antd'
import { CircleHelp } from 'lucide-react'
import { useState } from 'react'
import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { Button } from '../../components/ui'
import { ErrorLine, get, humanize, useAuthority } from './shared'
import { readStaffingRoles } from './staffingModel'
import { MAX_RECIPIENT_SELECTION, readRecipientSelector, recipientSelectorError, writeRecipientSelector } from './recipientSelectorModel'
import type { RecipientSelector } from './recipientSelectorModel'
import type { Employee, Paged } from './contracts'

type Option = { value: string; label: string }
interface Props {
  value: string | null
  workflowId: string
  versionId: string
  editable: boolean
  disabled: boolean
  knownNames: Record<string, string>
  onChange: (value: string) => void
}

function employeeLabel(employee: Pick<Employee,'displayName'|'username'|'status'>) {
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

export function RecipientFields({value,workflowId,versionId,editable,disabled,knownNames,onChange}:Props) {
  const {profile}=useAuthority()
  const parsed=readRecipientSelector(value)
  const selector=parsed??{}
  const [roleOpen,setRoleOpen]=useState(false)
  const [employeeOpen,setEmployeeOpen]=useState(false)
  const [search,setSearch]=useState('')
  const [open,setOpen]=useState(false)
  const [draft,setDraft]=useState<RecipientSelector>(selector)
  const working=open?draft:selector
  const roleIds=working.roleIds??[]
  const accountIds=working.accountIds??[]
  const rolesEnabled=roleIds.length>0||roleOpen
  const employeesEnabled=accountIds.length>0||employeeOpen
  const canRead=!!profile&&editable
  const rolePath='/workflows/'+workflowId+'/versions/'+versionId+'/staffing/roles'
  const roles=useQuery({
    queryKey:['current',profile?.id,rolePath,'recipient-roles'],
    enabled:!!profile&&editable&&!!parsed&&rolesEnabled,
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
    queryKey:['current',profile?.id,workflowId,versionId,'recipient-employees',search],
    enabled:!!profile&&editable&&!!parsed&&employeesEnabled&&canRead,
    initialPageParam:0,
    queryFn:({pageParam,signal})=>get<Paged<{id:string;username:string;displayName:string;status:string}>>('/workflows/'+workflowId+'/versions/'+versionId+'/recipient-choices',{page:pageParam,size:30,search:search||undefined},signal),
    getNextPageParam:last=>last.page+1<last.totalPages?last.page+1:undefined,
    retry:false,
  })
  const employeeOptions=(canRead?employees.data?.pages??[]:[]).flatMap(page=>(page.items??[]).map(employee=>({value:employee.id,label:employeeLabel(employee)})))
  const listedIds=new Set(employeeOptions.map(option=>option.value))
  // Resolve retained selections through the same draft-scoped, unit-authorized
  // recipient endpoint; never substitute a broader directory or staffing search.
  const selectedDetails=useQuery({
    queryKey:['current',profile?.id,workflowId,versionId,'recipient-labels',accountIds],
    queryFn:({signal})=>get<Paged<{id:string;username:string;displayName:string;status:string}>>('/workflows/'+workflowId+'/versions/'+versionId+'/recipient-choices',{page:0,size:100,selectedIds:accountIds.join(',')},signal),
    enabled:!!profile&&canRead&&accountIds.some(id=>!listedIds.has(id)),
    retry:false,
  })
  const roleOptions=mergeOptions(editable?roles.data??[]:[],roleIds,id=>knownNames[id]??fallback('Role',id))
  const accountOptions=mergeOptions(employeeOptions,accountIds,id=>{
    const selected=selectedDetails.data?.items?.find(item=>item.id===id)
    return canRead&&selectedDetails.isSuccess&&selected?employeeLabel(selected):knownNames[id]??fallback('Employee',id)
  })
  const change=(patch:Partial<RecipientSelector>)=>{
    if(!disabled&&parsed)setDraft(current=>({...current,...patch}))
  }
  const summary=[
    ...(working.originatingCreator?['Original creator']:[]),
    ...(working.actualParticipants?['Actual participants']:[]),
    ...(roleIds.length?[roleIds.length+' role'+(roleIds.length===1?'':'s')]:[]),
    ...(accountIds.length?[accountIds.length+' employee'+(accountIds.length===1?'':'s')]:[]),
  ]
  const error=recipientSelectorError(open?writeRecipientSelector(draft):value)
  return <div className="grid gap-2 border-t border-line pt-3">
    <div className="flex items-center gap-1">
      <h3 className="font-semibold">Recipients</h3>
      <Tooltip title="Combine recipient sources. Employees matching multiple sources receive only one notification per delivery. The audience is resolved when the notification is sent." trigger={['hover','focus']}>
        <button type="button" className="current-node-help" aria-label="About notification recipients"><CircleHelp size={16}/></button>
      </Tooltip>
    </div>
    {!parsed?<div className="grid gap-2">
      <p className="text-xs text-danger" role="alert">The saved recipient configuration cannot be displayed. Reset it to configure recipients again.</p>
      {!disabled&&<Button onClick={()=>onChange(writeRecipientSelector({originatingCreator:true}))}>Reset to original creator</Button>}
    </div>:<>
      <div className="flex items-center justify-between gap-3"><p className="min-w-0 truncate text-xs text-muted">{summary.join(' · ')||'No recipients configured'}</p><Button disabled={disabled} onClick={()=>{setDraft(selector);setOpen(true)}}>Configure recipients</Button></div>
      <Modal title="Configure notification recipients" open={open} onCancel={()=>setOpen(false)} onOk={()=>{onChange(writeRecipientSelector(draft));setOpen(false)}} okText="Apply" cancelText="Cancel" destroyOnHidden>
      <div className="grid gap-3">
        <div>
          <Checkbox disabled={disabled} checked={!!working.originatingCreator} onChange={e=>change({originatingCreator:e.target.checked?true:undefined})}>Original creator</Checkbox>
          <p className="ml-6 text-xs text-muted">The employee who originally created the Letter.</p>
        </div>
        <div>
          <Checkbox disabled={disabled} checked={!!working.actualParticipants} onChange={e=>change({actualParticipants:e.target.checked?true:undefined})}>Actual participants</Checkbox>
          <p className="ml-6 text-xs text-muted">Employees who have acted on this Letter.</p>
        </div>
        <div className="grid gap-1">
          <Checkbox disabled={disabled} checked={rolesEnabled} onChange={e=>{setRoleOpen(e.target.checked);if(!e.target.checked&&roleIds.length)change({roleIds:undefined})}}>Staff assigned by role</Checkbox>
          <p className="ml-6 text-xs text-muted">Employees assigned to matching roles in this workflow version.</p>
          {rolesEnabled&&<div className="ml-6 grid gap-1 min-w-0">
            <Select<string[],Option> className="w-full" aria-label="Recipient roles" mode="multiple" showSearch optionFilterProp="label" maxCount={MAX_RECIPIENT_SELECTION} maxTagCount={2} disabled={disabled} value={roleIds} options={roleOptions} placeholder="Select roles" loading={roles.isFetching} onChange={ids=>change({roleIds:ids})} notFoundContent={roles.isFetching?'Loading roles…':'No roles found'}/>
            {!!roles.error&&<><ErrorLine error={roles.error}/><Button size="compact" onClick={()=>void roles.refetch()}>Retry roles</Button></>}
            {!roleIds.length&&!disabled&&<p className="text-xs text-muted">Select roles to include this recipient source.</p>}
          </div>}
        </div>
        <div className="grid gap-1">
          <Checkbox disabled={disabled||(!canRead&&!accountIds.length)} checked={employeesEnabled} onChange={e=>{setEmployeeOpen(e.target.checked);if(!e.target.checked&&accountIds.length)change({accountIds:undefined})}}>Specific employees</Checkbox>
          <p className="ml-6 text-xs text-muted">Individually selected employee accounts.</p>
          {!canRead&&editable&&<p className="ml-6 text-xs text-muted">Recipient discovery is unavailable.</p>}
          {employeesEnabled&&<div className="ml-6 grid gap-1 min-w-0">
            <Select<string[],Option> className="w-full" aria-label="Notification employees" mode="multiple" showSearch={canRead} filterOption={false} maxCount={MAX_RECIPIENT_SELECTION} maxTagCount={2} disabled={disabled} value={accountIds} options={accountOptions} placeholder="Search employees" loading={employees.isFetching} onSearch={term=>setSearch(term.slice(0,250))} onChange={ids=>change({accountIds:ids})} onPopupScroll={e=>{const target=e.currentTarget;if(target.scrollHeight-target.scrollTop-target.clientHeight<24&&employees.hasNextPage&&!employees.isFetching)void employees.fetchNextPage()}} notFoundContent={!canRead?'Directory access unavailable':employees.isFetching?'Searching…':'No authorized employees found'}/>
            {canRead&&!disabled&&employees.hasNextPage&&<Button size="compact" loading={employees.isFetchingNextPage} onClick={()=>void employees.fetchNextPage()}>Load more employees</Button>}
            {canRead&&!!employees.error&&<><ErrorLine error={employees.error}/><Button size="compact" onClick={()=>void employees.refetch()}>Retry employees</Button></>}
            {!accountIds.length&&!disabled&&<p className="text-xs text-muted">Select employees to include this recipient source.</p>}
          </div>}
        </div>
      </div>
      {error?<p role="alert" className="text-xs text-danger">{error}</p>:<div className="rounded border border-line bg-muted-surface p-2">
        <p className="text-xs font-medium">Configured recipients</p>
        <p className="text-xs text-muted">{summary.join(' · ')}</p>
      </div>}
      <p className="text-xs text-muted">Up to 100 recipients. Availability and permissions are checked at delivery.</p>
      </Modal>
    </>}
  </div>
}
