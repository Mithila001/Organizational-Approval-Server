import type { Action, CheckpointType, Definition, Edge, GraphNode, Signal } from './contracts'

export const nodeTypes: CheckpointType[] = ['ENTRY','HUMAN','PASSIVE_DELIVERY','WORKFLOW_NOTIFICATION','END']
export const signals: Record<Action,Signal> = {SUBMIT:'SUBMITTED',VERIFY:'VERIFIED',APPROVE:'APPROVED',REJECT:'REJECTED'}
export const labels: Record<CheckpointType,string> = {ENTRY:'Entry',HUMAN:'Human responsibility',PASSIVE_DELIVERY:'Passive delivery',WORKFLOW_NOTIFICATION:'Workflow notification',END:'End'}
export const isStaffed = (type:CheckpointType) => ['ENTRY','HUMAN','PASSIVE_DELIVERY'].includes(type)
export const isActionable = (type:CheckpointType) => type==='ENTRY'||type==='HUMAN'
export const isDelivery = (type:CheckpointType) => type==='PASSIVE_DELIVERY'||type==='WORKFLOW_NOTIFICATION'
export const newKey = (prefix:string) => prefix+'_'+crypto.randomUUID()
export function makeNode(type: CheckpointType): GraphNode {
  return {checkpoint:{key:newKey('node'),type,actions:type==='ENTRY'?['SUBMIT']:type==='HUMAN'?['VERIFY']:[],recipientLimit:type==='WORKFLOW_NOTIFICATION'?100:type==='PASSIVE_DELIVERY'?10:0},label:labels[type],requiredRoleId:null,occupants:[],editingEnabled:false,referenceMode:type==='PASSIVE_DELIVERY'?'SNAPSHOT':null,acknowledgementMode:isDelivery(type)?'INFORMATIONAL':null,recipientSelector:type==='WORKFLOW_NOTIFICATION'?'{"originatingCreator":true}':null}
}
export function connectionError(definition: Definition,source:string,destination:string) {
  const a=definition.nodes.find(n=>n.checkpoint.key===source)
  const b=definition.nodes.find(n=>n.checkpoint.key===destination)
  if(!a||!b||source===destination||!isActionable(a.checkpoint.type)||b.checkpoint.type==='ENTRY')return 'Incompatible checkpoints.'
  if(definition.edges.some(e=>e.source===source&&e.destination===destination))return 'These checkpoints are already connected.'
  const pending=[destination],seen=new Set<string>()
  while(pending.length){const key=pending.pop()!;if(key===source)return 'This connection creates a cycle.';if(seen.has(key))continue;seen.add(key);pending.push(...definition.edges.filter(e=>e.source===key).map(e=>e.destination))}
  return ''
}
export function removeNode(d:Definition,key:string):Definition {
  const edges=d.edges.filter(e=>e.source!==key&&e.destination!==key)
  return {...d,nodes:d.nodes.filter(n=>n.checkpoint.key!==key),edges,primaryRoutes:d.primaryRoutes.filter(p=>p.route.checkpoint!==key&&edges.some(e=>e.key===p.edgeKey))}
}
export function removeEdge(d:Definition,key:string):Definition {
  return {...d,edges:d.edges.filter(e=>e.key!==key),primaryRoutes:d.primaryRoutes.filter(p=>p.edgeKey!==key)}
}
export function changeSignals(d:Definition,edge:Edge,next:Signal[]):Definition {
  return {...d,edges:d.edges.map(e=>e.key===edge.key?{...e,signals:next}:e),primaryRoutes:d.primaryRoutes.filter(p=>p.edgeKey!==edge.key||next.includes(p.route.signal))}
}
export function setPrimary(d:Definition,edge:Edge,signal:Signal,selected:boolean):Definition {
  const primaryRoutes=d.primaryRoutes.filter(p=>p.route.checkpoint!==edge.source||p.route.signal!==signal)
  if(selected)primaryRoutes.push({route:{checkpoint:edge.source,signal},edgeKey:edge.key})
  return {...d,primaryRoutes}
}
export type Position = {x:number;y:number}
export type Positions = Record<string,Position>
export const nodeWidth=190
export const nodeHeight=86
export function autoLayout(d:Definition):Positions {
  const depth:Record<string,number>=Object.fromEntries(d.nodes.map(n=>[n.checkpoint.key,0]))
  for(let pass=0;pass<d.nodes.length;pass++){
    let changed=false
    for(const e of d.edges){if(depth[e.source]===undefined||depth[e.destination]===undefined)continue;const next=Math.min(d.nodes.length-1,depth[e.source]+1);if(next>depth[e.destination]){depth[e.destination]=next;changed=true}}
    if(!changed)break
  }
  const rows:Record<number,number>={}
  return Object.fromEntries(d.nodes.map(n=>{const column=depth[n.checkpoint.key];const row=rows[column]||0;rows[column]=row+1;return [n.checkpoint.key,{x:32+column*285,y:36+row*132}]}))
}

// Orthogonal routes use facing ports even in very small positive gaps.
// If the boxes touch or overlap, use exposed outer faces and a bounded corridor.
export function routeEdge(source:Position,target:Position) {
  const sx=source.x,sy=source.y,tx=target.x,ty=target.y
  const scx=sx+nodeWidth/2,scy=sy+nodeHeight/2,tcx=tx+nodeWidth/2,tcy=ty+nodeHeight/2
  let points:Position[]
  if(tx>sx+nodeWidth||sx>tx+nodeWidth){
    const forward=tx>sx
    const from=forward?sx+nodeWidth:sx,to=forward?tx:tx+nodeWidth
    const mid=(from+to)/2
    points=[{x:from,y:scy},{x:mid,y:scy},{x:mid,y:tcy},{x:to,y:tcy}]
  }else if(ty>sy+nodeHeight||sy>ty+nodeHeight){
    const down=ty>sy
    const from=down?sy+nodeHeight:sy,to=down?ty:ty+nodeHeight
    const mid=(from+to)/2
    points=[{x:scx,y:from},{x:scx,y:mid},{x:tcx,y:mid},{x:tcx,y:to}]
  }else{
    // Both horizontal intervals and vertical intervals touch/overlap.
    // Exiting from the leftmost box's left face and the rightmost box's right
    // face avoids crossing either rectangle, even if their centers coincide.
    const forward=tx>=sx
    const from=forward?sx:sx+nodeWidth,to=forward?tx+nodeWidth:tx
    const left=Math.max(0,Math.min(sx,tx)-12),right=Math.max(sx,tx)+nodeWidth+12
    const outerFrom=forward?left:right,outerTo=forward?right:left
    const top=Math.max(0,Math.min(sy,ty)-12)
    points=[{x:from,y:scy},{x:outerFrom,y:scy},{x:outerFrom,y:top},
      {x:outerTo,y:top},{x:outerTo,y:tcy},{x:to,y:tcy}]
  }
  let path='M '+points[0].x+' '+points[0].y
  let labelX=points[0].x,labelY=points[0].y,longest=-1
  for(let i=1;i<points.length;i++){
    const a=points[i-1],b=points[i]
    const length=Math.abs(b.x-a.x)+Math.abs(b.y-a.y)
    if(!length)continue
    path+=a.y===b.y?' H '+b.x:' V '+b.y
    if(length>longest){longest=length;labelX=(a.x+b.x)/2;labelY=(a.y+b.y)/2}
  }
  return {path,labelX,labelY}
}
