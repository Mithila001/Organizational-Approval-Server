import { api } from '../../api/client'
import type { Page } from '../../api/types'

export type WorkKind = 'DRAFTS' | 'REVIEWS' | 'ACKNOWLEDGEMENTS'
export interface WorkItem { id: string; letterId: string; createdAt: string; actionable: boolean; inherited: boolean; restriction: string | null }
export interface WorkCounts { drafts: number; reviews: number; acknowledgements: number }
export const workKinds: { id: WorkKind; label: string; countKey: keyof WorkCounts }[] = [
  { id: 'DRAFTS', label: 'Drafts', countKey: 'drafts' },
  { id: 'REVIEWS', label: 'Pending reviews', countKey: 'reviews' },
  { id: 'ACKNOWLEDGEMENTS', label: 'Acknowledgements', countKey: 'acknowledgements' },
]
export const workApi = {
  counts: () => api.get<WorkCounts>('/me/work-queue/counts').then(r => r.data),
  list: (kind: WorkKind, page = 0, size = 20) => api.get<Page<WorkItem>>('/me/work-queue', { params: { kind, page, size } }).then(r => r.data),
}
