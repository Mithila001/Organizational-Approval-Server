import { Pagination as AntPagination } from 'antd'

export function Pagination({page,pageSize,totalPages,totalItems,onChange,disabled=false}: {
  page:number;pageSize?:number;totalPages:number;totalItems:number
  onChange:(page:number)=>void;disabled?:boolean
}) {
  // Active lists provide the real page size. Legacy callers can navigate by server page count.
  return <div className="ui-pagination flex min-h-11 flex-wrap items-center justify-between gap-2 border-t border-line px-4 py-1 text-xs text-muted">
    <span role="status">{disabled?'Updating results…':totalItems+' records'}</span>
    <AntPagination size="small" current={Math.max(1,Math.min(page+1,totalPages))} total={pageSize===undefined?totalPages:totalItems}
      pageSize={pageSize??1} showSizeChanger={false} disabled={disabled||!totalPages} onChange={next=>onChange(next-1)}/>
  </div>
}
