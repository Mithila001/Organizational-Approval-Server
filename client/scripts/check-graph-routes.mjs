import assert from 'node:assert/strict'
import { nodeHeight, nodeWidth, routeEdge } from '../src/features/current/graphModel.ts'

function check(source, target) {
  const route = routeEdge(source, target)
  const parts = route.path.split(' ')
  let x = Number(parts[1]), y = Number(parts[2])
  for (let i = 3; i < parts.length; i += 2) {
    const nextX = parts[i] === 'H' ? Number(parts[i + 1]) : x
    const nextY = parts[i] === 'V' ? Number(parts[i + 1]) : y
    for (const box of [source, target]) {
      const crosses = y === nextY
        ? y > box.y && y < box.y + nodeHeight && Math.max(x, nextX) > box.x && Math.min(x, nextX) < box.x + nodeWidth
        : x > box.x && x < box.x + nodeWidth && Math.max(y, nextY) > box.y && Math.min(y, nextY) < box.y + nodeHeight
      assert.equal(crosses, false, `route crosses its checkpoint: ${route.path}`)
    }
    x = nextX; y = nextY
  }
}
check({ x: 32, y: 36 }, { x: 400, y: 136 })
check({ x: 400, y: 136 }, { x: 32, y: 36 })
check({ x: 50, y: 200 }, { x: 60, y: 20 })
check({ x: 50, y: 20 }, { x: 60, y: 200 })
