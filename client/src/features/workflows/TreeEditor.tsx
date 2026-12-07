import { useMemo, useState } from 'react'
import { Plus, Trash2 } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { allPages, identityApi } from '../organization/api'
import { Button, IconButton, Select } from '../../components/ui'
import { QueryState } from '../../components/QueryState'
import type { TreeInput } from './types'

export function newNode(parentClientKey: string | null = null): TreeInput {
  return { clientKey: crypto.randomUUID(), parentClientKey, requiredRoleId: '', occupantUserId: '' }
}
export function TreeEditor({ nodes, onChange }: { nodes: TreeInput[]; onChange: (nodes: TreeInput[]) => void }) {
  const roles = useQuery({ queryKey: ['roles', 'options'], queryFn: () => allPages(identityApi.roles) })
  const users = useQuery({ queryKey: ['users', 'options'], queryFn: () => allPages((page, size) => identityApi.users({ page, size, status: 'ACTIVE' })) })
  const units = useQuery({ queryKey: ['units', 'options'], queryFn: () => allPages(identityApi.units) })
  const [error, setError] = useState('')
  const byKey = useMemo(() => new Map(nodes.map(n => [n.clientKey, n])), [nodes])
  const occupied = useMemo(() => new Set(nodes.map(n => n.occupantUserId).filter(Boolean)), [nodes])
  const eligibleByRole = useMemo(() => {
    const hrUnits = new Set(units.data?.filter(unit => unit.isHr).map(unit => unit.id))
    const result = new Map<string, NonNullable<typeof users.data>>()
    for (const user of users.data ?? []) {
      if (user.mustChange || hrUnits.has(user.unitId)) continue
      const list = result.get(user.roleId) ?? []
      list.push(user); result.set(user.roleId, list)
    }
    return result
  }, [users.data, units.data])
  function patch(id: string, changes: Partial<TreeInput>) {
    onChange(nodes.map(node => node.clientKey === id ? { ...node, ...changes } : node))
  }
  function isDescendant(candidate: TreeInput, id: string): boolean {
    const seen = new Set<string>()
    let parent = candidate.parentClientKey
    while (parent && !seen.has(parent)) {
      if (parent === id) return true
      seen.add(parent)
      parent = byKey.get(parent)?.parentClientKey ?? null
    }
    return false
  }
  function label(node: TreeInput, index: number) {
    return (roles.data?.find(role => role.id === node.requiredRoleId)?.displayName || 'Node') + ' ' + (index + 1)
  }
  return <QueryState pending={roles.isPending || users.isPending || units.isPending} error={roles.error || users.error || units.error}>
    <div className="grid gap-2">
      {nodes.map((node, index) => <div key={node.clientKey} className="grid items-end gap-2 rounded-md border border-line p-3 lg:grid-cols-[5rem_minmax(8rem,1fr)_minmax(8rem,1fr)_minmax(10rem,1.5fr)_2rem]">
        <span className="pb-2 font-medium">{index === 0 && node.parentClientKey === null ? 'Root' : 'Node ' + (index + 1)}</span>
        <Select label="Parent" value={node.parentClientKey ?? ''} onChange={e => patch(node.clientKey, { parentClientKey: e.target.value || null })}><option value="">Root</option>{nodes.map((n, i) => n.clientKey !== node.clientKey && !isDescendant(n, node.clientKey) ? <option key={n.clientKey} value={n.clientKey}>{label(n, i)}</option> : null)}</Select>
        <Select label="Required role" value={node.requiredRoleId} onChange={e => patch(node.clientKey, { requiredRoleId: e.target.value, occupantUserId: '' })}><option value="">Select role</option>{roles.data?.filter(r => r.active && r.key !== 'super_user').map(r => <option key={r.id} value={r.id}>{r.displayName}</option>)}</Select>
        <Select label="Occupant" value={node.occupantUserId} onChange={e => patch(node.clientKey, { occupantUserId: e.target.value })}><option value="">Select user</option>{eligibleByRole.get(node.requiredRoleId)?.filter(u => u.id === node.occupantUserId || !occupied.has(u.id)).map(u => <option key={u.id} value={u.id}>{u.displayName} · {u.unitName}</option>)}</Select>
        <IconButton label="Remove node" disabled={nodes.length === 1} onClick={() => {
          if (nodes.some(n => n.parentClientKey === node.clientKey)) { setError('Remove or move child nodes first.'); return }
          setError(''); onChange(nodes.filter(n => n.clientKey !== node.clientKey))
        }}><Trash2 size={17} className="text-danger" /></IconButton>
      </div>)}
      {error && <p className="text-danger">{error}</p>}
      <Button className="w-fit" disabled={nodes.length >= 500} onClick={() => onChange([...nodes, newNode(nodes[0]?.clientKey ?? null)])}><Plus size={16} /> Add node</Button>
    </div>
  </QueryState>
}
export function completeTree(nodes: TreeInput[]) {
  const roots = nodes.filter(n => !n.parentClientKey)
  if (!nodes.length || roots.length !== 1 || new Set(nodes.map(n => n.clientKey)).size !== nodes.length || !nodes.every(n => n.requiredRoleId && n.occupantUserId) || new Set(nodes.map(n => n.occupantUserId)).size !== nodes.length) return false
  const children = new Map<string, TreeInput[]>()
  for (const node of nodes) {
    if (!node.parentClientKey) continue
    const list = children.get(node.parentClientKey) ?? []
    list.push(node)
    children.set(node.parentClientKey, list)
  }
  const visited = new Set<string>()
  const stack = [...roots]
  while (stack.length) {
    const node = stack.pop()!
    if (visited.has(node.clientKey)) return false
    visited.add(node.clientKey)
    stack.push(...(children.get(node.clientKey) ?? []))
  }
  return visited.size === nodes.length
}
