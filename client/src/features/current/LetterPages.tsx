import { EmptyState } from '../../components/EmptyState'
import { useRef, useState } from 'react'
import { useBeforeUnload, useBlocker, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Dialog } from '../../components/Dialog'
import { api, getApiProblem } from '../../api/client'
import { Dropdown, Tabs } from 'antd'
import { CheckCircle2, LockKeyhole, MoreHorizontal, Trash2 } from 'lucide-react'
import { ChoiceField, Button, IconButton, Input, PageHeader, Panel, PanelBody, PanelHeader } from '../../components/ui'
import { DataTable } from '../../components/UnifiedDataTable'
import { toast } from '../../components/toastStore'
import { LetterBody, RichTextEditor } from '../letters/RichTextEditor'
import { hasBody } from '../letters/richText'
import { Badge, CommandDialog, dateTime, downloadPrivate, ErrorLine, humanize, Loading, localLetterUrl, post, put, RecordLink, useAuthority, useData, useRefresh } from './shared'
import type { Attachment, Delivery, DeliveryDetail, Draft, Entry, HistoryEvent, LetterDetail, Paged, Revision, RevisionRow } from './contracts'

function LetterDocument({title, body, hideTitle = false}: {title: string; body: string; hideTitle?: boolean}) {
  return <>
    <header className={hideTitle?"letter-document-header letter-document-print-title":"letter-document-header"}><h2>{title || 'Untitled Letter'}</h2></header>
    <div className="letter-document-body"><LetterBody body={body}/></div>
  </>
}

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
  if(data.error && [401,403,404].includes(getApiProblem(data.error).status || 0)) return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data && (data.isPending||data.error))return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <EmptyState size="page" title="Letter unavailable"/>
  return <LetterEditor key={letterId} detail={data.data} workflowId={data.data.workflowId||''} requestedTask={params.get('taskId')} refreshDetail={()=>data.refetch()}/>
}
function LetterEditor({detail,workflowId,requestedTask,refreshDetail}: {detail:LetterDetail;workflowId:string;requestedTask:string|null;refreshDetail:()=>Promise<{error:unknown}>}) {
  const navigate=useNavigate(),refresh=useRefresh()
  const location=useLocation()
  const confirmedNavigation=useRef(false)
  const [baseline,setBaseline]=useState(detail)
  const {can}=useAuthority()
  const path='/letters/'+detail.id
  const draft=detail.state==='DRAFT'
  const task=detail.taskId&&(!requestedTask||requestedTask===detail.taskId)?detail.taskId:null
  const actions=detail.allowedActions
  const [title,setTitle]=useState(detail.title)
  const [body,setBody]=useState(detail.body)
  const [editorEpoch,setEditorEpoch]=useState(0)
  const [files,setFiles]=useState(detail.attachments||[])
  const [staged,setStaged]=useState<string[]>([])
  const [editing,setEditing]=useState(draft&&actions.includes('SAVE'))
  const [command,setCommand]=useState('')
  const [entryId,setEntryId]=useState('')
  const [tab,setTab]=useState<'current'|'history'|'revisions'|'deliveries'>('current')
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState<unknown>(null)
  const [uncertain,setUncertain]=useState(false)
  const [reviewError,setReviewError]=useState<unknown>(null)
  const entries=useData<Entry[]>(path+'/submission-options',undefined,draft&&!!workflowId&&actions.includes('SUBMIT'))
  const available=entries.data?.filter(e=>e.available)||[]
  const dirty=title!==baseline.title||body!==baseline.body||files.map(f=>f.id).join(',')!==baseline.attachments.map(f=>f.id).join(',')
  const stale=detail.draftVersion!==baseline.draftVersion || detail.visibleRevisionId!==baseline.visibleRevisionId || detail.taskId!==baseline.taskId
  const canEdit= !uncertain && !stale && (draft ? actions.includes('SAVE') : !!task && !!detail.canEditForDecision)
  async function reviewCurrent(clearError=true){
    setReviewError(null)
    try {
      const result=await refreshDetail()
      if(result.error)setReviewError(result.error)
      else {setUncertain(false);if(clearError)setError(null)}
    } catch(e) { setReviewError(e) }
  }
  const blocker=useBlocker(() => (dirty || busy) && !confirmedNavigation.current)
  useBeforeUnload(event=>{if(dirty||busy){event.preventDefault();event.returnValue=''}})
  const content={title,body,attachmentIds:files.map(f=>f.id)}
  const validContent=!!title.trim()&&hasBody(body)&&title.length<=250&&content.body.length<=100000
  const mediaParams=task?{taskId:task,expectedRevisionId:detail.visibleRevisionId}:undefined
  const origin=location.state?.returnTo
  const back=typeof origin==='string' && /^\/(letters|work-queue)(\?|$)/.test(origin) ? origin : '/work-queue'+(workflowId?'?workflowId='+workflowId:'')
  const backState=location.state?.list ? {list:location.state.list} : undefined
  async function upload(file:File) {
    if (!canEdit || (draft && !actions.includes('UPLOAD'))) return
    setBusy(true);setError(null)
    try {const form=new FormData();form.append('file',file);const item=(await api.post<Attachment>(path+'/uploads',form,{params:mediaParams,timeout:90000})).data;setFiles(old=>[...old,item]);setStaged(old=>[...old,item.id])}
    catch(e){
      setError(e)
      const {code,status}=getApiProblem(e)
      if(code!=='SCANNER_UNAVAILABLE'&&(!status||status>=500||status===408||status===409)){
        setUncertain(true)
        await reviewCurrent(false)
      }
    }finally{setBusy(false)}
  }
  async function remove(id:string) {
    if (!canEdit) return
    setBusy(true);setError(null)
    try{if(staged.includes(id))await api.delete(path+'/uploads/'+id,{params:mediaParams});setFiles(old=>old.filter(f=>f.id!==id));setStaged(old=>old.filter(s=>s!==id))}
    catch(e){setError(e);const status=getApiProblem(e).status;if(!status||status>=500||status===408){setUncertain(true);await reviewCurrent()}}finally{setBusy(false)}
  }
  async function save() {
    if (!canEdit) return
    setBusy(true);setError(null)
    try{await put(path+'/draft',{expectedVersion:baseline.draftVersion,...content});const saved=(await api.get<LetterDetail>(path)).data;setBaseline(saved);setTitle(saved.title);setBody(saved.body);setEditorEpoch(n=>n+1);setStaged([]);await refresh();toast.success('Draft saved')}
    catch(e){setError(e);const status=getApiProblem(e).status;if(!status||status>=500||status===408||status===409){setUncertain(true);await reviewCurrent()}}finally{setBusy(false)}
  }
  const reviewerActions=task?actions.filter(a=>['SUBMIT','VERIFY','APPROVE','REJECT'].includes(a)):[]
  const canResubmit=detail.state==='REJECTED'&&!!detail.visibleRevisionId&&can('letter.resubmit')&&can('letter.create')&&can('letter.submit')
  const canStartEditing=!draft&&!!task&&!!detail.canEditForDecision&&!stale&&!editing
  const readOnly=!editing&&!canStartEditing&&!reviewerActions.length&&!canResubmit&&!(draft&&actions.includes('SUBMIT'))
  return <>
    <PageHeader title={(editing?title:detail.title).trim()||"Untitled Letter"} titleEditor={editing&&(draft||tab==='current')?<Input label="Title" hideLabel placeholder="Untitled Letter" maxLength={250} value={title} disabled={busy} readOnly={!canEdit} onChange={e=>setTitle(e.target.value)}/>:undefined} breadcrumbs={[{label:"Letters",to:workflowId?(back.startsWith("/letters")?back:"/letters?workflowId="+encodeURIComponent(workflowId)):undefined,state:back.startsWith("/letters")?backState:undefined}]} actions={<><Badge value={detail.state}/>{!back.startsWith("/letters")&&<Button onClick={()=>navigate(back,{state:backState})}>Work Queue</Button>}</>}/>
    {stale&&<div className="mb-3 rounded border border-line p-3"><p>This Letter changed. Copy any unsaved text before reloading.</p><Button onClick={()=>{setBaseline(detail);setTitle(detail.title);setBody(detail.body);setEditorEpoch(n=>n+1);setFiles(detail.attachments);setStaged([]);setEditing(detail.state==='DRAFT'&&detail.allowedActions.includes('SAVE'))}}>Reload Letter</Button></div>}
    {requestedTask&&!task&&<div className="mb-3 rounded border border-line bg-warning-soft p-3 text-warning">This responsibility is no longer available. Review the current Letter before taking any action.</div>}
    <ErrorLine error={error}/>
    {uncertain&&<div role="alert" className="mb-3 grid gap-2 text-warning"><p>The result is uncertain. Review the current Letter before making another change.</p><ErrorLine error={reviewError}/><Button disabled={busy} onClick={()=>void reviewCurrent()}>Refresh current Letter</Button></div>}
    {!draft&&<div className="mb-4"><Tabs activeKey={tab} onChange={value=>setTab(value as typeof tab)} items={(['current','revisions','history','deliveries'] as const).map(t=>({key:t,label:t==='current'?'Current Letter':humanize(t)}))}/></div>}
    {!draft&&tab!=='current'&&<Panel><PanelBody><LetterRecords key={tab} path={path} tab={tab} workflowId={workflowId}/></PanelBody></Panel>}
    <div className="current-split" style={!draft&&tab!=='current'?{display:'none'}:undefined}>
      <Panel><PanelBody className={editing?'grid gap-4':'letter-document-panel'}>
      {editing?<><RichTextEditor key={editorEpoch} initialBody={body} disabled={busy||!canEdit} onChange={setBody}/></>:<LetterDocument title={detail.title} body={detail.body} hideTitle/>}
      {editing&&!canEdit&&<p role="alert">Editing is no longer available. Review your changes before continuing.</p>}
      </PanelBody></Panel>
      <div className="current-letter-side grid gap-4">
        <Panel className="letter-actions">
          <PanelHeader title="Actions" actions={draft&&actions.includes('DELETE')&&<Dropdown trigger={['click']} menu={{items:[{key:'delete',label:'Delete draft',icon:<Trash2 size={16}/>,danger:true,disabled:busy}],onClick:()=>setCommand('delete')}}><IconButton label="More Letter actions" aria-haspopup="menu" disabled={busy}><MoreHorizontal size={18}/></IconButton></Dropdown>}/>
          <PanelBody className="letter-actions-body">
            {readOnly?<div className="letter-actions-readonly"><LockKeyhole size={17} aria-hidden="true"/><span>Read only</span></div>:<>
              <div className="letter-actions-secondary">
                {draft&&editing&&actions.includes('SAVE')&&<Button loading={busy} disabled={!canEdit||!dirty||title.length>250||content.body.length>100000} onClick={()=>void save()}>Save draft</Button>}
                {canStartEditing&&<Button onClick={()=>setEditing(true)}>Edit for decision</Button>}
                {!draft&&editing&&<Button disabled={busy||staged.length>0} onClick={()=>{setEditing(false);setTitle(detail.title);setBody(detail.body);setFiles(detail.attachments)}}>Discard edits</Button>}
              </div>
              <div className="letter-actions-feedback text-xs text-muted" aria-live="polite">
                {draft&&actions.includes('SUBMIT')&&<>
                  {dirty?<p>Save before submitting.</p>:validContent&&workflowId&&!stale&&!uncertain&&!busy?<p className="letter-actions-saved"><CheckCircle2 size={15} aria-hidden="true"/>All changes saved.</p>:null}
                  {(!title.trim()||!hasBody(body))&&<p>Enter a title and body before submitting.</p>}
                  {(title.length>250||body.length>100000)&&<p>The title or body exceeds the allowed length.</p>}
                  {!workflowId&&<p>This draft has no workflow and cannot be submitted. Create a new Letter in the correct workflow.</p>}
                </>}
                {!draft&&editing&&<p>Changes are saved with your decision.</p>}
                {canResubmit&&<p>Create a new draft from this Letter.</p>}
              </div>
              <div className="letter-actions-footer">
                {draft&&actions.includes('SUBMIT')&&<Button variant="primary" disabled={stale||dirty||!validContent||busy||!workflowId} onClick={()=>setCommand('submit')}>Submit</Button>}
                {reviewerActions.map(a=><Button key={a} variant={a==='REJECT'||reviewerActions.length>1?'secondary':'primary'} disabled={stale||busy||(editing&&dirty&&!canEdit&&a!=='REJECT')||(editing&&!validContent&&a!=='REJECT')} onClick={()=>setCommand(a)}>{humanize(a)}</Button>)}
                {canResubmit&&<Button variant="primary" onClick={()=>setCommand('resubmit')}>New resubmission</Button>}
              </div>
            </>}
          </PanelBody>
        </Panel>
        <Panel><PanelHeader title="Attachments"/><PanelBody><Files files={files} busy={busy||stale} add={editing&&canEdit&&(draft?actions.includes('UPLOAD'):true)?file=>void upload(file):undefined} remove={editing&&canEdit?id=>void remove(id):undefined} download={id=>staged.includes(id)?path+'/uploads/'+id+(task?'?taskId='+task+'&expectedRevisionId='+detail.visibleRevisionId:''):detail.visibleRevisionId?path+'/revisions/'+detail.visibleRevisionId+'/attachments/'+id:path+'/attachments/'+id}/></PanelBody></Panel>
      </div>
    </div>
    {command&&<CommandDialog title={command==='submit'?'Submit Letter':command==='delete'?'Delete draft':command==='resubmit'?'Create resubmission':humanize(command)+' Letter'} operation={command==='delete'||command==='resubmit'?undefined:'letter.'+command.toLowerCase()} danger={command==='delete'||command==='REJECT'} onClose={()=>setCommand('')} valid={!uncertain&&!stale&&!(editing&&dirty&&!canEdit&&command!=='REJECT')&&(command!=='submit'||(!workflowId||(!entries.isPending&&!entries.error&&available.length>0&&(available.length===1||available.some(e=>e.id===entryId)))))} perform={async reason=>{
      if(command==='delete'){await api.delete(path,{params:{expectedVersion:detail.draftVersion}});confirmedNavigation.current=true;navigate(back,{state:backState});return}
      if(command==='resubmit'){const d=await post<Draft>(path+'/resubmissions',{sourceRevisionId:detail.visibleRevisionId});navigate('/letters/'+d.id+'?workflowId='+d.workflowId);return}
      if(command==='submit'){await post(path+'/submit',{expectedVersion:detail.draftVersion,entryId:entryId||available[0]?.id,reason});navigate(back,{state:backState});return}
      await post(path+'/actions',{action:command,taskId:task,expectedRevisionId:detail.visibleRevisionId,reason,...(editing&&dirty&&command!=='REJECT'?{content}:{})});confirmedNavigation.current=true;navigate(back,{state:backState})
    }}>{command==='submit'&&workflowId&&<>{entries.isPending||entries.error?<Loading error={entries.error} retry={()=>void entries.refetch()}/>:<div className="grid gap-1"><ChoiceField label="Submission purpose" value={entryId||(available.length===1?available[0].id:'')} onChange={setEntryId} options={[...(available.length!==1?[{value:'',label:'Select purpose'}]:[]),...available.map(e=>({value:e.id,label:e.label}))]}/>{!available.length&&<span className="text-warning">No submission purpose is available. Contact your workflow administrator.</span>}</div>}</>}{command==='delete'&&<p>This permanently deletes the unsubmitted draft.</p>}{command==='REJECT'&&editing&&dirty&&<p>Unsaved content edits will not be included in the rejection.</p>}{editing&&dirty&&['SUBMIT','VERIFY','APPROVE'].includes(command)&&<p>Your edits and decision will be saved together.</p>}</CommandDialog>}
    {blocker.state==='blocked'&&<Dialog open title="Leave Letter?" onClose={()=>blocker.reset()} footer={<><Button onClick={()=>blocker.reset()}>Stay</Button><Button variant="danger" disabled={busy} onClick={()=>blocker.proceed()}>Discard and leave</Button></>}><p>{busy?'Wait for the current operation to finish before leaving.':'Your unsaved changes will be lost.'}</p></Dialog>}
  </>
}
function LetterRecords({path,tab,workflowId}:{path:string;tab:'history'|'revisions'|'deliveries';workflowId:string}) {
  const [page,setPage]=useState(0)
  const data=useData<Paged<HistoryEvent|RevisionRow|Delivery>>(path+'/'+tab,{page,size:20})
  const [revision,setRevision]=useState('')
  const selected=useData<Revision>(path+'/revisions/'+revision,undefined,!!revision)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  return <div className="grid gap-3">{!revision&&<DataTable<HistoryEvent|RevisionRow|Delivery> label={tab} mode="server" showHeader={false} rows={data.data?.items||[]} rowKey="id" emptyText={'No '+tab+' found'} pagination={data.data?{page:data.data.page,pageSize:data.data.size,total:data.data.totalItems,onChange:setPage}:undefined} columns={[
    {key:'record',render:(_,row)=>'event' in row?<div>{humanize(row.event)} <span className="text-muted text-xs">{dateTime(row.occurredAt)}</span></div>:'revisionNumber' in row?<div>Revision {row.revisionNumber} <span className="text-muted text-xs">{dateTime(row.createdAt)}</span></div>:<div>{row.responsibilityLabel} <span className="text-muted text-xs">{dateTime(row.deliveredAt)} · {humanize(row.referenceMode)}</span></div>},
    {key:'action',align:'right',render:(_,row)=>'event' in row?(row.state&&<Badge value={row.state}/>):'revisionNumber' in row?<Button onClick={()=>setRevision(row.id)}>View</Button>:<RecordLink url={localLetterUrl(row.detailUrl,workflowId)}>Open receipt</RecordLink>}
  ]}/>}
  {revision&&(selected.isPending||selected.error?<Loading error={selected.error} retry={()=>void selected.refetch()}/>:selected.data&&<Panel><PanelHeader title={'Historical revision '+selected.data.revisionNumber} actions={<Button onClick={()=>setRevision('')}>Back to revisions</Button>}/><PanelBody className="letter-document-panel"><LetterDocument title={selected.data.title} body={selected.data.body}/><div className="letter-document-attachments"><Files files={selected.data.attachments} download={id=>path+'/revisions/'+revision+'/attachments/'+id}/></div></PanelBody></Panel>)}
  </div>
}
export function ReceiptPage() {
  const {letterId='',deliveryId=''}=useParams()
  const location=useLocation(), navigate=useNavigate()
  const data=useData<DeliveryDetail>('/letters/'+letterId+'/deliveries/'+deliveryId)
  const [confirm,setConfirm]=useState(false)
  if(data.isPending||data.error)return <Loading error={data.error} retry={()=>void data.refetch()}/>
  if(!data.data)return <EmptyState size="page" title="Receipt unavailable"/>
  const {delivery,content}=data.data
  const workflowId=delivery.workflowId
  const origin=location.state?.returnTo
  const back=typeof origin==='string' && /^\/(letters|work-queue)(\?|$)/.test(origin) ? origin : '/work-queue'+(workflowId?'?workflowId='+workflowId:'')
  return <><PageHeader title="Receipt" breadcrumbs={[{label:"Letters",to:workflowId?(back.startsWith("/letters")?back:"/letters?workflowId="+encodeURIComponent(workflowId)):undefined,state:back.startsWith("/letters")&&location.state?.list?{list:location.state.list}:undefined},{label:content.title||"Untitled Letter"}]} actions={<><Badge value={delivery.visibleState}/>{!back.startsWith("/letters")&&<Button onClick={()=>navigate(back,{state:location.state?.list?{list:location.state.list}:undefined})}>Work Queue</Button>}</>}/>
  <div className="current-split"><Panel><PanelBody className="letter-document-panel"><LetterDocument title={content.title} body={content.body} hideTitle/></PanelBody></Panel><div className="current-letter-side grid gap-4"><Panel><PanelHeader title="Delivery"/><PanelBody className="grid gap-2"><p>{delivery.responsibilityLabel}</p><Badge value={delivery.referenceMode}/><p className="text-xs text-muted">{delivery.referenceMode==='SNAPSHOT'?'This is the version delivered to you.':'This shows the latest version available to you.'}</p><p className="text-xs text-muted">{dateTime(delivery.deliveredAt)} · {humanize(delivery.deliveredState)}</p>{delivery.acknowledgedAt?<Badge value="ACKNOWLEDGED"/>:delivery.acknowledgementId&&<Button variant="primary" onClick={()=>setConfirm(true)}>Acknowledge</Button>}</PanelBody></Panel><Panel><PanelHeader title="Attachments"/><PanelBody><Files files={content.attachments} download={id=>'/letters/'+letterId+'/revisions/'+content.id+'/attachments/'+id}/></PanelBody></Panel></div></div>
  {confirm&&<CommandDialog title="Acknowledge delivery" operation="letter.acknowledge" onClose={()=>setConfirm(false)} perform={reason=>post('/delivery-acknowledgements/'+delivery.acknowledgementId+'/complete',{reason})}/>}</>
}
