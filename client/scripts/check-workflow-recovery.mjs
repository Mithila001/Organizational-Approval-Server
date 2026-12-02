import assert from 'node:assert/strict'
import { parseWorkflowRecovery } from '../src/features/current/workflowRecovery.ts'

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
