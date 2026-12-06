import { useId, useRef, useState } from 'react'
import { RotateCcw } from 'lucide-react'
import type { ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, Empty, Select as AntSelect, Table } from 'antd'
import { Link } from 'react-router-dom'
import { api, errorMessage, fieldProblem, getApiProblem, LocalError } from '../../api/client'
import { useAuth } from '../../auth/AuthContext'
import { Button, State, StatusBadge, Panel, Input, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { TableSkeleton } from '../../components/DataTable'
import { toast } from '../../components/toastStore'
import type { Metadata, Paged } from './contracts'

export function get<T>(path: string, params?: object, signal?: AbortSignal) { return api.get<T>(path, { params, signal }).then(r => r.data) }
export function post<T = unknown>(path: string, body?: object) { return api.post<T>(path, body).then(r => r.data) }
export function put<T = unknown>(path: string, body: object) { return api.put<T>(path, body).then(r => r.data) }
export function patch<T = unknown>(path: string, body: object) { return api.patch<T>(path, body).then(r => r.data) }
export function useData<T>(path: string, params?: object, enabled = true) {
  const { profile } = useAuth()
  return useQuery({ queryKey: ['current', profile?.id, path, params], queryFn: ({signal}) => get<T>(path, params, signal), enabled: !!profile && enabled })
}
export function useRefresh() {
  const client = useQueryClient()
  return () => client.invalidateQueries({queryKey: ['current']})
}
export function useAuthority() {
  const {profile} = useAuth()
  const system = profile?.principalKind === 'SUPER_USER' || profile?.roleKey === 'SUPER_USER'
  return {profile, system, can: (key: string) => !!profile && (system ? !key.startsWith('letter.') : profile.capabilities.includes(key))}
}
export function humanize(value: string | null | undefined) {
  return (value || '—').replaceAll('_',' ').replaceAll('.',' ').toLowerCase().replace(/^./, c => c.toUpperCase())
}
export function dateTime(value: string | null | undefined) { return value ? new Date(value).toLocaleString() : '—' }
export function Badge({value}: {value: string | null | undefined}) {
  const v = value || ''
  const tone = ['AVAILABLE','ACTIVE','APPROVED','CURRENT','PUBLISHED','UP','READY','VALID','ACKNOWLEDGED'].includes(v) ? 'success' : ['REJECTED','TERMINATED','DISABLED','DOWN','ERROR','RESET_FAILED'].includes(v) ? 'danger' : /SUSPENDED|UNAVAILABLE|INELIGIBLE|CLOSED|DRAFT|WARNING|NOT_READY/.test(v) ? 'warning' : 'neutral'
  return <StatusBadge tone={tone}>{humanize(value)}</StatusBadge>
}
export function ErrorLine({error}: {error: unknown}) {
  if (!error) return null
  const message=errorMessage(error)
  const details=[...new Set((getApiProblem(error).errors||[]).map(issue=>issue.detail).filter(detail=>detail!==message))]
  return <Alert className="select-text" type="error" showIcon title={message} description={details.length>0&&<ul>{details.map((detail,index)=><li key={index}>{detail}</li>)}</ul>}/>
}
export function Loading({error, retry}: {error?: unknown; retry?: () => void}) {
  return error ? <State title="Unable to load" description={errorMessage(error)} action={retry && <Button onClick={retry}>Retry</Button>}/> : <State title="Loading" loading/>
}
export function localLetterUrl(url: string | null | undefined, workflowId?: string, taskId?: string) {
  if (!url) return null
  const path = url.replace(/^\/api\/v1/, '')
  if (!/^\/letters\/[0-9a-f-]+(?:\/deliveries\/[0-9a-f-]+)?$/i.test(path)) return null
  const search = new URLSearchParams()
  if (workflowId) search.set('workflowId', workflowId)
  if (taskId) search.set('taskId', taskId)
  return path + (search.size ? '?' + search.toString() : '')
}
export function RecordLink({url, children, state}: {url: string | null; children: ReactNode; state?: {list?: unknown; returnTo?: string}}) {
  return url ? <Link className="font-semibold text-primary hover:underline" to={url} state={state} onClick={()=>{if(state?.list) window.history.replaceState({...window.history.state,usr:{...window.history.state?.usr,list:state.list}},'')}}>{children}</Link> : <span>{children}</span>
}
export function useList(initial?: {search?: string; page?: number; size?: number}) {
  const [draft, setDraftValue] = useState(initial?.search || '')
  const [search, setSearch] = useState(initial?.search || '')
  const [page, setPage] = useState(initial?.page || 0)
  const [size, setSize] = useState(initial?.size || 20)
  const setDraft = (value: string) => { setDraftValue(value); if (!value.trim() && (draft.trim() || search)) { setSearch(''); setPage(0) } }
  return {draft, setDraft, search, page, setPage, size, setSize: (n: number) => {setSize(n);setPage(0)}, apply: () => {setSearch(draft.trim());setPage(0)}, clear: () => {setDraftValue('');setSearch('');setPage(0)}}
}
export function ListControls({list, children, onResetFilters}: {list: ReturnType<typeof useList>; children?: ReactNode; onResetFilters?: () => void}) {
  const [expanded, setExpanded] = useState(false)
  const filterId = useId()
  return <form className="current-list-controls" onSubmit={e=>{e.preventDefault();list.apply()}}>
    <Input label="Search records" hideLabel placeholder="Search" value={list.draft} maxLength={250} onChange={e=>list.setDraft(e.target.value)}/>
    <Button type="submit">Search</Button>{children && (list.draft || list.search) && <Button onClick={list.clear}>Clear</Button>}
    {children && <Button aria-expanded={expanded} aria-controls={filterId} onClick={()=>setExpanded(!expanded)}>Filters</Button>}
    <Button variant="ghost" aria-label={children ? "Reset filters and search" : "Reset search"} onClick={()=>{list.clear();onResetFilters?.();setExpanded(false)}}><RotateCcw size={15}/>Reset</Button>
    <div className="ml-auto flex items-center gap-2 text-xs text-muted"><span>Per page</span><AntSelect autoComplete="off" aria-label="Per page" style={{width:72}} value={list.size} onChange={list.setSize} options={[10,20,50,100].map(n=>({value:n,label:String(n)}))}/></div>
    {children && <div id={filterId} className="current-filter-fields" hidden={!expanded}>{children}</div>}
  </form>
}
export function PagedTable<T extends object>({list,data,columns,rowKey,error,pending,retry,filters,onResetFilters}: {
  list:ReturnType<typeof useList>;data?:Paged<T>;columns:{title:string;render:(row:T)=>ReactNode}[];
  rowKey:(row:T)=>string;error?:unknown;pending:boolean;retry:()=>void;filters?:ReactNode;onResetFilters?:()=>void
}) {
  return <Panel><ListControls list={list} onResetFilters={onResetFilters}>{filters}</ListControls>
    {error?<Loading error={error} retry={retry}/>:pending?<TableSkeleton/>:<Table<T>
      rowKey={rowKey} dataSource={data?.items || []} pagination={false} locale={{emptyText:<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No records found">{list.page>0&&<Button onClick={()=>list.setPage(0)}>First page</Button>}</Empty>}} size="small" scroll={{x:data?.items.length?'max-content':true}}
      columns={columns.map((column,index)=>({title:column.title,key:String(index),render:(_value:unknown,row:T)=>column.render(row)}))}
    />}
    {data&&<Pagination page={data.page} pageSize={list.size} totalPages={data.totalPages} totalItems={data.totalItems} onChange={list.setPage}/>}
  </Panel>
}
export function CommandDialog({title, operation, onClose, perform, children, danger = false, valid = true, blockAmbiguous = false}: {title: string; operation?: string; onClose: () => void; perform: (reason?: string) => Promise<unknown>; children?: ReactNode | ((error: unknown) => ReactNode); danger?: boolean; valid?: boolean; blockAmbiguous?: boolean}) {
  const {system} = useAuthority()
  const policy = useData<Metadata>(system?'/system/reason-policies':'/me/runtime-metadata',undefined,!!operation)
  const mode = operation ? policy.data?.operations[operation] : 'OFF'
  const [reason,setReason] = useState('')
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState<unknown>(null)
  const [blocked,setBlocked] = useState(false)
  const [refreshFailed,setRefreshFailed] = useState(false)
  const [completed,setCompleted] = useState(false)
  const inFlight=useRef(false)
  const formId=useId()
  const queryClient = useQueryClient()
  const refresh = () => queryClient.invalidateQueries({queryKey: ['current']}, {throwOnError: true})
  async function submit(){
    if(inFlight.current||blocked||!valid||!mode||(mode==='REQUIRED'&&!reason.trim()))return
    inFlight.current=true;setBusy(true);setError(null)
    try {
      await perform(mode==='OFF'?undefined:reason.trim()||undefined)
      setCompleted(true)
      setBlocked(true)
      try { await refresh(); toast.success(title+' completed'); onClose() }
      catch { setRefreshFailed(true) }
    } catch(e) {
      setError(e)
      const {status,code}=getApiProblem(e)
      const correctable = ['DUPLICATE_USERNAME','DUPLICATE_UNIT_NAME','DUPLICATE_ROLE_KEY','DUPLICATE_PROFILE_FIELD_KEY','REASON_POLICY_MISMATCH'].includes(code||'')
      if ((status===409&&!correctable)||(!(e instanceof LocalError)&&(!status||status>=500))||blockAmbiguous&&status===408) {
        setBlocked(true)
        try { await refresh() } catch { setRefreshFailed(true) }
      }
      if(operation) await policy.refetch()
    } finally {inFlight.current=false;setBusy(false)}
  }
  return <Dialog open title={title} closable={!busy} onClose={()=>{if(!inFlight.current)onClose()}} footer={<><Button disabled={busy} onClick={onClose}>Cancel</Button><Button type={danger?'button':'submit'} form={formId} onClick={danger?()=>void submit():undefined} loading={busy} variant={danger?'danger':'primary'} disabled={blocked || !valid || !mode || busy || (mode==='REQUIRED'&&!reason.trim())}>Confirm</Button></>}>
    <form id={formId} className="grid gap-3" onSubmit={event=>{event.preventDefault();if(!danger)void submit()}}>{typeof children==='function'?children(error):children}{operation&&!mode&&<Loading error={policy.error} retry={()=>void policy.refetch()}/>}
    {mode&&mode!=='OFF'&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason (optional)'} error={fieldProblem(error,'reason')} value={reason} rows={3} maxLength={1000} disabled={busy} onChange={e=>setReason(e.target.value)}/>}
    <ErrorLine error={error}/>{blocked&&<div role="alert" className="grid gap-2"><span>{completed?'The action completed. Refresh the current state.':'Review the current state before taking this action again.'}</span>{refreshFailed&&<Button disabled={busy} onClick={async()=>{setBusy(true);try{await refresh();setRefreshFailed(false);if(completed)onClose()}catch{/* Keep the action blocked. */}finally{setBusy(false)}}}>Retry refresh</Button>}</div>}</form>
  </Dialog>
}
export async function downloadPrivate(path: string, name: string) {
  const blob = (await api.get<Blob>(path,{responseType:'blob'})).data
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a');link.href=url;link.download=name;link.click()
  window.setTimeout(()=>URL.revokeObjectURL(url),1000)
}
