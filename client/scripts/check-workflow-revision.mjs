import assert from 'node:assert/strict'
import { incomingRevision } from '../src/features/current/workflowRevision.ts'

assert.equal(incomingRevision(5, 4, false), 'ignore')
assert.equal(incomingRevision(5, 4, true), 'ignore')
assert.equal(incomingRevision(5, 5, true), 'ignore')
assert.equal(incomingRevision(5, 5, false), 'ignore')
assert.equal(incomingRevision(5, 6, false), 'adopt')
assert.equal(incomingRevision(5, 6, true), 'conflict')
