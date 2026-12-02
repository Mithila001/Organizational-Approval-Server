import { Select as AntSelect } from 'antd'
import { useEffect, useId, useLayoutEffect, useMemo, useRef, useState } from 'react'
import type { KeyboardEvent as ReactKeyboardEvent, PointerEvent as ReactPointerEvent } from 'react'
import { ArrowDownToLine, Bell, CircleCheck, CircleStop, Grid2X2, UserRound, Waypoints, ZoomIn, ZoomOut } from 'lucide-react'
import { Button, IconButton } from '../../components/ui'
import type { CheckpointType, Definition, Edge, GraphNode, Preview } from './contracts'
import { autoLayout, availableSignals, clamp, connectionError, GRID, labels, movePositions, nearestFraction, nodeHeight, nodeTypes, nodeWidth, placeEdgeLabel, routeEdge, selectKeys, zoomScroll, MAX_NODES, MAX_POSITION } from './graphModel'
import type { EdgeLayout, EdgeLayouts, Position, Positions } from './graphModel'
import { humanize } from './shared'

const icons={ENTRY:ArrowDownToLine,HUMAN:UserRound,PASSIVE_DELIVERY:CircleCheck,WORKFLOW_NOTIFICATION:Bell,END:CircleStop}
const MIN_ZOOM=.15,MAX_ZOOM=1.8
type Layout={positions:Positions;edges:EdgeLayouts}
type ConnectMode={source:string;edgeKey?:string;endpoint?:'source'|'destination'}
type SelectionMode='replace'|'add'|'toggle'
type Guide={axis:'x'|'y';value:number}
type GestureBase={id:number;client:Position;start:Position;moved:boolean}
type GestureAction=(
  |{kind:'pan';left:number;top:number}
  |{kind:'node';key:string;keys:string[];initial:Positions;mode:SelectionMode}
  |{kind:'marquee';initial:string[];mode:SelectionMode}
  |{kind:'connect';connection:ConnectMode}
  |{kind:'segment';edge:Edge;segment:number;axis:'x'|'y';delta:number}
  |{kind:'label';edge:Edge}
)
type Gesture=GestureBase&GestureAction
interface Props {
  definition:Definition;positions:Positions;edgeLayouts:EdgeLayouts;selection:string[]
  onSelect:(keys:string[])=>void;onLayoutChange:(positions:Positions,edges:EdgeLayouts)=>void;onLayout:()=>void
  editable:boolean;movable:boolean;preview:Preview|null;onAdd:(type:CheckpointType,position?:Position)=>void
  onConnect:(source:string,destination:string)=>void;onReconnect:(key:string,source:string,destination:string)=>void
  onDelete:()=>void;onUndo:()=>void;onRedo:()=>void;focusTarget:{key:string}|null
}
const modeOf=(event:{ctrlKey:boolean;metaKey:boolean;shiftKey:boolean}):SelectionMode=>event.ctrlKey||event.metaKey?'toggle':event.shiftKey?'add':'replace'
const isTextControl=(target:EventTarget|null)=>target instanceof Element&&!!target.closest('input,textarea,select,[contenteditable=true],[role=combobox],[role=dialog],.ant-select,.ant-modal')
const rectBetween=(a:Position,b:Position)=>({x:Math.min(a.x,b.x),y:Math.min(a.y,b.y),width:Math.abs(a.x-b.x),height:Math.abs(a.y-b.y)})
const intersects=(r:{x:number;y:number;width:number;height:number},p:Position)=>r.x<=p.x+nodeWidth&&r.x+r.width>=p.x&&r.y<=p.y+nodeHeight&&r.y+r.height>=p.y

