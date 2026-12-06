import { EmptyState } from '../components/EmptyState'
import { Breadcrumb, Dropdown } from 'antd'
import { useEffect, useRef, useState } from 'react'
import { Bell, Check, ChevronRight, FileCheck2, Workflow, Power, Moon, PanelLeftClose, PanelLeftOpen, Sun, Type } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { isMockMode } from '../api/client'
import { visibleNavigation } from '../app/navigation'
import { Button, IconButton, Input }  from '../components/ui'
import { Dialog } from '../components/Dialog'
import { Badge, Loading, useData } from '../features/current/shared'
import { NotificationsPage } from '../features/current/RecordsPages'
import { useWorkspace } from '../features/current/WorkspaceContext'
import type { DeliveryDetail, Employee, LetterDetail, Paged, VersionDefinition, Workspace } from '../features/current/contracts'
import type { Profile } from '../api/types'
import type { ThemeControls } from '../styles/useTheme'

function initialCollapsed() {
  try { return localStorage.getItem('oas-sidebar-collapsed') === 'true' } catch { return false }
}

export function AppLayout({ theme, profile, onLogout }: { theme: ThemeControls; profile?: Profile; onLogout?: () => Promise<void> }) {
  const [collapsed, setCollapsed] = useState(initialCollapsed)
  const [signingOut, setSigningOut] = useState(false)
  const [notificationsOpen, setNotificationsOpen] = useState(false)
  const location = useLocation()
  const content = useRef<HTMLElement>(null)
  const system = profile?.principalKind === 'SUPER_USER' || profile?.roleKey === 'SUPER_USER'
  const recovery = profile?.setupState === 'RESETTING' || profile?.setupState === 'RESET_FAILED'
  const designer = /^\/workflows\/[^/]+\/versions\/[^/]+$/.test(location.pathname)
  const effectiveCollapsed = collapsed || designer
  const workspace = useWorkspace()
  const activeWorkflow = workspace.selected.error ? undefined : workspace.selected.data?.id
  const workspaceTo = (path: string) => activeWorkflow && ['/', '/work-queue', '/letters'].includes(path) ? path + '?workflowId=' + encodeURIComponent(activeWorkflow) : path
  const available = visibleNavigation(profile).flatMap(group => group.items)
  const direct = available.find(item => item.to === location.pathname)
  const employeeId=/^\/users\/([^/]+)$/.exec(location.pathname)?.[1]
  const letterId=/^\/letters\/([^/]+)$/.exec(location.pathname)?.[1]
  const receipt=/^\/letters\/([^/]+)\/deliveries\/([^/]+)$/.exec(location.pathname)
  const version=/^\/workflows\/([^/]+)\/versions\/([^/]+)$/.exec(location.pathname)
  const active=profile?.setupState==='ACTIVE'
  const mayReadEmployee=!!active&&(system||!!profile?.capabilities.includes('user.read'))
  const mayReadVersion=!!active&&!system&&!!profile?.capabilities.includes('workflow.read_config')
  // Identical actor-scoped query keys share the detail page's authorization and data.
  const employee=useData<Employee>('/users/'+(employeeId||''),undefined,!!employeeId&&employeeId!=='new'&&mayReadEmployee)
  const letter=useData<LetterDetail>('/letters/'+(letterId||''),undefined,!!letterId&&!!active&&!system)
  const delivery=useData<DeliveryDetail>('/letters/'+(receipt?.[1]||'')+'/deliveries/'+(receipt?.[2]||''),undefined,!!receipt&&!!active&&!system)
  const versionDetail=useData<VersionDefinition>('/workflows/'+(version?.[1]||'')+'/versions/'+(version?.[2]||''),undefined,!!version&&mayReadVersion)
  const recordWorkflow=active&&!system?(receipt&&!delivery.error?delivery.data?.delivery.workflowId:letterId&&!letter.error?letter.data?.workflowId:undefined):undefined
  const recordTo=(path:string)=>recordWorkflow&&['/','/work-queue','/letters'].includes(path)
    ?path+'?workflowId='+encodeURIComponent(recordWorkflow)
    :receipt||letterId?path:workspaceTo(path)
  const detail=employeeId==='new'?{label:'New employee',parent:'/users'}
    :employeeId?{label:(mayReadEmployee&&!employee.error&&employee.data?.displayName)||'Employee details',parent:'/users'}
    :receipt?{label:'Receipt',parent:'/letters'}
    :letterId?{label:(active&&!system&&!letter.error&&letter.data?.title)||'Letter details',parent:'/letters'}
    :designer?{label:'Workflow designer',parent:'/workflows'}:undefined
  const label=detail?.label||direct?.label||(location.pathname==='/account'?'Account':location.pathname==='/notifications'?'Notifications':location.pathname==='/'?(system?'System overview':'Dashboard'):'Page')
  const parent=detail&&available.find(item=>item.to===detail.parent)
  const root=system?(recovery?'/system/factory-reset':profile?.setupState==='INITIALIZING'?'/system/setup':'/system/overview'):'/'
  const rootLabel=system?(recovery?'Factory reset':profile?.setupState==='INITIALIZING'?'Organization setup':'System overview'):'Dashboard'
  const crumbs=location.pathname===root||location.pathname==='/'?[{title:<span aria-current="page">{label}</span>}]:[
    ...(recovery?[]:[{title:<Link to={recordTo(root)}>{rootLabel}</Link>}]),
    ...(parent?[{title:<Link to={recordTo(parent.to)}>{parent.label}</Link>}]:[]),
    ...(receipt&&active&&!system&&!delivery.error&&delivery.data?.content.title?[{title:delivery.data.content.title}]:[]),
    ...(version&&mayReadVersion&&!versionDetail.error&&versionDetail.data?.workflowName?[{title:versionDetail.data.workflowName}]:[]),
    {title:<span aria-current="page">{label}</span>},
  ]
  const name = profile?.displayName || 'Account'
  const initials = name.trim().split(/\s+/).slice(0,2).map(part => part[0]?.toUpperCase()).join('') || 'U'
  useEffect(() => { try { localStorage.setItem('oas-sidebar-collapsed', String(collapsed)) } catch { /* optional */ } }, [collapsed])
  useEffect(() => { content.current?.scrollTo({ top: 0, left: 0 }) }, [location.pathname])
  return <div className="app-shell bg-page text-ink" data-collapsed={effectiveCollapsed}>
    <a className="sr-only focus:not-sr-only focus:absolute focus:z-50 focus:bg-surface focus:p-2" href="#main-content">Skip to content</a>
    <header className="app-header flex items-center justify-between gap-3 border-b border-line px-3">
      <div className="flex min-w-0 items-center gap-2.5">
        <Link to={workspaceTo("/")} className="flex min-w-0 items-center gap-2 font-semibold"><span className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-on-primary"><FileCheck2 size={18} /></span><span className="truncate">Organizational Approval</span></Link>
      </div>
      <div className="flex shrink-0 items-center gap-1">
        {!system && !recovery && profile?.setupState==='ACTIVE' && <WorkspaceSelector/>}
        {isMockMode && <span className="mr-1 rounded bg-warning-soft px-2 py-1 text-[11px] font-semibold text-warning">Mock mode</span>}
        <Dropdown trigger={['click']} menu={{selectable:true,selectedKeys:[theme.textSize],items:[{key:'compact',label:'Compact'},{key:'balanced',label:'Balanced'},{key:'larger',label:'Larger'}],onClick:({key})=>{if(key==='compact'||key==='balanced'||key==='larger')theme.setTextSize(key)}}}><IconButton label="Text size" aria-haspopup="menu"><Type size={18}/></IconButton></Dropdown>
        <IconButton label={theme.theme === 'light' ? 'Use dark theme' : 'Use light theme'} onClick={theme.toggleTheme}>{theme.theme === 'light' ? <Moon size={18} /> : <Sun size={18} />}</IconButton>
        {!system && active && <IconButton label="Notifications" aria-haspopup="dialog" onClick={()=>setNotificationsOpen(true)}><Bell size={18} /></IconButton>}
        <div className="mx-1.5 h-7 border-l border-line" />
        <Link to={recovery?"/system/factory-reset":"/account"} aria-label="Account" title="Account" className="flex min-h-9 items-center gap-2 rounded-md px-1.5 hover:bg-hover">
          <span className="grid size-8 shrink-0 place-items-center rounded-full bg-primary-soft text-xs font-bold text-primary">{initials}</span>
          <span className="hidden min-w-0 lg:grid"><span className="max-w-40 truncate text-[length:var(--font-label)] leading-5 font-semibold">{name}</span><span className="max-w-40 truncate text-[length:var(--font-secondary)] leading-4 text-muted">{system ? 'Super User' : profile?.roleName || 'Account'}</span></span>
          <ChevronRight size={14} className="hidden shrink-0 text-muted lg:block" />
        </Link>
      </div>
    </header>
    {notificationsOpen&&<Dialog open title="Notifications" wide onClose={()=>setNotificationsOpen(false)}><div className="notifications-dialog-body"><NotificationsPage onOpenLetter={()=>setNotificationsOpen(false)}/></div></Dialog>}
    <aside id="application-sidebar" className="app-sidebar flex flex-col border-r border-line bg-sidebar px-2 py-3">
      <div className="mb-2 flex shrink-0 justify-end sidebar-toggle-row">
        <IconButton label={effectiveCollapsed ? 'Expand sidebar' : 'Collapse sidebar'} className="sidebar-toggle" aria-expanded={!effectiveCollapsed} aria-controls="application-sidebar" disabled={designer} onClick={() => setCollapsed(value => !value)}>
          {effectiveCollapsed ? <PanelLeftOpen size={18} /> : <PanelLeftClose size={18} />}
        </IconButton>
      </div>
      <nav aria-label="Main navigation" className="grid min-h-0 flex-1 content-start gap-5 overflow-y-auto overflow-x-hidden">
        {visibleNavigation(profile).map(group => <section key={group.label} className="nav-group grid gap-1">
          <h2 className="nav-group-title px-2 pb-1 text-[length:var(--font-secondary)] font-semibold tracking-wide text-muted">{group.label}</h2>
          {group.items.map(item => <NavLink key={item.to} to={workspaceTo(item.to)} end={item.end} title={item.label} aria-label={item.label} className={({ isActive }) => 'nav-item flex min-h-9 items-center gap-2.5 rounded-md px-2.5 text-[length:var(--font-label)] ' + (isActive ? 'bg-primary-soft font-semibold text-primary' : 'font-medium text-ink hover:bg-hover')}><item.icon size={18} strokeWidth={1.9} className="shrink-0" aria-hidden="true" /><span className="nav-label truncate">{item.label}</span></NavLink>)}
        </section>)}
      </nav>
      {onLogout && <div className="mt-2 shrink-0 border-t border-line pt-2">
        <Button variant="danger" className="ui-sign-out w-full" aria-label="Sign out" title="Sign out" loading={signingOut} disabled={signingOut} onClick={async () => { setSigningOut(true); try { await onLogout() } catch { window.alert('Local sign-out completed, but server sign-out could not be confirmed.') } finally { setSigningOut(false) } }}><Power size={18} aria-hidden="true" /><span className="nav-label">Sign out</span></Button>
      </div>}
    </aside>
    <main ref={content} id="main-content" tabIndex={-1} className="app-content"><div key={location.pathname} className="ui-page-enter"><Breadcrumb aria-label="Breadcrumb" className="mb-2" items={crumbs}/><Outlet /></div></main>
  </div>
}

