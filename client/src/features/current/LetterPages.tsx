import { useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { api } from '../../api/client'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelHeader, State, Textarea } from '../../components/ui'
import { Pagination } from '../../components/Pagination'
import { toast } from '../../components/toastStore'
function LetterBody({body}:{body:string}) { return <div className="letter-prose whitespace-pre-wrap">{body||'—'}</div> }
import { Badge, CommandDialog, dateTime, downloadPrivate, ErrorLine, humanize, Loading, localLetterUrl, post, put, RecordLink, useAuthority, useData, useRefresh } from './shared'
import type { Attachment, Delivery, DeliveryDetail, Draft, Entry, HistoryEvent, LetterDetail, Paged, Revision, RevisionRow } from './contracts'

function Files({files, download, remove, add, busy}: {files: Attachment[]; download: (id:string)=>string; remove?: (id:string)=>void; add?: (file:File)=>void; busy?:boolean}) {
  const [error,setError]=useState<unknown>(null)
  return <div className="grid gap-2">
    {files.length===0&&<p className="text-xs text-muted">No attachments</p>}
    {files.map(file=><div key={file.id} className="flex flex-wrap items-center gap-2 rounded border border-line p-2"><button className="min-w-0 flex-1 text-left text-primary hover:underline" onClick={async()=>{setError(null);try{await downloadPrivate(download(file.id),file.originalName)}catch(e){setError(e)}}}>{file.originalName}<span className="block text-xs text-muted">{Math.ceil(file.sizeBytes/1024)} KB</span></button>{remove&&<Button size="compact" disabled={busy} onClick={()=>remove(file.id)}>Remove</Button>}</div>)}
    {add&&<label className="grid gap-1 text-xs text-muted">Add PDF or image<input className="ui-field" type="file" accept="application/pdf,image/png,image/jpeg" disabled={busy} onChange={e=>{const file=e.target.files?.[0];if(file)add(file);e.target.value=''}}/></label>}
    <ErrorLine error={error}/>
  </div>
}
export function LetterPage() {
  const {letterId=''}=useParams()
  const [params]=useSearchParams()
  const data=useData<LetterDetail>('/letters/'+letterId,undefined,!!letterId)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Letter unavailable"/>
  return <LetterEditor key={letterId+':'+(data.data.visibleRevisionId||data.data.draftVersion)+':'+(data.data.taskId||'')} detail={data.data} workflowId={params.get('workflowId')||''} requestedTask={params.get('taskId')}/>
}
function LetterEditor({detail,workflowId,requestedTask}: {detail:LetterDetail;workflowId:string;requestedTask:string|null}) {
  const navigate=useNavigate(),refresh=useRefresh()
  const {can}=useAuthority()
  const path='/letters/'+detail.id
  const draft=detail.state==='DRAFT'
  const task=detail.taskId&&(!requestedTask||requestedTask===detail.taskId)?detail.taskId:null
  const actions=detail.allowedActions
  const [title,setTitle]=useState(detail.title)
  const [body,setBody]=useState(detail.body)
  const [files,setFiles]=useState(detail.attachments||[])
  const [staged,setStaged]=useState<string[]>([])
  const [editing,setEditing]=useState(draft&&actions.includes('SAVE'))
  const [command,setCommand]=useState('')
  const [entryId,setEntryId]=useState('')
  const [tab,setTab]=useState<'history'|'revisions'|'deliveries'>('history')
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState<unknown>(null)
  const entries=useData<Entry[]>('/me/workspaces/'+workflowId+'/entries',undefined,draft&&!!workflowId&&actions.includes('SUBMIT'))
  const available=entries.data?.filter(e=>e.available)||[]
  const dirty=title!==detail.title||body!==detail.body||files.map(f=>f.id).join(',')!==detail.attachments.map(f=>f.id).join(',')
  const content={title,body,attachmentIds:files.map(f=>f.id)}
  const validContent=!!title.trim()&&!!body.trim()&&title.length<=250&&content.body.length<=100000
  const mediaParams=task?{taskId:task,expectedRevisionId:detail.visibleRevisionId}:undefined
  const back='/work-queue'+(workflowId?'?workflowId='+workflowId:'')
  async function upload(file:File) {
    setBusy(true);setError(null)
    try {const form=new FormData();form.append('file',file);const item=(await api.post<Attachment>(path+'/uploads',form,{params:mediaParams,timeout:90000})).data;setFiles(old=>[...old,item]);setStaged(old=>[...old,item.id])}
    catch(e){setError(e)}finally{setBusy(false)}
  }
  async function remove(id:string) {
    setBusy(true);setError(null)
    try{if(staged.includes(id))await api.delete(path+'/uploads/'+id,{params:mediaParams});setFiles(old=>old.filter(f=>f.id!==id));setStaged(old=>old.filter(s=>s!==id))}
    catch(e){setError(e)}finally{setBusy(false)}
  }
  async function save() {
    setBusy(true);setError(null)
    try{await put(path+'/draft',{expectedVersion:detail.draftVersion,...content});await refresh();toast.success('Draft saved')}
    catch(e){setError(e)}finally{setBusy(false)}
  }
  const reviewerActions=task?actions.filter(a=>['SUBMIT','VERIFY','APPROVE','REJECT'].includes(a)):[]
  const canResubmit=detail.state==='REJECTED'&&!!detail.visibleRevisionId&&can('letter.resubmit')&&can('letter.create')&&can('letter.submit')
  return <>
    <PageHeader title={draft?'Letter draft':detail.title||'Letter'} actions={<><Badge value={detail.state}/><ButtonLink to={back}>Work Queue</ButtonLink>{!draft&&task&&can('letter.edit')&&!editing&&<Button onClick={()=>setEditing(true)}>Edit for decision</Button>}</>}/>
    {requestedTask&&!task&&<div className="mb-3 rounded border border-line bg-warning-soft p-3 text-warning">This responsibility is no longer available. Review the current Letter before taking any action.</div>}
    <ErrorLine error={error}/>
    <div className="current-split">
      <Panel><PanelBody className="grid gap-4">
      {editing?<><Input label="Title" maxLength={250} value={title} disabled={busy} onChange={e=>setTitle(e.target.value)}/><Textarea label="Body" value={body} rows={18} maxLength={100000} disabled={busy} onChange={e=>setBody(e.target.value)}/></>:<><h2 className="text-lg font-semibold">{detail.title||'Untitled'}</h2><LetterBody body={detail.body}/></>}
      {editing&&<div className="flex flex-wrap justify-end gap-2 border-t border-line pt-3">{draft&&actions.includes('SAVE')&&<Button variant="primary" loading={busy} disabled={!dirty||title.length>250||content.body.length>100000} onClick={()=>void save()}>Save draft</Button>}{!draft&&<Button disabled={busy||staged.length>0} onClick={()=>{setEditing(false);setTitle(detail.title);setBody(detail.body);setFiles(detail.attachments)}}>Discard edits</Button>}</div>}
      </PanelBody></Panel>
      <div className="grid gap-4">
        <Panel><PanelHeader title="Actions"/><PanelBody className="grid gap-2">
          {draft&&actions.includes('SUBMIT')&&<><Button variant="primary" disabled={dirty||!validContent||busy} onClick={()=>setCommand('submit')}>Submit</Button>{dirty&&<p className="text-xs text-muted">Save changes before submitting.</p>}</>}
          {draft&&actions.includes('DELETE')&&<Button variant="danger" disabled={busy} onClick={()=>setCommand('delete')}>Delete draft</Button>}
          {reviewerActions.map(a=><Button key={a} variant={a==='REJECT'?'danger':'primary'} disabled={busy||(editing&&!validContent&&a!=='REJECT')} onClick={()=>setCommand(a)}>{humanize(a)}</Button>)}
          {canResubmit&&<Button variant="primary" onClick={()=>setCommand('resubmit')}>New resubmission</Button>}
          {!draft&&!reviewerActions.length&&!canResubmit&&<p className="text-muted text-sm">Read only</p>}
          {!draft&&editing&&<p className="text-xs text-muted">Changes are submitted only with a decision. The server checks whether editing is enabled at this checkpoint.</p>}
        </PanelBody></Panel>
        <Panel><PanelHeader title="Attachments"/><PanelBody><Files files={files} busy={busy} add={editing&&(draft?actions.includes('UPLOAD'):!!task&&can('letter.edit'))?file=>void upload(file):undefined} remove={editing?id=>void remove(id):undefined} download={id=>staged.includes(id)?path+'/uploads/'+id+(task?'?taskId='+task+'&expectedRevisionId='+detail.visibleRevisionId:''):detail.visibleRevisionId?path+'/revisions/'+detail.visibleRevisionId+'/attachments/'+id:path+'/attachments/'+id}/></PanelBody></Panel>
      </div>
    </div>
    {!draft&&<div className="mt-4"><Panel><PanelHeader title="Records" actions={<div className="flex gap-1">{(['history','revisions','deliveries'] as const).map(t=><Button size="compact" key={t} variant={t===tab?'primary':'ghost'} onClick={()=>setTab(t)}>{humanize(t)}</Button>)}</div>}/><PanelBody><LetterRecords key={tab} path={path} tab={tab} workflowId={workflowId}/></PanelBody></Panel></div>}
    {command&&<CommandDialog title={command==='submit'?'Submit Letter':command==='delete'?'Delete draft':command==='resubmit'?'Create resubmission':humanize(command)+' Letter'} operation={command==='delete'||command==='resubmit'?undefined:'letter.'+command.toLowerCase()} danger={command==='delete'||command==='REJECT'} onClose={()=>setCommand('')} valid={command!=='submit'||(!workflowId||(!entries.isPending&&!entries.error&&available.length>0&&(available.length===1||available.some(e=>e.id===entryId))))} perform={async reason=>{
      if(command==='delete'){await api.delete(path,{params:{expectedVersion:detail.draftVersion}});navigate(back);return}
      if(command==='resubmit'){const d=await post<Draft>(path+'/resubmissions',{sourceRevisionId:detail.visibleRevisionId});navigate('/letters/'+d.id+'?workflowId='+d.workflowId);return}
      if(command==='submit'){await post(path+'/submit',{expectedVersion:detail.draftVersion,entryId:entryId||available[0]?.id,reason});navigate(back);return}
      await post(path+'/actions',{action:command,taskId:task,expectedRevisionId:detail.visibleRevisionId,reason,...(editing&&dirty&&command!=='REJECT'?{content}:{})});navigate(back)
    }}>{command==='submit'&&workflowId&&<>{entries.isPending||entries.error?<Loading error={entries.error} retry={()=>void entries.refetch()}/>:<label className="grid gap-1" onClick={e=>{if(!(e.target instanceof Element && e.target.closest('select')))e.preventDefault()}}>Submission purpose<select className="ui-field" value={entryId|| (available.length===1?available[0].id:'')} onChange={e=>setEntryId(e.target.value)}>{available.length!==1&&<option value="">Select purpose</option>}{available.map(e=><option key={e.id} value={e.id}>{e.label}</option>)}</select>{!available.length&&<span className="text-warning">No available entry.</span>}</label>}</>}{command==='delete'&&<p>This permanently deletes the unsubmitted draft.</p>}{command==='REJECT'&&editing&&dirty&&<p>Unsaved content edits will not be included in the rejection.</p>}</CommandDialog>}
  </>
}
function LetterRecords({path,tab,workflowId}:{path:string;tab:'history'|'revisions'|'deliveries';workflowId:string}) {
  const [page,setPage]=useState(0)
  const data=useData<Paged<HistoryEvent|RevisionRow|Delivery>>(path+'/'+tab,{page,size:20})
  const [revision,setRevision]=useState('')
  const selected=useData<Revision>(path+'/revisions/'+revision,undefined,!!revision)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  return <div className="grid gap-3">{!data.data?.items.length&&<State title="No records found"/>}{data.data?.items.map(row=><div className="flex flex-wrap items-center justify-between gap-2 border-b border-line pb-2" key={row.id}>{'event' in row?<><div>{humanize(row.event)} <span className="text-muted text-xs">{dateTime(row.occurredAt)}</span></div>{row.state&&<Badge value={row.state}/>}</>:'revisionNumber' in row?<><div>Revision {row.revisionNumber} <span className="text-muted text-xs">{dateTime(row.createdAt)}</span></div><Button onClick={()=>setRevision(row.id)}>View</Button></>:<><div>{row.responsibilityLabel} <span className="text-muted text-xs">{dateTime(row.deliveredAt)} · {humanize(row.referenceMode)}</span></div><RecordLink url={localLetterUrl(row.detailUrl,workflowId)}>Open receipt</RecordLink></>}</div>)}
  {data.data&&<Pagination page={data.data.page} totalPages={data.data.totalPages} totalItems={data.data.totalItems} onChange={setPage}/>}
  {revision&&(selected.isPending||selected.error?<Loading error={selected.error} retry={()=>void selected.refetch()}/>:selected.data&&<Panel><PanelHeader title={'Revision '+selected.data.revisionNumber} actions={<Button onClick={()=>setRevision('')}>Close</Button>}/><PanelBody className="grid gap-4"><h3 className="font-semibold">{selected.data.title}</h3><LetterBody body={selected.data.body}/><Files files={selected.data.attachments} download={id=>path+'/revisions/'+revision+'/attachments/'+id}/></PanelBody></Panel>)}
  </div>
}
export function ReceiptPage() {
  const {letterId='',deliveryId=''}=useParams()
  const [params]=useSearchParams()
  const workflowId=params.get('workflowId')
  const data=useData<DeliveryDetail>('/letters/'+letterId+'/deliveries/'+deliveryId)
  const [confirm,setConfirm]=useState(false)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <State title="Receipt unavailable"/>
  const {delivery,content}=data.data
  return <><PageHeader title={content.title||'Received Letter'} actions={<><Badge value={delivery.visibleState}/><ButtonLink to={'/work-queue'+(workflowId?'?workflowId='+workflowId:'')}>Work Queue</ButtonLink></>}/>
  <div className="current-split"><Panel><PanelBody><LetterBody body={content.body}/></PanelBody></Panel><div className="grid gap-4"><Panel><PanelHeader title="Delivery"/><PanelBody className="grid gap-2"><p>{delivery.responsibilityLabel}</p><Badge value={delivery.referenceMode}/><p className="text-xs text-muted">{dateTime(delivery.deliveredAt)} · {humanize(delivery.deliveredState)}</p>{delivery.acknowledgedAt?<Badge value="ACKNOWLEDGED"/>:delivery.acknowledgementId&&<Button variant="primary" onClick={()=>setConfirm(true)}>Acknowledge</Button>}</PanelBody></Panel><Panel><PanelHeader title="Attachments"/><PanelBody><Files files={content.attachments} download={id=>'/letters/'+letterId+'/revisions/'+content.id+'/attachments/'+id}/></PanelBody></Panel></div></div>
  {confirm&&<CommandDialog title="Acknowledge delivery" operation="letter.acknowledge" onClose={()=>setConfirm(false)} perform={reason=>post('/delivery-acknowledgements/'+delivery.acknowledgementId+'/complete',{reason})}/>}</>
}
