import { Button as AntButton } from 'antd'
import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { LinkProps } from 'react-router-dom'

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'success' | 'warning'
type ButtonSize = 'default' | 'compact' | 'icon'
type ButtonStyle = { variant?: ButtonVariant; size?: ButtonSize }

export function Button({ variant = 'secondary', size = 'default', className = '', type = 'button', loading = false, disabled, children, ...props }: Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'color'> & ButtonStyle & { loading?: boolean }) {
  return <AntButton {...props} htmlType={type} type={variant==='primary'?'primary':variant==='ghost'?'text':'default'} danger={variant==='danger'} size={size==='compact'?'small':'middle'} className={'ui-button ' + className} data-variant={variant} data-size={size} disabled={disabled} loading={loading} aria-busy={loading || undefined}>{children}</AntButton>
}

export function ButtonLink({ variant = 'secondary', size = 'default', className = '', ...props }: LinkProps & ButtonStyle) {
  return <Link className={'ui-button ' + className} data-variant={variant} data-size={size} {...props} />
}

export function IconButton({ label, children, className = '', variant = 'ghost', ...props }: Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'color'> & { label: string; children: ReactNode; variant?: ButtonVariant; loading?: boolean }) {
  return <Button variant={variant} size="icon" className={className} title={label} aria-label={label} {...props}>{children}</Button>
}