function alignDrag(initial:Positions,keys:string[],delta:Position,snap:boolean,zoom:number){
  const snapped=movePositions(initial,keys,delta,snap)
  if(!snap||!keys.length)return {positions:snapped,guides:[] as Guide[]}
  const anchor=snapped[keys[0]],origin=initial[keys[0]],others=Object.entries(initial).filter(([key])=>!keys.includes(key))
  if(!anchor||!origin)return {positions:snapped,guides:[] as Guide[]}
  const adjustment={x:anchor.x-origin.x,y:anchor.y-origin.y},guides:Guide[]=[]
  for(const axis of ['x','y'] as const){
    const size=axis==='x'?nodeWidth:nodeHeight
    let best=6/zoom,correction=0,guide=0
    for(const [,point] of others)for(const a of [0,size/2,size])for(const b of [0,size/2,size]){
      const target=point[axis]+b,change=target-(anchor[axis]+a)
      if(Math.abs(change)<best){best=Math.abs(change);correction=change;guide=target}
    }
    if(best<6/zoom){adjustment[axis]+=correction;guides.push({axis,value:guide})}
  }
  return {positions:movePositions(initial,keys,adjustment,false),guides}
}
function signalLabel(definition:Definition,edge:Edge){
  const target=definition.nodes.find(n=>n.checkpoint.key===edge.destination)
  return edge.signals.map(signal=>{
    const main=definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===signal)
    const suffix=main?'Main':target?.checkpoint.type==='HUMAN'?'Derived':target?.checkpoint.type==='PASSIVE_DELIVERY'?'Delivery':target?.checkpoint.type==='WORKFLOW_NOTIFICATION'?'Notice':target?.checkpoint.type==='END'?'Not main':''
    return humanize(signal)+(suffix?' · '+suffix:'')
  })
}

