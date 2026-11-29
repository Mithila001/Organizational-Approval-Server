import { useState } from 'react'
import type { FormEvent } from 'react'
import { FileCheck2 } from 'lucide-react'
import { Navigate } from 'react-router-dom'
import { Button, Input, Panel } from '../components/ui'
import { errorMessage } from '../api/client'
import { useAuth } from './AuthContext'
import { changePassword } from './session'

export function LoginPage() {
  const { profile, signIn } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  if (profile) return <Navigate to={profile.mustChangePassword ? '/change-password' : '/'} replace />

  async function submit(event: FormEvent) {
    event.preventDefault()
    setBusy(true); setError('')
    try { await signIn(username, password) } catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
  }
  return <main className="grid min-h-screen place-items-center p-4">
    <Panel className="w-full max-w-sm p-6">
      <div className="mb-5 flex items-center gap-2"><FileCheck2 size={24} className="text-primary" /><h1 className="text-lg font-semibold">Organizational Approval</h1></div>
      <form onSubmit={submit} className="grid gap-4">
        <Input label="Username" autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} required />
        <Input label="Password" type="password" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} required />
        {error && <p role="alert" className="text-sm text-danger">{error}</p>}
        <Button type="submit" variant="primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</Button>
      </form>
    </Panel>
  </main>
}

export function PasswordPage() {
  const { profile } = useAuth()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  if (!profile) return <Navigate to="/login" replace />
  async function submit(event: FormEvent) {
    event.preventDefault()
    if (next !== confirm) { setError('Passwords do not match.'); return }
    setBusy(true); setError('')
    try { await changePassword(current, next) } catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
  }
  return <main className="grid min-h-screen place-items-center p-4">
    <Panel className="w-full max-w-sm p-6">
      <h1 className="mb-4 text-lg font-semibold">Change password</h1>
      <form onSubmit={submit} className="grid gap-3">
        <Input label="Current password" type="password" autoComplete="current-password" value={current} onChange={e => setCurrent(e.target.value)} required />
        <Input label="New password" type="password" autoComplete="new-password" minLength={12} maxLength={128} value={next} onChange={e => setNext(e.target.value)} required />
        <Input label="Confirm password" type="password" autoComplete="new-password" value={confirm} onChange={e => setConfirm(e.target.value)} required />
        {error && <p role="alert" className="text-danger">{error}</p>}
        <Button type="submit" variant="primary" disabled={busy}>Change password</Button>
      </form>
    </Panel>
  </main>
}
