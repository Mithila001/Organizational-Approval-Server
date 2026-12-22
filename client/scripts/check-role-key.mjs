import assert from 'node:assert/strict'
import { normalizeRoleKey } from '../src/features/current/roleKey.ts'

assert.equal(normalizeRoleKey('assistant_2'), 'assistant_2')
assert.equal(normalizeRoleKey('AbC_2'), 'abc_2')
assert.equal(normalizeRoleKey('1_abc !3'), '1_abc !3')
assert.equal(normalizeRoleKey('123_'), '123_')
assert.equal(normalizeRoleKey('SUPER_USER'), 'super_user')
