import type { Definition, Edge, GraphNode } from './contracts'
import type { Positions } from './graphModel'

export type StaffingRecovery = { key: string; roleId: string | null; occupants: string[]; actions?: GraphNode['checkpoint']['actions']; editingEnabled?: boolean }
export type WorkflowRecovery = { schema: 1; baseVersion: number; definition: Definition; positions: Positions; staffing?: StaffingRecovery }
export function parseWorkflowRecovery(raw: string | null): WorkflowRecovery | null {
  try {
    const value = JSON.parse(raw || 'null')
    const definition = value?.definition
    if (value?.schema !== 1 || !Number.isInteger(value.baseVersion) || !Array.isArray(definition?.nodes) || !Array.isArray(definition.edges) || !Array.isArray(definition.primaryRoutes)) return null
    if (!['PARTICIPANT_REVISIONS','FULL_COMMITTED_HISTORY'].includes(definition.historyPolicy) || !['CURRENT','SOURCE'].includes(definition.resubmissionPolicy)) return null
    if (!definition.nodes.every((n:GraphNode)=>n && n.checkpoint && typeof n.checkpoint.key==='string' && ['ENTRY','HUMAN','PASSIVE_DELIVERY','WORKFLOW_NOTIFICATION','END'].includes(n.checkpoint.type) && typeof n.label==='string' && Array.isArray(n.occupants) && Array.isArray(n.checkpoint.actions))) return null
    if (!definition.edges.every((e:Edge)=>e && typeof e.key==='string' && typeof e.source==='string' && typeof e.destination==='string' && Array.isArray(e.signals))) return null
    if (!definition.primaryRoutes.every((p:{route:{checkpoint:string;signal:string};edgeKey:string})=>p && p.route && typeof p.route.checkpoint==='string' && typeof p.route.signal==='string' && typeof p.edgeKey==='string')) return null
    if (!value.positions || typeof value.positions!=='object' || !Object.values(value.positions).every((p:unknown)=>!!p && typeof p==='object' && Number.isFinite((p as {x:number}).x) && Number.isFinite((p as {y:number}).y))) return null
    if (value.staffing && (typeof value.staffing.key !== 'string' || !(value.staffing.roleId === null || typeof value.staffing.roleId === 'string') || !Array.isArray(value.staffing.occupants) || value.staffing.occupants.length > 100 || !value.staffing.occupants.every((id:unknown)=>typeof id==='string') || !definition.nodes.some((n:GraphNode)=>n.checkpoint.key===value.staffing.key))) return null
    if (value.staffing?.actions && (!Array.isArray(value.staffing.actions) || !value.staffing.actions.every((a:unknown)=>typeof a==='string' && ['SUBMIT','VERIFY','APPROVE','REJECT'].includes(a)))) return null
    if (value.staffing?.editingEnabled !== undefined && typeof value.staffing.editingEnabled !== 'boolean') return null
    return value as WorkflowRecovery
  } catch { return null }
}