function WorkspaceSelector() {
  const {id,selected,choose}=useWorkspace()
  const [open,setOpen]=useState(false),[search,setSearch]=useState(''),[page,setPage]=useState(0)
  const data=useData<Paged<Workspace>>('/me/workspaces',{search:search.trim()||undefined,page,size:20},open)
  const label=selected.error ? 'Workflow unavailable' : selected.data?.name || (id ? selected.isPending?'Resolving workflow…':'Workflow unavailable' : 'Select workflow')
  return <><Button title={label} onClick={()=>{setSearch('');setPage(0);setOpen(true)}}><Workflow size={16}/><span className="max-w-44 truncate">{label}</span></Button>
    {open&&<Dialog open title="Select workflow" width={640} onClose={()=>setOpen(false)}><div className="grid gap-3"><Input label="Search workflows" hideLabel placeholder="Search workflows" value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/>
      {data.isPending||data.error?<Loading error={data.error} retry={()=>void data.refetch()}/>:data.data?.items.length?<div className="grid max-h-96 overflow-auto">{data.data.items.map(w=><button type="button" key={w.id} className="flex items-center justify-between gap-3 border-b border-line px-2 py-3 text-left hover:bg-hover" onClick={()=>{choose(w);setOpen(false)}}><span>{w.name}{w.historyOnly&&<span className="ml-2 text-xs text-muted">History only</span>}</span><span className="flex items-center gap-2"><Badge value={w.availability}/>{id===w.id&&<Check size={16} className="shrink-0 text-primary" aria-label="Selected"/>}</span></button>)}</div>:<EmptyState size="compact" title={search?'No matching workflows':'No workflows available'}/>}
      <div className="flex items-center justify-end gap-2"><Button disabled={page===0} onClick={()=>setPage(p=>p-1)}>Previous</Button><span className="text-xs text-muted">{page+1} / {Math.max(1,data.data?.totalPages||0)}</span><Button disabled={!data.data||page+1>=data.data.totalPages} onClick={()=>setPage(p=>p+1)}>Next</Button></div></div></Dialog>}
  </>
}