export function GraphCanvas({definition,positions,edgeLayouts,selection,onSelect,onLayoutChange,onLayout,editable,movable,preview,onAdd,onConnect,onReconnect,onDelete,onUndo,onRedo,focusTarget}:Props) {
  const [zoom,setZoom]=useState(1),[snap,setSnap]=useState(true),[find,setFind]=useState('')
  const [viewport,setViewport]=useState({x:0,y:0})
  const [draft,setDraft]=useState<Layout|null>(null),[guides,setGuides]=useState<Guide[]>([])
  const [marquee,setMarquee]=useState<ReturnType<typeof rectBetween>|null>(null)
  const [connection,setConnection]=useState<ConnectMode|null>(null),[cursor,setCursor]=useState<Position|null>(null)
  const [target,setTarget]=useState(''),[notice,setNotice]=useState('')
  const scroll=useRef<HTMLDivElement>(null),stage=useRef<HTMLDivElement>(null)
  const gesture=useRef<Gesture|null>(null),draftRef=useRef<Layout|null>(null),space=useRef(false)
  const connectionRef=useRef<ConnectMode|null>(null),zoomRef=useRef(1)
  const pendingScroll=useRef<Position|null>(null),lastFocus=useRef<{key:string}|null>(null),initialViewport=useRef(false)
  const previousViewport=useRef(viewport)
  const markerPrefix='graph-'+useId().replace(/[^a-zA-Z0-9_-]/g,'')
  useLayoutEffect(()=>{
    const el=scroll.current;if(!el)return
    const update=()=>setViewport({x:el.clientWidth,y:el.clientHeight})
    update();const observer=new ResizeObserver(update);observer.observe(el)
    return()=>observer.disconnect()
  },[])
  useLayoutEffect(()=>{
    const el=scroll.current,previous=previousViewport.current
    if(el&&initialViewport.current){el.scrollLeft+=viewport.x-previous.x;el.scrollTop+=viewport.y-previous.y}
    previousViewport.current=viewport
  },[viewport])
  const fallback=useMemo(()=>autoLayout(definition),[definition])
  const actual=draft?.positions||positions,layouts=draft?.edges||edgeLayouts
  const coords=useMemo(()=>Object.fromEntries(definition.nodes.map(n=>[n.checkpoint.key,actual[n.checkpoint.key]||fallback[n.checkpoint.key]||{x:32,y:32}])),[definition,actual,fallback])
  const nodeMap=useMemo(()=>new Map(definition.nodes.map(n=>[n.checkpoint.key,n])),[definition])
  const selectedSet=new Set(selection)
  const routes=useMemo(()=>definition.edges.flatMap(edge=>{
    if(!coords[edge.source]||!coords[edge.destination])return []
    const lines=signalLabel(definition,edge),width=Math.min(210,Math.max(...lines.map(s=>s.length),0)*5.7+8)
    const layout=layouts[edge.key]
    const route=routeEdge(coords[edge.source],coords[edge.destination],layout,width)
    const candidates=[{x:route.labelX,y:route.labelY,axis:route.labelAxis},...route.segments.map(s=>({x:(s.a.x+s.b.x)/2,y:(s.a.y+s.b.y)/2,axis:s.axis}))]
    return [{edge,lines,width,route,candidates}]
  }),[definition,coords,layouts])
  // Prefer a readable horizontal anchor; avoid nodes and prior labels when an
  // automatic label can use another segment. Manual anchors remain intentional.
  const {rendered,labelBoxes}=useMemo(()=>{
    const labelBoxes:{x:number;y:number;width:number;height:number}[]=[]
    const nodeBoxes=Object.values(coords).map(n=>({...n,width:nodeWidth,height:nodeHeight}))
    const rendered=routes.map(item=>{
    const height=item.lines.length*12+5
    const chosen=placeEdgeLabel(item.candidates,item.width,height,[...nodeBoxes,...labelBoxes],layouts[item.edge.key]?.labelFraction!==undefined)
    labelBoxes.push(chosen)
    return {...item,label:chosen}
    })
    return {rendered,labelBoxes}
  },[routes,layouts,coords])
  const allPoints=[...Object.values(coords),...routes.flatMap(r=>r.route.points)]
  const width=Math.max(840,...Object.values(coords).map(p=>p.x+nodeWidth+60),...allPoints.map(p=>p.x+60),...labelBoxes.map(b=>b.x+b.width+30))
  const height=Math.max(520,...Object.values(coords).map(p=>p.y+nodeHeight+60),...allPoints.map(p=>p.y+60),...labelBoxes.map(b=>b.y+b.height+30))
  const diagnostics=preview?.diagnostics||[]
  const severity=(key:string)=>diagnostics.find(d=>Object.values(d.references||{}).some(value=>value===key||Array.isArray(value)&&value.includes(key)))?.severity
  function world(x:number,y:number):Position {
    const rect=stage.current?.getBoundingClientRect()
    return rect?{x:(x-rect.left)/zoomRef.current,y:(y-rect.top)/zoomRef.current}:{x:0,y:0}
  }
  function setPreviewLayout(value:Layout|null){draftRef.current=value;setDraft(value)}
  function setConnect(value:ConnectMode|null){connectionRef.current=value;setConnection(value);setTarget('');setCursor(null)}
  function cancel(){
    const id=gesture.current?.id;gesture.current=null
    if(id!==undefined&&scroll.current?.hasPointerCapture(id))scroll.current.releasePointerCapture(id)
    setPreviewLayout(null);setMarquee(null);setGuides([]);setConnect(null)
  }
  useEffect(()=>{cancel();setNotice('')},[definition,editable,movable]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(()=>{
    const blur=()=>{space.current=false;cancel()}
    window.addEventListener('blur',blur)
    return()=>window.removeEventListener('blur',blur)
  },[]) // eslint-disable-line react-hooks/exhaustive-deps
  function zoomAt(next:number,clientX?:number,clientY?:number){
    const el=scroll.current;if(!el)return
    const z=clamp(next,MIN_ZOOM,MAX_ZOOM),previous=zoomRef.current
    if(z===previous)return
    const rect=el.getBoundingClientRect(),x=clientX===undefined?el.clientWidth/2:clientX-rect.left,y=clientY===undefined?el.clientHeight/2:clientY-rect.top
    const prior=pendingScroll.current||{x:el.scrollLeft,y:el.scrollTop}
    pendingScroll.current={x:zoomScroll(prior.x,x,viewport.x,z/previous),y:zoomScroll(prior.y,y,viewport.y,z/previous)}
    zoomRef.current=z;setZoom(z)
  }
  useLayoutEffect(()=>{if(pendingScroll.current){scroll.current?.scrollTo(pendingScroll.current.x,pendingScroll.current.y);pendingScroll.current=null}},[zoom])
  useEffect(()=>{
    const el=scroll.current;if(!el)return
    const wheel=(e:WheelEvent)=>{
      if(isTextControl(e.target)||gesture.current)return
      if(e.shiftKey||(!e.ctrlKey&&Math.abs(e.deltaX)>Math.abs(e.deltaY))){
        e.preventDefault();el.scrollLeft+=e.deltaX||e.deltaY;return
      }
      e.preventDefault()
      const delta=e.deltaY*(e.deltaMode===1?16:e.deltaMode===2?el.clientHeight:1)
      zoomAt(zoomRef.current*Math.exp(-delta*.0018),e.clientX,e.clientY)
    }
    el.addEventListener('wheel',wheel,{passive:false})
    return()=>el.removeEventListener('wheel',wheel)
  },[viewport]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(()=>{
    if(!focusTarget||lastFocus.current===focusTarget)return
    lastFocus.current=focusTarget
    const element=Array.from(scroll.current?.querySelectorAll<HTMLElement|SVGElement>('[data-graph-key]')||[]).find(el=>el.getAttribute('data-graph-key')===focusTarget.key)
    element?.focus({preventScroll:true})
    const edge=definition.edges.find(e=>e.key===focusTarget.key),point=positions[edge?.source||focusTarget.key]||fallback[edge?.source||focusTarget.key]
    if(point)scroll.current?.scrollTo({left:viewport.x+Math.max(0,point.x*zoom-80),top:viewport.y+Math.max(0,point.y*zoom-80),behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'})
  },[focusTarget,definition,positions,fallback,zoom,viewport])
  useEffect(()=>{
    const el=scroll.current;if(initialViewport.current||!el||!definition.nodes.length||!viewport.x||!viewport.y)return
    initialViewport.current=true
    const points=definition.nodes.map(n=>positions[n.checkpoint.key]||fallback[n.checkpoint.key])
    const visible=points.some(p=>p.x*zoom<el.clientWidth&&p.y*zoom<el.clientHeight)
    el.scrollTo({left:viewport.x+(visible?0:Math.max(0,points[0].x*zoom-32)),top:viewport.y+(visible?0:Math.max(0,points[0].y*zoom-32))})
  },[definition,positions,fallback,zoom,viewport])
  function focus(key:string){
    if(!key||!coords[key])return
    const p=coords[key]
    scroll.current?.scrollTo({left:viewport.x+Math.max(0,p.x*zoom-80),top:viewport.y+Math.max(0,p.y*zoom-80),behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'})
    if(movable)onSelect([key])
  }
  function fit(){
    const el=scroll.current;if(!el)return
    const xs=[...Object.values(coords).flatMap(p=>[p.x,p.x+nodeWidth]),...allPoints.map(p=>p.x),...labelBoxes.flatMap(b=>[b.x,b.x+b.width])]
    const ys=[...Object.values(coords).flatMap(p=>[p.y,p.y+nodeHeight]),...allPoints.map(p=>p.y),...labelBoxes.flatMap(b=>[b.y,b.y+b.height])]
    const left=xs.length?Math.min(...xs):0,top=ys.length?Math.min(...ys):0,right=xs.length?Math.max(...xs):840,bottom=ys.length?Math.max(...ys):520
    const z=clamp(Math.min((el.clientWidth-48)/Math.max(1,right-left),(el.clientHeight-48)/Math.max(1,bottom-top),1),MIN_ZOOM,MAX_ZOOM)
    const offset={x:viewport.x+Math.max(0,left*z-24),y:viewport.y+Math.max(0,top*z-24)}
    if(z===zoomRef.current)el.scrollTo(offset.x,offset.y)
    else {pendingScroll.current=offset;zoomRef.current=z;setZoom(z)}
  }
  function hitNode(x:number,y:number){
    const element=document.elementFromPoint(x,y)?.closest<HTMLElement>('[data-canvas-node]')
    return element&&stage.current?.contains(element)?element.dataset.canvasNode||'':''
  }
  function connectionProblem(mode:ConnectMode,key:string){
    if(!key)return ''
    const edge=definition.edges.find(e=>e.key===mode.edgeKey)
    if(mode.edgeKey&&!edge)return 'Connection is unavailable.'
    if(edge){
      const source=mode.endpoint==='source'?key:edge.source,destination=mode.endpoint==='destination'?key:edge.destination
      return connectionError(definition,source,destination,edge.signals,edge.key)
    }
    return connectionError(definition,mode.source,key)
  }
  const connectionProblems=useMemo(()=>connection?Object.fromEntries(definition.nodes.map(n=>[n.checkpoint.key,connectionProblem(connection,n.checkpoint.key)])):{},[definition,connection]) // eslint-disable-line react-hooks/exhaustive-deps
  function finishConnection(mode:ConnectMode,key:string){
    const problem=connectionProblem(mode,key)
    setConnect(null)
    if(!editable||!key)return
    if(problem){setNotice(problem);return}
    setNotice('')
    const edge=definition.edges.find(e=>e.key===mode.edgeKey)
    if(edge)onReconnect(edge.key,mode.endpoint==='source'?key:edge.source,mode.endpoint==='destination'?key:edge.destination)
    else onConnect(mode.source,key)
  }
  function begin(event:ReactPointerEvent,action:GestureAction){
    const el=scroll.current;if(!el||gesture.current||!event.isPrimary)return
    event.preventDefault();event.stopPropagation()
    el.focus({preventScroll:true})
    gesture.current={...action,id:event.pointerId,client:{x:event.clientX,y:event.clientY},start:world(event.clientX,event.clientY),moved:false} as Gesture
    el.setPointerCapture(event.pointerId)
  }
  function pan(event:ReactPointerEvent){
    if(event.button!==1&&event.button!==2&&!(event.button===0&&space.current))return false
    const el=scroll.current;if(!el)return false
    setConnect(null);begin(event,{kind:'pan',left:el.scrollLeft,top:el.scrollTop});return true
  }
  function nodeDown(event:ReactPointerEvent,key:string){
    if(pan(event))return
    if(event.button!==0||!movable||gesture.current)return
    const active=connectionRef.current
    if(active){event.preventDefault();event.stopPropagation();finishConnection(active,key);return}
    const mode=modeOf(event)
    const group=selection.filter(k=>nodeMap.has(k))
    const keys=mode==='replace'&&group.includes(key)?group:selectKeys(group,[key],mode)
    begin(event,{kind:'node',key,keys,initial:coords,mode})
  }
  function startConnection(event:ReactPointerEvent,mode:ConnectMode){
    if(pan(event))return
    if(!editable||event.button!==0||gesture.current)return
    setNotice('');setConnect(mode);setCursor(world(event.clientX,event.clientY))
    begin(event,{kind:'connect',connection:mode})
  }
  function onCanvasDown(event:ReactPointerEvent<HTMLDivElement>){
    if(pan(event))return
    if(event.button!==0||!movable)return
    if(connectionRef.current){cancel();return}
    if((event.target as Element).closest('[data-graph-key],[data-canvas-node],[data-canvas-control]'))return
    begin(event,{kind:'marquee',initial:selection.filter(k=>nodeMap.has(k)),mode:modeOf(event)})
  }
  function onMove(event:ReactPointerEvent<HTMLDivElement>){
    const g=gesture.current,p=world(event.clientX,event.clientY),key=connectionRef.current?hitNode(event.clientX,event.clientY):''
    if(!g){if(connectionRef.current){setCursor(p);setTarget(key)}return}
    if(g.id!==event.pointerId)return
    const dx=event.clientX-g.client.x,dy=event.clientY-g.client.y
    g.moved ||= Math.hypot(dx,dy)>3
    if(g.kind==='pan'){event.currentTarget.scrollLeft=g.left-dx;event.currentTarget.scrollTop=g.top-dy;return}
    if(g.kind==='connect'){setCursor(p);setTarget(key);return}
    if(!g.moved)return
    if(g.kind==='marquee'){setMarquee(rectBetween(g.start,p));return}
    if(g.kind==='node'){
      if(!g.keys.length)return
      const next=alignDrag(g.initial,g.keys,{x:p.x-g.start.x,y:p.y-g.start.y},snap&&!event.altKey,zoomRef.current)
      setGuides(next.guides);setPreviewLayout({positions:next.positions,edges:edgeLayouts});return
    }
    const current=routes.find(r=>r.edge.key===g.edge.key);if(!current)return
    const previous=edgeLayouts[g.edge.key]
    const layout:EdgeLayout={...previous,source:g.edge.source,destination:g.edge.destination}
    if(g.kind==='segment'){
      layout.segment=g.segment;layout.axis=g.axis;layout.delta=clamp(g.delta+p[g.axis]-g.start[g.axis],-MAX_POSITION,MAX_POSITION)
      const candidate=routeEdge(coords[g.edge.source],coords[g.edge.destination],layout)
      if(layout.delta&&!candidate.manualApplied){setNotice('Routing limit reached.');return}
      setNotice('')
    }else layout.labelFraction=nearestFraction(current.route.points,p)
    setPreviewLayout({positions,edges:{...edgeLayouts,[g.edge.key]:layout}})
  }
  function onUp(event:ReactPointerEvent<HTMLDivElement>){
    const g=gesture.current;if(!g||g.id!==event.pointerId)return
    gesture.current=null
    if(event.currentTarget.hasPointerCapture(g.id))event.currentTarget.releasePointerCapture(g.id)
    const p=world(event.clientX,event.clientY),pending=draftRef.current
    if(g.kind==='connect'){
      if(g.moved)finishConnection(g.connection,hitNode(event.clientX,event.clientY))
      else {setConnect(g.connection);setCursor(p)}
    }else if(g.kind==='node'&&movable){
      if(g.moved&&pending){onSelect(g.keys);onLayoutChange(pending.positions,pending.edges)}
      else if(!g.moved)onSelect(selectKeys(selection.filter(k=>nodeMap.has(k)),[g.key],g.mode))
    }else if(g.kind==='marquee'&&movable){
      const keys=g.moved?definition.nodes.filter(n=>intersects(rectBetween(g.start,p),coords[n.checkpoint.key])).map(n=>n.checkpoint.key):[]
      onSelect(selectKeys(g.initial,keys,g.mode))
    }else if((g.kind==='segment'||g.kind==='label')&&movable&&g.moved&&pending)onLayoutChange(pending.positions,pending.edges)
    setPreviewLayout(null);setMarquee(null);setGuides([])
  }
  function keyboard(event:ReactKeyboardEvent<HTMLDivElement>){
    if(!scroll.current?.contains(event.target as Node)||isTextControl(event.target)||event.defaultPrevented)return
    const mod=event.ctrlKey||event.metaKey,key=event.key.toLowerCase()
    if(key==='escape'){event.preventDefault();cancel();setNotice('');return}
    if(event.code==='Space'&&event.target===scroll.current){event.preventDefault();space.current=true;return}
    if(!movable||gesture.current||connectionRef.current)return
    if(mod&&key==='a'){event.preventDefault();onSelect(definition.nodes.map(n=>n.checkpoint.key))}
    if(mod&&key==='z'){event.preventDefault();if(event.shiftKey)onRedo();else onUndo()}
    if(mod&&key==='y'){event.preventDefault();onRedo()}
    if(key==='delete'&&editable&&selection.length){event.preventDefault();onDelete()}
  }
  const active=connection
  const connectionSource=active?(active.edgeKey&&active.endpoint==='source'?definition.edges.find(e=>e.key===active.edgeKey)?.destination:active.source):undefined
  const sourcePoint=connectionSource?coords[connectionSource]:undefined
  const targetProblem=active&&target?connectionProblems[target]||'':''
  const previewPath=sourcePoint&&cursor?('M '+(sourcePoint.x+nodeWidth/2)+' '+(sourcePoint.y+nodeHeight/2)+' L '+cursor.x+' '+cursor.y):''
  return <div className="current-graph-canvas" onKeyDown={keyboard} onKeyUp={e=>{if(e.code==='Space')space.current=false}}>
    <div className="current-graph-toolbar">
      <IconButton label="Zoom out" onClick={()=>zoomAt(zoomRef.current-.15)}><ZoomOut size={17}/></IconButton><span className="text-xs tabular-nums text-muted">{Math.round(zoom*100)}%</span><IconButton label="Zoom in" onClick={()=>zoomAt(zoomRef.current+.15)}><ZoomIn size={17}/></IconButton>
      <Button size="compact" onClick={fit}>Fit</Button><Button size="compact" disabled={!movable} onClick={onLayout}><Waypoints size={15}/> Auto layout</Button>
      <button type="button" className="current-graph-snap" aria-pressed={snap} title="Snap to grid and alignment guides (Alt bypasses)" onClick={()=>setSnap(v=>!v)}><Grid2X2 size={15}/> Snap</button>
      <AntSelect<string> autoComplete="off" className="ml-auto min-w-32 max-w-48" aria-label="Find checkpoint" value={find} onChange={value=>{setFind(value);focus(value)}} options={[{value:'',label:'Find checkpoint'},...definition.nodes.map(n=>({value:n.checkpoint.key,label:n.label}))]}/>
    </div>
    <div className="current-graph-area">
      <div className="current-graph-scroll" ref={scroll} tabIndex={0} aria-label="Workflow canvas" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget as Node|null)){space.current=false;if(!gesture.current)setConnect(null)}}}
        onDragOver={e=>{if(editable&&e.dataTransfer.types.includes('application/x-oas-checkpoint'))e.preventDefault()}}
        onDrop={e=>{if(!editable||!e.dataTransfer.types.includes('application/x-oas-checkpoint'))return;e.preventDefault();const type=e.dataTransfer.getData('application/x-oas-checkpoint') as CheckpointType,p=world(e.clientX,e.clientY);if(nodeTypes.includes(type)){const n={x:clamp(p.x-nodeWidth/2,16,MAX_POSITION),y:clamp(p.y-nodeHeight/2,16,MAX_POSITION)};onAdd(type,snap&&!e.altKey?{x:Math.round(n.x/GRID)*GRID,y:Math.round(n.y/GRID)*GRID}:n)}}}
        onContextMenu={e=>{if(e.button===2)e.preventDefault()}} onPointerDown={onCanvasDown} onPointerMove={onMove} onPointerUp={onUp}
        onPointerCancel={cancel} onLostPointerCapture={()=>{if(gesture.current)cancel()}}>
        {!definition.nodes.length&&<div className="current-graph-empty"><Waypoints size={36} strokeWidth={1.3}/><span>Add a checkpoint to begin</span></div>}
        <div style={{width:width*zoom+viewport.x*2,height:height*zoom+viewport.y*2,position:'relative',overflow:'clip'}}>
          <div ref={stage} className="current-graph-stage" style={{left:viewport.x,top:viewport.y,width,height,transform:'scale('+zoom+')'}}>
            <svg aria-label="Workflow connections" className="current-graph-edges" width={width} height={height}>
              <defs>{['normal','primary','error','warning'].map(kind=><marker key={kind} id={markerPrefix+'-'+kind} viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto"><path d="M 0 0 L 10 5 L 0 10 z" className={'current-arrow-'+kind}/></marker>)}</defs>
              {rendered.map(({edge,lines,route,label})=>{
                const primary=edge.signals.every(s=>definition.primaryRoutes.some(p=>p.edgeKey===edge.key&&p.route.signal===s)),level=severity(edge.key)
                const kind=level==='ERROR'?'error':level==='WARNING'?'warning':primary?'primary':'normal'
                return <g key={edge.key} data-graph-key={edge.key} data-selected={selectedSet.has(edge.key)} className={'current-edge current-edge-'+kind} role="button" tabIndex={0} aria-label={'Connection: '+lines.join(', ')}
                  onPointerDown={e=>{if(pan(e))return;if(e.button===0){e.stopPropagation();if(connectionRef.current){cancel();return}if(movable){onSelect([edge.key]);e.currentTarget.focus({preventScroll:true})}}}}
                  onKeyDown={e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();if(movable)onSelect([edge.key])}}}>
                  <title>{lines.join(' / ')}</title>
                  <path d={route.path} className="current-edge-halo" fill="none" vectorEffect="non-scaling-stroke"/>
                  <path d={route.path} className="current-edge-hit" stroke="transparent" strokeWidth="16" fill="none" vectorEffect="non-scaling-stroke"/>
                  <path d={route.path} className="current-edge-line" fill="none" strokeDasharray={primary?'':'6 4'} markerEnd={'url(#'+markerPrefix+'-'+kind+')'}/>
                  <g className="current-edge-label-group" transform={'translate('+label.x+' '+label.y+')'}>
                    <rect width={label.width} height={label.height} rx={3} className="current-edge-label-bg"/>
                    {lines.map((line,i)=><text key={i} x={label.width/2} y={12+i*12} textAnchor="middle" className="current-edge-label">{line.length>35?line.slice(0,34)+'…':line}</text>)}
                  </g>
                </g>
              })}
              {previewPath&&<path d={previewPath} className="current-edge-preview" data-invalid={!!targetProblem} fill="none" vectorEffect="non-scaling-stroke"/>}
              {guides.map(g=><path key={g.axis} d={g.axis==='x'?'M '+g.value+' 0 V '+height:'M 0 '+g.value+' H '+width} className="current-graph-guide" vectorEffect="non-scaling-stroke"/>)}
            </svg>
            {definition.nodes.map(n=>{
              const key=n.checkpoint.key,pos=coords[key],Icon=icons[n.checkpoint.type],level=severity(key),out=availableSignals(definition,key).length>0,incoming=n.checkpoint.type!=='ENTRY'
              const problem=active?connectionProblems[key]||'':'',compatible=active?(problem?'invalid':'valid'):undefined
              return <div key={key} data-canvas-node={key} data-has-output={definition.edges.some(e=>e.source===key)} data-connect-state={compatible} data-connect-hover={target===key} className="current-node-shell" style={{left:pos.x,top:pos.y,width:nodeWidth,height:nodeHeight}}>
                <button type="button" data-graph-key={key} className="current-graph-node" data-movable={movable} data-type={n.checkpoint.type} data-selected={selectedSet.has(key)} data-severity={level} style={{width:nodeWidth,height:nodeHeight}} aria-pressed={selectedSet.has(key)} title={n.label}
                  onPointerDown={e=>nodeDown(e,key)} onClick={e=>{if(e.detail!==0||!movable)return;if(connectionRef.current)finishConnection(connectionRef.current,key);else onSelect(selectKeys(selection.filter(k=>nodeMap.has(k)),[key],modeOf(e)))}}>
                  <div className="current-node-type"><Icon size={15}/><span>{labels[n.checkpoint.type]}</span></div><div className="current-node-title">{n.label}</div><span className="current-node-meta">{nodeMeta(n)}</span>
                </button>
                {editable&&incoming&&<button type="button" className="current-node-port current-node-port-in" aria-label={'Connect to '+n.label} title={problem||'Input connection'} onPointerDown={e=>{if(pan(e))return;e.stopPropagation();if(connectionRef.current){e.preventDefault();finishConnection(connectionRef.current,key)}}} onClick={e=>{if(e.detail===0&&connectionRef.current)finishConnection(connectionRef.current,key)}}/>}
                {editable&&out&&<button type="button" className="current-node-port current-node-port-out" aria-label={'Connect from '+n.label} title="Drag or click to connect" onPointerDown={e=>startConnection(e,{source:key})} onClick={e=>{if(e.detail===0){setConnect({source:key});setNotice('Choose a destination checkpoint.')}}}/>}
              </div>
            })}
            <svg className="current-graph-overlay" width={width} height={height} aria-label="Connection layout controls">
              {rendered.filter(r=>selection.length===1&&selectedSet.has(r.edge.key)&&movable).map(({edge,route,label})=><g key={edge.key}>
                {(route.manualApplied?route.handles.filter(h=>h.segment===layouts[edge.key]?.segment&&h.axis===layouts[edge.key]?.axis):route.handles).map(h=><rect key={h.segment} x={h.point.x-(h.axis==='x'?4:10)} y={h.point.y-(h.axis==='x'?10:4)} width={h.axis==='x'?8:20} height={h.axis==='x'?20:8} rx={3} className="current-route-handle" style={{cursor:h.axis==='x'?'ew-resize':'ns-resize'}} onPointerDown={e=>{if(pan(e))return;if(e.button===0)begin(e,{kind:'segment',edge,segment:h.segment,axis:h.axis,delta:h.delta})}}><title>Drag connection segment</title></rect>)}
                <rect x={label.x} y={label.y} width={label.width} height={label.height} rx={3} className="current-label-handle" onPointerDown={e=>{if(pan(e))return;if(e.button===0)begin(e,{kind:'label',edge})}}><title>Drag label along connection</title></rect>
                {editable&&(['source','destination'] as const).map(endpoint=>{const p=endpoint==='source'?route.points[0]:route.points.at(-1)!;return <circle key={endpoint} cx={p.x} cy={p.y} r={5.5} className="current-reconnect-handle" onPointerDown={e=>startConnection(e,{source:edge.source,edgeKey:edge.key,endpoint})}><title>Reconnect {endpoint}</title></circle>})}
              </g>)}
              {marquee&&<rect {...marquee} className="current-graph-marquee" vectorEffect="non-scaling-stroke"/>}
            </svg>
          </div>
        </div>
      </div>
      {editable&&<div className="current-graph-palette" aria-label="Checkpoint palette">{nodeTypes.map(type=>{const Icon=icons[type];return <button key={type} type="button" draggable disabled={definition.nodes.length>=MAX_NODES} aria-label={'Place '+labels[type]} onDragStart={e=>e.dataTransfer.setData('application/x-oas-checkpoint',type)} onClick={()=>onAdd(type)}><Icon size={17}/><span>{labels[type]}</span></button>})}</div>}
    </div>
    <div className="current-graph-legend"><span><i className="legend-primary"/> Continuing route</span><span><i className="legend-secondary"/> Other or mixed route</span><span role="status" className={targetProblem?'text-danger':''}>{targetProblem||notice||(active?'Choose destination · Esc cancels':'')}</span><span className="ml-auto">{selection.length>1?selection.length+' selected · ':''}{definition.nodes.length} checkpoints · {definition.edges.length} connections</span></div>
  </div>
}
function nodeMeta(node:GraphNode) {
  if(node.checkpoint.type==='END')return 'Termination'
  if(node.checkpoint.type==='WORKFLOW_NOTIFICATION')return humanize(node.acknowledgementMode)
  return node.occupants.length+' occupant'+(node.occupants.length===1?'':'s')+(node.editingEnabled?' · Editing':'')
}
