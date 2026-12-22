import assert from 'node:assert/strict'
import { definitionsEqual, incomingRevision } from '../src/features/current/workflowRevision.ts'

assert.equal(incomingRevision(5, 4, false), 'ignore')
assert.equal(incomingRevision(5, 4, true), 'ignore')
assert.equal(incomingRevision(5, 5, true), 'ignore')
assert.equal(incomingRevision(5, 5, false), 'ignore')
assert.equal(incomingRevision(5, 6, false), 'adopt')
assert.equal(incomingRevision(5, 6, true), 'conflict')

const first={checkpoint:{key:'a',type:'HUMAN',actions:['VERIFY','REJECT'],recipientLimit:0},label:'Review',requiredRoleId:'r',occupants:['u2','u1'],editingEnabled:false,referenceMode:null,acknowledgementMode:null,recipientSelector:null}
const second={...first,checkpoint:{...first.checkpoint,key:'b'},label:'Approve'}
const definition={nodes:[first,second],edges:[{key:'e',source:'a',destination:'b',signals:['VERIFIED','REJECTED']}],primaryRoutes:[],historyPolicy:'PARTICIPANT_REVISIONS',resubmissionPolicy:'CURRENT'}
const reordered={...definition,nodes:[second,{...first,checkpoint:{...first.checkpoint,actions:['REJECT','VERIFY']},occupants:['u1','u2']}],edges:[{...definition.edges[0],signals:['REJECTED','VERIFIED']}]}
assert.ok(definitionsEqual(definition,reordered))
assert.ok(!definitionsEqual(definition,{...definition,nodes:[{...first,label:'Renamed'},second]}))
assert.ok(!definitionsEqual(definition,{...definition,nodes:[{...first,occupants:['u1']},second]}))
assert.ok(!definitionsEqual(definition,{...definition,historyPolicy:'FULL_COMMITTED_HISTORY'}))
console.log('Workflow revision checks passed: 10')
