// Ignore late responses; only a strictly newer authoritative revision can replace a clean draft.
export function incomingRevision(
  baselineVersion: number,
  serverVersion: number,
  hasLocalWork: boolean,
): 'ignore' | 'adopt' | 'conflict' {
  if (serverVersion <= baselineVersion) return 'ignore'
  return hasLocalWork ? 'conflict' : 'adopt'
}

import type { Definition } from './contracts'

// Server definitions contain sets and keyed collections; order is not business state.
function canonical(value:Definition) {
  return {
    nodes:[...value.nodes].sort((a,b)=>a.checkpoint.key.localeCompare(b.checkpoint.key)).map(n=>({
      checkpoint:{key:n.checkpoint.key,type:n.checkpoint.type,actions:[...n.checkpoint.actions].sort(),recipientLimit:n.checkpoint.recipientLimit},
      label:n.label,requiredRoleId:n.requiredRoleId,occupants:[...n.occupants].sort(),editingEnabled:n.editingEnabled,
      referenceMode:n.referenceMode,acknowledgementMode:n.acknowledgementMode,recipientSelector:n.recipientSelector,
    })),
    edges:[...value.edges].sort((a,b)=>a.key.localeCompare(b.key)).map(e=>({key:e.key,source:e.source,destination:e.destination,signals:[...e.signals].sort()})),
    primaryRoutes:[...value.primaryRoutes].sort((a,b)=>(a.route.checkpoint+'|'+a.route.signal).localeCompare(b.route.checkpoint+'|'+b.route.signal)).map(p=>({route:{checkpoint:p.route.checkpoint,signal:p.route.signal},edgeKey:p.edgeKey})),
    historyPolicy:value.historyPolicy,resubmissionPolicy:value.resubmissionPolicy,
  }
}
export function definitionsEqual(a:Definition,b:Definition) {
  return a===b||JSON.stringify(canonical(a))===JSON.stringify(canonical(b))
}
