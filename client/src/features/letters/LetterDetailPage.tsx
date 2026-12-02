import { useCallback, useState } from 'react'
import { ArrowLeft, Copy, FileText, Paperclip, RefreshCw, Save, Send, Check, X } from 'lucide-react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useBeforeUnload, useNavigate, useParams } from 'react-router-dom'
import { Button, ButtonLink, Input, PageHeader, Panel, PanelBody, PanelFooter, PanelHeader, Select, StatusBadge, Textarea } from '../../components/ui'
import { isMockMode } from '../../api/client'
import { Dialog } from '../../components/Dialog'
import { useConfirm } from '../../components/useConfirm'
import { toast } from '../../components/toastStore'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { ReasonDialog } from '../../components/ReasonDialog'
import { allPages } from '../organization/api'
import { workflowApi } from '../workflows/api'
import { formatDate } from '../../utils/format'
import { Attachments } from './Attachments'
import { letterApi } from './api'
import { LetterHistoryPanel } from './LetterHistory'
import { LetterStatus } from './LetterStatus'
import { LetterBody, RichTextEditor } from './RichTextEditor'
import { hasBody, normalizeBodyForSave } from './richText'
import type { Attachment, LetterContent, LetterDetail } from './types'

function SubmitDialog({ letter, onClose, onDone }: { letter: LetterDetail; onClose: () => void; onDone: (value: LetterDetail) => void }) {
  const [workflowId, setWorkflowId] = useState('')
  const query = useQuery({ queryKey: ['eligible-workflows', 'options'], queryFn: () => allPages(workflowApi.eligible), staleTime: 0 })
  const mutation = useMutation({ meta: { successMessage: 'Letter submitted' }, mutationFn: () => {
    if (letter.draftVersion == null) throw new Error('Draft version is unavailable.')
    return letterApi.submit(letter.id, letter.draftVersion, workflowId)
  }, onSuccess: value => { onDone(value); onClose() } })
  return <Dialog open title="Submit Letter" onClose={() => { if (!mutation.isPending) onClose() }} footer={<><Button disabled={mutation.isPending} onClick={onClose}>Cancel</Button><Button variant="primary" disabled={mutation.isPending || !query.data?.some(w => w.id === workflowId && w.available)} onClick={() => mutation.mutate()}>Submit</Button></>}>
    <div className="grid gap-3"><QueryState pending={query.isPending} error={query.error}><Select label="Workflow" value={workflowId} onChange={e => setWorkflowId(e.target.value)}><option value="">Select workflow</option>{query.data?.map(w => <option key={w.id} value={w.id} disabled={!w.available}>{w.name}{w.available ? '' : ' · ' + (w.unavailableReason || 'Unavailable')}</option>)}</Select>{!query.data?.some(w => w.available) && <p className="text-sm text-warning">No eligible workflow is currently available.</p>}</QueryState><p className="text-sm text-muted">The Letter becomes read-only for its author after submission.</p><ErrorMessage error={mutation.error} /></div>
  </Dialog>
}

