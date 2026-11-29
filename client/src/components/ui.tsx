import { LoaderCircle } from 'lucide-react'
import { useId } from 'react'
import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes } from 'react'
import { Link } from 'react-router-dom'
import type { LinkProps } from 'react-router-dom'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'success' | 'warning'
type ButtonSize = 'default' | 'compact' | 'icon'
type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'
type ButtonStyle = { variant?: ButtonVariant; size?: ButtonSize }

export function Button({ variant = 'secondary', size = 'default', className = '', type = 'button', ...props }: ButtonHTMLAttributes<HTMLButtonElement> & ButtonStyle) {
  return <button type={type} className={'ui-button ' + className} data-variant={variant} data-size={size} {...props} />
}

export function ButtonLink({ variant = 'secondary', size = 'default', className = '', ...props }: LinkProps & ButtonStyle) {
  return <Link className={'ui-button ' + className} data-variant={variant} data-size={size} {...props} />
}

export function IconButton({ label, children, className = '', variant = 'ghost', ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; children: ReactNode; variant?: ButtonVariant }) {
  return <Button variant={variant} size="icon" className={className} title={label} aria-label={label} {...props}>{children}</Button>
}

export function Input({ label, id, error, className = '', ...props }: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string }) {
  const generatedId = useId()
  const fieldId = id || generatedId
  return <div className="grid min-w-0 gap-1.5">
    <label htmlFor={fieldId} className="text-[13px] font-medium">{label}</label>
    <input id={fieldId} className={'ui-field ' + className} aria-invalid={!!error} aria-describedby={error ? fieldId + '-error' : undefined} {...props} />
    {error && <span id={fieldId + '-error'} className="text-xs text-danger">{error}</span>}
  </div>
}

export function Select({ label, id, className = '', children, ...props }: SelectHTMLAttributes<HTMLSelectElement> & { label: string }) {
  const generatedId = useId()
  const fieldId = id || generatedId
  return <div className="grid min-w-0 gap-1.5">
    <label htmlFor={fieldId} className="text-[13px] font-medium">{label}</label>
    <select id={fieldId} className={'ui-field ' + className} {...props}>{children}</select>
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
  return <span className={'ui-status w-fit ' + tones[tone]}>{children}</span>
}

export function PageHeader({ title, actions }: { title: string; actions?: ReactNode }) {
  return <header className="ui-page-header">
    <h1 className="min-w-0">{title}</h1>
    {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
  </header>
}

export function Panel({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <section className={'ui-panel ' + className}>{children}</section>
}

export function PanelHeader({ title, icon, actions }: { title: string; icon?: ReactNode; actions?: ReactNode }) {
  return <header className="ui-panel-header">
    <div className="flex min-w-0 items-center gap-2.5">{icon && <span className="grid size-8 shrink-0 place-items-center rounded-md bg-primary-soft text-primary">{icon}</span>}<h2>{title}</h2></div>
    {actions && <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div>}
  </header>
}

export function PanelBody({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <div className={'ui-panel-body ' + className}>{children}</div>
}

export function PanelFooter({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <footer className={'ui-panel-footer ' + className}>{children}</footer>
}

export function SettingSwitch({ label, checked, onChange, disabled = false }: { label: string; checked: boolean; onChange: (value: boolean) => void; disabled?: boolean }) {
  return <label className="ui-setting-row">
    <span className="font-medium">{label}</span>
    <input type="checkbox" role="switch" className="sr-only" checked={checked} onChange={e => onChange(e.target.checked)} disabled={disabled} />
    <span className="ui-switch-track" aria-hidden="true" />
  </label>
}

export function State({ title, description, loading = false, action }: { title: string; description?: string; loading?: boolean; action?: ReactNode }) {
  return <div className="flex min-h-36 flex-col items-center justify-center gap-2 px-4 py-8 text-center" role={loading ? 'status' : undefined}>
    {loading && <LoaderCircle size={20} className="animate-spin text-primary" aria-hidden="true" />}
    <p className="font-medium">{title}</p>
    {description && <p className="max-w-md text-sm text-muted">{description}</p>}
    {action && <div className="mt-1">{action}</div>}
  </div>
}
