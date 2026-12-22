import { createContext, useContext, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { get, useData } from './shared'
import type { DefaultWorkflowPreference, Paged, Workspace } from './contracts'

export function useDefaultWorkflowPreference() {
  const {profile}=useAuth()
  return useData<DefaultWorkflowPreference>('/me/workspaces/default',undefined,!!profile&&profile.principalKind!=='SUPER_USER'&&profile.roleKey!=='super_user'&&profile.setupState==='ACTIVE')
}

function useWorkspaceState() {
  const { profile } = useAuth()
  const location = useLocation(), navigate = useNavigate()
  const workspaceRoute = ['/', '/work-queue', '/letters'].includes(location.pathname)
  const urlId = workspaceRoute ? new URLSearchParams(location.search).get('workflowId') : null
  const storageKey='oas-workspace-selection:'+profile?.id
  const [selectedId, setSelectedId] = useState<string | null>(()=>{try{return sessionStorage.getItem(storageKey)}catch{return null}})
  useEffect(() => { if (urlId) setSelectedId(urlId) }, [urlId])
  const preference = useDefaultWorkflowPreference()
  const enabled=!!profile&&profile.principalKind!=='SUPER_USER'&&profile.roleKey!=='super_user'&&profile.setupState==='ACTIVE'
  const selected = useQuery({ queryKey: ['current', profile?.id, 'workspace-selection', urlId, selectedId, preference.data?.defaultWorkflowId, profile?.roleKey, profile?.capabilities, profile?.setupState], enabled: enabled&&(!!urlId||!preference.isPending&&!preference.error), staleTime: 0, refetchOnWindowFocus: true, queryFn: async ({signal}) => {
    const candidates=[...new Set([urlId,selectedId,preference.data?.defaultWorkflowId].filter((value):value is string=>!!value))]
    let limit=1, sole:Workspace|null=null, total=0
    const found=new Map<string,Workspace>()
    for (let page=0; page<limit; page++) {
      const result=await get<Paged<Workspace>>('/me/workspaces', {page,size:100}, signal)
      if(page===0){total=result.totalItems;sole=result.items[0]||null}
      if(!candidates.length)return total===1&&sole&&!sole.historyOnly&&sole.availability!=='WORKFLOW_TERMINATED'?sole:null
      for(const item of result.items)if(candidates.includes(item.id))found.set(item.id,item)
      if(urlId&&found.has(urlId))return found.get(urlId)!
      if(!urlId&&candidates.length&&found.has(candidates[0]))return found.get(candidates[0])!
      if(page===0)limit=Math.max(1,result.totalPages)
    }
    if(urlId)return null
    for(const candidate of candidates){const item=found.get(candidate);if(item)return item}
    return total===1&&sole&&!sole.historyOnly&&sole.availability!=='WORKFLOW_TERMINATED'?sole:null
  }})
  const id=urlId||selected.data?.id||null
  function choose(workspace:Workspace) {
    setSelectedId(workspace.id)
    try{sessionStorage.setItem(storageKey,workspace.id)}catch{/* Storage is optional. */}
    if(workspaceRoute) { const params=new URLSearchParams(location.search);params.set('workflowId',workspace.id);navigate({pathname:location.pathname,search:'?'+params.toString()}) }
  }
  function retainSelection() { if(id)setSelectedId(id) }
  return { id, selected, choose, preference, retainSelection }
}
const Context=createContext<ReturnType<typeof useWorkspaceState>|null>(null)
export function WorkspaceProvider({children}:{children:ReactNode}) {const value=useWorkspaceState();return <Context.Provider value={value}>{children}</Context.Provider>}
export function useWorkspace() {const value=useContext(Context);if(!value)throw new Error('WorkspaceProvider is missing');return value}
