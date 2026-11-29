import type { ReactNode } from 'react'
import { Button, State } from './ui'
import { errorMessage } from '../api/client'

export function QueryState({ pending, error, retry, children }: { pending: boolean; error: unknown; retry?: () => void; children: ReactNode }) {
  if (pending) return <State title="Loading" loading />
  if (error) return <State title="Unable to load" description={errorMessage(error)} action={retry && <Button onClick={retry}>Retry</Button>} />
  return <>{children}</>
}

export function ErrorMessage({ error }: { error: unknown }) {
  return error ? <p role="alert" className="rounded border border-danger/30 bg-danger-soft px-3 py-2 text-sm text-danger">{errorMessage(error)}</p> : null
}
