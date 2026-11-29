import { api, authTransport } from '../api/client'
import type { Profile } from '../api/types'

interface TokenResponse { accessToken: string; expiresIn: number; mustChangePassword: boolean }
let accessToken: string | null = null
let expiresAt = 0
let refreshPending: Promise<void> | null = null
let sessionEpoch = 0
let profileId: string | null = null
const listeners = new Set<() => void>()
const lockName = 'oas-auth-session-v1'
const marker = 'oas-session-present'

// The marker is not a credential. Tokens are never stored on disk.
function markSession(present: boolean) {
  try { if (present) localStorage.setItem(marker, '1'); else localStorage.removeItem(marker) } catch { /* storage optional */ }
}
function hasSessionMarker() {
  try { return localStorage.getItem(marker) === '1' } catch { return false }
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
  if (notify) listeners.forEach(listener => listener())
}
export function subscribeSession(listener: () => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
window.addEventListener('storage', event => {
  if (event.key === marker && event.newValue !== '1') clearSession()
})

async function locked<T>(operation: () => Promise<T>): Promise<T> {
  // Without a cross-tab lock, do not rotate the shared refresh cookie.
  if (!navigator.locks) throw new Error('Authentication requires a secure browser context with Web Locks support.')
  return navigator.locks.request(lockName, operation)
}
async function csrfPost<T>(path: string, body?: object): Promise<T> {
  const { data } = await authTransport.get<{ token: string }>('/auth/csrf')
  return (await authTransport.post<T>(path, body, { headers: { 'X-XSRF-TOKEN': data.token } })).data
}
async function fetchProfile(): Promise<Profile> {
  const { data } = await authTransport.get<Profile>('/auth/me', { headers: { Authorization: 'Bearer ' + accessToken } })
  return data
}
async function refresh(): Promise<void> {
  if (refreshPending) return refreshPending
  const epoch = sessionEpoch
  refreshPending = locked(async () => {
    if (epoch !== sessionEpoch) throw new Error('Session changed.')
    const token = await csrfPost<TokenResponse>('/auth/refresh')
    if (epoch !== sessionEpoch) throw new Error('Session changed.')
    setToken(token)
    const profile = await fetchProfile()
    if (profileId && profile.id !== profileId) throw new Error('Account changed in another tab. Sign in again.')
    profileId = profile.id
  }).catch(error => {
    clearSession()
    throw error
  }).finally(() => { refreshPending = null })
  return refreshPending
}

export async function restoreSession(): Promise<Profile | null> {
  if (!hasSessionMarker()) return null
  try {
    await refresh()
    return await fetchProfile()
  } catch { return null }
}
export async function login(username: string, password: string): Promise<Profile> {
  return locked(async () => {
    clearSession(false)
    const token = await csrfPost<TokenResponse>('/auth/login', { username, password })
    setToken(token)
    try {
      const profile = await fetchProfile()
      profileId = profile.id
      markSession(true)
      return profile
    } catch (error) {
      clearSession()
      throw error
    }
  })
}
export async function logout() {
  try { await locked(() => csrfPost('/auth/logout')) }
  finally { markSession(false); clearSession() }
}
export async function changePassword(currentPassword: string, newPassword: string) {
  await api.post('/auth/change-password', { currentPassword, newPassword })
  markSession(false)
  clearSession()
}

api.interceptors.request.use(async config => {
  if (!accessToken) throw new Error('Sign in to continue.')
  if (Date.now() >= expiresAt - 15_000) await refresh()
  if (!accessToken) throw new Error('Sign in to continue.')
  config.headers.set('Authorization', 'Bearer ' + accessToken)
  return config
})
api.interceptors.response.use(response => response, error => {
  if (error?.response?.status === 401) clearSession()
  // Never automatically replay a mutation.
  return Promise.reject(error)
})
