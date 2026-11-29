import { useEffect, useState } from 'react'
import { Bell, FileCheck2, LogOut, Moon, PanelLeftClose, PanelLeftOpen, Sun, UserRound } from 'lucide-react'
import { Link, NavLink, Outlet } from 'react-router-dom'
import { isMockMode } from '../api/client'
import { visibleNavigation } from '../app/navigation'
import { IconButton } from '../components/ui'
import type { Profile } from '../api/types'
import type { ThemeControls } from '../styles/useTheme'

function initialCollapsed() {
  try { return localStorage.getItem('oas-sidebar-collapsed') === 'true' } catch { return false }
}
export function AppLayout({ theme, profile, onLogout }: { theme: ThemeControls; profile?: Profile; onLogout?: () => Promise<void> }) {
  const [collapsed, setCollapsed] = useState(initialCollapsed)
  const [signingOut, setSigningOut] = useState(false)
  useEffect(() => { try { localStorage.setItem('oas-sidebar-collapsed', String(collapsed)) } catch { /* optional */ } }, [collapsed])
  return <div className="app-shell bg-page text-ink" data-collapsed={collapsed}>
    <a className="sr-only focus:not-sr-only focus:absolute focus:z-50 focus:bg-surface focus:p-2" href="#main-content">Skip to content</a>
    <header className="app-header flex items-center justify-between gap-3 border-b border-line bg-sidebar px-3">
      <div className="flex min-w-0 items-center gap-2">
        <IconButton label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'} className="sidebar-toggle h-8 min-h-8 w-8 p-0" aria-expanded={!collapsed} aria-controls="application-sidebar" onClick={() => setCollapsed(value => !value)}>
          {collapsed ? <PanelLeftOpen size={18} /> : <PanelLeftClose size={18} />}
        </IconButton>
        <Link to="/" className="flex min-w-0 items-center gap-2 font-semibold"><span className="grid h-7 w-7 shrink-0 place-items-center rounded-md bg-primary text-on-primary"><FileCheck2 size={17} /></span><span className="truncate">Organizational Approval</span></Link>
      </div>
      <div className="flex shrink-0 items-center gap-1">
        {isMockMode && <span className="mr-2 rounded bg-warning-soft px-2 py-0.5 text-xs font-medium text-warning">Mock mode</span>}
        <IconButton label={theme.theme === 'light' ? 'Use dark theme' : 'Use light theme'} onClick={theme.toggleTheme}>{theme.theme === 'light' ? <Moon size={17} /> : <Sun size={17} />}</IconButton>
        <Link to="/notifications" aria-label="Notifications" title="Notifications" className="grid h-8 w-8 place-items-center rounded-md hover:bg-hover"><Bell size={17} /></Link>
        <div className="mx-1 h-6 border-l border-line" />
        <Link to="/account" aria-label="Account" className="flex h-8 items-center gap-2 rounded-md px-2 hover:bg-hover"><UserRound size={17} /><span className="hidden max-w-40 truncate text-sm font-medium lg:inline">{profile?.displayName ?? 'Preview user'}</span></Link>
        {onLogout && <IconButton label="Sign out" disabled={signingOut} onClick={async () => { setSigningOut(true); try { await onLogout() } catch { window.alert('Local sign-out completed, but server sign-out could not be confirmed.') } finally { setSigningOut(false) } }}><LogOut size={17} /></IconButton>}
      </div>
    </header>
    <aside id="application-sidebar" className="app-sidebar flex flex-col border-r border-line bg-sidebar px-2 py-3">
      <nav aria-label="Main navigation" className="grid gap-4">
        {visibleNavigation(profile).map(group => <section key={group.label} className="nav-group grid gap-1">
          <h2 className="nav-group-title px-2 pb-1 text-xs font-medium text-muted">{group.label}</h2>
          {group.items.map(item => <NavLink key={item.to} to={item.to} end={item.end} title={item.label} aria-label={item.label} className={({ isActive }) => 'nav-item flex min-h-9 items-center gap-2.5 rounded-md px-2.5 text-sm ' + (isActive ? 'bg-primary-soft font-semibold text-primary' : 'text-ink hover:bg-hover')}><item.icon size={17} className="shrink-0" aria-hidden="true" /><span className="nav-label truncate">{item.label}</span></NavLink>)}
        </section>)}
      </nav>
    </aside>
    <main id="main-content" tabIndex={-1} className="app-content px-4 py-4 lg:px-5 lg:py-5"><Outlet /></main>
  </div>
}
