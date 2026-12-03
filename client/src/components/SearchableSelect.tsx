import { Select, Spin } from 'antd'
import { useId, useState } from 'react'
import { Button } from './buttons'

type Option = { id: string; label: string }
export function SearchableSelect({ label, value, options, search, onSearch, onChange, page, totalPages, onPage, loading, error, selectedLabel, hideLabel=false, placeholder, allowClear=false }: {
  label: string; value: string; options: Option[]; search: string; onSearch: (value: string) => void; onChange: (id: string) => void
  page: number; totalPages: number; onPage: (page: number) => void; loading?: boolean; error?: boolean; selectedLabel?: string; hideLabel?:boolean; placeholder?:string; allowClear?:boolean
}) {
  const id=useId(),[chosen,setChosen]=useState<Option|null>(null)
  const selected=options.find(o=>o.id===value)||(chosen?.id===value?chosen:null)
  const displayed=options.map(o=>({value:o.id,label:o.label}))
  return <div className="grid min-w-0 gap-1.5"><label htmlFor={id} className={hideLabel?'sr-only':'text-[length:var(--font-label)] font-medium'}>{label}</label>
    <Select autoComplete="off" id={id} aria-label={label} value={value||undefined} allowClear={allowClear} placeholder={placeholder??('Select '+label.toLowerCase())} style={{width:'100%'}} options={displayed} labelRender={()=>selected?.label||selectedLabel||'Selected '+label.toLowerCase()} loading={loading} showSearch={{searchValue:search,onSearch,filterOption:false}} onChange={id=>{setChosen(options.find(o=>o.id===id)||null);onChange(id??'');onSearch('')}} onOpenChange={open=>{if(!open)onSearch('')}} notFoundContent={loading?<Spin size="small"/>:error?'Unable to load choices':'No choices found'} popupRender={menu=><>{menu}<div className="flex items-center justify-between gap-2 border-t border-line p-2" onMouseDown={e=>e.preventDefault()}><Button size="compact" disabled={page===0||loading} onClick={()=>onPage(page-1)}>Previous</Button><span className="text-xs text-muted">{page+1} / {Math.max(1,totalPages)}</span><Button size="compact" disabled={loading||page+1>=totalPages} onClick={()=>onPage(page+1)}>Next</Button></div></>}/>
  </div>
}
