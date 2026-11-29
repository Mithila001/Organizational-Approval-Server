import { api } from '../../api/client'
import type { Page } from '../../api/types'
import type { EligibleWorkflow, TreeInput, Workflow, WorkflowChange, WorkflowDetail, WorkflowNode, WorkflowVersion } from './types'

export const workflowApi = {
  list: (page = 0, size = 20) => api.get<Page<Workflow>>('/workflows', { params: { page, size } }).then(r => r.data),
  detail: (id: string) => api.get<WorkflowDetail>('/workflows/' + id).then(r => r.data),
  eligible: (page = 0, size = 20) => api.get<Page<EligibleWorkflow>>('/me/eligible-workflows', { params: { page, size } }).then(r => r.data),
  versions: (id: string, page = 0) => api.get<Page<WorkflowVersion>>('/workflows/' + id + '/versions', { params: { page } }).then(r => r.data),
  version: (id: string, versionId: string) => api.get<WorkflowVersion & { nodes: WorkflowNode[] }>('/workflows/' + id + '/versions/' + versionId).then(r => r.data),
  changes: (id: string, page = 0) => api.get<Page<WorkflowChange>>('/workflows/' + id + '/changes', { params: { page } }).then(r => r.data),
  create: (name: string, nodes: TreeInput[]) => api.post<Workflow>('/workflows', { name, nodes }).then(r => r.data),
  activate: (id: string, expectedVersion: number, reason: string, nodes: TreeInput[]) => api.post('/workflows/' + id + '/activate-version', { expectedVersion, reason, nodes }),
}
