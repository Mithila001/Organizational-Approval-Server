import { useMemo } from 'react'
import { ChevronDown, GitBranch, UserRound } from 'lucide-react'
import { StatusBadge } from '../../components/ui'
import type { WorkflowNode } from './types'

export function WorkflowTree({ nodes, selected, onSelect, historical = false }: { nodes: WorkflowNode[]; selected?: string; onSelect?: (id: string) => void; historical?: boolean }) {
  const { root, byParent } = useMemo(() => {
    const visible = historical ? nodes : nodes.filter(node => !node.retiredAt)
    const ids = new Set(visible.map(node => node.nodeId))
    const root: WorkflowNode[] = []
    const byParent = new Map<string, WorkflowNode[]>()
    for (const node of visible) {
      if (!node.parentNodeId || !ids.has(node.parentNodeId)) root.push(node)
      else {
        const children = byParent.get(node.parentNodeId) ?? []
        children.push(node); byParent.set(node.parentNodeId, children)
      }
    }
    return { root, byParent }
  }, [nodes, historical])
  function render(node: WorkflowNode, ancestors: Set<string>) {
    if (ancestors.has(node.nodeId)) return <p key={node.nodeId} className="text-danger">Invalid tree reference</p>
    const path = new Set(ancestors).add(node.nodeId)
    const children = byParent.get(node.nodeId) ?? []
    const card = <><span className="flex items-center gap-2 font-medium"><GitBranch size={15} className="shrink-0 text-primary" />{node.requiredRoleNameAtAdd}</span>
      {!historical && <span className="mt-1 flex items-center gap-2 text-sm text-muted"><UserRound size={14} className="shrink-0" />{node.occupantDisplayName || 'Occupant unavailable or restricted'}</span>}
      {!historical && node.available === false && <span className="mt-2"><StatusBadge tone="warning">Unavailable</StatusBadge></span>}
      {historical && node.retiredAt && <span className="mt-2"><StatusBadge>Retired</StatusBadge></span>}
    </>
    const style = 'workflow-node flex w-56 shrink-0 flex-col rounded-md border px-3 py-3 text-left ' + (selected === node.nodeId ? 'border-primary bg-primary-soft' : 'border-line bg-surface')
    return <div key={node.nodeId} className="flex shrink-0 flex-col items-center">
      {onSelect ? <button type="button" onClick={() => onSelect(node.nodeId)} className={style + ' hover:border-primary'} aria-pressed={selected === node.nodeId}>{card}</button> : <div className={style}>{card}</div>}
      {!!children.length && <><div className="flex h-7 items-center text-muted"><ChevronDown size={17} className="rotate-180" /></div><div className="flex items-start gap-4 rounded-md border-t border-line pt-2">{children.map(child => render(child, path))}</div></>}
    </div>
  }
  if (!root.length) return <p className="p-4 text-muted">No workflow nodes</p>
  return <div className="workflow-canvas p-5"><div className="flex w-max min-w-full justify-center gap-4">{root.map(node => render(node, new Set()))}</div></div>
}
