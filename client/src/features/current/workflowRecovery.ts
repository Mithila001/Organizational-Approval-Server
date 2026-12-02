import type { Definition, Edge, GraphNode } from './contracts'
import { MAX_POSITION, parseEdgeLayouts } from './graphModel.ts'
import type { EdgeLayouts, Positions } from './graphModel'

export type StaffingRecovery = { key: string; roleId: string | null; occupants: string[]; actions?: GraphNode['checkpoint']['actions']; editingEnabled?: boolean }
export type WorkflowRecovery = { schema: 1; baseVersion: number; definition: Definition; positions: Positions; edgeLayouts?: EdgeLayouts; staffing?: StaffingRecovery }
// Personal layout is separate from unsaved business configuration.
export function restoreWorkflowPositions(raw: string | null, defaults: Positions): Positions {
  try {
    const value:unknown = JSON.parse(raw || 'null')
    if (!value || typeof value !== 'object' || Array.isArray(value)) return defaults
    const object = value as Record<string, unknown>
    const saved=object.schema===2&&object.positions&&typeof object.positions==='object'&&!Array.isArray(object.positions)?object.positions as Record<string,unknown>:object
    return Object.fromEntries(Object.entries(defaults).map(([key, fallback])=>{
      const point=saved[key]
      if(!point||typeof point!=='object')return [key,fallback]
      const {x,y}=point as {x?:unknown;y?:unknown}
      return [key,typeof x==='number'&&typeof y==='number'&&Number.isFinite(x)&&Number.isFinite(y)&&
        Math.abs(x)<=MAX_POSITION&&Math.abs(y)<=MAX_POSITION?{x,y}:fallback]
    }))
  } catch { return defaults }
}
export function restoreWorkflowEdgeLayouts(raw:string|null,definition:Definition):EdgeLayouts{
  try{
    const value=JSON.parse(raw||'null')
    return value?.schema===2?parseEdgeLayouts(value.edges,definition):{}
  }catch{return {}}
}
export function parseWorkflowRecovery(raw: string | null): WorkflowRecovery | null {
  try {
    const value = JSON.parse(raw || 'null')
    const definition = value?.definition
    if (value?.schema !== 1 || !Number.isInteger(value.baseVersion) || !Array.isArray(definition?.nodes) || !Array.isArray(definition.edges) || !Array.isArray(definition.primaryRoutes)) return null
    if (!['PARTICIPANT_REVISIONS','FULL_COMMITTED_HISTORY'].includes(definition.historyPolicy) || !['CURRENT','SOURCE'].includes(definition.resubmissionPolicy)) return null
    if (!definition.nodes.every((n:GraphNode)=>n && n.checkpoint && typeof n.checkpoint.key==='string' && ['ENTRY','HUMAN','PASSIVE_DELIVERY','WORKFLOW_NOTIFICATION','END'].includes(n.checkpoint.type) && typeof n.label==='string' && Array.isArray(n.occupants) && Array.isArray(n.checkpoint.actions))) return null
    if (!definition.edges.every((e:Edge)=>e && typeof e.key==='string' && typeof e.source==='string' && typeof e.destination==='string' && Array.isArray(e.signals))) return null
    if (!definition.primaryRoutes.every((p:{route:{checkpoint:string;signal:string};edgeKey:string})=>p && p.route && typeof p.route.checkpoint==='string' && typeof p.route.signal==='string' && typeof p.edgeKey==='string')) return null
    if (!value.positions || typeof value.positions!=='object' || !Object.values(value.positions).every((p:unknown)=>!!p && typeof p==='object' && Number.isFinite((p as {x:number}).x) && Number.isFinite((p as {y:number}).y) && Math.abs((p as {x:number}).x)<=MAX_POSITION && Math.abs((p as {y:number}).y)<=MAX_POSITION)) return null
    if (value.staffing && (typeof value.staffing.key !== 'string' || !(value.staffing.roleId === null || typeof value.staffing.roleId === 'string') || !Array.isArray(value.staffing.occupants) || value.staffing.occupants.length > 100 || !value.staffing.occupants.every((id:unknown)=>typeof id==='string') || !definition.nodes.some((n:GraphNode)=>n.checkpoint.key===value.staffing.key))) return null
    if (value.staffing?.actions && (!Array.isArray(value.staffing.actions) || !value.staffing.actions.every((a:unknown)=>typeof a==='string' && ['SUBMIT','VERIFY','APPROVE','REJECT'].includes(a)))) return null
    if (value.staffing?.editingEnabled !== undefined && typeof value.staffing.editingEnabled !== 'boolean') return null
    if(value.edgeLayouts!==undefined)value.edgeLayouts=parseEdgeLayouts(value.edgeLayouts,definition)
    return value as WorkflowRecovery
  } catch { return null }
}
