import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import { isMockMode } from '../api/client'
import { AuthProvider, hasCapability, useAuth } from '../auth/AuthContext'
import { LoginPage, PasswordPage } from '../auth/AuthPages'
import { AppLayout } from '../layouts/AppLayout'
import { Button, ButtonLink, PageHeader, Panel, PanelBody, PanelFooter, PanelHeader, State } from '../components/ui'
import type { ThemeControls } from '../styles/useTheme'
import { UsersPage } from '../features/users/UsersPage'
import { NewUserPage, UserDetailPage } from '../features/users/UserPages'
import { UnitsPage } from '../features/organization/UnitsPage'
import { RoleDetailPage, RolesPage } from '../features/access/RolesPage'
import { MyWorkflowsPage, NewWorkflowPage, WorkflowsPage } from '../features/workflows/WorkflowsPage'
import { WorkflowDetailPage } from '../features/workflows/WorkflowDetailPage'
import { LettersPage } from '../features/letters/LettersPage'
import { LetterDetailPage } from '../features/letters/LetterDetailPage'
import { LiveDashboard } from '../features/dashboard/LiveDashboard'
import { LiveQueuePage } from '../features/work-queue/LiveQueue'
import { NotificationsPage } from '../features/notifications/NotificationsPage'
import { SettingsPage } from '../features/settings/SettingsPage'
import { AuditPage } from '../features/audit/AuditPage'

function Protected({ theme }: { theme: ThemeControls }) {
  const { profile, loading, signOut } = useAuth()
  if (loading) return <State title="Loading session" loading />
  if (!profile) return <Navigate to="/login" replace />
  if (profile.mustChangePassword) return <Navigate to="/change-password" replace />
  return <AppLayout theme={theme} profile={profile} onLogout={isMockMode ? undefined : signOut} />
}
function Gate({ keys = [], superOnly = false }: { keys?: string[]; superOnly?: boolean }) {
  const { profile } = useAuth()
  const allowed = superOnly ? profile?.roleKey === 'SUPER_USER' : hasCapability(profile, ...keys)
  return allowed ? <Outlet /> : <State title="Access unavailable" description="Your account does not have access to this page." />
}
function Account() {
  const { profile, signOut } = useAuth()
  return <>
    <PageHeader title="Account" />
    <Panel className="max-w-3xl flex flex-col">
      <PanelHeader title="Profile" />
      <PanelBody className="grid gap-4">
        <div className="flex items-center gap-3"><span className="grid size-12 shrink-0 place-items-center rounded-full bg-primary-soft text-lg font-bold text-primary">{profile?.displayName.trim().split(/\s+/).slice(0,2).map(p=>p[0]?.toUpperCase()).join('')}</span><div><p className="text-lg font-semibold">{profile?.displayName}</p><p className="text-muted">{profile?.roleName}</p></div></div>
        <dl className="grid gap-3 border-t border-line pt-3 sm:grid-cols-2"><div><dt className="text-xs text-muted">Username</dt><dd className="font-medium">{profile?.username}</dd></div><div><dt className="text-xs text-muted">Unit</dt><dd className="font-medium">{profile?.unitName}</dd></div></dl>
        {isMockMode && <p className="text-sm text-muted">Local mock account. Authentication is disabled for this preview.</p>}
      </PanelBody>
      {!isMockMode && <PanelFooter><ButtonLink to="/change-password">Change password</ButtonLink><Button variant="danger" onClick={() => void signOut().catch(() => window.alert('Local sign-out completed, but server sign-out could not be confirmed.'))}>Sign out</Button></PanelFooter>}
    </Panel>
  </>
}
function AppRoutes({ theme }: { theme: ThemeControls }) {
  const { loading } = useAuth()
  if (loading) return <State title="Loading session" loading />
  return <Routes>
    <Route path="/login" element={isMockMode ? <Navigate to="/" replace /> : <LoginPage />} />
    <Route path="/change-password" element={isMockMode ? <Navigate to="/account" replace /> : <PasswordPage />} />
    <Route element={<Protected theme={theme} />}>
      <Route index element={<LiveDashboard />} />
      <Route path="work-queue" element={<LiveQueuePage />} />
      <Route path="letters" element={<LettersPage />} />
      <Route path="letters/:letterId" element={<LetterDetailPage />} />
      <Route path="my-workflows" element={<MyWorkflowsPage />} />
      <Route element={<Gate keys={['user.manage']} />}>
        <Route path="users" element={<UsersPage />} />
        <Route path="users/new" element={<NewUserPage />} />
        <Route path="users/:userId" element={<UserDetailPage />} />
      </Route>
      <Route element={<Gate superOnly />}>
        <Route path="units" element={<UnitsPage />} />
      </Route>
      <Route element={<Gate keys={['user.manage', 'access.historical_read_manage']} />}>
        <Route path="roles" element={<RolesPage />} />
        <Route path="roles/:roleId" element={<RoleDetailPage />} />
      </Route>
      <Route element={<Gate keys={['workflow.occupant_manage','workflow.leaf_manage','workflow.pause']} />}>
        <Route path="workflows" element={<WorkflowsPage />} />
        <Route path="workflows/:workflowId" element={<WorkflowDetailPage />} />
        <Route element={<Gate superOnly />}><Route path="workflows/new" element={<NewWorkflowPage />} /></Route>
      </Route>
      <Route element={<Gate keys={['audit.read']} />}><Route path="audit" element={<AuditPage />} /></Route>
      <Route path="settings" element={<SettingsPage />} />
      <Route path="notifications" element={<NotificationsPage />} />
      <Route path="account" element={<Account />} />
      <Route path="*" element={<State title="Page not found" />} />
    </Route>
  </Routes>
}
export default function AuthenticatedApp({ theme }: { theme: ThemeControls }) {
  return <AuthProvider><AppRoutes theme={theme} /></AuthProvider>
}
