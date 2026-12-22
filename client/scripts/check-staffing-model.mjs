import assert from 'node:assert/strict'
import { LocalError } from '../src/api/localError.ts'
import { readStaffingRoles, readStaffingChoices, checkedSelection, invalidSelectedIds, requiredPermissions, staffingLimit } from '../src/features/current/staffingModel.ts'
const page=items=>({items,page:0,size:20,totalItems:items.length,totalPages:items.length?1:0})
const oldRole={id:'r',displayName:'Reviewer'}
assert.throws(()=>readStaffingRoles(page([oldRole])), error => error instanceof LocalError && /incompatible/.test(error.message))
const role={...oldRole,active:true,eligibleCount:0}
assert.deepEqual(readStaffingRoles(page([role])).items[0].units,[])
assert.throws(()=>readStaffingRoles(page([{...role,eligibleCount:2}])),/incompatible/)
const oldChoice={id:'a',username:'a',displayName:'Employee',unitName:'Office'}
assert.throws(()=>readStaffingChoices(page([oldChoice])),/incompatible/)
const choice={...oldChoice,eligible:true,fullCapabilitiesVisible:false,capabilities:['letter.read']}
assert.deepEqual(readStaffingChoices(page([choice])).items[0].reasons,[])
assert.throws(()=>readStaffingChoices(page([{...choice,capabilities:undefined}])),/incompatible/)
assert.deepEqual(invalidSelectedIds(['a','b'],checkedSelection(page([choice]),['a','b'])),['b'])
assert.throws(()=>checkedSelection(page([choice]),['b']),/incompatible/)
assert.deepEqual(requiredPermissions('HUMAN',['VERIFY','REJECT'],true),['letter.read','letter.verify','letter.reject','letter.edit'])
assert.equal(staffingLimit('PASSIVE_DELIVERY',10),10)
assert.equal(staffingLimit('PASSIVE_DELIVERY',0),0)
assert.equal(staffingLimit('ENTRY',0),100)
