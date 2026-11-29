import type { Employee, HrScope, Permission, Profile, Role, Unit } from '../api/types'
import type { Acknowledgement, Attachment, LetterDetail, LetterHistory, LetterState, RevisionDetail } from '../features/letters/types'
import type { EligibleWorkflow, WorkflowChange, WorkflowDetail, WorkflowNode, WorkflowVersion } from '../features/workflows/types'
import type { WorkItem, WorkKind } from '../features/work-queue/api'

export const now = () => new Date().toISOString()
const ago = (days: number, hours = 0) => new Date(Date.now() - (days * 24 + hours) * 3600000).toISOString()
export const newId = () => crypto.randomUUID()
export const units: Unit[] = [
  { id: 'u-admin', name: 'Administration', isHr: false, active: true },
  { id: 'u-hr', name: 'Human Resources', isHr: true, active: true },
  { id: 'u-finance', name: 'Finance', isHr: false, active: true },
  { id: 'u-ict', name: 'Information Technology', isHr: false, active: true },
  { id: 'u-operations', name: 'Operations', isHr: false, active: true },
  { id: 'u-procurement', name: 'Procurement', isHr: false, active: true },
  { id: 'u-archive', name: 'Records Management', isHr: false, active: false },
]
export const roles: Role[] = [
  { id: 'r-super', key: 'SUPER_USER', displayName: 'Super User', active: true },
  { id: 'r-hr', key: 'HR_OFFICER', displayName: 'HR Officer', active: true },
  { id: 'r-director', key: 'DIRECTOR', displayName: 'Director', active: true },
  { id: 'r-manager', key: 'MANAGER', displayName: 'Manager', active: true },
  { id: 'r-officer', key: 'OFFICER', displayName: 'Officer', active: true },
  { id: 'r-assistant', key: 'ASSISTANT', displayName: 'Administrative Assistant', active: true },
]
const permissionKeys = [
  'letter.create','letter.submit','letter.review','letter.acknowledge','letter.edit_review','letter.read_history',
  'user.manage','user.transfer','access.grant_individual','access.historical_read_manage',
  'workflow.occupant_manage','workflow.leaf_manage','workflow.pause','audit.read',
]
export const permissions: Permission[] = permissionKeys.map((key, i) => ({ id: 'perm-' + (i + 1), key, individualGrantable: key === 'letter.edit_review' || key === 'letter.read_history' }))
export const profile: Profile = {
  id: 'preview-admin', username: 'preview', displayName: 'Preview user', roleKey: 'SUPER_USER',
  roleName: 'Mock preview', unitId: 'u-admin', unitName: 'Administration', mustChangePassword: false,
  // A deliberately combined view for inspecting every UI. Never a real account or role assignment.
  capabilities: [...permissionKeys],
  memberships: [
    { workflowId: 'wf-finance', nodeId: 'fin-officer', requiredRole: 'OFFICER' },
    { workflowId: 'wf-ict', nodeId: 'ict-manager', requiredRole: 'MANAGER' },
  ],
}
export function employee(id: string, displayName: string, username: string, roleId: string, unitId: string, mustChange = false, status: Employee['status'] = 'ACTIVE'): Employee {
  const role = roles.find(r => r.id === roleId)!
  const unit = units.find(u => u.id === unitId)!
  return { id, displayName, username, roleId, roleKey: role.key, roleName: role.displayName, unitId, unitName: unit.name, mustChange, status, version: 0 }
}
export const users: Employee[] = [
  employee('preview-admin','Preview user','preview','r-super','u-admin'),
  employee('emp-01','Anjali Perera','anjali.perera','r-hr','u-hr'),
  employee('emp-02','Nimal Fernando','nimal.fernando','r-director','u-admin'),
  employee('emp-03','Malini Silva','malini.silva','r-manager','u-finance'),
  employee('emp-04','Kavindu Jayasinghe','kavindu.j','r-officer','u-finance'),
  employee('emp-05','Tharushi Wijesinghe','tharushi.w','r-officer','u-finance'),
  employee('emp-06','Ruwan Senanayake','ruwan.s','r-manager','u-ict'),
  employee('emp-07','Dilani Bandara','dilani.b','r-officer','u-ict'),
  employee('emp-08','Sahan Kumara','sahan.k','r-assistant','u-operations'),
  employee('emp-09','Nadeesha Abeysekera','nadeesha.a','r-manager','u-operations'),
  employee('emp-10','Chamika de Silva','chamika.d','r-officer','u-procurement'),
  employee('emp-11','Isuru Gunawardena','isuru.g','r-officer','u-procurement',true),
  employee('emp-12','Sachini Herath','sachini.h','r-assistant','u-admin',false,'DISABLED'),
  employee('emp-13','Pradeep Ratnayake','pradeep.r','r-director','u-operations'),
  employee('emp-14','Ishara Karunaratne','ishara.k','r-manager','u-finance'),
]
export const roleGrants = new Map(roles.map(r => [r.id, r.key === 'SUPER_USER' || r.key === 'HR_OFFICER' ? [] : permissions.filter(p => p.key.startsWith('letter.') && (r.key !== 'ASSISTANT' || ['letter.create','letter.submit','letter.read_history'].includes(p.key))).map(p => p.id)]))
export const individualGrants = new Map<string,string[]>([['emp-01', permissions.filter(p => !p.key.startsWith('letter.')).map(p => p.id)], ['emp-04',['perm-5']]])
export const scopes = new Map<string,HrScope>([['emp-01',{kind:'SELECTED_UNITS',unitIds:['u-finance','u-ict']}]])
export function node(id: string, parentNodeId: string | null, roleId: string, occupantUserId: string | null): WorkflowNode {
  const user = users.find(u => u.id === occupantUserId)
  return { nodeId: id, versionNodeId: id + '-v1', parentNodeId, requiredRoleId: roleId, requiredRoleNameAtAdd: roles.find(r => r.id === roleId)?.displayName ?? 'Unassigned role', occupantUserId, occupantDisplayName: user?.displayName ?? null, available: !!user && user.status === 'ACTIVE' && !user.mustChange, addedAt: ago(12), retiredAt: null }
}
export const workflows: WorkflowDetail[] = [
  { id:'wf-finance', name:'Financial approvals', mode:'OPEN', version:3, unfinishedCount:4, structuralVersion:{id:'fin-v2',versionNumber:2,activatedAt:ago(12)}, activePauses:[], nodes:[
    node('fin-root',null,'r-director','emp-02'),node('fin-manager','fin-root','r-manager','emp-03'),node('fin-officer','fin-manager','r-officer','emp-04'),node('fin-officer2','fin-manager','r-officer','emp-05'),node('fin-manager2','fin-root','r-manager','emp-14'),node('fin-procurement','fin-manager2','r-officer','emp-10'),
  ]},
  { id:'wf-ict',name:'ICT service requests',mode:'OPEN',version:2,unfinishedCount:2,structuralVersion:{id:'ict-v1',versionNumber:1,activatedAt:ago(25)},activePauses:[],nodes:[
    node('ict-root',null,'r-director','emp-13'),node('ict-manager','ict-root','r-manager','emp-06'),node('ict-officer','ict-manager','r-officer','emp-07'),
  ]},
  { id:'wf-ops',name:'Operations approvals',mode:'OPEN',version:4,unfinishedCount:1,structuralVersion:{id:'ops-v1',versionNumber:1,activatedAt:ago(24)},activePauses:[{id:'pause-ops',authorityClass:'SUPER_USER',imposedAt:ago(1),reason:'Annual process review'}],nodes:[
    node('ops-root',null,'r-director','emp-13'),node('ops-manager','ops-root','r-manager','emp-09'),node('ops-assistant','ops-manager','r-assistant','emp-08'),
  ]},
  { id:'wf-proc',name:'Procurement review',mode:'DRAINING',version:2,unfinishedCount:1,structuralVersion:{id:'proc-v1',versionNumber:1,activatedAt:ago(20)},activePauses:[],nodes:[
    node('proc-root',null,'r-manager','emp-03'),node('proc-officer','proc-root','r-officer','emp-10'),
  ]},
  { id:'wf-records',name:'Records clearance',mode:'CLOSED',version:1,unfinishedCount:0,structuralVersion:{id:'records-v1',versionNumber:1,activatedAt:ago(2)},activePauses:[],nodes:[node('rec-root',null,'r-director','emp-02')]},
]
export const workflowVersions = new Map<string, (WorkflowVersion & {nodes:WorkflowNode[]})[]>(workflows.map(w => [w.id, [
  {...w.structuralVersion, nodes:structuredClone(w.nodes)},
  ...(w.id === 'wf-finance' ? [{id:'fin-v1',versionNumber:1,activatedAt:ago(35),endedAt:ago(12),nodes:structuredClone(w.nodes.slice(0,4))}] : []),
]]))
export const workflowChanges = new Map<string, WorkflowChange[]>(workflows.map(w => [w.id, [
  {id:w.id+'-change2',kind:w.activePauses.length ? 'PAUSE' : 'OCCUPANT_REPLACED',occurredAt:ago(1),reason:w.activePauses.length ? 'Annual process review' : 'Staffing adjustment'},
  {id:w.id+'-change1',kind:'WORKFLOW_CREATED',occurredAt:ago(30),reason:'Initial configuration'},
]]))
export function eligibleWorkflows(): EligibleWorkflow[] {
  return workflows.filter(w => ['wf-finance','wf-ict','wf-ops'].includes(w.id)).map(w => ({
    id:w.id,name:w.name,mode:w.mode,nodeId:w.nodes.at(-1)?.nodeId ?? '',versionId:w.structuralVersion.id,
    available:w.mode === 'OPEN' && !w.activePauses.length,
    unavailableReason:w.activePauses.length ? 'WORKFLOW_PAUSED' : w.mode !== 'OPEN' ? 'WORKFLOW_NOT_OPEN' : null,
  }))
}

