import assert from 'node:assert/strict'
import { nodeHeight, nodeWidth, routeEdge } from '../src/features/current/graphModel.ts'

let checked=0
function onBoundary(p,b){
  return (p.x===b.x||p.x===b.x+nodeWidth)&&p.y>=b.y&&p.y<=b.y+nodeHeight
    ||(p.y===b.y||p.y===b.y+nodeHeight)&&p.x>=b.x&&p.x<=b.x+nodeWidth
}
function check(source,target){
  const route=routeEdge(source,target),parts=route.path.split(' ')
  let x=Number(parts[1]),y=Number(parts[2]),labelOnPath=false
  assert.equal(parts[0],'M')
  assert.ok(onBoundary({x,y},source),'source port must lie on its node boundary')
  for(let i=3;i<parts.length;i+=2){
    assert.ok(['H','V'].includes(parts[i]))
    const nextX=parts[i]==='H'?Number(parts[i+1]):x
    const nextY=parts[i]==='V'?Number(parts[i+1]):y
    assert.ok(Number.isFinite(nextX)&&Number.isFinite(nextY))
    assert.ok(x!==nextX||y!==nextY,'no zero-length segment')
    for(const box of [source,target]){
      const crosses=y===nextY
        ?y>box.y&&y<box.y+nodeHeight&&Math.max(x,nextX)>box.x&&Math.min(x,nextX)<box.x+nodeWidth
        :x>box.x&&x<box.x+nodeWidth&&Math.max(y,nextY)>box.y&&Math.min(y,nextY)<box.y+nodeHeight
      assert.equal(crosses,false,'route crosses its checkpoint: '+route.path)
    }
    labelOnPath ||= y===nextY
      ?route.labelY===y&&route.labelX>=Math.min(x,nextX)&&route.labelX<=Math.max(x,nextX)
      :route.labelX===x&&route.labelY>=Math.min(y,nextY)&&route.labelY<=Math.max(y,nextY)
    x=nextX;y=nextY
  }
  assert.ok(onBoundary({x,y},target),'target port must lie on its node boundary')
  assert.ok(labelOnPath,'label must be anchored to an actual segment')
  checked++
}
check({x:32,y:36},{x:400,y:136})
check({x:400,y:136},{x:32,y:36})
check({x:50,y:200},{x:60,y:20})
check({x:50,y:20},{x:60,y:200})
// Systematically cover forward/backward, aligned, close gaps, touching and overlapping boxes.
for(const dx of [-400,-191,-190,-189,-15,0,15,189,190,191,205,400]){
  for(const dy of [-200,-87,-86,-85,-8,0,8,85,86,87,101,200]){
    check({x:450,y:240},{x:450+dx,y:240+dy})
  }
}
check({x:16,y:16},{x:17,y:17})
check({x:16,y:16},{x:16,y:16})
console.log('Graph route checks passed: '+checked)
