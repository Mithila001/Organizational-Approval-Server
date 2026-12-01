import { useId, useState } from 'react'
import type { ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { Select as AntSelect } from 'antd'
import { Link } from 'react-router-dom'
import { api, errorMessage, getApiProblem } from '../../api/client'
import { useAuth } from '../../auth/AuthContext'
import { Button, State, StatusBadge, Panel, Input, Textarea } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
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
  const tone = ['AVAILABLE','ACTIVE','APPROVED','CURRENT','PUBLISHED','UP','READY','VALID','ACKNOWLEDGED'].includes(v) ? 'success' : ['REJECTED','TERMINATED','DISABLED','DOWN','ERROR','RESET_FAILED'].includes(v) ? 'danger' : /SUSPENDED|UNAVAILABLE|CLOSED|DRAFT|WARNING|NOT_READY/.test(v) ? 'warning' : 'neutral'
  return <StatusBadge tone={tone}>{humanize(value)}</StatusBadge>
}
export function ErrorLine({error}: {error: unknown}) {
  return error ? <div className="rounded border border-danger/30 bg-danger-soft p-3 text-danger" role="alert">{errorMessage(error)}</div> : null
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
export function RecordLink({url, children}: {url: string | null; children: ReactNode}) {
  return url ? <Link className="font-semibold text-primary hover:underline" to={url}>{children}</Link> : <span>{children}</span>
}
export function useList() {
  const [draft, setDraftValue] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(20)
  const setDraft = (value: string) => { setDraftValue(value); if (!value.trim() && (draft.trim() || search)) { setSearch(''); setPage(0) } }
  return {draft, setDraft, search, page, setPage, size, setSize: (n: number) => {setSize(n);setPage(0)}, apply: () => {setSearch(draft.trim());setPage(0)}, clear: () => {setDraftValue('');setSearch('');setPage(0)}}
}
export function ListControls({list, children}: {list: ReturnType<typeof useList>; children?: ReactNode}) {
  const [expanded, setExpanded] = useState(false)
  const filterId = useId()
  return <form className="current-list-controls" onSubmit={e=>{e.preventDefault();list.apply()}}>
    <Input label="Search records" hideLabel placeholder="Search" value={list.draft} maxLength={250} onChange={e=>list.setDraft(e.target.value)}/>
    <Button type="submit">Search</Button>{(list.draft || list.search) && <Button onClick={list.clear}>Clear</Button>}
    {children && <Button aria-expanded={expanded} aria-controls={filterId} onClick={()=>setExpanded(!expanded)}>Filters</Button>}
    <div className="ml-auto flex items-center gap-2 text-xs text-muted"><span>Per page</span><AntSelect aria-label="Per page" value={list.size} onChange={list.setSize} options={[10,20,50,100].map(n=>({value:n,label:String(n)}))}/></div>
    {children && <div id={filterId} className="current-filter-fields" hidden={!expanded}>{children}</div>}
  </form>
}
export function PagedTable<T>({list, data, headings, render, rowKey, error, pending, retry, filters}: {list: ReturnType<typeof useList>; data?: Paged<T>; headings: string[]; render: (row: T) => ReactNode; rowKey: (row: T) => string; error?: unknown; pending: boolean; retry: () => void; filters?: ReactNode}) {
  return <Panel><ListControls list={list}>{filters}</ListControls>
    {error || pending ? <Loading error={error} retry={retry}/> : data?.items.length ? <div className="ui-table-wrap"><table className="ui-table"><thead><tr>{headings.map((h,i)=><th key={i} scope="col">{h}</th>)}</tr></thead><tbody>{data.items.map(row=><tr key={rowKey(row)}>{render(row)}</tr>)}</tbody></table></div> : <State title="No records found" action={list.page>0?<Button onClick={()=>list.setPage(0)}>First page</Button>:undefined}/>}
    {data && <Pagination page={data.page} totalPages={data.totalPages} totalItems={data.totalItems} onChange={list.setPage}/>}
  </Panel>
}
export function CommandDialog({title, operation, onClose, perform, children, danger = false, valid = true}: {title: string; operation?: string; onClose: () => void; perform: (reason?: string) => Promise<unknown>; children?: ReactNode; danger?: boolean; valid?: boolean}) {
  const {system} = useAuthority()
  const policy = useData<Metadata>(system?'/system/reason-policies':'/me/runtime-metadata',undefined,!!operation)
  const mode = operation ? policy.data?.operations[operation] : 'OFF'
  const [reason,setReason] = useState('')
  const [busy,setBusy] = useState(false)
  const [error,setError] = useState<unknown>(null)
  const [blocked,setBlocked] = useState(false)
  const refresh = useRefresh()
  return <Dialog open title={title} onClose={()=>{if(!busy)onClose()}} footer={<><Button disabled={busy} onClick={onClose}>Cancel</Button><Button loading={busy} variant={danger?'danger':'primary'} disabled={blocked || !valid || !mode || busy || (mode==='REQUIRED'&&!reason.trim())} onClick={async()=>{
    setBusy(true);setError(null)
    try {await perform(mode==='OFF'?undefined:reason.trim()||undefined);await refresh();toast.success(title+' completed');onClose()}
    catch(e){setError(e);if(getApiProblem(e).status===409){setBlocked(true);await refresh()}await policy.refetch()} finally {setBusy(false)}
  }}>Confirm</Button></>}>
    <div className="grid gap-3">{children}{operation&&!mode&&<Loading error={policy.error} retry={()=>void policy.refetch()}/>}
    {mode&&mode!=='OFF'&&<Textarea label={mode==='REQUIRED'?'Reason (required)':'Reason (optional)'} value={reason} rows={3} maxLength={1000} disabled={busy} onChange={e=>setReason(e.target.value)}/>}
    <ErrorLine error={error}/></div>
  </Dialog>
}
export async function downloadPrivate(path: string, name: string) {
  const blob = (await api.get<Blob>(path,{responseType:'blob'})).data
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a');link.href=url;link.download=name;link.click()
  window.setTimeout(()=>URL.revokeObjectURL(url),1000)
}
