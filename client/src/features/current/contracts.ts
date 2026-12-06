import type { Page } from '../../api/types'

export type ReasonMode = 'REQUIRED' | 'OPTIONAL' | 'OFF'
export interface Metadata { operations: Record<string, ReasonMode>; capabilities: string[]; policyRevision: number }
export interface Workspace { id: string; name: string; availability: string; historyOnly: boolean; hasDocumentAccess: boolean; outstandingResponsibilities: number; currentVersionId: string | null }
export interface DefaultWorkflowPreference { defaultWorkflowId: string | null; defaultWorkflowName: string | null }
export type Kind = 'DRAFT' | 'HUMAN_TASK' | 'ACKNOWLEDGEMENT'
export interface Responsibility { id: string; kind: Kind; title: string | null; responsibilityLabel: string | null; workflowId: string; workflowName: string; letterId: string | null; detailUrl: string | null; deliveryId: string | null; availability: string; unavailableReason: string | null; allowedActions: string[]; versionId: string | null; visibleRevisionId: string | null; draftVersion: number | null; inherited: boolean; createdAt: string; updatedAt: string }
export interface LetterRow { id: string; title: string; state: string; detailUrl: string | null; deliveriesUrl: string | null; relationships: string[]; visibleRevisionId: string | null; updatedAt: string }
export interface Attachment { id: string; originalName: string; mediaType: string; sizeBytes: number }
export interface LetterDetail { id: string; workflowId: string | null; title: string; body: string; state: string; allowedActions: string[]; attachments: Attachment[]; visibleRevisionId: string | null; draftVersion: number | null; taskId: string | null; canEditForDecision?: boolean }
export interface Revision { id: string; title: string; body: string; attachments: Attachment[]; createdAt: string; revisionNumber: number }
export interface Delivery { id: string; letterId: string; workflowId: string; referenceMode: string; responsibilityLabel: string; deliveredAt: string; deliveredState: string; visibleState: string; visibleRevisionId: string | null; acknowledgementMode: string; acknowledgementId: string | null; acknowledgedAt: string | null; detailUrl: string | null }
export interface DeliveryDetail { delivery: Delivery; content: Revision }
export interface HistoryEvent { id: string; event: string; state: string | null; occurredAt: string; revisionId: string | null }
export interface RevisionRow { id: string; revisionNumber: number; createdAt: string }
export interface Draft { id: string; version: number; workflowId: string }
export interface Entry { id: string; label: string; available: boolean }
export interface Counts { total: number; drafts: number; humanTasks: number; acknowledgements: number }
export interface Notice { id: string; eventKey: string; workflowId: string | null; letterId: string | null; deliveryId: string | null; createdAt: string; readAt: string | null }
export type Paged<T> = Page<T>
export type CheckpointType = 'ENTRY' | 'HUMAN' | 'PASSIVE_DELIVERY' | 'WORKFLOW_NOTIFICATION' | 'END'
export type Action = 'SUBMIT' | 'VERIFY' | 'APPROVE' | 'REJECT'
export type Signal = 'SUBMITTED' | 'VERIFIED' | 'APPROVED' | 'REJECTED'
export interface GraphNode { checkpoint: { key: string; type: CheckpointType; actions: Action[]; recipientLimit: number }; label: string; requiredRoleId: string | null; occupants: string[]; editingEnabled: boolean; referenceMode: 'SNAPSHOT' | 'LIVE' | null; acknowledgementMode: 'INFORMATIONAL' | 'PERSONAL' | null; recipientSelector: string | null }
export interface Edge { key: string; source: string; destination: string; signals: Signal[] }
export interface Definition { nodes: GraphNode[]; edges: Edge[]; primaryRoutes: { route: { checkpoint: string; signal: Signal }; edgeKey: string }[]; historyPolicy: 'PARTICIPANT_REVISIONS' | 'FULL_COMMITTED_HISTORY'; resubmissionPolicy: 'CURRENT' | 'SOURCE' }
export interface Workflow { id: string; name: string; currentVersionId: string | null; mode: string; suspended: boolean; terminated: boolean; version: number }
export interface Version { id: string; lifecycle: string; number: number; sourceAdmission: boolean; suspended: boolean; version: number }
export interface StaffingRole { id: string; displayName: string; active: boolean; eligibleCount: number; units: { id: string; name: string; count: number }[] }
export interface StaffingChoice { id: string; username: string; displayName: string; unitName: string; eligible: boolean; accountStatus: string | null; capabilities: string[]; fullCapabilitiesVisible: boolean; reasons: string[] }
export interface AssignedOccupant { id: string; displayName: string | null; eligible: boolean }
export interface StaffingLabels { roleId: string | null; roleName: string | null; occupants: AssignedOccupant[]; coverageRequired?: boolean }
export interface VersionDefinition { id: string; lifecycle: string; version: number; checkpointIds: Record<string,string>; definition: Definition; workflowName: string; workflowVersion: number; staffingLabels: Record<string,StaffingLabels> }
export interface DiagnosticTarget { type: string; key?: string | null; signal?: string | null; occupantId?: string | null }
export interface Diagnostic { code: string; title: string; explanation: string; severity: string; targets: DiagnosticTarget[] }
export interface Preview { valid: boolean; diagnostics: Diagnostic[]; workload: { instances: number; recipientRecords: number } | null }
export interface Role { id: string; key: string; displayName: string; active: boolean; version: number }
export interface Unit { id: string; name: string; active: boolean; version: number }
export interface Employee { id: string; username: string; displayName: string; roleId: string; roleName: string; unitId: string; unitName: string; status: string; version: number; mustChangePassword: boolean }
export interface Setup { state: string; organizationName: string | null; demoDesignation: boolean; version: number }
export interface Readiness { ready: boolean; issues: { code: string; field?: string; message?: string; detail?: string; explanation?: string }[] }
