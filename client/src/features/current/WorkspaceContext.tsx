import { createContext, useContext, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../../auth/AuthContext'
import { get } from './shared'
import type { Paged, Workspace } from './contracts'

function useWorkspaceState() {
  const { profile } = useAuth()
  const location = useLocation(), navigate = useNavigate()
  const workspaceRoute = ['/', '/work-queue', '/letters'].includes(location.pathname)
  const urlId = workspaceRoute ? new URLSearchParams(location.search).get('workflowId') : null
  const [selectedId, setSelectedId] = useState<string | null>(urlId)
  useEffect(() => { if (urlId) setSelectedId(urlId) }, [urlId])
  const id = urlId || selectedId
  const selected = useQuery({ queryKey: ['workspace-selection', profile?.id, id], enabled: !!profile && !!id && profile.principalKind !== 'SUPER_USER' && profile.roleKey !== 'SUPER_USER', queryFn: async ({signal}) => {
    for (let page=0; ; page++) {
      const result=await get<Paged<Workspace>>('/me/workspaces', {page,size:100}, signal)
      const found=result.items.find(item=>item.id===id)
      if(found)return found
      if(page+1>=result.totalPages)return null
    }
  }})
  function choose(workspace:Workspace) {
    setSelectedId(workspace.id)
    if(workspaceRoute) { const params=new URLSearchParams(location.search);params.set('workflowId',workspace.id);navigate({pathname:location.pathname,search:'?'+params.toString()}) }
  }
  return { id, selected, choose }
}
const Context=createContext<ReturnType<typeof useWorkspaceState>|null>(null)
export function WorkspaceProvider({children}:{children:ReactNode}) {const value=useWorkspaceState();return <Context.Provider value={value}>{children}</Context.Provider>}
export function useWorkspace() {const value=useContext(Context);if(!value)throw new Error('WorkspaceProvider is missing');return value}
