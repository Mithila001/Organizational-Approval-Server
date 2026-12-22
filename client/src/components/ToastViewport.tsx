import { App } from 'antd'
import { useEffect, useRef, useSyncExternalStore } from 'react'
import { getToasts, removeToast, subscribeToasts } from './toastStore'

// Preserve the application-level toast API (including API-layer callers), but
// present every notification through the current Ant Design theme context.
export function ToastViewport() {
  const {notification}=App.useApp()
  const messages=useSyncExternalStore(subscribeToasts,getToasts,getToasts)
  const presented=useRef(new Set<number>())
  useEffect(()=>{
    const current=new Set(messages.map(message=>message.id))
    for(const id of presented.current){
      if(!current.has(id)){presented.current.delete(id);notification.destroy(String(id))}
    }
    for(const message of messages){
      if(presented.current.has(message.id))continue
      presented.current.add(message.id)
      notification[message.tone]({
        key:String(message.id),title:message.title,description:message.detail,
        duration:message.duration/1000,placement:'topRight',onClose:()=>removeToast(message.id),
      })
    }
  },[messages,notification])
  return null
}
