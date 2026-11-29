import { AxiosError } from 'axios'
import type { AxiosAdapter, AxiosResponse, InternalAxiosRequestConfig } from 'axios'
import type { HrScope, Page, Role, Unit } from '../api/types'
import type { LetterContent, LetterDetail, RevisionDetail } from '../features/letters/types'
import type { TreeInput, WorkflowDetail } from '../features/workflows/types'
import type { WorkKind } from '../features/work-queue/api'
import * as data from './mockData'

function page<T>(items:T[], params:Record<string,unknown>):Page<T> {
  const size = Math.max(1,Number(params.size ?? 20))
  const index = Math.max(0,Number(params.page ?? 0))
  return {items:items.slice(index*size,(index+1)*size),page:index,size,totalItems:items.length,totalPages:Math.ceil(items.length/size)}
}
function find<T extends {id:string}>(items:T[], id:string):T {
  const item=items.find(x=>x.id===id)
  if (!item) throw new MockFailure(404,'Mock record not found.')
  return item
}
class MockFailure extends Error {
  status:number
  constructor(status:number,message:string) { super(message); this.status=status }
}
function unsupported():never { throw new MockFailure(501,'This operation is not simulated in the visual preview. Use the real backend to test it.') }
function bodyOf(config:InternalAxiosRequestConfig):Record<string,unknown> {
  if (typeof config.data === 'string') return JSON.parse(config.data) as Record<string,unknown>
  if (config.data && typeof config.data === 'object' && !(config.data instanceof FormData)) return config.data as Record<string,unknown>
  return {}
}
function listIds(body:Record<string,unknown>) { return Array.isArray(body.permissionIds) ? body.permissionIds.map(String) : [] }
function matches(value:string, filter:unknown) { return !filter || value===filter }
function search(value:string, filter:unknown) { return !filter || value.toLowerCase().includes(String(filter).toLowerCase()) }
function makeDraft(title='', body='', source:string|null=null):LetterDetail {
  const l:LetterDetail={id:data.newId(),title,body,authorUserId:data.profile.id,createdAt:data.now(),state:'DRAFT',draftVersion:0,attachments:[],allowedActions:['EDIT_DRAFT','UPLOAD','COPY',...(title.trim()&&body.trim()?['SUBMIT']:[])],currentRevisionId:null,currentStepId:null,instanceId:null,rejectedSourceId:source}
  data.letters.unshift(l)
  return l
}
function updateContent(l:LetterDetail, body:LetterContent) {
  l.title=body.title; l.body=body.body
  l.attachments=body.attachmentIds.map(id=>l.attachments.find(f=>f.id===id)??data.stagedFiles.get(id)?.attachment).filter((f):f is NonNullable<typeof f>=>!!f)
}
function recordDecision(l:LetterDetail, kind:'SUBMIT'|'VERIFY'|'APPROVE'|'REJECT', reason:string|null, changed:boolean) {
  const entries=data.revisions.get(l.id)??[]
  if (!entries.length || changed) {
    const revision:RevisionDetail={id:data.newId(),revisionNumber:(entries[0]?.revisionNumber??0)+1,title:l.title,body:l.body,createdBy:data.profile.id,createdAt:data.now(),actorSnapshot:{displayName:data.profile.displayName},attachments:structuredClone(l.attachments)}
    entries.unshift(revision);data.revisions.set(l.id,entries);l.currentRevisionId=revision.id
  }
  const history=data.histories.get(l.id)
  if (history && l.currentStepId && l.currentRevisionId) history.actions.push({id:data.newId(),stepId:l.currentStepId,revisionId:l.currentRevisionId,actorUserId:data.profile.id,kind,occurredAt:data.now(),reason,actorSnapshot:{displayName:data.profile.displayName}})
}
function finishLetter(l:LetterDetail, state:'APPROVED'|'REJECTED') {
  l.state=state;l.allowedActions=state==='REJECTED'?['COPY','CORRECT']:['COPY'];l.currentStepId=null
  const h=data.histories.get(l.id)
  if(h?.instance){h.instance.state=state;h.instance.endedAt=data.now()}
  data.acknowledgements.unshift({id:data.newId(),letterId:l.id,stepId:h?.steps[0]?.id??l.id,outcome:state,state:'OUTSTANDING',createdAt:data.now(),resolvedBy:null,resolvedAt:null,inherited:false})
  data.notifications.unshift({id:data.newId(),eventKey:state==='APPROVED'?'LETTER_APPROVED':'LETTER_REJECTED',letterId:l.id,createdAt:data.now(),readAt:null})
}
function workflowNodes(inputs:TreeInput[]) {
  const ids=new Map(inputs.map(n=>[n.clientKey,n.nodeId??data.newId()]))
  return inputs.map(n=>data.node(ids.get(n.clientKey)!,n.parentClientKey ? ids.get(n.parentClientKey)??null : null,n.requiredRoleId,n.occupantUserId))
}
function workflowChange(w:WorkflowDetail,kind:string,reason:unknown) {
  w.version++
  const history=data.workflowChanges.get(w.id)??[]
  history.unshift({id:data.newId(),kind,occurredAt:data.now(),reason:String(reason??'Mock preview')})
  data.workflowChanges.set(w.id,history)
}
function saveVersion(w:WorkflowDetail) {
  const list=data.workflowVersions.get(w.id)??[]
  if(list[0]) list[0].endedAt=data.now()
  list.unshift({...w.structuralVersion,nodes:structuredClone(w.nodes)})
  data.workflowVersions.set(w.id,list)
}
function read(config:InternalAxiosRequestConfig):unknown {
  const method=(config.method??'get').toLowerCase()
  const path=(config.url??'').replace(/^\/api\/v1(?=\/|$)/,'').split('?')[0]
  const p=path.split('/').filter(Boolean)
  const [resource,id,sub,extra,tail]=p
  const params=(config.params??{}) as Record<string,unknown>
  const b=bodyOf(config)
  if(resource==='health' && method==='get') return {status:'UP'}
  if(resource==='auth' && id==='me' && method==='get') return data.profile
  if(resource==='units'){
    if(method==='get'&&!id)return page(data.units,params)
    if(method==='post'&&!id){const u:Unit={id:data.newId(),name:String(b.name),isHr:false,active:true};data.units.push(u);return u}
    if(method==='patch'&&id){const u=find(data.units,id);if(typeof b.name==='string')u.name=b.name;if(typeof b.active==='boolean'&&!u.isHr)u.active=b.active;return u}
  }
  if(resource==='roles'){
    if(method==='get'&&!id)return page(data.roles,params)
    if(method==='post'&&!id){const r:Role={id:data.newId(),key:String(b.key),displayName:String(b.displayName),active:true};data.roles.push(r);return r}
    if(id){
      const r=find(data.roles,id)
      if(method==='patch'&&!sub){if(typeof b.displayName==='string')r.displayName=b.displayName;if(typeof b.active==='boolean')r.active=b.active;return r}
      if(sub==='permissions'){if(method==='get')return data.roleGrants.get(id)??[];if(method==='put'){data.roleGrants.set(id,listIds(b));return null}}
      if(sub==='historical-reading'&&method==='put'){const key=data.permissions.find(x=>x.key==='letter.read_history')!.id;const previous=(data.roleGrants.get(id)??[]).filter(x=>x!==key);data.roleGrants.set(id,b.enabled?[...previous,key]:previous);return null}
    }
  }
  if(resource==='permissions'&&method==='get')return data.permissions
  if(resource==='users'){
    if(method==='get'&&!id)return page(data.users.filter(u=>matches(u.unitId,params.unitId)&&matches(u.roleId,params.roleId)&&matches(u.status,params.status)&&search(u.displayName+' '+u.username,params.search)),params)
    if(method==='post'&&!id){if(!data.units.some(u=>u.id===b.unitId)||!data.roles.some(r=>r.id===b.roleId))throw new MockFailure(400,'Select an existing unit and role.');const u=data.employee(data.newId(),String(b.displayName),String(b.username),String(b.roleId),String(b.unitId),true);data.users.unshift(u);return u}
    if(id){
      const u=find(data.users,id)
      if(!sub&&method==='get')return u
      if(!sub&&method==='patch'){u.displayName=String(b.displayName);u.version++;return u}
      if(sub==='individual-permissions'){if(method==='get')return data.individualGrants.get(id)??[];if(method==='put'){data.individualGrants.set(id,listIds(b));return null}}
      if(sub==='hr-scope'){if(method==='get'){const s=data.scopes.get(id);if(!s)throw new MockFailure(404,'No assigned scope.');return s}if(method==='put'){data.scopes.set(id,b as unknown as HrScope);return null}if(method==='delete'){data.scopes.delete(id);return null}}
      if(sub==='historical-reading'&&method==='put'){const key=data.permissions.find(x=>x.key==='letter.read_history')!.id;const old=(data.individualGrants.get(id)??[]).filter(x=>x!==key);data.individualGrants.set(id,b.enabled?[...old,key]:old);return null}
      if(method==='post'){
        if(sub==='change-role'){const r=find(data.roles,String(b.roleId));u.roleId=r.id;u.roleKey=r.key;u.roleName=r.displayName}
        else if(sub==='transfer-unit'){const unit=find(data.units,String(b.unitId));u.unitId=unit.id;u.unitName=unit.name}
        else if(sub==='disable')u.status='DISABLED'
        else if(sub==='enable')u.status='ACTIVE'
        else if(sub==='reset-password')u.mustChange=true
        else return unsupported()
        u.version++;return u
      }
    }
  }
  if(resource==='workflows'){
    if(method==='get'&&!id)return page(data.workflows,params)
    if(method==='post'&&!id){const w:WorkflowDetail={id:data.newId(),name:String(b.name),mode:'CLOSED',version:0,unfinishedCount:0,structuralVersion:{id:data.newId(),versionNumber:1,activatedAt:data.now()},nodes:workflowNodes(b.nodes as TreeInput[]),activePauses:[]};data.workflows.unshift(w);saveVersion(w);return w}
    if(id){
      const w=find(data.workflows,id)
      if(method==='get'){
        if(!sub)return w
        if(sub==='versions'){const versions=data.workflowVersions.get(id)??[];return extra?find(versions,extra):page(versions,params)}
        if(sub==='changes')return page(data.workflowChanges.get(id)??[],params)
        if(sub==='termination-impact')return {workflowId:id,version:w.version,mode:w.mode,affectedInstances:w.unfinishedCount??0}
      }
      if(method==='patch'&&!sub){w.name=String(b.name);workflowChange(w,'RENAMED',b.reason);return w}
      if(method==='post'){
        if(sub==='reactivate'||sub==='end-draining')w.mode='OPEN'
        else if(sub==='drain')w.mode='DRAINING'
        else if(sub==='pauses'&&!extra)w.activePauses.push({id:data.newId(),authorityClass:'SUPER_USER',imposedAt:data.now(),reason:String(b.reason)})
        else if(sub==='pauses'&&tail==='lift')w.activePauses=w.activePauses.filter(x=>x.id!==extra)
        else if(sub==='nodes'&&!extra)w.nodes.push(data.node(data.newId(),String(b.parentNodeId),String(b.requiredRoleId),String(b.occupantUserId)))
        else if(sub==='nodes'&&extra&&tail==='replace-occupant'){const n=w.nodes.find(x=>x.nodeId===extra);if(!n)throw new MockFailure(404,'Node not found.');const replacement=data.node(n.nodeId,n.parentNodeId,n.requiredRoleId,String(b.replacementUserId));Object.assign(n,replacement)}
        else if(sub==='nodes'&&extra&&tail==='retire'){const n=w.nodes.find(x=>x.nodeId===extra);if(!n)throw new MockFailure(404,'Node not found.');n.retiredAt=data.now()}
        else if(sub==='activate-version'){w.nodes=workflowNodes(b.nodes as TreeInput[]);w.structuralVersion={id:data.newId(),versionNumber:w.structuralVersion.versionNumber+1,activatedAt:data.now()};saveVersion(w)}
        else return unsupported()
        workflowChange(w,String(sub).replaceAll('-','_').toUpperCase(),b.reason);return w
      }
    }
  }
  if(resource==='me'){
    if(id==='eligible-workflows'&&method==='get')return page(data.eligibleWorkflows(),params)
    if(id==='work-queue'&&method==='get'){
      if(sub==='counts')return {drafts:data.workItems('DRAFTS').length,reviews:data.workItems('REVIEWS').length,acknowledgements:data.workItems('ACKNOWLEDGEMENTS').length}
      return page(data.workItems((params.kind??'REVIEWS') as WorkKind),params)
    }
    if(id==='acknowledgements'&&method==='get')return page(data.acknowledgements.filter(a=>a.state===(params.completed?'COMPLETED':'OUTSTANDING')),params)
    if(id==='notifications'){if(method==='get')return page(data.notifications.filter(n=>params.unread===undefined||(!n.readAt)===params.unread),params);if(method==='post'&&sub&&extra==='read'){find(data.notifications,sub).readAt=data.now();return null}}
    if(id==='notification-preferences'){if(method==='put')data.preferences.inAppEnabled=Boolean(b.inAppEnabled);return data.preferences}
  }
  if(resource==='acknowledgements'&&id&&sub==='complete'&&method==='post'){const a=find(data.acknowledgements,id);a.state='COMPLETED';a.resolvedAt=data.now();a.resolvedBy=data.profile.id;return a}
  if(resource==='settings'&&id==='acknowledgement-policy'){if(method==='put'){data.policy.requireApprovalAck=Boolean(b.requireApprovalAck);data.policy.requireRejectionAck=Boolean(b.requireRejectionAck)}return data.policy}
  if(resource==='audit-events'&&method==='get')return id?find(data.auditEvents,id):page(data.auditEvents.filter(a=>matches(a.action,params.action)&&matches(a.targetKind,params.targetKind)),params)
  if(resource==='letters'){
    if(method==='get'&&!id)return page(data.letters.filter(l=>matches(l.state,params.state)&&search(l.title,params.search)&&(params.view!=='mine'||l.authorUserId===data.profile.id)&&(params.view!=='history'||l.state!=='DRAFT')).map(l=>({id:l.id,title:l.title,state:l.state,authorUserId:l.authorUserId,createdAt:l.createdAt,draftVersion:l.draftVersion})),params)
    if(method==='post'&&!id)return makeDraft(String(b.title??''),String(b.body??''))
    if(id){
      const l=find(data.letters,id)
      if(method==='get'){
        if(!sub)return l
        if(sub==='history')return data.histories.get(id)??{instance:null,steps:[],actions:[],acknowledgements:[]}
        if(sub==='revisions'&&tail!=='attachments')return extra?find(data.revisions.get(id)??[],extra):page((data.revisions.get(id)??[]).map(r=>({id:r.id,revisionNumber:r.revisionNumber,createdBy:r.createdBy,createdAt:r.createdAt})),params)
        if(sub==='attachments'||sub==='uploads'||tail==='attachments'){
          const fileId=tail==='attachments'?p[5]:extra
          const file=fileId?data.stagedFiles.get(fileId):undefined
          if(file?.letterId===id)return file.blob
          throw new MockFailure(501,'The sample attachment is illustrative. Upload a local file to test downloading.')
        }
      }
      if(method==='put'&&sub==='draft'){
        if(l.draftVersion!==b.expectedVersion)throw new MockFailure(409,'The preview draft has changed.')
        updateContent(l,b as unknown as LetterContent);l.draftVersion=(l.draftVersion??0)+1;l.allowedActions=['EDIT_DRAFT','UPLOAD','COPY',...(l.title.trim()&&l.body.trim()?['SUBMIT']:[])];return l
      }
      if(method==='post'&&sub==='uploads'){
        const file=config.data instanceof FormData?config.data.get('file'):null
        if(!(file instanceof File))throw new MockFailure(400,'Select a file.')
        const attachment={id:data.newId(),originalName:file.name,mediaType:file.type,sizeBytes:file.size}
        data.stagedFiles.set(attachment.id,{letterId:id,attachment,blob:file})
        return {...attachment,state:'READY',expiresAt:new Date(Date.now()+86400000).toISOString()}
      }
      if(method==='delete'&&sub==='uploads'&&extra){data.stagedFiles.delete(extra);return null}
      if(method==='post'&&(sub==='copy'||sub==='correct')){const draft=makeDraft(l.title,l.body,sub==='correct'?id:null);draft.attachments=structuredClone(l.attachments);return draft}
      if(method==='post'&&sub==='submit'){
        if(l.draftVersion!==b.expectedVersion)throw new MockFailure(409,'The preview draft has changed.')
        const w=find(data.workflows,String(b.workflowId))
        const steps=w.nodes.filter(n=>!n.retiredAt).slice(0,3).reverse().map((n,i)=>({id:data.newId(),nodeId:n.nodeId,versionNodeId:n.versionNodeId,sequenceNumber:i,requiredRoleNameAtAdd:n.requiredRoleNameAtAdd}))
        l.state='UNDER_APPROVAL';l.instanceId=data.newId();l.draftVersion=null;l.currentStepId=steps[0]?.id??null
        data.histories.set(id,{instance:{id:l.instanceId,workflowId:w.id,versionId:w.structuralVersion.id,state:'ACTIVE',startedAt:data.now(),endedAt:null,terminationReason:null},steps,actions:[],acknowledgements:[]})
        recordDecision(l,'SUBMIT',null,true)
        l.currentStepId=steps[1]?.id??null;l.allowedActions=['COPY'];return l
      }
      if(method==='post'&&(sub==='verify'||sub==='approve'||sub==='reject')){
        if(l.currentStepId!==b.expectedStepId||l.currentRevisionId!==b.expectedRevisionId)throw new MockFailure(409,'The preview review has changed.')
        if(sub!=='reject'&&b.changes)updateContent(l,b.changes as LetterContent)
        recordDecision(l,sub==='reject'?'REJECT':sub==='approve'?'APPROVE':'VERIFY',sub==='reject'?String(b.reason):null,sub!=='reject'&&!!b.changes)
        if(sub==='approve'||sub==='reject')finishLetter(l,sub==='approve'?'APPROVED':'REJECTED')
        else{l.currentStepId=null;l.allowedActions=['COPY']}
        return {letterId:id,stepId:b.expectedStepId,revisionId:l.currentRevisionId,decision:sub.toUpperCase(),state:l.state}
      }
    }
  }
  return unsupported()
}

// Axios adapter is intentionally terminal: no unmatched route ever reaches the network.
export const mockAdapter:AxiosAdapter=async config=>{
  let response:AxiosResponse
  try {
    const value=read(config)
    response={data:value instanceof Blob?value:structuredClone(value),status:200,statusText:'OK (mock)',headers:{},config}
  }catch(error){
    const status=error instanceof MockFailure?error.status:500
    const detail=error instanceof MockFailure?error.message:'The mock preview could not process this operation.'
    response={data:{status,code:'MOCK_PREVIEW',detail},status,statusText:'Mock preview error',headers:{},config}
    throw new AxiosError(detail,AxiosError.ERR_BAD_REQUEST,config,undefined,response)
  }
  return response
}
