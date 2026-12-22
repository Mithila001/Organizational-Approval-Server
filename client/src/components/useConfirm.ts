import { App } from 'antd'

export function useConfirm() {
  const { modal } = App.useApp()
  return (title: string) => new Promise<boolean>(resolve => {
    modal.confirm({ title, onOk: () => resolve(true), onCancel: () => resolve(false) })
  })
}
