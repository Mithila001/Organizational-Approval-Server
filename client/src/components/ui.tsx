import { LoaderCircle } from 'lucide-react'
import { useId } from 'react'
import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes } from 'react'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'

const buttonVariants: Record<ButtonVariant, string> = {
  primary: 'border-primary bg-primary text-on-primary hover:opacity-90',
  secondary: 'border-line bg-surface text-ink hover:bg-hover',
  ghost: 'border-transparent bg-transparent text-ink hover:bg-hover',
  danger: 'border-transparent bg-danger-soft text-danger hover:opacity-80',
}

export function Button({ variant = 'secondary', className = '', type = 'button', ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: ButtonVariant }) {
  return <button type={type} className={'inline-flex min-h-9 items-center justify-center gap-2 rounded-md border px-3 text-sm font-medium whitespace-nowrap disabled:opacity-50 ' + buttonVariants[variant] + ' ' + className} {...props} />
}

export function IconButton({ label, children, ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; children: ReactNode }) {
  return <Button variant="ghost" className="h-8 min-h-8 w-8 shrink-0 p-0" title={label} aria-label={label} {...props}>{children}</Button>
}

const fieldClass = 'min-h-9 w-full min-w-0 rounded-md border border-line bg-surface px-3 text-sm text-ink placeholder:text-muted disabled:opacity-50'

export function Input({ label, id, error, className = '', ...props }: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }) {
  const generatedId = useId()
  const fieldId = id || generatedId
  return <div className="grid min-w-0 gap-1">
    <label htmlFor={fieldId} className="text-sm font-medium">{label}</label>
    <input id={fieldId} className={fieldClass + ' ' + className} aria-invalid={!!error} aria-describedby={error ? fieldId + '-error' : undefined} {...props} />
    {error && <span id={fieldId + '-error'} className="text-xs text-danger">{error}</span>}
  </div>
}

export function Select({ label, id, className = '', children, ...props }: SelectHTMLAttributes<HTMLSelectElement> & { label: string }) {
  const generatedId = useId()
  const fieldId = id || generatedId
  return <div className="grid min-w-0 gap-1">
    <label htmlFor={fieldId} className="text-sm font-medium">{label}</label>
    <select id={fieldId} className={fieldClass + ' ' + className} {...props}>{children}</select>
  </div>
}

const tones: Record<Tone, string> = {
  neutral: 'bg-muted-surface text-muted',
  info: 'bg-primary-soft text-primary',
  success: 'bg-success-soft text-success',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
}

export function StatusBadge({ children, tone = 'neutral' }: { children: ReactNode; tone?: Tone }) {
  return <span className={'inline-flex w-fit items-center whitespace-nowrap rounded px-2 py-0.5 text-xs font-medium ' + tones[tone]}>{children}</span>
}

export function PageHeader({ title, actions }: { title: string; actions?: ReactNode }) {
  return <header className="mb-4 flex flex-wrap items-center justify-between gap-3">
    <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
    {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
  </header>
}

export function Panel({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <section className={'min-w-0 rounded-md border border-line bg-surface ' + className}>{children}</section>
}

export function State({ title, description, loading = false, action }: { title: string; description?: string; loading?: boolean; action?: ReactNode }) {
  return <div className="flex min-h-36 flex-col items-center justify-center gap-2 px-4 py-8 text-center" role={loading ? 'status' : undefined}>
    {loading && <LoaderCircle size={20} className="animate-spin text-primary" aria-hidden="true" />}
    <p className="font-medium">{title}</p>
    {description && <p className="max-w-md text-sm text-muted">{description}</p>}
    {action && <div className="mt-1">{action}</div>}
  </div>
}
