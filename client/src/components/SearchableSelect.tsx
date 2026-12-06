import { Select, Spin } from 'antd'
import { useEffect, useId, useRef, useState } from 'react'

type Option = { id: string; label: string }
export function SearchableSelect({ label, value, options, search, onSearch, onChange, page, totalPages, onPage, onRetry, loading, error, selectedLabel, hideLabel=false, placeholder, allowClear=false }: {
  label: string; value: string; options: Option[]; search: string; onSearch: (value: string) => void; onChange: (id: string) => void
  page: number; totalPages: number; onPage: (page: number) => void; onRetry: () => void; loading?: boolean; error?: boolean; selectedLabel?: string; hideLabel?:boolean; placeholder?:string; allowClear?:boolean
}) {
  const id=useId(),[chosen,setChosen]=useState<Option|null>(null)
  const [open,setOpen]=useState(false)
  const loadingMore=useRef(false)
  const [pages,setPages]=useState<{search:string;items:Option[];totalPages:number}>({search,items:[],totalPages:0})
  useEffect(()=>{
    if(loading||error)return
    setPages(previous=>{
      const items=page===0||previous.search!==search?options:[...previous.items,...options.filter(option=>!previous.items.some(item=>item.id===option.id))]
      return previous.search===search&&totalPages===previous.totalPages&&items.length===previous.items.length&&items.every((item,index)=>item.id===previous.items[index].id&&item.label===previous.items[index].label)?previous:{search,items,totalPages}
    })
  },[search,page,options,loading,error,totalPages])
  const available=pages.search===search?pages.items:[]
  const selected=available.find(o=>o.id===value)||(chosen?.id===value?chosen:null)
  const more='__oas_load_more__'
  const displayed=[...available.map(o=>({value:o.id,label:o.label})),...((error&&page>0)||page+1<(pages.search===search?pages.totalPages:totalPages)?[{value:more,label:loading?'Loading more…':error?'Retry loading more':'Load more results'}]:[])]
  return <div className="grid min-w-0 gap-1.5"><label htmlFor={id} className={hideLabel?'sr-only':'text-[length:var(--font-label)] font-medium'}>{label}</label>
    <Select autoComplete="off" id={id} aria-label={label} open={open} value={value||undefined} allowClear={allowClear} placeholder={placeholder??('Select '+label.toLowerCase())} style={{width:'100%'}} options={displayed} labelRender={()=>selected?.label||selectedLabel||'Selected '+label.toLowerCase()} loading={loading} showSearch={{searchValue:search,onSearch,filterOption:false}} onChange={id=>{if(id===more){loadingMore.current=true;if(!loading){if(error)onRetry();else onPage(page+1)}return}setChosen(available.find(o=>o.id===id)||null);onChange(id??'');onSearch('')}} onOpenChange={next=>{if(!next&&loadingMore.current){loadingMore.current=false;return}setOpen(next);if(!next)onSearch('')}} notFoundContent={loading?<Spin size="small"/>:error?<button type="button" onClick={onRetry}>Unable to load choices. Retry</button>:'No choices found'} />
  </div>
}
