import assert from 'node:assert/strict'
import { nodeHeight, nodeWidth, routeEdge, nearestFraction, pointAlong, placeEdgeLabel } from '../src/features/current/graphModel.ts'

const labelAnchor={x:270,y:79,axis:'x'}, obstacles=[{x:32,y:36,width:190,height:86},{x:317,y:36,width:190,height:86}]
const placed=placeEdgeLabel([labelAnchor],99,17,obstacles,false)
assert.ok(obstacles.every(b=>placed.x+placed.width<=b.x||placed.x>=b.x+b.width||placed.y+placed.height<=b.y||placed.y>=b.y+b.height),'automatic label avoids narrow-gap nodes')
assert.equal(placeEdgeLabel([labelAnchor],99,17,obstacles,true).y,57,'manual anchor retains its original offset')

const shiftedLabel=placeEdgeLabel([{...labelAnchor,x:labelAnchor.x-600,y:labelAnchor.y-300}],99,17,obstacles.map(b=>({...b,x:b.x-600,y:b.y-300})),false)
assert.deepEqual(shiftedLabel,{...placed,x:placed.x-600,y:placed.y-300},'label placement is translation invariant across the origin')

const sideSource={x:0,y:0},sideTarget={x:500,y:200}
for(const sourceSide of ['top','right','bottom','left']){
  for(const destinationSide of ['top','right','bottom','left']){
    const points=routeEdge(sideSource,sideTarget,{source:'a',destination:'b',sourceSide,destinationSide}).points
    const expected=(box,side)=>side==='top'?box.y:side==='bottom'?box.y+nodeHeight:side==='left'?box.x:box.x+nodeWidth
    assert.equal(points[0][sourceSide==='top'||sourceSide==='bottom'?'y':'x'],expected(sideSource,sourceSide))
    assert.equal(points.at(-1)[destinationSide==='top'||destinationSide==='bottom'?'y':'x'],expected(sideTarget,destinationSide))
  }
}

