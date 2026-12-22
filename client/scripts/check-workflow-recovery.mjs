import assert from 'node:assert/strict'
import { parseWorkflowRecovery, restoreWorkflowPositions } from '../src/features/current/workflowRecovery.ts'

const valid = { schema: 1, baseVersion: 3, definition: { nodes: [], edges: [], primaryRoutes: [], historyPolicy: 'PARTICIPANT_REVISIONS', resubmissionPolicy: 'CURRENT' }, positions: {} }
assert.deepEqual(parseWorkflowRecovery(JSON.stringify(valid)), valid)
assert.equal(parseWorkflowRecovery('{'), null)
assert.equal(parseWorkflowRecovery(JSON.stringify({...valid, schema: 2})), null)
assert.equal(parseWorkflowRecovery(JSON.stringify({...valid, definition: {...valid.definition, primaryRoutes: [{}]}})), null)
assert.equal(parseWorkflowRecovery(JSON.stringify({...valid, positions: {node: {x: 'bad', y: 1}}})), null)
assert.equal(parseWorkflowRecovery(JSON.stringify({...valid, staffing: {key:'missing', roleId:null, occupants:[]}})), null)
const withNode = {...valid, definition: {...valid.definition, nodes: [{checkpoint: {key: 'n', type: 'ENTRY', actions: ['SUBMIT'], recipientLimit: 0}, label: 'Entry', occupants: []}]}, staffing: {key: 'n', roleId: 'role', occupants: ['employee']}}
assert.deepEqual(parseWorkflowRecovery(JSON.stringify(withNode)), withNode)
const withConfiguration = {...withNode, staffing: {...withNode.staffing, actions:['VERIFY'], editingEnabled:true}}
assert.deepEqual(parseWorkflowRecovery(JSON.stringify(withConfiguration)), withConfiguration)
assert.equal(parseWorkflowRecovery(JSON.stringify({...withConfiguration, staffing:{...withConfiguration.staffing, actions:['INVALID']}})), null)

const defaults={n:{x:32,y:36},other:{x:317,y:36}}
assert.deepEqual(restoreWorkflowPositions(JSON.stringify({n:{x:100,y:200},other:{x:-1,y:3},removed:{x:1,y:1}}),defaults),{n:{x:100,y:200},other:{x:-1,y:3}})
assert.deepEqual(restoreWorkflowPositions('{',defaults),defaults)
assert.deepEqual(restoreWorkflowPositions(JSON.stringify({n:{x:1e10,y:1}}),defaults),defaults)

assert.deepEqual(restoreWorkflowPositions(JSON.stringify({n:{x:-100001,y:1}}),defaults),defaults)
assert.deepEqual(restoreWorkflowPositions(JSON.stringify({schema:2,positions:{n:{x:-128,y:-256}}}),defaults),{...defaults,n:{x:-128,y:-256}})
assert.deepEqual(parseWorkflowRecovery(JSON.stringify({...valid,positions:{n:{x:-128,y:-256}}}))?.positions,{n:{x:-128,y:-256}})
assert.equal(parseWorkflowRecovery(JSON.stringify({...valid,positions:{n:{x:-100001,y:0}}})),null)
