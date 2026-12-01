import { createContext, useContext, useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import type { Profile } from '../api/types'
import { isMockMode } from '../api/client'
import { Button, State } from '../components/ui'
import { clearToasts } from '../components/toastStore'
import { queryClient } from '../api/queryClient'
import { login, logout, restoreSession, subscribeSession } from './session'

interface AuthState {
  profile: Profile | null
  loading: boolean
  signIn: (username: string, password: string) => Promise<void>
  signOut: () => Promise<void>
}
const AuthContext = createContext<AuthState | null>(null)
function clearWorkflowRecovery() {
  try { for (let i=sessionStorage.length-1;i>=0;i--) { const key=sessionStorage.key(i); if(key?.startsWith('oas-workflow-recovery:'))sessionStorage.removeItem(key) } } catch { /* Storage is optional. */ }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [loading, setLoading] = useState(true)
  const [previewError, setPreviewError] = useState(false)

  useEffect(() => {
    let active = true
    if (import.meta.env.DEV && isMockMode) {
      void import('../dev/mockData').then(({ profile: previewProfile }) => {
        if (active) { setProfile(previewProfile); setLoading(false) }
      }).catch(() => { if (active) { setPreviewError(true); setLoading(false) } })
      return () => { active = false }
    }
    const unsubscribe = subscribeSession(value => {
      if (value === null) { queryClient.clear(); clearToasts(); clearWorkflowRecovery() }
      if (active) setProfile(value)
    })
    void restoreSession().then(value => {
      if (active) { setProfile(value); setLoading(false) }
    })
    return () => { active = false; unsubscribe() }
  }, [])

  async function signIn(username: string, password: string) {
    if (isMockMode) return
    queryClient.clear(); clearToasts(); clearWorkflowRecovery()
    setProfile(await login(username, password))
  }
  async function signOut() {
    if (!isMockMode) await logout()
  }
  if (previewError) return <State title="Unable to load mock preview" action={<Button onClick={() => window.location.reload()}>Reload</Button>} />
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
