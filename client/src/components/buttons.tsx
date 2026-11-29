import { LoaderCircle } from 'lucide-react'
import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { LinkProps } from 'react-router-dom'

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'success' | 'warning'
type ButtonSize = 'default' | 'compact' | 'icon'
type ButtonStyle = { variant?: ButtonVariant; size?: ButtonSize }

export function Button({ variant = 'secondary', size = 'default', className = '', type = 'button', loading = false, disabled, children, ...props }: ButtonHTMLAttributes<HTMLButtonElement> & ButtonStyle & { loading?: boolean }) {
  return <button {...props} type={type} className={'ui-button ' + className} data-variant={variant} data-size={size} disabled={disabled || loading} aria-busy={loading || undefined}>
    {loading && <LoaderCircle className="animate-spin" aria-hidden="true" />}{size === 'icon' && loading ? null : children}
  </button>
}

export function ButtonLink({ variant = 'secondary', size = 'default', className = '', ...props }: LinkProps & ButtonStyle) {
  return <Link className={'ui-button ' + className} data-variant={variant} data-size={size} {...props} />
}

export function IconButton({ label, children, className = '', variant = 'ghost', ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; children: ReactNode; variant?: ButtonVariant; loading?: boolean }) {
  return <Button variant={variant} size="icon" className={className} title={label} aria-label={label} {...props}>{children}</Button>
}
