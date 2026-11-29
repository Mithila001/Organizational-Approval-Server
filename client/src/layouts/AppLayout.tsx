import { useEffect, useRef, useState } from 'react'
import { Bell, ChevronRight, FileCheck2, LogOut, Moon, PanelLeftClose, PanelLeftOpen, Sun } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { isMockMode } from '../api/client'
import { visibleNavigation } from '../app/navigation'
import { ButtonLink, IconButton } from '../components/ui'
import type { Profile } from '../api/types'
import type { ThemeControls } from '../styles/useTheme'

function initialCollapsed() {
  try { return localStorage.getItem('oas-sidebar-collapsed') === 'true' } catch { return false }
}

export function AppLayout({ theme, profile, onLogout }: { theme: ThemeControls; profile?: Profile; onLogout?: () => Promise<void> }) {
  const [collapsed, setCollapsed] = useState(initialCollapsed)
  const [signingOut, setSigningOut] = useState(false)
  const location = useLocation()
  const content = useRef<HTMLElement>(null)
  const name = profile?.displayName || 'Preview user'
  const initials = name.trim().split(/\s+/).slice(0,2).map(part => part[0]?.toUpperCase()).join('') || 'U'
  useEffect(() => { try { localStorage.setItem('oas-sidebar-collapsed', String(collapsed)) } catch { /* optional */ } }, [collapsed])
  useEffect(() => { content.current?.scrollTo({ top: 0, left: 0 }) }, [location.pathname])
  return <div className="app-shell bg-page text-ink" data-collapsed={collapsed}>
    <a className="sr-only focus:not-sr-only focus:absolute focus:z-50 focus:bg-surface focus:p-2" href="#main-content">Skip to content</a>
    <header className="app-header flex items-center justify-between gap-3 border-b border-line px-3">
      <div className="flex min-w-0 items-center gap-2.5">
        <IconButton label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'} className="sidebar-toggle" aria-expanded={!collapsed} aria-controls="application-sidebar" onClick={() => setCollapsed(value => !value)}>
          {collapsed ? <PanelLeftOpen size={18} /> : <PanelLeftClose size={18} />}
        </IconButton>
        <Link to="/" className="flex min-w-0 items-center gap-2 font-semibold"><span className="grid size-8 shrink-0 place-items-center rounded-md bg-primary text-on-primary"><FileCheck2 size={18} /></span><span className="truncate">Organizational Approval</span></Link>
      </div>
      <div className="flex shrink-0 items-center gap-1">
        {isMockMode && <span className="mr-1 rounded bg-warning-soft px-2 py-1 text-[11px] font-semibold text-warning">Mock mode</span>}
        <IconButton label={theme.theme === 'light' ? 'Use dark theme' : 'Use light theme'} onClick={theme.toggleTheme}>{theme.theme === 'light' ? <Moon size={18} /> : <Sun size={18} />}</IconButton>
        <ButtonLink to="/notifications" variant="ghost" size="icon" aria-label="Notifications" title="Notifications"><Bell size={18} /></ButtonLink>
        <div className="mx-1.5 h-7 border-l border-line" />
        <Link to="/account" aria-label="Account" title="Account" className="flex min-h-9 items-center gap-2 rounded-md px-1.5 hover:bg-hover">
          <span className="grid size-8 shrink-0 place-items-center rounded-full bg-primary-soft text-xs font-bold text-primary">{initials}</span>
          <span className="hidden min-w-0 lg:grid"><span className="max-w-40 truncate text-[13px] leading-4 font-semibold">{name}</span><span className="max-w-40 truncate text-[11px] leading-4 text-muted">{profile?.roleName || 'Development preview'}</span></span>
          <ChevronRight size={14} className="hidden shrink-0 text-muted lg:block" />
        </Link>
        {onLogout && <IconButton label="Sign out" disabled={signingOut} onClick={async () => { setSigningOut(true); try { await onLogout() } catch { window.alert('Local sign-out completed, but server sign-out could not be confirmed.') } finally { setSigningOut(false) } }}><LogOut size={18} /></IconButton>}
      </div>
    </header>
    <aside id="application-sidebar" className="app-sidebar flex flex-col border-r border-line bg-sidebar px-2 py-3">
      <nav aria-label="Main navigation" className="grid gap-5">
        {visibleNavigation(profile).map(group => <section key={group.label} className="nav-group grid gap-1">
          <h2 className="nav-group-title px-2 pb-1 text-[11px] font-semibold tracking-wide text-muted">{group.label}</h2>
          {group.items.map(item => <NavLink key={item.to} to={item.to} end={item.end} title={item.label} aria-label={item.label} className={({ isActive }) => 'nav-item flex min-h-9 items-center gap-2.5 rounded-md px-2.5 text-[13px] ' + (isActive ? 'bg-primary-soft font-semibold text-primary' : 'font-medium text-ink hover:bg-hover')}><item.icon size={18} strokeWidth={1.9} className="shrink-0" aria-hidden="true" /><span className="nav-label truncate">{item.label}</span></NavLink>)}
        </section>)}
      </nav>
    </aside>
    <main ref={content} id="main-content" tabIndex={-1} className="app-content"><div key={location.pathname} className="ui-page-enter"><Outlet /></div></main>
  </div>
}
