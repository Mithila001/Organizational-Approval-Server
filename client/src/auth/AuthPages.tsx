import { useRef, useState } from 'react'
import loginLight from '../assets/02-stacked-white-transparent.svg'
import loginDark from '../assets/02-stacked-deep-blue-transparent.svg'
import type { FormEvent } from 'react'
import { LogIn, UserRound } from 'lucide-react'
import { Navigate, useNavigate } from 'react-router-dom'
import { Dialog } from '../components/Dialog'
import { Button, Input, Panel } from '../components/ui'
import { errorMessage } from '../api/client'
import { useAuth } from './AuthContext'
import { changePassword } from './session'

type QuickLogin = {
  organization: string
  password: string
  groups: { role: string; accounts: { username: string; displayName: string; unit: string; password?: string }[] }[]
  manual?: Omit<QuickLogin, 'organization' | 'manual'>
}

const quickLogin = import.meta.env.DEV ? import.meta.env.VITE_DEV_LOGIN as QuickLogin | null : null

export function LoginPage() {
  const { profile, signIn } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [selected, setSelected] = useState('')
  const [accountSet, setAccountSet] = useState<'seeded' | 'manual'>(() => {
    try { return sessionStorage.getItem('oas-dev-account-set') === 'manual' ? 'manual' : 'seeded' } catch { return 'seeded' }
  })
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

  const form = <Panel className="login-panel w-full max-w-sm p-5">
    <h1 className="mb-5 flex justify-center"><span className="sr-only">Organizational Approval System</span><img src={loginLight} alt="" className="brand-light h-32 max-w-full" /><img src={loginDark} alt="" className="brand-dark h-32 max-w-full" /></h1>
    <form onSubmit={submit} className="grid gap-4">
      <Input label="Username" autoComplete="username" value={username} onChange={e => setUsername(e.target.value)} required />
      <Input label="Password" type="password" autoComplete="current-password" value={password} onChange={e => setPassword(e.target.value)} required />
      {error && <p role="alert" className="text-sm text-danger">{error}</p>}
      <Button type="submit" variant="primary" disabled={busy}>{busy ? 'Signing inÃ¢â‚¬Â¦' : 'Sign in'}</Button>
    </form>
  </Panel>

  if (!quickLogin) return <main className="login-page grid min-h-screen place-items-center p-4">{form}</main>
  const picker = accountSet === 'manual' && quickLogin.manual ? quickLogin.manual : quickLogin
  return <main className="login-page min-h-screen lg:grid lg:grid-cols-[300px_minmax(0,1fr)]">
    <aside className="login-sidebar border-b border-line bg-sidebar p-4 lg:sticky lg:top-0 lg:h-screen lg:border-b-0 lg:border-r">
      {form}
      <fieldset className="mt-4 grid grid-cols-2 gap-2 text-sm" aria-label="Development account set" disabled={busy}>
        {([['seeded', 'Seeded'], ['manual', 'M 1']] as const).map(([value, label]) => <label key={value} className={`flex min-h-11 cursor-pointer items-center gap-2 rounded-md border-2 bg-surface px-3 text-ink ${accountSet === value ? 'border-primary font-semibold' : 'border-line'}`}>
          <input className="size-4 accent-primary" type="radio" name="account-set" value={value} checked={accountSet === value} disabled={value === 'manual' && !quickLogin.manual} onChange={() => {
            setAccountSet(value)
            setError('')
            try { sessionStorage.setItem('oas-dev-account-set', value) } catch { /* Storage is optional. */ }
          }} /> {label}
        </label>)}
      </fieldset>
    </aside>
    <section className="min-w-0 px-4 py-5 md:px-6" aria-label="Development accounts">
      <div className="columns-[220px] gap-4">
        {picker.groups.map(group => <section key={group.role} aria-label={group.role} className="mb-4 break-inside-avoid">
          <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold">{group.role}<span className="rounded bg-muted-surface px-1.5 text-xs font-normal text-muted">{group.accounts.length}</span></h3>
          <div className="grid gap-2">
            {group.accounts.map(account => <button key={account.username} type="button" disabled={busy}
              aria-label={`Sign in as ${account.username}, ${group.role}, ${account.unit}`}
              onClick={() => { setUsername(account.username); setPassword(''); void authenticate(account.username, account.password ?? picker.password) }}
              className="group flex min-h-20 min-w-0 items-start gap-2.5 rounded-lg border border-line bg-surface p-3 text-left transition-colors enabled:hover:border-primary enabled:hover:bg-hover focus-visible:outline-primary disabled:opacity-65 motion-reduce:transition-none">
              <span className="flex size-8 shrink-0 items-center justify-center rounded-md bg-primary-soft text-primary"><UserRound size={16} /></span>
              <span className="min-w-0 flex-1">
                <span className="block break-words text-sm font-semibold">{account.displayName}</span>
                <span className="mt-1 block break-words text-xs text-muted">{group.role} Ã‚Â· {account.unit}</span>
              </span>
              <span className="shrink-0 text-muted group-hover:text-primary">{busy && selected === account.username ? <span className="text-xs">Ã¢â‚¬Â¦</span> : <LogIn size={15} />}</span>
            </button>)}
          </div>
        </section>)}
      </div>
    </section>
  </main>
}

export function PasswordPage() {
  const { profile } = useAuth()
  if (!profile) return <Navigate to="/login" replace />
  if (!profile.mustChangePassword) return <Navigate to="/account" replace />
  return <PasswordChange />
}

export function PasswordChange({ onClose }: { onClose?: () => void }) {
  const navigate = useNavigate()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const inFlight = useRef(false)
  async function submit(event: FormEvent) {
    event.preventDefault()
    if (inFlight.current) return
    if (next !== confirm) { setError('Passwords do not match.'); return }
    inFlight.current = true
    setBusy(true); setError('')
    try {
      await changePassword(current, next)
      navigate('/login', { replace: true })
    } catch (e) { setError(errorMessage(e)) }
    finally { inFlight.current = false; setBusy(false) }
  }
  const close = () => { if (!inFlight.current) onClose?.() }
  const form = <form onSubmit={submit} className="grid gap-3">
    <Input label="Current password" type="password" autoComplete="current-password" value={current} onChange={e => setCurrent(e.target.value)} required disabled={busy} />
    <Input label="New password" type="password" autoComplete="new-password" minLength={12} maxLength={128} value={next} onChange={e => setNext(e.target.value)} required disabled={busy} />
    <Input label="Confirm password" type="password" autoComplete="new-password" minLength={12} maxLength={128} value={confirm} onChange={e => setConfirm(e.target.value)} required disabled={busy} />
    <p className="text-xs text-muted">You will need to sign in again after changing your password.</p>
    {error && <p role="alert" className="text-sm text-danger">{error}</p>}
    <div className="flex justify-end gap-2">
      {onClose ? <Button disabled={busy} onClick={close}>Cancel</Button> : <Button disabled={busy} onClick={() => navigate('/logout')}>Sign out</Button>}
      <Button type="submit" variant="primary" loading={busy} disabled={busy}>Change password</Button>
    </div>
  </form>
  if (onClose) return <Dialog open title="Change password" closable={!busy} onClose={close}>{form}</Dialog>
  return <main className="grid min-h-screen place-items-center p-4">
    <Panel className="w-full max-w-sm p-6">
      <h1 className="mb-4 text-lg font-semibold">Change password</h1>
      {form}
    </Panel>
  </main>
}
