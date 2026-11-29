// Development-only UI fixtures; these are not backend identities or permission grants.
export type TaskKind = 'DRAFTS' | 'REVIEWS' | 'ACKNOWLEDGEMENTS'
export type Task = {
  id: string
  title: string
  workflow: string
  kind: TaskKind
  action: 'Draft' | 'Verify' | 'Approve' | 'Acknowledge'
  updatedAt: string
  blocked?: boolean
  inherited?: boolean
}

export const previewTasks: Task[] = [
  { id: 'preview-001', title: 'Equipment procurement request', workflow: 'Finance approval', kind: 'REVIEWS', action: 'Verify', updatedAt: '2026-11-29T09:20:00+05:30' },
  { id: 'preview-002', title: 'Maintenance authorization', workflow: 'ICT approval', kind: 'REVIEWS', action: 'Approve', updatedAt: '2026-11-29T08:45:00+05:30', inherited: true },
  { id: 'preview-003', title: 'Monthly financial report', workflow: 'Finance approval', kind: 'ACKNOWLEDGEMENTS', action: 'Acknowledge', updatedAt: '2026-11-29T08:15:00+05:30' },
  { id: 'preview-004', title: 'Office equipment allocation', workflow: 'Administration', kind: 'REVIEWS', action: 'Verify', updatedAt: '2026-11-28T16:00:00+05:30', blocked: true },
  { id: 'preview-005', title: 'Budget allocation request', workflow: '—', kind: 'DRAFTS', action: 'Draft', updatedAt: '2026-11-28T14:10:00+05:30' },
  { id: 'preview-006', title: 'Training programme proposal', workflow: '—', kind: 'DRAFTS', action: 'Draft', updatedAt: '2026-11-27T11:30:00+05:30' },
]

export const previewMemberships = [
  { id: 'finance', name: 'Finance approval', responsibility: 'Finance manager', state: 'Open' },
  { id: 'ict', name: 'ICT approval', responsibility: 'Final approver', state: 'Open' },
  { id: 'admin', name: 'Administration', responsibility: 'Reviewer', state: 'Paused' },
] as const

export const taskKinds: { id: TaskKind; label: string }[] = [
  { id: 'DRAFTS', label: 'Drafts' },
  { id: 'REVIEWS', label: 'Pending reviews' },
  { id: 'ACKNOWLEDGEMENTS', label: 'Acknowledgements' },
]
