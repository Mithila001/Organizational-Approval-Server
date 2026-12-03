import type { ReactNode } from 'react'
import { Inbox } from 'lucide-react'

export function EmptyState({ title, description, icon = <Inbox size={22}/>, action, extra, size = 'panel' }: {
  title: string
  description?: ReactNode
  icon?: ReactNode
  action?: ReactNode
  extra?: ReactNode
  size?: 'page' | 'panel' | 'compact'
}) {
  return <div className={'ui-empty-state ui-empty-state--' + size}>
    {icon && <span className="ui-empty-state-icon" aria-hidden="true">{icon}</span>}
    <div className="ui-empty-state-copy">
      <p className="ui-empty-state-title">{title}</p>
      {description && <div className="ui-empty-state-description">{description}</div>}
    </div>
    {action && <div className="ui-empty-state-actions">{action}</div>}
    {extra && <div className="ui-empty-state-extra">{extra}</div>}
  </div>
}