function Editor({ initial }: { initial: LetterDetail }) {
  const confirm = useConfirm()
  const cache = useQueryClient()
  const navigate = useNavigate()
  const [letter, setLetter] = useState(initial)
  const [title, setTitle] = useState(initial.title)
  const [body, setBody] = useState(initial.body)
  const [bodyHasContent, setBodyHasContent] = useState(() => isMockMode ? hasBody(initial.body) : !!initial.body.trim())
  const changeBody = useCallback((value: string, hasContent: boolean) => { setBody(value); setBodyHasContent(hasContent) }, [])
  const [files, setFiles] = useState<Attachment[]>(initial.attachments)
  const [staged, setStaged] = useState<string[]>([])
  const [uploading, setUploading] = useState(false)
  const [dialog, setDialog] = useState<'submit' | 'reject' | 'verify' | 'approve' | null>(null)
  const [editorEpoch, setEditorEpoch] = useState(0)
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const allowed = (action: string) => letter.allowedActions.includes(action)
  const draftEdit = allowed('EDIT_DRAFT')
  const reviewEdit = allowed('EDIT_REVIEW')
  const editable = draftEdit || reviewEdit
  const ids = files.map(f => f.id)
  function contentForSave(): LetterContent { return { title, body: isMockMode ? normalizeBodyForSave(body) : body, attachmentIds: ids } }
  const dirty = title !== letter.title || body !== letter.body || ids.join(',') !== letter.attachments.map(f => f.id).join(',')
  useBeforeUnload(event => { if (dirty) { event.preventDefault(); event.returnValue = '' } })
  const ready = !!title.trim() && bodyHasContent && title.length <= 250 && body.length <= 100000
  function invalidate(decision = false) {
    if (decision) void cache.invalidateQueries({ queryKey: ['letters', letter.id], refetchType: 'none' })
    void Promise.all([cache.invalidateQueries({ queryKey: ['letters', 'list'] }), cache.invalidateQueries({ queryKey: ['work-queue'] }), cache.invalidateQueries({ queryKey: ['acknowledgements'] }), cache.invalidateQueries({ queryKey: ['eligible-workflows'] })])
  }
  function apply(value: LetterDetail) {
    setLetter(value); setTitle(value.title); setBody(value.body); setBodyHasContent(isMockMode ? hasBody(value.body) : !!value.body.trim()); setFiles(value.attachments); setStaged([]); setEditorEpoch(n => n + 1)
    cache.setQueryData(['letters', value.id], value)
  }
  async function run(task: () => Promise<void>) {
    setBusy(true); setError(null)
    try { await task() } catch (e) { setError(e); if (!dialog) toast.error('Action not completed', 'Review the error in the Letter editor.') } finally { setBusy(false) }
  }
  async function addUploads(selected: File[]) {
    if (!selected.length) return
    setUploading(true)
    try {
      for (const file of selected) {
        const upload = await letterApi.upload(letter.id, file)
        setFiles(previous => [...previous, upload])
        setStaged(previous => [...previous, upload.id])
      }
    } finally { setUploading(false) }
  }
  async function removeFile(file: Attachment) {
    if (staged.includes(file.id)) {
      setUploading(true)
      try { await letterApi.cancelUpload(letter.id, file.id); setStaged(previous => previous.filter(id => id !== file.id)) }
      finally { setUploading(false) }
    }
    setFiles(previous => previous.filter(f => f.id !== file.id))
  }
  async function save() {
    if (letter.draftVersion == null) throw new Error('Draft version is unavailable.')
    if (title.length > 250 || body.length > 100000) throw new Error('Title or content exceeds the allowed length.')
    apply(await letterApi.save(letter.id, letter.draftVersion, contentForSave())); invalidate(); toast.success('Draft saved')
  }
  async function decide(action: 'verify' | 'approve') {
    if (!letter.currentStepId || !letter.currentRevisionId) throw new Error('Review preconditions are unavailable.')
    if (dirty && !ready) throw new Error('Enter a valid title and body.')
    await letterApi.decide(letter.id, action, letter.currentStepId, letter.currentRevisionId, dirty ? contentForSave() : undefined)
    invalidate(true); toast.success(action === 'approve' ? 'Letter approved' : 'Letter verified'); navigate('/work-queue?kind=REVIEWS')
  }
  async function reject(reason: string) {
    if (!letter.currentStepId || !letter.currentRevisionId) throw new Error('Review preconditions are unavailable.')
    await letterApi.reject(letter.id, letter.currentStepId, letter.currentRevisionId, reason)
    invalidate(true); navigate('/work-queue?kind=REVIEWS')
  }
  const locked = busy || uploading
  return <>
    <PageHeader title={letter.title || 'Untitled Letter'} actions={<><ButtonLink to="/letters" variant="ghost"><ArrowLeft />Letters</ButtonLink><Button disabled={locked} onClick={() => void run(async () => {
      if (dirty && !await confirm('Discard unsaved changes and reload the saved Letter?')) return
      apply(await letterApi.detail(letter.id))
    })}><RefreshCw />Reload</Button>{allowed('COPY') && <Button disabled={locked} onClick={() => void run(async () => { if (dirty && !await confirm('Copy the saved Letter, ignoring unsaved changes?')) return; const value = await letterApi.copy(letter.id, false); invalidate(); toast.success('Draft created'); navigate('/letters/' + value.id) })}><Copy />Copy</Button>}{allowed('CORRECT') && <Button variant="primary" disabled={locked} onClick={() => void run(async () => { const value = await letterApi.copy(letter.id, true); invalidate(); toast.success('Correction draft created'); navigate('/letters/' + value.id) })}>Create correction</Button>}</>} />
    {letter.rejectedSourceId && <p className="mb-3 text-sm text-muted">Correction of <Link className="text-primary underline" to={'/letters/' + letter.rejectedSourceId}>rejected Letter</Link></p>}
    <div className="letter-workspace">
      <Panel className="flex flex-col">
        <PanelHeader title={editable ? 'Letter content' : 'Letter'} icon={<FileText size={18} />} actions={dirty && <StatusBadge tone="warning">Unsaved changes</StatusBadge>} />
        <PanelBody className="grid gap-4">
          {editable ? <>
            <Input label="Title" placeholder="Enter Letter title" value={title} maxLength={250} disabled={locked} onChange={e => setTitle(e.target.value)} />
            <div className="grid gap-1.5">
              {isMockMode
                ? <><span className="text-[13px] font-medium">Body</span><RichTextEditor key={editorEpoch} initialBody={letter.body} onChange={changeBody} disabled={locked} /></>
                : <Textarea label="Body" rows={12} value={body} disabled={locked} onChange={event => changeBody(event.target.value, !!event.target.value.trim())} />}
              {body.length > 100000 && <p className="text-danger">Content exceeds 100,000 characters.</p>}
            </div>
          </> : <div className="letter-document"><LetterBody body={letter.body} /></div>}
          <ErrorMessage error={error} />
        </PanelBody>
        {(draftEdit || allowed('VERIFY') || allowed('APPROVE') || allowed('REJECT')) && <PanelFooter>
          {draftEdit && dirty && <span className="mr-auto text-xs text-muted">Save before submitting.</span>}
          {draftEdit && <><Button loading={busy && !dialog} disabled={locked || !dirty || body.length > 100000} onClick={() => void run(save)}><Save />Save draft</Button><Button variant="primary" disabled={locked || dirty || !ready || !allowed('SUBMIT')} onClick={() => setDialog('submit')}><Send />Submit</Button></>}
          {allowed('REJECT') && <Button variant="danger" disabled={locked} onClick={() => setDialog('reject')}><X />Reject</Button>}
          {allowed('VERIFY') && <Button variant="primary" disabled={locked || (dirty && !ready)} onClick={() => setDialog('verify')}><Check />Verify</Button>}
          {allowed('APPROVE') && <Button variant="success" disabled={locked || (dirty && !ready)} onClick={() => setDialog('approve')}><Check />Approve</Button>}
        </PanelFooter>}
      </Panel>
      <aside className="letter-side">
        <Panel>
          <PanelHeader title="Letter details" />
          <PanelBody className="grid gap-3">
            <div className="flex items-center justify-between gap-3"><span className="text-muted">State</span><LetterStatus state={letter.state} /></div>
            <div className="flex items-center justify-between gap-3"><span className="text-muted">Created</span><span className="font-medium">{formatDate(letter.createdAt)}</span></div>
            {letter.draftVersion !== null && <div className="flex items-center justify-between gap-3"><span className="text-muted">Draft version</span><span className="font-medium">{letter.draftVersion}</span></div>}
          </PanelBody>
        </Panel>
        <Panel>
          <PanelHeader title={'Attachments (' + files.length + ')'} icon={<Paperclip size={18} />} />
          <PanelBody><Attachments letterId={letter.id} files={files} staged={staged} editable={allowed('UPLOAD')} busy={locked} onAdd={addUploads} onRemove={removeFile} hideHeading /></PanelBody>
        </Panel>
        {letter.instanceId && <LetterHistoryPanel letterId={letter.id} currentStepId={letter.currentStepId} />}
      </aside>
    </div>
    {dialog === 'submit' && <SubmitDialog letter={letter} onClose={() => setDialog(null)} onDone={value => { apply(value); invalidate() }} />}
    {dialog === 'reject' && <ReasonDialog successMessage="Letter rejected" title="Reject Letter" danger onClose={() => setDialog(null)} onSubmit={reject}>{dirty && <p className="text-warning">Unsaved edits will be ignored. Rejection is recorded against the saved revision.</p>}</ReasonDialog>}
    {(dialog === 'verify' || dialog === 'approve') && <Dialog open title={dialog === 'verify' ? 'Verify Letter' : 'Approve Letter'} onClose={() => { if (!busy) setDialog(null) }} footer={<><Button disabled={busy} onClick={() => setDialog(null)}>Cancel</Button><Button variant="primary" loading={busy} onClick={() => void run(() => decide(dialog))}>{dialog === 'verify' ? 'Verify' : 'Approve'}</Button></>}>
      <div className="grid gap-2"><p>{dirty ? 'Your edits and the decision will be saved together.' : 'Record the decision against the current saved revision.'}</p><ErrorMessage error={error} /></div>
    </Dialog>}
  </>
}
export function LetterDetailPage() {
  const { letterId = '' } = useParams()
  const query = useQuery({ queryKey: ['letters', letterId], queryFn: ({ signal }) => letterApi.detail(letterId, signal), refetchOnMount: 'always', refetchOnWindowFocus: false })
  return <QueryState pending={query.isPending || (query.isFetching && !query.isFetchedAfterMount)} error={query.error} retry={() => void query.refetch()}>{query.data && <Editor key={query.data.id} initial={query.data} />}</QueryState>
}
