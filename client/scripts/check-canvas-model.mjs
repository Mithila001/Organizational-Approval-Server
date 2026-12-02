import assert from 'node:assert/strict'
import { availableSignals, changeSignals, connectionError, groupLayout, makeNode, movePositions, nextNodeName, parseEdgeLayouts, reconcileEdgeLayouts, reconnectEdge, removeNodes, selectKeys, setPrimary, zoomScroll } from '../src/features/current/graphModel.ts'
import { restoreWorkflowPositions, restoreWorkflowEdgeLayouts, parseWorkflowRecovery } from '../src/features/current/workflowRecovery.ts'

const node=(key,type,actions)=>{const n=makeNode(type);return {...n,checkpoint:{...n.checkpoint,key,...(actions?{actions}: {})}}}
const nodes=[node('entry','ENTRY'),node('a','HUMAN',['VERIFY','APPROVE']),node('b','HUMAN',['VERIFY','APPROVE']),node('c','HUMAN'),node('end','END'),node('end2','END'),node('passive','PASSIVE_DELIVERY'),node('notification','WORKFLOW_NOTIFICATION'),node('no-action','HUMAN',[])]
const edge=(key,source,destination,signals)=>({key,source,destination,signals})
const empty={nodes,edges:[],primaryRoutes:[],historyPolicy:'PARTICIPANT_REVISIONS',resubmissionPolicy:'CURRENT'}
assert.deepEqual(availableSignals(empty,'entry'),['SUBMITTED'])
assert.deepEqual(availableSignals(empty,'a'),['VERIFIED','APPROVED'])
assert.deepEqual(availableSignals(empty,'end'),[])
assert.equal(connectionError(empty,'entry','a',['SUBMITTED']),'')
for(const destination of ['b','end','passive','notification'])assert.equal(connectionError(empty,'a',destination,['VERIFIED','APPROVED']),'')
for(const [source,destination,signals] of [['missing','a'],['a','a'],['end','a'],['a','entry'],['passive','a'],['no-action','a'],['a','b',[]],['a','b',['REJECTED']],['a','b',['VERIFIED','VERIFIED']]])assert.ok(connectionError(empty,source,destination,signals))
const ab=edge('ab','a','b',['VERIFIED','APPROVED']),bc=edge('bc','b','c',['VERIFIED'])
const ae=edge('ae','a','end',['VERIFIED']),ap=edge('ap','a','passive',['VERIFIED'])
let d={...empty,edges:[ab,bc,ae,ap]}
assert.ok(connectionError(d,'a','b'))
assert.ok(connectionError(d,'c','a'))
assert.ok(connectionError(d,'a','end2',['VERIFIED']))
assert.equal(connectionError(d,'a','end2',['APPROVED']),'')
assert.equal(connectionError(d,'a','b',ab.signals,ab.key),'')
assert.ok(connectionError(d,'c','b',ab.signals,ab.key),'incompatible source signals')
d=setPrimary(d,ab,'VERIFIED',true)
assert.deepEqual(d.primaryRoutes,[{route:{checkpoint:'a',signal:'VERIFIED'},edgeKey:'ab'}])
assert.equal(setPrimary(d,ap,'VERIFIED',true),d,'passive cannot be primary')
d=setPrimary(d,ae,'VERIFIED',true)
assert.deepEqual(d.primaryRoutes,[{route:{checkpoint:'a',signal:'VERIFIED'},edgeKey:'ae'}])
assert.equal(setPrimary(d,ab,'VERIFIED',false).primaryRoutes[0].edgeKey,'ae','unchecking a secondary must not remove primary elsewhere')
assert.equal(changeSignals(d,ab,['REJECTED']),d)
assert.equal(changeSignals(d,ab,[]),d)
const changed=reconnectEdge(d,ae,'a','notification')
assert.equal(changed.primaryRoutes.length,0,'ineligible new destination clears affected primary')
assert.equal(changed.edges.find(e=>e.key==='ae').destination,'notification')
assert.equal(reconnectEdge(d,ab,'c','b'),d)
assert.equal(reconnectEdge(d,ab,'a','passive'),d)
const removed=removeNodes(d,['a','c'])
assert.ok(removed.edges.every(e=>!['a','c'].includes(e.source)&&!['a','c'].includes(e.destination)))
assert.equal(removed.primaryRoutes.length,0)
const fanNodes=[...nodes,...Array.from({length:9},(_,i)=>node('h'+i,'HUMAN'))]
const fan={...empty,nodes:fanNodes,edges:Array.from({length:8},(_,i)=>edge('f'+i,'a','h'+i,['VERIFIED']))}
assert.ok(connectionError(fan,'a','h8',['VERIFIED']))
assert.equal(connectionError(fan,'a','h8',['APPROVED']),'')
assert.equal(connectionError(fan,'a','h8'),'','at least one available signal')
const saturated={...fan,edges:fan.edges.map(e=>({...e,signals:['VERIFIED','APPROVED']}))}
assert.ok(connectionError(saturated,'a','h8'))
const max={...empty,edges:Array.from({length:400},(_,i)=>edge('limit'+i,'b','c',['VERIFIED']))}
assert.match(connectionError(max,'entry','a',['SUBMITTED']),/400/)
assert.equal(makeNode('HUMAN').label,'Human responsibility 1')
assert.equal(nextNodeName('HUMAN',[{...nodes[1],label:'Human responsibility 7'}]),'Human responsibility 8')
assert.equal(nextNodeName('HUMAN',[{...nodes[1],label:'human responsibility 1'}]),'Human responsibility 2')
assert.equal(nextNodeName('HUMAN',[],9),'Human responsibility 9')
const positions={a:{x:32,y:32},b:{x:160,y:96},c:{x:336,y:160}}
assert.equal(zoomScroll(1000,500,1000,1.5),1250,'zoom keeps the world point under the cursor with a stage inset')
const moved=movePositions(positions,['a','b'],{x:22,y:25},true)
assert.deepEqual(moved.a,{x:48,y:64})
assert.deepEqual(moved.b,{x:176,y:128})
assert.deepEqual(moved.c,positions.c)
const clamped=movePositions(positions,['a','b'],{x:-1000,y:-1000},true)
assert.equal(clamped.a.x,16);assert.equal(clamped.b.x-clamped.a.x,128)
assert.deepEqual(groupLayout(positions,['a','b'],'left').b,{x:32,y:96})
assert.equal(groupLayout(positions,['a','b','c'],'distributeX').b.x,184)
assert.deepEqual(selectKeys(['a','b'],['b','c'],'toggle'),['a','c'])
assert.deepEqual(selectKeys(['a'],['a','b'],'add'),['a','b'])
assert.deepEqual(selectKeys(['a'],['b'],'replace'),['b'])
const layout={ab:{source:'a',destination:'b',segment:1,axis:'x',delta:24,labelFraction:.4},stale:{source:'a',destination:'missing',labelFraction:.5}}
assert.deepEqual(parseEdgeLayouts(layout,d),{ab:layout.ab})
assert.deepEqual(parseEdgeLayouts({ab:{...layout.ab,delta:1e10,labelFraction:-1}},d),{})
assert.deepEqual(reconcileEdgeLayouts(layout,{...d,edges:d.edges.map(e=>e.key==='ab'?{...e,destination:'c'}:e)}),{})
const serialized=JSON.stringify({schema:2,positions:{a:positions.a,b:{x:-1,y:3},stale:{x:0,y:0}},edges:layout})
assert.deepEqual(restoreWorkflowPositions(serialized,positions),positions)
assert.deepEqual(restoreWorkflowPositions(JSON.stringify({a:{x:64,y:96}}),positions).a,{x:64,y:96})
assert.deepEqual(restoreWorkflowEdgeLayouts(serialized,d),{ab:layout.ab})
const recovery={schema:1,baseVersion:2,definition:d,positions,edgeLayouts:layout,staffing:{key:'a',roleId:'r',occupants:['u'],actions:['VERIFY'],editingEnabled:false}}
const restored=parseWorkflowRecovery(JSON.stringify(recovery))
assert.ok(restored)
assert.deepEqual(restored.staffing,recovery.staffing)
assert.deepEqual(restored.edgeLayouts,{ab:layout.ab})
console.log('Canvas model and layout checks passed')
