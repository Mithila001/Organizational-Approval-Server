import { useEffect, useState, useSyncExternalStore } from 'react'
import { CircleAlert, CircleCheck, Info, TriangleAlert, X } from 'lucide-react'
import { IconButton } from './buttons'
import { getToasts, removeToast, subscribeToasts } from './toastStore'
import type { ToastMessage } from './toastStore'

const icons = { success: CircleCheck, error: CircleAlert, warning: TriangleAlert, info: Info }

function ToastItem({ message }: { message: ToastMessage }) {
  const [closing, setClosing] = useState(false)
  const [hovered, setHovered] = useState(false)
  const [focused, setFocused] = useState(false)
  const Icon = icons[message.tone]

  useEffect(() => {
    if (closing || hovered || focused) return
    const timer = window.setTimeout(() => setClosing(true), message.duration)
    return () => window.clearTimeout(timer)
  }, [closing, hovered, focused, message.duration])

  useEffect(() => {
    if (!closing) return
    const timer = window.setTimeout(() => removeToast(message.id), 230)
    return () => window.clearTimeout(timer)
  }, [closing, message.id])

  return <div className="ui-toast-slot" data-closing={closing}>
    <div className="ui-toast" data-tone={message.tone} onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)} onFocusCapture={() => setFocused(true)} onBlurCapture={e => { if (!e.currentTarget.contains(e.relatedTarget)) setFocused(false) }}>
      <Icon size={19} className="ui-toast-icon" aria-hidden="true" />
      <div className="min-w-0 flex-1" role={message.tone === 'error' ? 'alert' : 'status'}>
        <p className="ui-toast-title">{message.title}</p>
        {message.detail && <p className="ui-toast-detail">{message.detail}</p>}
      </div>
      <IconButton label="Dismiss notification" onClick={() => setClosing(true)} disabled={closing}><X size={16} /></IconButton>
    </div>
  </div>
}

export function ToastViewport() {
  const messages = useSyncExternalStore(subscribeToasts, getToasts, getToasts)
  return <aside className="ui-toast-viewport" aria-label="Action notifications">
    {messages.map(message => <ToastItem key={message.id} message={message} />)}
  </aside>
}
