import { useRef, useState } from 'react'
import { ArrowDownToLine, Bell, CircleCheck, CircleStop, UserRound, Waypoints, ZoomIn, ZoomOut } from 'lucide-react'
import { Button, IconButton } from '../../components/ui'
import type { Definition, GraphNode, Preview } from './contracts'
import { autoLayout, labels, nodeHeight, nodeWidth } from './graphModel'
import type { Position, Positions } from './graphModel'
import { humanize } from './shared'

const icons={ENTRY:ArrowDownToLine,HUMAN:UserRound,PASSIVE_DELIVERY:CircleCheck,WORKFLOW_NOTIFICATION:Bell,END:CircleStop}
export function GraphCanvas({definition,positions,onPosition,onLayout,selected,onSelect,editable,preview}:{definition:Definition;positions:Positions;onPosition:(key:string,position:Position)=>void;onLayout:()=>void;selected:string;onSelect:(key:string)=>void;editable:boolean;preview:Preview|null}) {
  const [zoom,setZoom]=useState(1)
  const [connection,setConnection]=useState('')
  const scroll=useRef<HTMLDivElement>(null)
  const drag=useRef<{key:string;x:number;y:number;start:Position}|null>(null)
  const fallback=autoLayout(definition)
  const coords=(key:string)=>positions[key]||fallback[key]||{x:32,y:32}
  const width=Math.max(840,...definition.nodes.map(n=>coords(n.checkpoint.key).x+nodeWidth+60))
  const height=Math.max(520,...definition.nodes.map(n=>coords(n.checkpoint.key).y+nodeHeight+60))
  const diagnostics=preview?.diagnostics||[]
  const severity=(key:string)=>diagnostics.find(d=>Object.values(d.references||{}).some(value=>value===key||Array.isArray(value)&&value.includes(key)))?.severity
  function focus(key:string) {
    if(!key)return
    const pos=coords(key);scroll.current?.scrollTo({left:Math.max(0,pos.x*zoom-80),top:Math.max(0,pos.y*zoom-80),behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth'});onSelect(key)
  }
  return <div className="current-graph-canvas">
    <div className="current-graph-toolbar"><IconButton label="Zoom out" onClick={()=>setZoom(z=>Math.max(.35,z-.15))}><ZoomOut size={17}/></IconButton><span className="text-xs tabular-nums text-muted">{Math.round(zoom*100)}%</span><IconButton label="Zoom in" onClick={()=>setZoom(z=>Math.min(1.8,z+.15))}><ZoomIn size={17}/></IconButton><Button size="compact" onClick={()=>{const el=scroll.current;if(el){setZoom(Math.min(1,Math.max(.15,Math.min(el.clientWidth/width,el.clientHeight/height))));el.scrollTo(0,0)}}}>Fit</Button><Button size="compact" onClick={onLayout}><Waypoints size={15}/> Auto layout</Button>
      <select className="ui-field ml-auto max-w-48" aria-label="Find checkpoint" value={connection} onChange={e=>{setConnection(e.target.value);focus(e.target.value)}}><option value="">Find checkpoint</option>{definition.nodes.map(n=><option key={n.checkpoint.key} value={n.checkpoint.key}>{n.label}</option>)}</select></div>
    <div className="current-graph-scroll" ref={scroll}>
      {!definition.nodes.length&&<div className="current-graph-empty"><Waypoints size={36} strokeWidth={1.3}/><span>Add a checkpoint to begin</span></div>}
      <div style={{width:width*zoom,height:height*zoom,position:'relative'}}>
      <div className="current-graph-stage" style={{width,height,transform:'scale('+zoom+')'}}>
        <svg aria-label="Workflow connections" className="current-graph-edges" width={width} height={height}>
          <defs>{['normal','primary','error','warning','selected'].map(kind=><marker key={kind} id={'current-arrow-'+kind} viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M 0 0 L 10 5 L 0 10 z" className={'current-arrow-'+kind}/></marker>)}</defs>
          {definition.edges.map(e=>{
            const source=coords(e.source),target=coords(e.destination)
            const x1=source.x+nodeWidth,y1=source.y+nodeHeight/2,x2=target.x,y2=target.y+nodeHeight/2
            const bend=Math.max(40,Math.abs(x2-x1)*.45)
            const path='M '+x1+' '+y1+' C '+(x1+bend)+' '+y1+', '+(x2-bend)+' '+y2+', '+x2+' '+y2
            const primary=definition.primaryRoutes.filter(p=>p.edgeKey===e.key).map(p=>p.route.signal)
            const level=severity(e.key)
            const kind=selected===e.key?'selected':level==='ERROR'?'error':level==='WARNING'?'warning':primary.length?'primary':'normal'
            return <g key={e.key} className={'current-edge current-edge-'+kind} onClick={()=>onSelect(e.key)} role="button" tabIndex={0} aria-label={'Connection '+e.signals.map(humanize).join(', ')} onKeyDown={event=>{if(event.key==='Enter'||event.key===' '){event.preventDefault();onSelect(e.key)}}}>
              <path d={path} stroke="transparent" strokeWidth="18" fill="none"/><path d={path} className="current-edge-line" fill="none" strokeDasharray={primary.length?'':'6 4'} markerEnd={'url(#current-arrow-'+kind+')'}/>
              <text x={(x1+x2)/2} y={(y1+y2)/2-9} textAnchor="middle" className="current-edge-label">{e.signals.map(s=>humanize(s)+(primary.includes(s)?' · Main':'')).join(' / ')}</text>
            </g>
          })}
        </svg>
        {definition.nodes.map(n=>{
          const key=n.checkpoint.key,pos=coords(key),Icon=icons[n.checkpoint.type],level=severity(key)
          return <button key={key} type="button" className="current-graph-node" data-type={n.checkpoint.type} data-selected={selected===key} data-severity={level} style={{left:pos.x,top:pos.y,width:nodeWidth,height:nodeHeight}} aria-pressed={selected===key} onClick={()=>onSelect(key)}
            onPointerDown={e=>{if(!editable||e.button!==0)return;drag.current={key,x:e.clientX,y:e.clientY,start:pos};e.currentTarget.setPointerCapture(e.pointerId);onSelect(key)}}
            onPointerMove={e=>{const d=drag.current;if(!d||d.key!==key)return;onPosition(key,{x:Math.max(16,d.start.x+(e.clientX-d.x)/zoom),y:Math.max(16,d.start.y+(e.clientY-d.y)/zoom)})}}
            onPointerUp={()=>{drag.current=null}} onPointerCancel={()=>{drag.current=null}}>
            <div className="current-node-type"><Icon size={15}/><span>{labels[n.checkpoint.type]}</span></div><div className="current-node-title">{n.label}</div><span className="current-node-meta">{nodeMeta(n)}</span>
          </button>
        })}
      </div></div>
    </div>
    <div className="current-graph-legend"><span><i className="legend-primary"/> Continuing route</span><span><i className="legend-secondary"/> Other route</span><span className="ml-auto">{definition.nodes.length} checkpoints · {definition.edges.length} connections</span></div>
  </div>
}
function nodeMeta(node:GraphNode) {
  if(node.checkpoint.type==='END')return 'Termination'
  if(node.checkpoint.type==='WORKFLOW_NOTIFICATION')return humanize(node.acknowledgementMode)
  return node.occupants.length+' occupant'+(node.occupants.length===1?'':'s')+(node.editingEnabled?' · Editing':'')
}
