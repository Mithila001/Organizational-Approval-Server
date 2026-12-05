import assert from 'node:assert/strict'
import { normalizeRoleKey } from '../src/features/current/roleKey.ts'

assert.equal(normalizeRoleKey('assistant_2'), 'ASSISTANT_2')
assert.equal(normalizeRoleKey('1_abc !é3'), 'ABC3')
assert.equal(normalizeRoleKey('123_'), '')
assert.equal(normalizeRoleKey('SUPER_USER'), 'SUPER_USER')