let checked=0
function onBoundary(p,b){
  return (p.x===b.x||p.x===b.x+nodeWidth)&&p.y>=b.y&&p.y<=b.y+nodeHeight
    ||(p.y===b.y||p.y===b.y+nodeHeight)&&p.x>=b.x&&p.x<=b.x+nodeWidth
}
function outside(p,b){
  return !(p.x>b.x&&p.x<b.x+nodeWidth&&p.y>b.y&&p.y<b.y+nodeHeight)
}
function check(source,target,layout){
  const route=routeEdge(source,target,layout),points=route.points
  assert.ok(points.length>=2)
  assert.ok(onBoundary(points[0],source),'source port must lie on its node boundary')
  assert.ok(onBoundary(points.at(-1),target),'target port must lie on its node boundary')
  let labelOnPath=false
  for(let i=1;i<points.length;i++){
    const {x,y}=points[i-1],{x:nextX,y:nextY}=points[i]
    assert.ok([x,y,nextX,nextY].every(Number.isFinite))
    assert.ok(x===nextX||y===nextY,'orthogonal centerline')
    assert.ok(x!==nextX||y!==nextY,'no zero-length segment')
    for(const box of [source,target]){
      const crosses=y===nextY
        ?y>box.y&&y<box.y+nodeHeight&&Math.max(x,nextX)>box.x&&Math.min(x,nextX)<box.x+nodeWidth
        :x>box.x&&x<box.x+nodeWidth&&Math.max(y,nextY)>box.y&&Math.min(y,nextY)<box.y+nodeHeight
      assert.equal(crosses,false,'route crosses its checkpoint: '+route.path)
    }
    labelOnPath ||= y===nextY
      ?Math.abs(route.labelY-y)<1e-7&&route.labelX>=Math.min(x,nextX)-1e-7&&route.labelX<=Math.max(x,nextX)+1e-7
      :Math.abs(route.labelX-x)<1e-7&&route.labelY>=Math.min(y,nextY)-1e-7&&route.labelY<=Math.max(y,nextY)+1e-7
  }
  assert.ok(labelOnPath,'label anchor must be attached to an actual segment')
  // Inspect the actual rounded SVG path, not only its orthogonal centerline.
  const tokens=route.path.split(' ');let index=0,current
  const point=()=>{const p={x:Number(tokens[index++]),y:Number(tokens[index++])};assert.ok(Number.isFinite(p.x)&&Number.isFinite(p.y));return p}
  while(index<tokens.length){
    const command=tokens[index++]
    if(command==='M'){assert.equal(index,1);current=point();assert.deepEqual(current,points[0]);continue}
    assert.ok(current&&['L','Q'].includes(command),'unexpected path instruction '+command)
    const control=command==='Q'?point():null,end=point()
    if(control){
      assert.ok(Math.hypot(current.x-control.x,current.y-control.y)<=10+1e-7,'radius bound')
      assert.ok(Math.hypot(end.x-control.x,end.y-control.y)<=10+1e-7,'radius bound')
    }
    for(let i=0;i<=20;i++){
      const t=i/20,u=1-t
      const p=control?{x:u*u*current.x+2*u*t*control.x+t*t*end.x,y:u*u*current.y+2*u*t*control.y+t*t*end.y}
        :{x:current.x+(end.x-current.x)*t,y:current.y+(end.y-current.y)*t}
      // Ignore floating point epsilon on a checkpoint boundary.
      const inside=b=>p.x>b.x+1e-7&&p.x<b.x+nodeWidth-1e-7&&p.y>b.y+1e-7&&p.y<b.y+nodeHeight-1e-7
      assert.ok(![source,target].some(inside),'rounded path enters endpoint: '+route.path)
    }
    current=end
  }
  assert.deepEqual(current,points.at(-1))
  assert.ok(outside(points[0],source)&&outside(points.at(-1),target))
  checked++
  return route
}
check({x:32,y:36},{x:400,y:136})
check({x:400,y:136},{x:32,y:36})
check({x:50,y:200},{x:60,y:20})
check({x:50,y:20},{x:60,y:200})
for(const dx of [-400,-191,-190,-189,-15,0,15,189,190,191,205,400]){
  for(const dy of [-200,-87,-86,-85,-8,0,8,85,86,87,101,200]){
    check({x:450,y:240},{x:450+dx,y:240+dy})
  }
}
check({x:16,y:16},{x:17,y:17})
check({x:16,y:16},{x:16,y:16})
check({x:0,y:0},{x:0,y:0})
// Translation across the origin must not change routing topology or clearance.
for(const dx of [-400,-191,-190,-189,-15,0,15,189,190,191,205,400]){
  for(const dy of [-200,-87,-86,-85,-8,0,8,85,86,87,101,200]){
    check({x:-450,y:-240},{x:-450+dx,y:-240+dy})
  }
}
check({x:-100,y:-100},{x:-100,y:-100})
const signedSource={x:-600,y:-240},signedTarget={x:-100,y:-80}
const signedAuto=check(signedSource,signedTarget)
const signedHandle=signedAuto.handles[0]
assert.ok(check(signedSource,signedTarget,{source:'a',destination:'b',segment:signedHandle.segment,axis:signedHandle.axis,delta:24}).manualApplied)
const source={x:32,y:32},target={x:480,y:200}
const auto=check(source,target)
assert.ok(auto.path.includes(' Q '),'ordinary elbows are rounded')
const handle=auto.handles[0]
assert.ok(handle)
const moved={source:'a',destination:'b',segment:handle.segment,axis:handle.axis,delta:24,labelFraction:.4}
const manual=check(source,target,moved)
assert.ok(manual.manualApplied)
assert.notEqual(manual.path,auto.path)
const anchor=pointAlong(manual.points,.4)
assert.ok(Math.abs(anchor.x-manual.labelX)<1e-7&&Math.abs(anchor.y-manual.labelY)<1e-7)
const fraction=nearestFraction(manual.points,anchor)
assert.ok(Math.abs(fraction-.4)<1e-6)
assert.equal(check(source,target,{...moved,delta:1e6}).manualApplied,false)
assert.equal(check(source,target).path,auto.path,'reset restores automatic routing')
const aligned={x:480,y:32},straight=check(source,aligned)
assert.ok(straight.handles.length)
assert.ok(check(source,aligned,{...moved,segment:straight.handles[0].segment,axis:straight.handles[0].axis,delta:45}).manualApplied,'straight edges can acquire a dogleg')
console.log('Graph route checks passed: '+checked)
