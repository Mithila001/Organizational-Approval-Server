import assert from 'node:assert/strict'
import { diagnosticTarget } from '../src/features/current/graphModel.ts'

const definition = { nodes: [{checkpoint:{key:'a'}},{checkpoint:{key:'b'}}], edges: [{key:'ab'}], primaryRoutes: [{route:{checkpoint:'a',signal:'APPROVED'},edgeKey:'ab'}] }
assert.deepEqual(diagnosticTarget(definition,{type:'CONFIGURATION',key:'nodes[1].label'}),{kind:'node',key:'b'})
assert.deepEqual(diagnosticTarget(definition,{type:'EDGE',key:'ab'}),{kind:'edge',key:'ab'})
assert.equal(diagnosticTarget({...definition,nodes:[...definition.nodes,{checkpoint:{key:'a'}}]},{type:'CHECKPOINT',key:'a'}),null)
assert.equal(diagnosticTarget({...definition,edges:[{key:'a'}]},{type:'CHECKPOINT',key:'a'}),null)
assert.equal(diagnosticTarget(definition,{type:'UNKNOWN',key:'a'}),null)
