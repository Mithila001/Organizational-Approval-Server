import type { Action, CheckpointType, Definition, DiagnosticTarget, Edge, GraphNode, Signal } from './contracts'

export function diagnosticTarget(definition: Definition, target: DiagnosticTarget): { kind: 'node' | 'edge'; key: string } | null {
  let kind: 'node' | 'edge' | undefined
  let key = target.key || undefined
  if (target.type === 'CHECKPOINT' || target.type === 'SIGNAL' || target.type === 'STAFFING') kind = 'node'
  if (target.type === 'EDGE') kind = 'edge'
  if (target.type === 'CONFIGURATION' && key) {
    const node = /^nodes\[(\d+)\]/.exec(key)
    const edge = /^edges\[(\d+)\]/.exec(key)
    const primary = /^primaryRoutes\[(\d+)\]/.exec(key)
    if (node) { kind = 'node'; key = definition.nodes[Number(node[1])]?.checkpoint.key }
    else if (edge) { kind = 'edge'; key = definition.edges[Number(edge[1])]?.key }
    else if (primary) { kind = 'node'; key = definition.primaryRoutes[Number(primary[1])]?.route.checkpoint }
  }
  if (!kind || !key) return null
  const nodes = definition.nodes.filter(node => node.checkpoint.key === key).length
  const edges = definition.edges.filter(edge => edge.key === key).length
  if ((kind === 'node' && nodes === 1 && edges === 0) || (kind === 'edge' && edges === 1 && nodes === 0)) return {kind, key}
  return null
}

