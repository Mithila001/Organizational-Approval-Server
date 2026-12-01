import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { FileCheck2, LogIn, UserRound } from 'lucide-react'
import { Navigate } from 'react-router-dom'
import { Button, Input, Panel } from '../components/ui'
import { errorMessage } from '../api/client'
import { useAuth } from './AuthContext'
import { changePassword } from './session'

type QuickLogin = {
  organization: string
  password: string
  groups: { role: string; accounts: { username: string; displayName: string; unit: string }[] }[]
}

const quickLogin = import.meta.env.DEV ? import.meta.env.VITE_DEV_LOGIN as QuickLogin | null : null

export function LoginPage() {
  const { profile, signIn } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [selected, setSelected] = useState('')
  const inFlight = useRef(false)
  if (profile) return <Navigate to={profile.mustChangePassword ? '/change-password' : '/'} replace />

  async function authenticate(user: string, secret: string) {
    if (inFlight.current) return
    inFlight.current = true
    setSelected(user); setBusy(true); setError('')
    try { await signIn(user, secret) }
    catch (e) { setError(errorMessage(e)) }
    finally { inFlight.current = false; setBusy(false) }
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    void authenticate(username, password)
  }

  const form = <Panel className="w-full max-w-sm p-5">
    <div className="mb-5 flex items-center gap-2"><FileCheck2 size={24} className="shrink-0 text-primary" /><h1 className="text-lg font-semibold">Organizational Approval</h1></div>
    <form onSubmit={submit} className="grid gap-4">
      <Input label="Username" autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} required />
      <Input label="Password" type="password" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} required />
      {error && <p role="alert" className="text-sm text-danger">{error}</p>}
      <Button type="submit" variant="primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</Button>
    </form>
  </Panel>

  if (!quickLogin) return <main className="grid min-h-screen place-items-center p-4">{form}</main>
  const picker = quickLogin
  return <main className="min-h-screen lg:grid lg:grid-cols-[300px_minmax(0,1fr)]">
    <aside className="border-b border-line bg-sidebar p-4 lg:sticky lg:top-0 lg:h-screen lg:border-b-0 lg:border-r">
      {form}
      <p className="mt-3 px-1 text-xs text-muted">Local development · Click an account to sign in. Inactive accounts and changed passwords may require manual handling.</p>
    </aside>
    <section className="min-w-0 px-4 py-5 md:px-6" aria-label="Development accounts">
      <header className="mb-4 flex flex-wrap items-center justify-between gap-2 border-b border-line pb-3">
        <div><h2 className="text-xl font-semibold">{picker.organization}</h2><p className="text-xs text-muted">Development accounts</p></div>
        <span className="rounded-md border border-line bg-surface px-3 py-1 text-xs text-muted">{picker.groups.reduce((total, group) => total + group.accounts.length, 0)} accounts</span>
      </header>
      <div className="grid gap-4">
        {picker.groups.map(group => <section key={group.role} aria-label={group.role}>
          <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold">{group.role}<span className="rounded bg-muted-surface px-1.5 text-xs font-normal text-muted">{group.accounts.length}</span></h3>
          <div className="grid grid-cols-[repeat(auto-fill,minmax(min(100%,220px),1fr))] gap-2">
            {group.accounts.map(account => <button key={account.username} type="button" disabled={busy}
              aria-label={`Sign in as ${account.username}, ${group.role}, ${account.unit}`}
              onClick={() => { setUsername(account.username); setPassword(''); void authenticate(account.username, picker.password) }}
              className="group flex min-h-20 min-w-0 items-start gap-2.5 rounded-lg border border-line bg-surface p-3 text-left transition-colors enabled:hover:border-primary enabled:hover:bg-hover focus-visible:outline-primary disabled:opacity-65 motion-reduce:transition-none">
              <span className="flex size-8 shrink-0 items-center justify-center rounded-md bg-primary-soft text-primary"><UserRound size={16} /></span>
              <span className="min-w-0 flex-1">
                <span className="block break-words text-sm font-semibold">{account.username}</span>
                <span className="block break-words text-xs text-muted">{account.displayName}</span>
                <span className="mt-1 block break-words text-xs text-muted">{group.role} · {account.unit}</span>
              </span>
              <span className="shrink-0 text-muted group-hover:text-primary">{busy && selected === account.username ? <span className="text-xs">…</span> : <LogIn size={15} />}</span>
            </button>)}
          </div>
        </section>)}
      </div>
    </section>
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
