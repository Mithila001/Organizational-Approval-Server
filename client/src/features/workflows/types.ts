export interface Workflow {
  id: string
  name: string
  mode: 'OPEN' | 'DRAINING' | 'CLOSED'
  version: number
  unfinishedCount?: number
}
export interface WorkflowNode {
  nodeId: string
  versionNodeId: string
  parentNodeId: string | null
  requiredRoleId: string
  requiredRoleNameAtAdd: string
  occupantUserId?: string | null
  occupantDisplayName?: string | null
  available?: boolean
  addedAt: string
  retiredAt?: string | null
}
export interface WorkflowVersion {
  id: string
  versionNumber: number
  activatedAt: string
  endedAt?: string | null
}
export interface WorkflowPause { id: string; authorityClass: string; imposedAt: string; reason?: string }
export interface WorkflowDetail extends Workflow {
  structuralVersion: WorkflowVersion
  nodes: WorkflowNode[]
  activePauses: WorkflowPause[]
}
export interface WorkflowChange { id: string; kind: string; occurredAt: string; reason?: string }
export interface EligibleWorkflow { id: string; name: string; mode: Workflow['mode']; nodeId: string; versionId: string; paused: boolean; available: boolean; unavailableReason: string | null }
export interface TreeInput { clientKey: string; parentClientKey: string | null; requiredRoleId: string; occupantUserId: string; nodeId?: string }
