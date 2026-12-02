import { Select as AntSelect } from 'antd'
import { useEffect, useRef, useState } from 'react'
import { ArrowDownToLine, Bell, CircleCheck, CircleStop, UserRound, Waypoints, ZoomIn, ZoomOut } from 'lucide-react'
import { Button, IconButton } from '../../components/ui'
import type { CheckpointType, Definition, GraphNode, Preview } from './contracts'
import { autoLayout, labels, nodeHeight, nodeTypes, nodeWidth, routeEdge } from './graphModel'
import type { Position, Positions } from './graphModel'
import { humanize } from './shared'

const icons={ENTRY:ArrowDownToLine,HUMAN:UserRound,PASSIVE_DELIVERY:CircleCheck,WORKFLOW_NOTIFICATION:Bell,END:CircleStop}
export function GraphCanvas({definition,positions,onPosition,onLayout,selected,onSelect,editable,movable,preview,onAdd,focusTarget}:{definition:Definition;positions:Positions;onPosition:(key:string,position:Position)=>void;onLayout:()=>void;selected:string;onSelect:(key:string)=>void;editable:boolean;movable:boolean;preview:Preview|null;onAdd:(type:CheckpointType,position?:Position)=>void;focusTarget:{key:string}|null}) {
  const [zoom,setZoom]=useState(1)
  const [connection,setConnection]=useState('')
  const scroll=useRef<HTMLDivElement>(null)
  const stage=useRef<HTMLDivElement>(null)
  const pan=useRef<{x:number;y:number;left:number;top:number}|null>(null)
  const lastFocus=useRef<{key:string}|null>(null)
  const initialViewport=useRef(false)
  const drag=useRef<{key:string;x:number;y:number;start:Position}|null>(null)
  const fallback=autoLayout(definition)
  const coords=(key:string)=>positions[key]||fallback[key]||{x:32,y:32}
  const width=Math.max(840,...definition.nodes.map(n=>coords(n.checkpoint.key).x+nodeWidth+60))
  const height=Math.max(520,...definition.nodes.map(n=>coords(n.checkpoint.key).y+nodeHeight+60))
  useEffect(()=>{if(!focusTarget||lastFocus.current===focusTarget)return;lastFocus.current=focusTarget;const element=Array.from(scroll.current?.querySelectorAll<HTMLElement>('[data-graph-key]')||[]).find(el=>el.dataset.graphKey===focusTarget.key);element?.focus({preventScroll:true});const edge=definition.edges.find(e=>e.key===focusTarget.key);const key=edge?.source||focusTarget.key;const point=positions[key]||autoLayout(definition)[key];if(point)scroll.current?.scrollTo({left:Math.max(0,point.x*zoom-80),top:Math.max(0,point.y*zoom-80),behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'})},[focusTarget,definition,positions,zoom])
  useEffect(()=>{
    const el=scroll.current
    if(initialViewport.current||!el||!definition.nodes.length)return
    initialViewport.current=true
    const defaults=autoLayout(definition)
    const points=definition.nodes.map(n=>positions[n.checkpoint.key]||defaults[n.checkpoint.key])
    const visible=points.some(p=>p.x*zoom<el.clientWidth&&p.y*zoom<el.clientHeight)
    if(!visible){
      const first=points[0]
      el.scrollTo({left:Math.max(0,first.x*zoom-32),top:Math.max(0,first.y*zoom-32)})
    }
  },[definition,positions,zoom])
  const diagnostics=preview?.diagnostics||[]
  const severity=(key:string)=>diagnostics.find(d=>Object.values(d.references||{}).some(value=>value===key||Array.isArray(value)&&value.includes(key)))?.severity
  function focus(key:string) {
    if(!key)return
    const pos=coords(key);scroll.current?.scrollTo({left:Math.max(0,pos.x*zoom-80),top:Math.max(0,pos.y*zoom-80),behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'});onSelect(key)
  }
  return <div className="current-graph-canvas">
    <div className="current-graph-toolbar"><IconButton label="Zoom out" onClick={()=>setZoom(z=>Math.max(.35,z-.15))}><ZoomOut size={17}/></IconButton><span className="text-xs tabular-nums text-muted">{Math.round(zoom*100)}%</span><IconButton label="Zoom in" onClick={()=>setZoom(z=>Math.min(1.8,z+.15))}><ZoomIn size={17}/></IconButton><Button size="compact" onClick={()=>{const el=scroll.current;if(el){setZoom(Math.min(1,Math.max(.15,Math.min(el.clientWidth/width,el.clientHeight/height))));el.scrollTo(0,0)}}}>Fit</Button><Button size="compact" onClick={onLayout}><Waypoints size={15}/> Auto layout</Button>
      <AntSelect<string> autoComplete="off" className="ml-auto min-w-32 max-w-48" aria-label="Find checkpoint" value={connection} onChange={value=>{setConnection(value);focus(value)}} options={[{value:'',label:'Find checkpoint'},...definition.nodes.map(n=>({value:n.checkpoint.key,label:n.label}))]}/></div>
    <div className="current-graph-area"><div className="current-graph-scroll" ref={scroll} onDragOver={e=>{if(editable&&e.dataTransfer.types.includes('application/x-oas-checkpoint'))e.preventDefault()}} onDrop={e=>{e.preventDefault();const type=e.dataTransfer.getData('application/x-oas-checkpoint') as CheckpointType;const rect=stage.current?.getBoundingClientRect();if(editable&&rect&&nodeTypes.includes(type))onAdd(type,{x:Math.max(16,(e.clientX-rect.left)/zoom-nodeWidth/2),y:Math.max(16,(e.clientY-rect.top)/zoom-nodeHeight/2)})}} onContextMenu={e=>e.preventDefault()} onPointerDown={e=>{if(e.button!==2)return;const el=e.currentTarget;pan.current={x:e.clientX,y:e.clientY,left:el.scrollLeft,top:el.scrollTop};el.setPointerCapture(e.pointerId);el.style.cursor='grabbing'}} onPointerMove={e=>{const p=pan.current;if(p){e.currentTarget.scrollLeft=p.left-(e.clientX-p.x);e.currentTarget.scrollTop=p.top-(e.clientY-p.y)}}} onPointerUp={e=>{if(pan.current){pan.current=null;e.currentTarget.style.cursor=''}}} onPointerCancel={e=>{pan.current=null;e.currentTarget.style.cursor=''}} onLostPointerCapture={e=>{pan.current=null;e.currentTarget.style.cursor=''}}>
      {!definition.nodes.length&&<div className="current-graph-empty"><Waypoints size={36} strokeWidth={1.3}/><span>Add a checkpoint to begin</span></div>}
      <div style={{width:width*zoom,height:height*zoom,position:'relative'}}>
      <div ref={stage} className="current-graph-stage" style={{width,height,transform:'scale('+zoom+')'}}>
        <svg aria-label="Workflow connections" className="current-graph-edges" width={width} height={height}>
          <defs>{['normal','primary','error','warning','selected'].map(kind=><marker key={kind} id={'current-arrow-'+kind} viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M 0 0 L 10 5 L 0 10 z" className={'current-arrow-'+kind}/></marker>)}</defs>
          {definition.edges.map(e=>{
            const source=coords(e.source),target=coords(e.destination)
            const {path,labelX,labelY}=routeEdge(source,target)
            const primary=definition.primaryRoutes.filter(p=>p.edgeKey===e.key).map(p=>p.route.signal)
            const level=severity(e.key)
            const kind=selected===e.key?'selected':level==='ERROR'?'error':level==='WARNING'?'warning':primary.length?'primary':'normal'
            return <g key={e.key} data-graph-key={e.key} className={'current-edge current-edge-'+kind} onClick={()=>onSelect(e.key)} role="button" tabIndex={0} aria-label={'Connection '+e.signals.map(humanize).join(', ')} onKeyDown={event=>{if(event.key==='Enter'||event.key===' '){event.preventDefault();onSelect(e.key)}}}>
              <path d={path} stroke="transparent" strokeWidth="18" fill="none"/><path d={path} className="current-edge-line" fill="none" strokeDasharray={primary.length?'':'6 4'} markerEnd={'url(#current-arrow-'+kind+')'}/>
              <text x={labelX} y={labelY-9} textAnchor="middle" className="current-edge-label">{e.signals.map(s=>humanize(s)+(primary.includes(s)?' · Main':'')).join(' / ')}</text>
            </g>
          })}
        </svg>
        {definition.nodes.map(n=>{
          const key=n.checkpoint.key,pos=coords(key),Icon=icons[n.checkpoint.type],level=severity(key)
          return <button key={key} type="button" data-graph-key={key} className="current-graph-node" data-movable={movable} data-type={n.checkpoint.type} data-selected={selected===key} data-severity={level} style={{left:pos.x,top:pos.y,width:nodeWidth,height:nodeHeight}} aria-pressed={selected===key} onClick={()=>onSelect(key)}
            onPointerDown={e=>{if(!movable||e.button!==0)return;drag.current={key,x:e.clientX,y:e.clientY,start:pos};e.currentTarget.setPointerCapture(e.pointerId);onSelect(key)}}
            onPointerMove={e=>{const d=drag.current;if(!movable||!d||d.key!==key)return;onPosition(key,{x:Math.max(16,d.start.x+(e.clientX-d.x)/zoom),y:Math.max(16,d.start.y+(e.clientY-d.y)/zoom)})}}
            onPointerUp={()=>{drag.current=null}} onPointerCancel={()=>{drag.current=null}} onLostPointerCapture={()=>{drag.current=null}}>
            <div className="current-node-type"><Icon size={15}/><span>{labels[n.checkpoint.type]}</span></div><div className="current-node-title">{n.label}</div><span className="current-node-meta">{nodeMeta(n)}</span>
          </button>
        })}
      </div></div>
    </div>
    {editable&&<div className="current-graph-palette" aria-label="Checkpoint palette">{nodeTypes.map(type=>{const Icon=icons[type];return <button key={type} type="button" draggable disabled={definition.nodes.length>=100} aria-label={'Place '+labels[type]} onDragStart={e=>e.dataTransfer.setData('application/x-oas-checkpoint',type)} onClick={e=>{if(e.detail===0)onAdd(type)}}><Icon size={17}/><span>{labels[type]}</span></button>})}</div>}</div>
    <div className="current-graph-legend"><span><i className="legend-primary"/> Continuing route</span><span><i className="legend-secondary"/> Other route</span><span className="ml-auto">{definition.nodes.length} checkpoints · {definition.edges.length} connections</span></div>
  </div>
}
function nodeMeta(node:GraphNode) {
  if(node.checkpoint.type==='END')return 'Termination'
  if(node.checkpoint.type==='WORKFLOW_NOTIFICATION')return humanize(node.acknowledgementMode)
  return node.occupants.length+' occupant'+(node.occupants.length===1?'':'s')+(node.editingEnabled?' · Editing':'')
}
