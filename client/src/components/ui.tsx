import { Breadcrumb, Spin, Switch, Tag } from 'antd'
import { ChevronRight } from 'lucide-react'
import { Link } from 'react-router-dom'
import type { ReactNode } from 'react'
export { Button, ButtonLink, IconButton } from './buttons'
export { ChoiceField, Input, Select, Textarea } from './fields'

type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger'

export function StatusBadge({children,tone='neutral'}:{children:ReactNode;tone?:Tone}) {
  return <Tag className="ui-status-badge" data-tone={tone}>{children}</Tag>
}

export function PageHeader({ title, actions, breadcrumbs, titleEditor }: { title: ReactNode; actions?: ReactNode; titleEditor?: ReactNode; breadcrumbs?: {label: ReactNode; to?: string; state?: unknown}[] }) {
  return <header className="ui-page-heading">
    {!!breadcrumbs?.length && <Breadcrumb aria-label="Breadcrumb" className="ui-breadcrumb" separator={<ChevronRight size={12} aria-hidden="true"/>} items={breadcrumbs.map(item=>({title:item.to?<Link to={item.to} state={item.state}>{item.label}</Link>:item.label}))}/>}
    <div className="ui-page-header">
    <h1 className={titleEditor?'sr-only':'min-w-0'}>{title}</h1>
    {titleEditor && <div className="ui-page-title-editor">{titleEditor}</div>}
    {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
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
  return <div className="ui-setting-row"><span className="font-medium">{label}</span><Switch aria-label={label} checked={checked} onChange={onChange} disabled={disabled}/></div>
}

export function State({ title, description, loading = false, action }: { title: string; description?: string; loading?: boolean; action?: ReactNode }) {
  return <div className="flex min-h-36 flex-col items-center justify-center gap-2 px-4 py-8 text-center" role={loading ? 'status' : undefined}>
    {loading && <Spin size="small"/>}
    <p className="font-medium">{title}</p>
    {description && <p className="max-w-md text-sm text-muted">{description}</p>}
    {action && <div className="mt-1">{action}</div>}
  </div>
}
