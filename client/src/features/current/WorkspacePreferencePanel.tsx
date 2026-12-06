import { EmptyState } from '../../components/EmptyState'
import { getApiProblem } from '../../api/client'
import { useState } from 'react'
import { Button, Input, Panel, PanelBody, PanelHeader } from '../../components/ui'
import { Dialog } from '../../components/Dialog'
import { Pagination } from '../../components/Pagination'
import { toast } from '../../components/toastStore'
import { Badge, ErrorLine, Loading, put, useData, useRefresh } from './shared'
import { useWorkspace } from './WorkspaceContext'
import type { DefaultWorkflowPreference, Paged, Workspace } from './contracts'

export function WorkspacePreferencePanel() {
  const {preference,retainSelection}=useWorkspace()
  const refresh=useRefresh()
  const [open,setOpen]=useState(false),[search,setSearch]=useState(''),[page,setPage]=useState(0)
  const [busy,setBusy]=useState(false),[error,setError]=useState<unknown>(null)
  const [uncertain,setUncertain]=useState(false)
  const options=useData<Paged<Workspace>>('/me/workspaces',{search:search.trim()||undefined,page,size:20},open)
  async function save(id:string|null) {
    if(busy||uncertain)return
    setBusy(true);setError(null)
    try {
      retainSelection()
      await put<DefaultWorkflowPreference>('/me/workspaces/default',{defaultWorkflowId:id})
      await refresh()
      setOpen(false);toast.success('Default workflow saved')
    } catch(e){setError(e);const status=getApiProblem(e).status;if(!status||status>=500||status===408)setUncertain(true)} finally{setBusy(false)}
  }
  return <Panel><PanelHeader title="Workspace preferences"/><PanelBody className="grid gap-3">
    {preference.isPending||preference.error?<Loading error={preference.error} retry={()=>void preference.refetch()}/>:<>
      <div className="grid gap-1"><span className="text-xs text-muted">Default workflow</span><strong>{preference.data?.defaultWorkflowName||'No default workflow'}</strong></div>
      <p className="text-xs text-muted">Automatically selected at sign-in. Switching workflows does not change this preference.</p>
      <div className="flex flex-wrap gap-2"><Button variant="primary" disabled={busy||uncertain} onClick={()=>{setSearch('');setPage(0);setError(null);setOpen(true)}}>Choose default</Button>{preference.data?.defaultWorkflowId&&<Button loading={busy} disabled={busy||uncertain} onClick={()=>void save(null)}>Clear default</Button>}</div>
      {uncertain&&<div role="alert">The result is uncertain. Refresh and review the default workflow. <Button onClick={async()=>{const result=await preference.refetch();if(!result.error){setUncertain(false);setOpen(false)}}}>Refresh</Button></div>}
      {!open&&<ErrorLine error={error}/>}
    </>}
    {open&&<Dialog open title="Choose default workflow" width={640} closable={!busy} onClose={()=>{if(!busy)setOpen(false)}}>
      <div className="grid gap-3">
        <Input label="Search workflows" hideLabel placeholder="Search workflows" maxLength={250} value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
        {options.isPending||options.error?<Loading error={options.error} retry={()=>void options.refetch()}/>:options.data?.items.length?<div className="grid max-h-80 overflow-auto">{options.data.items.map(w=><button type="button" key={w.id} disabled={busy||uncertain||w.availability==='WORKFLOW_TERMINATED'} className="flex items-center justify-between gap-3 border-b border-line px-2 py-3 text-left hover:bg-hover disabled:opacity-50" onClick={()=>void save(w.id)}><span>{w.name}{w.id===preference.data?.defaultWorkflowId&&<span className="ml-2 text-xs text-muted">Default</span>}</span><Badge value={w.availability}/></button>)}</div>:<EmptyState size="compact" title="No workflows found"/>}
        {options.data&&<Pagination page={options.data.page} pageSize={options.data.size} totalPages={options.data.totalPages} totalItems={options.data.totalItems} onChange={setPage}/>}
        <ErrorLine error={error}/>{uncertain&&<div role="alert">The result is uncertain. Refresh and review the default workflow. <Button onClick={async()=>{const result=await preference.refetch();if(!result.error){setUncertain(false);setOpen(false)}}}>Refresh</Button></div>}
      </div>
    </Dialog>}
  </PanelBody></Panel>
}
