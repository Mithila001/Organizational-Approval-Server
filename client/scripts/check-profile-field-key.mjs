import assert from 'node:assert/strict'
import { normalizeProfileFieldKey } from '../src/features/current/profileFieldKey.ts'

assert.equal(normalizeProfileFieldKey('Office_2'), 'office_2')
assert.equal(normalizeProfileFieldKey('1_Office !2'), '1_office !2')
assert.equal(normalizeProfileFieldKey('123_'), '123_')