export const sampleAttachment: Attachment = { id:'sample-attachment',originalName:'Supporting document.pdf',mediaType:'application/pdf',sizeBytes:590 }
export const stagedFiles = new Map<string, { letterId:string; attachment:Attachment; blob:Blob }>()
const definitions: {id:string; title:string; state:LetterState; workflow:string; action?:'VERIFY'|'APPROVE'|'BLOCKED'; author:string; days:number}[] = [
  {id:'letter-001',title:'Equipment procurement request',state:'UNDER_APPROVAL',workflow:'wf-finance',action:'VERIFY',author:'emp-04',days:1},
  {id:'letter-002',title:'Network infrastructure maintenance',state:'UNDER_APPROVAL',workflow:'wf-ict',action:'APPROVE',author:'emp-07',days:1},
  {id:'letter-003',title:'Monthly expenditure report — November',state:'APPROVED',workflow:'wf-finance',author:'emp-05',days:4},
  {id:'letter-004',title:'Office equipment allocation',state:'UNDER_APPROVAL',workflow:'wf-ops',action:'BLOCKED',author:'emp-08',days:2},
  {id:'letter-005',title:'Budget allocation for staff training',state:'DRAFT',workflow:'wf-finance',author:profile.id,days:0},
  {id:'letter-006',title:'Training programme proposal',state:'DRAFT',workflow:'wf-ops',author:profile.id,days:1},
  {id:'letter-007',title:'Purchase of replacement laptops',state:'REJECTED',workflow:'wf-ict',author:profile.id,days:5},
  {id:'letter-008',title:'Vehicle maintenance authorization',state:'APPROVED',workflow:'wf-ops',author:'emp-08',days:6},
  {id:'letter-009',title:'Annual stationery procurement',state:'TERMINATED',workflow:'wf-proc',author:'emp-10',days:9},
  {id:'letter-010',title:'Software licence renewal',state:'UNDER_APPROVAL',workflow:'wf-ict',action:'VERIFY',author:'emp-07',days:3},
  {id:'letter-011',title:'Quarterly finance review',state:'APPROVED',workflow:'wf-finance',author:profile.id,days:12},
  {id:'letter-012',title:'Untitled draft',state:'DRAFT',workflow:'wf-finance',author:profile.id,days:0},
]
export const letters: LetterDetail[] = definitions.map(d => ({
  id:d.id, title:d.title, state:d.state, authorUserId:d.author, createdAt:ago(d.days), draftVersion:d.state === 'DRAFT' ? 0 : null,
  body:'oas-richtext-v1\n<p><strong>Subject: '+d.title+'</strong></p><p>Please review the attached request and supporting information. The proposed activity is intended to support the department’s operational requirements.</p><h3>Requested action</h3><ul><li>Review the submitted information and supporting documents.</li><li>Confirm the proposed arrangements and applicable requirements.</li><li>Forward the request for further approval where required.</li></ul><p>Thank you for your consideration.</p>',
  attachments:d.id === 'letter-001' || d.id === 'letter-003' ? [sampleAttachment] : [],
  allowedActions:d.state === 'DRAFT' ? ['EDIT_DRAFT','UPLOAD','SUBMIT','COPY'] : d.action === 'VERIFY' || d.action === 'APPROVE' ? [d.action,'EDIT_REVIEW','UPLOAD','REJECT','COPY'] : d.state === 'REJECTED' ? ['COPY','CORRECT'] : ['COPY'],
  currentRevisionId:d.state === 'DRAFT' ? null : d.id+'-rev2',instanceId:d.state === 'DRAFT' ? null : d.id+'-instance',
  currentStepId:d.action === 'APPROVE' ? d.id+'-step3' : d.action ? d.id+'-step2' : null,rejectedSourceId:null,
}))
export const histories = new Map<string,LetterHistory>()
export const revisions = new Map<string,RevisionDetail[]>()
function snapshot(id: string) { const u = users.find(u => u.id === id); return {displayName:u?.displayName ?? 'Preview user',roleName:u?.roleName ?? 'Officer',unitName:u?.unitName ?? 'Administration'} }
for (const d of definitions) {
  if (d.state === 'DRAFT') continue
  const l = letters.find(x => x.id === d.id)!
  const w = workflows.find(x => x.id === d.workflow)!
  const steps = ['Officer','Manager','Director'].map((requiredRoleNameAtAdd,i) => ({id:l.id+'-step'+(i+1),nodeId:w.nodes[Math.min(i,w.nodes.length-1)].nodeId,versionNodeId:w.structuralVersion.id+'-'+i,sequenceNumber:i,requiredRoleNameAtAdd}))
  const actions: LetterHistory['actions'] = [{id:l.id+'-action1',stepId:steps[0].id,revisionId:l.id+'-rev1',actorUserId:l.authorUserId,kind:'SUBMIT',occurredAt:ago(d.days),reason:null,actorSnapshot:snapshot(l.authorUserId)}]
  if (d.action === 'APPROVE' || ['APPROVED','REJECTED','TERMINATED'].includes(d.state)) actions.push({id:l.id+'-action2',stepId:steps[1].id,revisionId:l.id+'-rev2',actorUserId:'emp-03',kind:d.state === 'REJECTED' ? 'REJECT' : 'VERIFY',occurredAt:ago(Math.max(0,d.days-1)),reason:d.state === 'REJECTED' ? 'Please attach the updated supplier quotation.' : null,actorSnapshot:snapshot('emp-03')})
  if (d.state === 'APPROVED') actions.push({id:l.id+'-action3',stepId:steps[2].id,revisionId:l.id+'-rev2',actorUserId:'emp-02',kind:'APPROVE',occurredAt:ago(Math.max(0,d.days-2)),reason:null,actorSnapshot:snapshot('emp-02')})
  const terminal = d.state !== 'UNDER_APPROVAL'
  histories.set(l.id,{instance:{id:l.instanceId!,workflowId:w.id,versionId:w.structuralVersion.id,state:terminal ? d.state : 'ACTIVE',startedAt:l.createdAt,endedAt:terminal ? ago(Math.max(0,d.days-2)) : null,terminationReason:d.state === 'TERMINATED' ? 'Workflow configuration review' : null},steps,actions,acknowledgements:[]})
  revisions.set(l.id,[{id:l.id+'-rev2',revisionNumber:2,title:l.title,body:l.body,createdBy:'emp-03',createdAt:ago(Math.max(0,d.days-1)),actorSnapshot:snapshot('emp-03'),attachments:l.attachments},{id:l.id+'-rev1',revisionNumber:1,title:l.title,body:'Initial draft submitted for review.',createdBy:l.authorUserId,createdAt:l.createdAt,actorSnapshot:snapshot(l.authorUserId),attachments:[]}])
}
export const acknowledgements: Acknowledgement[] = [
  {id:'ack-01',letterId:'letter-003',stepId:'letter-003-step2',outcome:'APPROVED',state:'OUTSTANDING',createdAt:ago(1),resolvedBy:null,resolvedAt:null,inherited:false},
  {id:'ack-02',letterId:'letter-007',stepId:'letter-007-step1',outcome:'REJECTED',state:'OUTSTANDING',createdAt:ago(3),resolvedBy:null,resolvedAt:null,inherited:true},
  {id:'ack-03',letterId:'letter-008',stepId:'letter-008-step2',outcome:'APPROVED',state:'COMPLETED',createdAt:ago(4),resolvedBy:profile.id,resolvedAt:ago(2),inherited:false},
]
export function workItems(kind: WorkKind): WorkItem[] {
  if (kind === 'ACKNOWLEDGEMENTS') return acknowledgements.filter(a=>a.state === 'OUTSTANDING').map(a=>({id:a.id,letterId:a.letterId,createdAt:a.createdAt,actionable:true,inherited:a.inherited,restriction:null}))
  const rows = letters.filter(l => kind === 'DRAFTS' ? l.state === 'DRAFT' : l.state === 'UNDER_APPROVAL' && l.currentStepId)
  return rows.map(l=>({id:kind === 'DRAFTS' ? l.id : l.currentStepId!,letterId:l.id,createdAt:l.createdAt,actionable:kind === 'DRAFTS' || l.allowedActions.some(a=>a==='VERIFY'||a==='APPROVE'),inherited:l.id==='letter-002',restriction:l.id==='letter-004' ? 'WORKFLOW_PAUSED' : null}))
}
export const notifications = [
  {id:'notice-01',eventKey:'REVIEW_READY',letterId:'letter-001',createdAt:ago(0,1),readAt:null as string|null},
  {id:'notice-02',eventKey:'LETTER_APPROVED',letterId:'letter-003',createdAt:ago(1),readAt:null},
  {id:'notice-03',eventKey:'RESPONSIBILITY_INHERITED',letterId:'letter-002',createdAt:ago(1,2),readAt:null},
  {id:'notice-04',eventKey:'LETTER_REJECTED',letterId:'letter-007',createdAt:ago(3),readAt:ago(2)},
  {id:'notice-05',eventKey:'WORKFLOW_TERMINATED',letterId:'letter-009',createdAt:ago(7),readAt:ago(6)},
]
export const auditEvents = [
  {id:'audit-1',actorId:'preview-admin',action:'workflow.occupant_replace',targetKind:'workflow',targetId:'wf-finance',occurredAt:ago(0,3),reason:'Staffing adjustment',actorSnapshot:snapshot('preview-admin'),context:{before:{occupant:'emp-04'},after:{occupant:'emp-05'}},affectedUnits:['u-finance']},
  {id:'audit-2',actorId:'emp-01',action:'user.unit_transfer',targetKind:'user',targetId:'emp-10',occurredAt:ago(1),reason:'Operational requirements',actorSnapshot:snapshot('emp-01'),context:{before:{unit:'u-operations'},after:{unit:'u-procurement'}},affectedUnits:['u-operations','u-procurement']},
  {id:'audit-3',actorId:'preview-admin',action:'workflow.pause',targetKind:'workflow',targetId:'wf-ops',occurredAt:ago(1,4),reason:'Annual process review',actorSnapshot:snapshot('preview-admin'),context:{mode:'OPEN',paused:true},affectedUnits:['u-operations']},
  {id:'audit-4',actorId:'preview-admin',action:'user.create',targetKind:'user',targetId:'emp-11',occurredAt:ago(3),reason:null,actorSnapshot:snapshot('preview-admin'),context:{status:'ACTIVE'},affectedUnits:['u-procurement']},
]
export const preferences = { inAppEnabled:true }
export const policy = {requireApprovalAck:true,requireRejectionAck:true}
