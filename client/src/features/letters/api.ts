import { api } from '../../api/client'
import type { Page } from '../../api/types'
import type { Acknowledgement, LetterContent, LetterDetail, LetterHistory, LetterState, LetterSummary, LetterView, RevisionDetail, RevisionSummary, StagedAttachment } from './types'

export const letterApi = {
  list: (params: { page: number; view: LetterView; state?: LetterState; search?: string; size?: number }, signal?: AbortSignal) => api.get<Page<LetterSummary>>('/letters', { params, signal }).then(r => r.data),
  detail: (id: string, signal?: AbortSignal) => api.get<LetterDetail>('/letters/' + id, { signal }).then(r => r.data),
  create: () => api.post<LetterDetail>('/letters', { title: '', body: '' }).then(r => r.data),
  save: (id: string, expectedVersion: number, content: LetterContent) => api.put<LetterDetail>('/letters/' + id + '/draft', { expectedVersion, ...content }).then(r => r.data),
  submit: (id: string, expectedVersion: number, workflowId: string) => api.post<LetterDetail>('/letters/' + id + '/submit', { expectedVersion, workflowId }).then(r => r.data),
  decide: (id: string, action: 'verify' | 'approve', expectedStepId: string, expectedRevisionId: string, changes?: LetterContent) => api.post('/letters/' + id + '/' + action, { expectedStepId, expectedRevisionId, ...(changes ? { changes } : {}) }),
  reject: (id: string, expectedStepId: string, expectedRevisionId: string, reason: string) => api.post('/letters/' + id + '/reject', { expectedStepId, expectedRevisionId, reason }),
  copy: (id: string, correction: boolean) => api.post<LetterDetail>('/letters/' + id + (correction ? '/correct' : '/copy')).then(r => r.data),
  history: (id: string) => api.get<LetterHistory>('/letters/' + id + '/history').then(r => r.data),
  revisions: (id: string, page = 0) => api.get<Page<RevisionSummary>>('/letters/' + id + '/revisions', { params: { page } }).then(r => r.data),
  revision: (id: string, revisionId: string) => api.get<RevisionDetail>('/letters/' + id + '/revisions/' + revisionId).then(r => r.data),
  upload: (id: string, file: File) => {
    const form = new FormData()
    form.append('file', file)
    return api.post<StagedAttachment>('/letters/' + id + '/uploads', form, { timeout: 90_000 }).then(r => r.data)
  },
  cancelUpload: (id: string, fileId: string) => api.delete('/letters/' + id + '/uploads/' + fileId),
  download: (id: string, fileId: string, context: 'current' | 'staged' | string = 'current') => {
    const suffix = context === 'current' ? '/attachments/' : context === 'staged' ? '/uploads/' : '/revisions/' + context + '/attachments/'
    return api.get<Blob>('/letters/' + id + suffix + fileId, { responseType: 'blob' }).then(r => r.data)
  },
  acknowledgements: (page = 0, completed = false) => api.get<Page<Acknowledgement>>('/me/acknowledgements', { params: { page, completed } }).then(r => r.data),
  acknowledge: (id: string) => api.post('/acknowledgements/' + id + '/complete'),
}
