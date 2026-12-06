import { createContext, useContext, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type { Profile } from '../api/types'
import { isMockMode } from '../api/client'
import { Button, State } from '../components/ui'
import { clearToasts } from '../components/toastStore'
import { queryClient } from '../api/queryClient'
import { canRetrySession, login, logout, restoreSession, subscribeSession } from './session'

interface AuthState {
  profile: Profile | null
  loading: boolean
  signIn: (username: string, password: string) => Promise<void>
  signOut: () => Promise<void>
}
const AuthContext = createContext<AuthState | null>(null)
function clearWorkflowRecovery(keepAccount?: string) {
  try { for (let i=sessionStorage.length-1;i>=0;i--) { const key=sessionStorage.key(i); if(key?.startsWith('oas-workflow-recovery:') && (!keepAccount || !key.startsWith('oas-workflow-recovery:'+keepAccount+':')))sessionStorage.removeItem(key) } } catch { /* Storage is optional. */ }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [loading, setLoading] = useState(true)
  const [previewError, setPreviewError] = useState(false)
  const [unavailable, setUnavailable] = useState(false)
  const priorAccount = useRef<string | null>(null)

  useEffect(() => {
    let active = true
    if (import.meta.env.DEV && isMockMode) {
      void import('../dev/mockData').then(({ profile: previewProfile }) => {
        if (active) { setProfile(previewProfile); setLoading(false) }
      }).catch(() => { if (active) { setPreviewError(true); setLoading(false) } })
      return () => { active = false }
    }
    const unsubscribe = subscribeSession((value, temporary) => {
      if (value === null) { queryClient.clear(); clearToasts(); if (!temporary) clearWorkflowRecovery() }
      if (temporary && active) setUnavailable(true)
      if (value) priorAccount.current = value.id
      if (active) setProfile(value)
    })
    void restoreSession().then(value => {
      if (active) { if(value) priorAccount.current=value.id; setProfile(value); setLoading(false) }
    }).catch(() => { if(active) { setUnavailable(true); setLoading(false) } })
    return () => { active = false; unsubscribe() }
  }, [])

  async function signIn(username: string, password: string) {
    if (isMockMode) return
    queryClient.clear(); clearToasts()
    const next = await login(username, password)
    if (priorAccount.current && priorAccount.current !== next.id) clearWorkflowRecovery()
    else clearWorkflowRecovery(next.id)
    priorAccount.current = next.id
    setUnavailable(false)
    setProfile(next)
  }
  async function signOut() {
    if (!isMockMode) await logout()
  }
  if (previewError) return <State title="Unable to load mock preview" action={<Button onClick={() => window.location.reload()}>Reload</Button>} />
  if (unavailable) return <State title="Session temporarily unavailable" description="Sign in again to continue, or retry if the session can be safely restored." action={<><Button onClick={()=>setUnavailable(false)}>Sign in</Button>{canRetrySession()&&<Button onClick={()=>{setLoading(true);void restoreSession().then(value=>{setProfile(value);setUnavailable(false)}).catch(()=>setUnavailable(true)).finally(()=>setLoading(false))}}>Retry</Button>}</>} />
  return <AuthContext.Provider value={{ profile, loading, signIn, signOut }}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const value = useContext(AuthContext)
  if (!value) throw new Error('AuthProvider is missing.')
  return value
}

export function hasCapability(profile: Profile | null, ...keys: string[]) {
  return !!profile && (profile.roleKey === 'SUPER_USER' || keys.some(key => profile.capabilities.includes(key)))
}