export const nodeTypes: CheckpointType[] = ['ENTRY','HUMAN','PASSIVE_DELIVERY','WORKFLOW_NOTIFICATION','END']
export const signals: Record<Action,Signal> = {SUBMIT:'SUBMITTED',VERIFY:'VERIFIED',APPROVE:'APPROVED',REJECT:'REJECTED'}
export const labels: Record<CheckpointType,string> = {ENTRY:'Entry',HUMAN:'Human responsibility',PASSIVE_DELIVERY:'Passive delivery',WORKFLOW_NOTIFICATION:'Workflow notification',END:'End'}
export const isStaffed = (type:CheckpointType) => ['ENTRY','HUMAN','PASSIVE_DELIVERY'].includes(type)
export const isActionable = (type:CheckpointType) => type==='ENTRY'||type==='HUMAN'
export const isDelivery = (type:CheckpointType) => type==='PASSIVE_DELIVERY'||type==='WORKFLOW_NOTIFICATION'
export const newKey = (prefix:string) => prefix+'_'+crypto.randomUUID()
export const nodeDescriptions: Record<CheckpointType,string> = {
  ENTRY:'An initial Letter submission purpose. Receives no incoming connections.',
  HUMAN:'An assigned responsibility that acts on a Letter using its configured actions and permissions.',
  PASSIVE_DELIVERY:'Delivers an authorized fixed snapshot or live reference to recipients, with optional acknowledgement. Does not route the Letter onward.',
  WORKFLOW_NOTIFICATION:'Notifies configured recipients, optionally with a Letter reference and acknowledgement. Does not perform human approval.',
  END:'Explicitly terminates an actionable Letter path. Has no outgoing connections.',
}
export const MAX_NODES=100, MAX_EDGES=400, GRID=16, MAX_POSITION=100000
export function placeEdgeLabel(candidates:{x:number;y:number;axis:'x'|'y'}[],width:number,height:number,obstacles:{x:number;y:number;width:number;height:number}[],manual:boolean){
  const options=candidates.flatMap(p=>p.axis==='x'
    ? [p.y-height-5,p.y+5].map(y=>({x:p.x-width/2,y,width,height}))
    : [p.x+8,p.x-width-8].map(x=>({x,y:p.y-height/2,width,height})))
  options.push(...candidates.filter(p=>p.axis==='x').flatMap(p=>[p.y-nodeHeight/2-height-5,p.y+nodeHeight/2+5].map(y=>({x:p.x-width/2,y,width,height}))))
  return manual?options[0]:options.find(a=>!obstacles.some(b=>a.x<b.x+b.width&&a.x+a.width>b.x&&a.y<b.y+b.height&&a.y+a.height>b.y))||options[0]
}
export function nextNodeName(type:CheckpointType,nodes:GraphNode[],minimum=1):string {
  const prefix=labels[type]+' '
  const names=new Set(nodes.map(n=>n.label.trim().toLowerCase()))
  let count=minimum
  for(const n of nodes){
    if(!n.label.startsWith(prefix))continue
    const suffix=n.label.slice(prefix.length)
    const value=Number(suffix)
    if(/^\d+$/.test(suffix)&&Number.isSafeInteger(value)&&value<Number.MAX_SAFE_INTEGER)count=Math.max(count,value+1)
  }
  if(!Number.isSafeInteger(count)||count<1||count>1_000_000_000)count=1
  while(names.has((prefix+count).toLowerCase()))count++
  return prefix+count
}
export function makeNode(type: CheckpointType,nodes:GraphNode[]=[],minimum=1): GraphNode {
  return {checkpoint:{key:newKey('node'),type,actions:type==='ENTRY'?['SUBMIT']:type==='HUMAN'?['VERIFY']:[],recipientLimit:type==='WORKFLOW_NOTIFICATION'?100:type==='PASSIVE_DELIVERY'?10:0},label:nextNodeName(type,nodes,minimum),requiredRoleId:null,occupants:[],editingEnabled:false,referenceMode:type==='PASSIVE_DELIVERY'?'SNAPSHOT':null,acknowledgementMode:isDelivery(type)?'INFORMATIONAL':null,recipientSelector:type==='WORKFLOW_NOTIFICATION'?'{"originatingCreator":true}':null}
}
export function availableSignals(d:Definition,source:string):Signal[]{
  const node=d.nodes.find(n=>n.checkpoint.key===source)
  return node&&isActionable(node.checkpoint.type)?[...new Set(node.checkpoint.actions.map(a=>signals[a]))]:[]
}
// An incomplete draft can lack continuing routes or staffing. Reject only the
// invalid candidate here; the server remains authoritative for full validation.
export function connectionError(d:Definition,source:string,destination:string,chosen?:Signal[],replacing?:string):string {
  const a=d.nodes.find(n=>n.checkpoint.key===source),b=d.nodes.find(n=>n.checkpoint.key===destination)
  if(!a||!b)return 'Checkpoint is unavailable.'
  if(source===destination)return 'A checkpoint cannot connect to itself.'
  if(!isActionable(a.checkpoint.type))return 'This checkpoint cannot send connections.'
  if(b.checkpoint.type==='ENTRY')return 'Entry cannot receive a connection.'
  const supported=availableSignals(d,source)
  if(!supported.length)return 'Configure an action on the source first.'
  if(chosen&&(!chosen.length||new Set(chosen).size!==chosen.length||chosen.some(x=>!supported.includes(x))))return 'Choose supported action signals.'
  const edges=d.edges.filter(e=>e.key!==replacing)
  if(edges.some(e=>e.source===source&&e.destination===destination))return 'These checkpoints are already connected.'
  if(edges.length>=MAX_EDGES)return 'The workflow has reached its 400 connection limit.'
  const adjacency=new Map<string,string[]>()
  for(const e of edges){const list=adjacency.get(e.source)||[];list.push(e.destination);adjacency.set(e.source,list)}
  const pending=[destination],seen=new Set<string>()
  while(pending.length){const key=pending.pop()!;if(key===source)return 'This connection creates a cycle.';if(seen.has(key))continue;seen.add(key);pending.push(...(adjacency.get(key)||[]))}
  // At most eight actionable destinations per signal (including the continuing path).
  // A missing primary is allowed while drafting; full workload is server-validated.
  if(b.checkpoint.type==='HUMAN'||b.checkpoint.type==='END'){
    const types=new Map(d.nodes.map(n=>[n.checkpoint.key,n.checkpoint.type]))
    const outgoing=edges.filter(e=>e.source===source)
    const issue=(signal:Signal)=>{
      const matches=outgoing.filter(e=>e.signals.includes(signal))
      if(b.checkpoint.type==='END'&&matches.some(e=>types.get(e.destination)==='END'))return 'This action already has an End destination.'
      const count=matches.filter(e=>types.get(e.destination)==='HUMAN'||types.get(e.destination)==='END').length
      return count>=8?'This action has reached its actionable destination limit.':''
    }
    if(chosen){for(const signal of chosen){const problem=issue(signal);if(problem)return problem}}
    else if(supported.every(signal=>!!issue(signal)))return issue(supported[0])
  }
  return ''
}
export function reconnectEdge(d:Definition,edge:Edge,source:string,destination:string):Definition {
  if(connectionError(d,source,destination,edge.signals,edge.key))return d
  const target=d.nodes.find(n=>n.checkpoint.key===destination)
  return {...d,edges:d.edges.map(e=>e.key===edge.key?{...e,source,destination}:e),primaryRoutes:d.primaryRoutes.filter(p=>p.edgeKey!==edge.key||(source===edge.source&&(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END')))}
}
export function removeNodes(d:Definition,keys:string[]):Definition{
  const removed=new Set(keys)
  const edges=d.edges.filter(e=>!removed.has(e.source)&&!removed.has(e.destination))
  const edgeKeys=new Set(edges.map(e=>e.key))
  return {...d,nodes:d.nodes.filter(n=>!removed.has(n.checkpoint.key)),edges,primaryRoutes:d.primaryRoutes.filter(p=>edgeKeys.has(p.edgeKey)&&!removed.has(p.route.checkpoint))}
}
export function removeNode(d:Definition,key:string):Definition {
  return removeNodes(d,[key])
}
export function removeEdge(d:Definition,key:string):Definition {
  return {...d,edges:d.edges.filter(e=>e.key!==key),primaryRoutes:d.primaryRoutes.filter(p=>p.edgeKey!==key)}
}
export function changeSignals(d:Definition,edge:Edge,next:Signal[]):Definition {
  if(connectionError(d,edge.source,edge.destination,next,edge.key))return d
  return {...d,edges:d.edges.map(e=>e.key===edge.key?{...e,signals:next}:e),primaryRoutes:d.primaryRoutes.filter(p=>p.edgeKey!==edge.key||next.includes(p.route.signal))}
}
export function setPrimary(d:Definition,edge:Edge,signal:Signal,selected:boolean):Definition {
  const target=d.nodes.find(n=>n.checkpoint.key===edge.destination)
  if(!edge.signals.includes(signal)||!availableSignals(d,edge.source).includes(signal)||!(target?.checkpoint.type==='HUMAN'||target?.checkpoint.type==='END'))return d
  const primaryRoutes=d.primaryRoutes.filter(p=>p.route.checkpoint!==edge.source||p.route.signal!==signal||(!selected&&p.edgeKey!==edge.key))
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
function automaticPoints(source:Position,target:Position):Position[] {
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
    const left=Math.min(sx,tx)-12,right=Math.max(sx,tx)+nodeWidth+12
    const outerFrom=forward?left:right,outerTo=forward?right:left
    const top=Math.min(sy,ty)-12
    points=[{x:from,y:scy},{x:outerFrom,y:scy},{x:outerFrom,y:top},
      {x:outerTo,y:top},{x:outerTo,y:tcy},{x:to,y:tcy}]
  }
  return normalizePoints(points)
}
export type EdgeSide='top'|'right'|'bottom'|'left'
export type EdgeLayout={source:string;destination:string;sourceSide?:EdgeSide;destinationSide?:EdgeSide;segment?:number;axis?:'x'|'y';delta?:number;labelFraction?:number}
export type EdgeLayouts=Record<string,EdgeLayout>
export type Segment={index:number;a:Position;b:Position;length:number;axis:'x'|'y'}
export const clamp=(value:number,min:number,max:number)=>Math.max(min,Math.min(max,value))
export function normalizePoints(points:Position[]):Position[]{
  const result:Position[]=[]
  for(const point of points){
    const last=result.at(-1)
    if(last&&last.x===point.x&&last.y===point.y)continue
    const before=result.at(-2)
    if(before&&last&&((before.x===last.x&&last.x===point.x&&(last.y-before.y)*(point.y-last.y)>=0)||(before.y===last.y&&last.y===point.y&&(last.x-before.x)*(point.x-last.x)>=0)))result.pop()
    result.push(point)
  }
  return result
}
export function segmentsOf(points:Position[]):Segment[]{
  return points.slice(1).map((b,index)=>{const a=points[index];return {index,a,b,length:Math.abs(b.x-a.x)+Math.abs(b.y-a.y),axis:a.x===b.x?'y':'x'}})
}
function crossesBox(s:Segment,box:Position){
  return s.axis==='x'?s.a.y>box.y&&s.a.y<box.y+nodeHeight&&Math.max(s.a.x,s.b.x)>box.x&&Math.min(s.a.x,s.b.x)<box.x+nodeWidth:
    s.a.x>box.x&&s.a.x<box.x+nodeWidth&&Math.max(s.a.y,s.b.y)>box.y&&Math.min(s.a.y,s.b.y)<box.y+nodeHeight
}
function validRoute(points:Position[],source:Position,target:Position){
  const segments=segmentsOf(points)
  return points.every(p=>Number.isFinite(p.x)&&Number.isFinite(p.y)&&Math.abs(p.x)<=MAX_POSITION+512&&Math.abs(p.y)<=MAX_POSITION+512)&&
    segments.every((s,i)=>(s.a.x===s.b.x||s.a.y===s.b.y)&&s.length>0&&!crossesBox(s,source)&&!crossesBox(s,target)&&
      (!i||segments[i-1].axis!==s.axis||(segments[i-1].b[s.axis]-segments[i-1].a[s.axis])*(s.b[s.axis]-s.a[s.axis])>0))
}
function sidedPoints(source:Position,target:Position,layout?:EdgeLayout):Position[]{
  const automatic=automaticPoints(source,target)
  if(!layout?.sourceSide&&!layout?.destinationSide)return automatic
  const sideOf=(point:Position,box:Position):EdgeSide=>point.x===box.x?'left':point.x===box.x+nodeWidth?'right':point.y===box.y?'top':'bottom'
  const endpoint=(box:Position,side:EdgeSide):Position=>side==='left'?{x:box.x,y:box.y+nodeHeight/2}:side==='right'?{x:box.x+nodeWidth,y:box.y+nodeHeight/2}:side==='top'?{x:box.x+nodeWidth/2,y:box.y}:{x:box.x+nodeWidth/2,y:box.y+nodeHeight}
  const offset=(point:Position,side:EdgeSide):Position=>({x:point.x+(side==='left'?-16:side==='right'?16:0),y:point.y+(side==='top'?-16:side==='bottom'?16:0)})
  const fromSide=layout.sourceSide||sideOf(automatic[0],source),toSide=layout.destinationSide||sideOf(automatic.at(-1)!,target)
  const from=endpoint(source,fromSide),to=endpoint(target,toSide),a=offset(from,fromSide),b=offset(to,toSide)
  const xs=[(a.x+b.x)/2,Math.min(source.x,target.x)-24,Math.max(source.x,target.x)+nodeWidth+24]
  const ys=[(a.y+b.y)/2,Math.min(source.y,target.y)-24,Math.max(source.y,target.y)+nodeHeight+24]
  const candidates:Position[][]=[
    [from,a,{x:a.x,y:b.y},b,to],[from,a,{x:b.x,y:a.y},b,to],
    ...xs.map(x=>[from,a,{x,y:a.y},{x,y:b.y},b,to]),
    ...ys.map(y=>[from,a,{x:a.x,y},{x:b.x,y},b,to])
  ]
  return candidates.map(normalizePoints).find(points=>validRoute(points,source,target)&&points.length>=2&&
    (points[1].x-from.x)*(a.x-from.x)+(points[1].y-from.y)*(a.y-from.y)>0&&
    (points.at(-2)!.x-to.x)*(b.x-to.x)+(points.at(-2)!.y-to.y)*(b.y-to.y)>0)||automatic
}
// Segment offsets are relative to the current automatic route, not SVG strings.
function manualPoints(base:Position[],layout?:EdgeLayout){
  if(layout?.segment===undefined||!layout.delta||!layout.axis)return base
  const segment=segmentsOf(base)[layout.segment]
  if(!segment||segment.axis===layout.axis)return base
  const move=(p:Position)=>({...p,[layout.axis!]:p[layout.axis!]+layout.delta!})
  if(base.length===2){
    const a=base[0],b=base[1],one={x:a.x+(b.x-a.x)/3,y:a.y+(b.y-a.y)/3},two={x:a.x+2*(b.x-a.x)/3,y:a.y+2*(b.y-a.y)/3}
    return normalizePoints([a,one,move(one),move(two),two,b])
  }
  if(segment.index===0||segment.index===base.length-2)return base
  const points=base.map((p,i)=>i===segment.index||i===segment.index+1?move(p):p)
  return normalizePoints(points)
}
export function roundedPath(points:Position[],radius=10,boxes:Position[]=[]){
  if(!points.length)return ''
  const fmt=(p:Position)=>p.x+' '+p.y
  let path='M '+fmt(points[0])
  for(let i=1;i<points.length-1;i++){
    const a=points[i-1],b=points[i],c=points[i+1]
    const before=Math.hypot(b.x-a.x,b.y-a.y),after=Math.hypot(c.x-b.x,c.y-b.y)
    const r=Math.min(radius,before/2,after/2)
    if(!r){path+=' L '+fmt(b);continue}
    const p={x:b.x+(a.x-b.x)*r/before,y:b.y+(a.y-b.y)*r/before}
    const q={x:b.x+(c.x-b.x)*r/after,y:b.y+(c.y-b.y)*r/after}
    // A corner on an endpoint boundary (e.g. overlapping checkpoints)
    // may not have clearance for a curve. Retain the square corner there.
    const minX=Math.min(p.x,b.x,q.x),maxX=Math.max(p.x,b.x,q.x)
    const minY=Math.min(p.y,b.y,q.y),maxY=Math.max(p.y,b.y,q.y)
    if(boxes.some(box=>minX<box.x+nodeWidth&&maxX>box.x&&minY<box.y+nodeHeight&&maxY>box.y)){
      path+=' L '+fmt(b);continue
    }
    path+=' L '+fmt(p)+' Q '+fmt(b)+' '+fmt(q)
  }
  return path+' L '+fmt(points.at(-1)!)
}
export function pointAlong(points:Position[],fraction:number){
  const segments=segmentsOf(points),total=segments.reduce((n,s)=>n+s.length,0)
  let remaining=clamp(fraction,0,1)*total
  for(const s of segments){
    if(remaining<=s.length){const t=s.length?remaining/s.length:0;return {x:s.a.x+(s.b.x-s.a.x)*t,y:s.a.y+(s.b.y-s.a.y)*t,axis:s.axis}}
    remaining-=s.length
  }
  const end=points.at(-1)||{x:0,y:0}
  return {...end,axis:'x' as const}
}
export function nearestFraction(points:Position[],point:Position){
  const segments=segmentsOf(points),total=segments.reduce((n,s)=>n+s.length,0)
  let best=Infinity,fraction=.5,travelled=0
  for(const s of segments){
    const t=clamp(s.axis==='x'?(point.x-s.a.x)/(s.b.x-s.a.x):(point.y-s.a.y)/(s.b.y-s.a.y),0,1)
    const x=s.a.x+(s.b.x-s.a.x)*t,y=s.a.y+(s.b.y-s.a.y)*t,distance=Math.hypot(x-point.x,y-point.y)
    if(distance<best){best=distance;fraction=(travelled+t*s.length)/Math.max(1,total)}
    travelled+=s.length
  }
  return clamp(fraction,.03,.97)
}
export function routeEdge(source:Position,target:Position,layout?:EdgeLayout,labelWidth=0){
  const basePoints=sidedPoints(source,target,layout),candidate=manualPoints(basePoints,layout)
  const manualApplied=candidate!==basePoints&&validRoute(candidate,source,target)
  const points=manualApplied?candidate:basePoints
  const segments=segmentsOf(points),baseSegments=segmentsOf(basePoints)
  const sorted=[...segments].sort((a,b)=>Number(b.axis==='x'&&b.length>=labelWidth+20)-Number(a.axis==='x'&&a.length>=labelWidth+20)||b.length-a.length)
  const longest=sorted[0]
  const label=layout?.labelFraction!==undefined?pointAlong(points,layout.labelFraction):longest?{x:(longest.a.x+longest.b.x)/2,y:(longest.a.y+longest.b.y)/2,axis:longest.axis}:{...points[0],axis:'x' as const}
  const handles=baseSegments.filter(s=>basePoints.length===2||(s.index>0&&s.index<basePoints.length-2)).map(s=>{
    const axis=s.axis==='x'?'y' as const:'x' as const
    const active=manualApplied&&layout?.segment===s.index&&layout.axis===axis
    const point={x:(s.a.x+s.b.x)/2,y:(s.a.y+s.b.y)/2}
    if(active)point[axis]+=layout?.delta||0
    return {segment:s.index,axis,point,delta:active?layout?.delta||0:0}
  })
  return {path:roundedPath(points,10,[source,target]),points,basePoints,segments,handles,manualApplied,labelX:label.x,labelY:label.y,labelAxis:label.axis}
}
export function movePositions(start:Positions,keys:string[],delta:Position,snap:boolean):Positions{
  const present=keys.filter(k=>start[k]);if(!present.length)return start
  const anchor=start[present[0]]
  const dx=snap?Math.round((anchor.x+delta.x)/GRID)*GRID-anchor.x:delta.x
  const dy=snap?Math.round((anchor.y+delta.y)/GRID)*GRID-anchor.y:delta.y
  const x=clamp(dx,-MAX_POSITION-Math.min(...present.map(k=>start[k].x)),MAX_POSITION-Math.max(...present.map(k=>start[k].x)))
  const y=clamp(dy,-MAX_POSITION-Math.min(...present.map(k=>start[k].y)),MAX_POSITION-Math.max(...present.map(k=>start[k].y)))
  return {...start,...Object.fromEntries(present.map(k=>[k,{x:start[k].x+x,y:start[k].y+y}]))}
}
export function selectKeys(current:string[],incoming:string[],mode:'replace'|'add'|'toggle'):string[]{
  if(mode==='replace')return [...new Set(incoming)]
  const next=new Set(current)
  for(const key of incoming){if(mode==='toggle'&&next.has(key))next.delete(key);else next.add(key)}
  return [...next]
}
export function groupLayout(positions:Positions,keys:string[],operation:'left'|'right'|'top'|'bottom'|'centerX'|'centerY'|'distributeX'|'distributeY'):Positions{
  const selected=keys.filter(k=>positions[k])
  if(selected.length<2)return positions
  const axis=operation==='top'||operation==='bottom'||operation==='centerY'||operation==='distributeY'?'y':'x'
  const ordered=[...selected].sort((a,b)=>positions[a][axis]-positions[b][axis])
  const min=positions[ordered[0]][axis],max=positions[ordered.at(-1)!][axis]
  const distribute=operation.startsWith('distribute')
  if(distribute&&ordered.length<3)return positions
  const value=operation==='right'||operation==='bottom'?max:operation.startsWith('center')?(min+max)/2:min
  return {...positions,...Object.fromEntries(ordered.map((key,i)=>[key,{...positions[key],[axis]:distribute?min+(max-min)*i/(ordered.length-1):value}]))}
}
export function reconcileEdgeLayouts(layouts:EdgeLayouts,definition:Definition):EdgeLayouts{
  return Object.fromEntries(definition.edges.flatMap(e=>{
    const value=layouts[e.key]
    return value&&value.source===e.source&&value.destination===e.destination?[[e.key,value]]:[]
  }))
}
export function parseEdgeLayouts(raw:unknown,definition:Definition):EdgeLayouts{
  if(!raw||typeof raw!=='object'||Array.isArray(raw))return {}
  const result:EdgeLayouts={}
  for(const e of definition.edges){
    const v=(raw as Record<string,unknown>)[e.key]
    if(!v||typeof v!=='object')continue
    const candidate=v as Partial<EdgeLayout>
    if(candidate.source!==e.source||candidate.destination!==e.destination)continue
    const layout:EdgeLayout={source:e.source,destination:e.destination}
    const sides:EdgeSide[]=['top','right','bottom','left']
    if(candidate.sourceSide&&sides.includes(candidate.sourceSide))layout.sourceSide=candidate.sourceSide
    if(candidate.destinationSide&&sides.includes(candidate.destinationSide))layout.destinationSide=candidate.destinationSide
    if(Number.isInteger(candidate.segment)&&candidate.segment!>=0&&candidate.segment!<=8&&(candidate.axis==='x'||candidate.axis==='y')&&typeof candidate.delta==='number'&&Number.isFinite(candidate.delta)&&Math.abs(candidate.delta)<=MAX_POSITION){
      layout.segment=candidate.segment;layout.axis=candidate.axis;layout.delta=candidate.delta
    }
    if(typeof candidate.labelFraction==='number'&&Number.isFinite(candidate.labelFraction)&&candidate.labelFraction>=0&&candidate.labelFraction<=1)layout.labelFraction=candidate.labelFraction
    if(layout.segment!==undefined||layout.labelFraction!==undefined||layout.sourceSide||layout.destinationSide)result[e.key]=layout
  }
  return result
}
