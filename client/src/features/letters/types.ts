export type LetterState = 'DRAFT' | 'UNDER_APPROVAL' | 'APPROVED' | 'REJECTED' | 'TERMINATED'
export type LetterView = 'accessible' | 'mine' | 'history'
export interface LetterSummary { id: string; authorUserId: string; state: LetterState; title: string; createdAt: string; draftVersion: number | null }
export interface Attachment { id: string; originalName: string; mediaType: string; sizeBytes: number }
export interface StagedAttachment extends Attachment { state: 'READY'; expiresAt: string }
export interface LetterDetail extends LetterSummary {
  body: string
  attachments: Attachment[]
  allowedActions: string[]
  currentRevisionId: string | null
  instanceId: string | null
  currentStepId: string | null
  rejectedSourceId: string | null
}
export interface LetterContent { title: string; body: string; attachmentIds: string[] }
export interface RevisionSummary { id: string; revisionNumber: number; createdBy: string; createdAt: string }
export interface RevisionDetail extends RevisionSummary { title: string; body: string; actorSnapshot: Record<string, unknown>; attachments: Attachment[] }
export interface LetterHistory {
  instance: { id: string; workflowId: string; versionId: string; state: string; startedAt: string; endedAt: string | null; terminationReason: string | null } | null
  steps: { id: string; nodeId: string; versionNodeId: string; sequenceNumber: number; requiredRoleNameAtAdd: string }[]
  actions: { id: string; stepId: string; revisionId: string; actorUserId: string; kind: string; occurredAt: string; reason: string | null; actorSnapshot: Record<string, unknown> | null }[]
  acknowledgements: { id: string; stepId: string; state: string; createdAt: string; resolvedBy: string | null; resolvedAt: string | null; resolutionReason: string | null; actorSnapshot: Record<string, unknown> | null }[]
}
export interface Acknowledgement { id: string; letterId: string; stepId: string; outcome: string; state: string; createdAt: string; resolvedBy: string | null; resolvedAt: string | null; inherited: boolean }
