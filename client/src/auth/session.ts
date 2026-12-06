import { api, authTransport, isMockMode, LocalError, getApiProblem } from '../api/client'
import type { Profile } from '../api/types'

interface TokenResponse { accessToken: string; expiresIn: number; mustChangePassword: boolean }
let accessToken: string | null = null
let expiresAt = 0
let refreshPending: Promise<Profile> | null = null
let sessionEpoch = 0
let profileId: string | null = null
let knownGeneration: string | null = null
const listeners = new Set<(profile: Profile | null, unavailable?: boolean) => void>()
const lockName = 'oas-auth-session-v1'
const marker = 'oas-session-generation'

// A random generation marker identifies a browser session change, not an identity or credential.
function readGeneration(): string | null {
  try { return localStorage.getItem(marker) } catch { return null }
}
function publishGeneration() {
  try {
    const value = crypto.randomUUID()
    localStorage.setItem(marker, value)
    knownGeneration = value
  } catch { knownGeneration = null }
}
function removeOwnedGeneration() {
  try {
    if (knownGeneration && readGeneration() === knownGeneration) localStorage.removeItem(marker)
  } catch { /* storage optional */ }
}
function generationMatches() {
  return knownGeneration === null || readGeneration() === knownGeneration
}
function setToken(data: TokenResponse) {
  accessToken = data.accessToken
  expiresAt = Date.now() + data.expiresIn * 1000
}
function clearSession(notify = true) {
  sessionEpoch++
  accessToken = null
  expiresAt = 0
  profileId = null
  knownGeneration = null
  if (notify) listeners.forEach(listener => listener(null))
}
export function subscribeSession(listener: (profile: Profile | null, unavailable?: boolean) => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
window.addEventListener('storage', event => {
  if (event.key === marker && event.newValue !== knownGeneration && knownGeneration !== null) clearSession()
})

async function locked<T>(operation: () => Promise<T>): Promise<T> {
  // The refresh cookie is shared between tabs. Never rotate it without a cross-tab lock.
  if (!navigator.locks) throw new LocalError('Authentication requires HTTPS or localhost and a browser with Web Locks support.')
  return navigator.locks.request(lockName, operation)
}
async function csrfPost<T>(path: string, body?: object): Promise<T> {
  const { data } = await authTransport.get<{ token: string }>('/auth/csrf')
  return (await authTransport.post<T>(path, body, { headers: { 'X-XSRF-TOKEN': data.token } })).data
}
async function fetchProfile(token: string): Promise<Profile> {
  return (await authTransport.get<Profile>('/auth/me', { headers: { Authorization: 'Bearer ' + token } })).data
}
function assertSession(epoch: number) {
  if (epoch !== sessionEpoch || !generationMatches()) throw new LocalError('Session changed. Sign in again.')
}
async function refresh(): Promise<Profile> {
  if (refreshPending) return refreshPending
  const epoch = sessionEpoch
  let refreshSent = false
  refreshPending = locked(async () => {
    assertSession(epoch)
    const { data: csrf } = await authTransport.get<{ token: string }>('/auth/csrf')
    assertSession(epoch)
    refreshSent = true
    const token = (await authTransport.post<TokenResponse>('/auth/refresh', undefined, { headers: { 'X-XSRF-TOKEN': csrf.token } })).data
    assertSession(epoch)
    const profile = await fetchProfile(token.accessToken)
    assertSession(epoch)
    if (profileId && profile.id !== profileId) throw new LocalError('Account changed in another tab. Sign in again.')
    setToken(token)
    profileId = profile.id
    listeners.forEach(listener => listener(profile))
    return profile
  }).catch(error => {
    if (epoch === sessionEpoch) {
      const status = getApiProblem(error).status
      if (status === 401 || error instanceof LocalError) {
        removeOwnedGeneration()
        clearSession()
      } else {
        accessToken = null
        expiresAt = 0
        if (refreshSent) removeOwnedGeneration()
        listeners.forEach(listener => listener(null, true))
      }
    }
    throw error
  }).finally(() => { refreshPending = null })
  return refreshPending
}

export async function restoreSession(): Promise<Profile | null> {
  const generation = readGeneration()
  if (!generation) return null
  knownGeneration = generation
  try { return await refresh() } catch (error) {
    if (getApiProblem(error).status === 401 || error instanceof LocalError) return null
    throw error
  }
}
export function canRetrySession(): boolean { return !!readGeneration() && generationMatches() }
export async function login(username: string, password: string): Promise<Profile> {
  return locked(async () => {
    clearSession(false)
    const token = await csrfPost<TokenResponse>('/auth/login', { username, password })
    // Login replaced the shared cookie; invalidate other tabs before fetching the new profile.
    publishGeneration()
    try {
      const profile = await fetchProfile(token.accessToken)
      setToken(token)
      profileId = profile.id
      return profile
    } catch (error) {
      removeOwnedGeneration()
      clearSession()
      throw error
    }
  })
}
export async function logout() {
  const epoch = sessionEpoch
  try {
    await locked(async () => {
      if (epoch !== sessionEpoch || !generationMatches()) return
      await csrfPost('/auth/logout')
    })
  } finally {
    if (epoch === sessionEpoch) {
      removeOwnedGeneration()
      clearSession()
    }
  }
}
export async function changePassword(currentPassword: string, newPassword: string) {
  if (!accessToken) throw new LocalError('Sign in to continue.')
  if (Date.now() >= expiresAt - 15_000) await refresh()
  const epoch = sessionEpoch
  await locked(async () => {
    assertSession(epoch)
    if (!accessToken) throw new LocalError('Sign in to continue.')
    await authTransport.post('/auth/change-password', { currentPassword, newPassword }, { headers: { Authorization: 'Bearer ' + accessToken } })
    removeOwnedGeneration()
    clearSession()
  })
}

api.interceptors.request.use(async config => {
  if (isMockMode) return config
  const epoch = sessionEpoch
  if (!accessToken) throw new LocalError('Sign in to continue.')
  if (!generationMatches()) { clearSession(); throw new LocalError('Session changed. Sign in again.') }
  if (Date.now() >= expiresAt - 15_000) await refresh()
  assertSession(epoch)
  if (!accessToken) throw new LocalError('Sign in to continue.')
  config.headers.set('Authorization', 'Bearer ' + accessToken)
  return config
})
api.interceptors.response.use(response => response, error => {
  // Do not let an old response invalidate a newer session.
  if (error?.response?.status === 401 && accessToken && error.config?.headers?.Authorization === 'Bearer ' + accessToken) {
    removeOwnedGeneration()
    clearSession()
  }
  // Mutations are never automatically replayed.
  return Promise.reject(error)
})
