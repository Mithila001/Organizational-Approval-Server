export type ToastTone = 'success' | 'error' | 'warning' | 'info'
export interface ToastMessage { id: number; tone: ToastTone; title: string; detail?: string; duration: number }

let nextId = 0
let messages: ToastMessage[] = []
const listeners = new Set<() => void>()
function publish(next: ToastMessage[]) {
  messages = next
  listeners.forEach(listener => listener())
}
export function subscribeToasts(listener: () => void) {
  listeners.add(listener)
  return () => { listeners.delete(listener) }
}
export function getToasts() { return messages }
export function removeToast(id: number) { if(messages.some(message=>message.id===id))publish(messages.filter(message=>message.id!==id)) }
export function clearToasts() { publish([]) }
function show(tone: ToastTone, title: string, detail?: string) {
  const message: ToastMessage = { id: ++nextId, tone, title, detail, duration: tone === 'error' || tone === 'warning' ? 6500 : 3800 }
  // Keep bursts bounded; the most recent feedback remains visible.
  publish([...messages.slice(-7), message])
}
export const toast = {
  success: (title: string, detail?: string) => show('success', title, detail),
  error: (title: string, detail?: string) => show('error', title, detail),
  warning: (title: string, detail?: string) => show('warning', title, detail),
  info: (title: string, detail?: string) => show('info', title, detail),
}
