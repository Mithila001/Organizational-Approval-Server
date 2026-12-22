import { Modal } from 'antd'
import type { ReactNode } from 'react'

export function Dialog({ open, onClose, title, children, footer, wide = false, width, closable = true }: {
  open: boolean
  onClose: () => void
  title: string
  children: ReactNode
  footer?: ReactNode
  wide?: boolean
  width?: number
  closable?: boolean
}) {
  return <Modal closable={closable} keyboard={closable} open={open} onCancel={onClose} title={title} footer={footer ?? null} width={width ?? (wide ? 1024 : 512)} centered mask={{ closable: false }} destroyOnHidden>
    {children}
  </Modal>
}
