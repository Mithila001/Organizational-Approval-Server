import { useEffect, useRef } from 'react'
import { Navigate, Outlet, Route, Routes, useNavigate } from 'react-router-dom'
import { AuthProvider, useAuth } from '../auth/AuthContext'
import { LoginPage, PasswordPage } from '../auth/AuthPages'
import { AppLayout } from '../layouts/AppLayout'
import { EmptyState } from '../components/EmptyState'
import { State } from '../components/ui'
import type { ThemeControls } from '../styles/useTheme'
import { WorkspaceProvider } from '../features/current/WorkspaceContext'
import { WorkspacePage, PersonalWorkspaces } from '../features/current/WorkspacePages'
import { LetterPage, ReceiptPage } from '../features/current/LetterPages'
import { WorkflowList, WorkflowEditorPage } from '../features/current/WorkflowPages'
import { EmployeesPage, NewEmployeePage, EmployeePage, UnitsPage, RolesPage, RolePage } from '../features/current/IdentityPages'
import { AccountPage } from '../features/current/ProfilePages'
import { SystemOverviewPage, SetupPage, ProfileFieldsPage, ReasonPoliciesPage, FactoryResetPage, SettingsPage } from '../features/current/SystemPages'
import { AuditPage } from '../features/current/RecordsPages'
import { useAuthority } from '../features/current/shared'
import '../features/current/current.css'

function Protected({ theme }: {theme:ThemeControls}) {
  const {profile,loading}=useAuth()
  const navigate=useNavigate()
  if(loading)return <State title="Loading session" loading/>
  if(!profile)return <Navigate to="/login" replace/>
  if(profile.mustChangePassword)return <Navigate to="/change-password" replace/>
  return <WorkspaceProvider key={profile.id}><AppLayout theme={theme} profile={profile} onLogout={async()=>{navigate('/logout')}}/></WorkspaceProvider>
}
function Gate({keys=[],systemOnly=false,ordinaryOnly=false,active=false}:{keys?:string[];systemOnly?:boolean;ordinaryOnly?:boolean;active?:boolean}){
  const {profile,system,can}=useAuthority()
  if(!profile)return <Navigate to="/login" replace/>
  if(profile.setupState==='RESET_FAILED'||profile.setupState==='RESETTING')return <Navigate to="/system/factory-reset" replace/>
  if(active&&profile.setupState!=='ACTIVE')return <Navigate to="/system/setup" replace/>
  if((systemOnly&&!system)||(ordinaryOnly&&system)||(keys.length&&!keys.some(can)))return <EmptyState size="page" title="Access unavailable"/>
  return <Outlet/>
}
function ResetGate(){const {system}=useAuthority();return system?<Outlet/>:<EmptyState size="page" title="Access unavailable"/>}
function Home(){const {profile,system}=useAuthority();if(system)return <Navigate to={profile?.setupState==='RESETTING'||profile?.setupState==='RESET_FAILED'?'/system/factory-reset':profile?.setupState==='INITIALIZING'?'/system/setup':'/system/overview'} replace/>;return <WorkspacePage mode="dashboard"/>}
function LogoutPage(){
  const {signOut}=useAuth(),navigate=useNavigate(),started=useRef(false)
  useEffect(()=>{if(started.current)return;started.current=true;void signOut().catch(()=>window.alert('Local sign-out completed, but server sign-out could not be confirmed.')).finally(()=>navigate('/login',{replace:true}))},[signOut,navigate])
  return <State title="Signing out" loading/>
}
function AppRoutes({theme}:{theme:ThemeControls}){
  const {loading}=useAuth()
  if(loading)return <State title="Loading session" loading/>
  return <Routes>
    <Route path="/logout" element={<LogoutPage/>}/>
    <Route path="/login" element={<LoginPage/>}/>
    <Route path="/change-password" element={<PasswordPage/>}/>
    <Route element={<Protected theme={theme}/>}>
      <Route index element={<Home/>}/>
      <Route element={<Gate ordinaryOnly active/>}>
        <Route path="work-queue" element={<WorkspacePage mode="queue"/>}/>
        <Route path="letters" element={<WorkspacePage mode="letters"/>}/>
        <Route path="letters/:letterId" element={<LetterPage/>}/>
        <Route path="letters/:letterId/deliveries/:deliveryId" element={<ReceiptPage/>}/>
        <Route path="my-workflows" element={<PersonalWorkspaces/>}/>
        <Route path="notifications" element={<Navigate to="/" replace/>}/>
        <Route path="settings" element={<SettingsPage/>}/>
      </Route>
      <Route element={<Gate active keys={['user.read','user.create']}/>}>
        <Route path="users" element={<EmployeesPage/>}/>
      </Route>
      <Route element={<Gate active keys={['user.create']}/>}>
        <Route path="users/new" element={<NewEmployeePage/>}/>
      </Route>
      <Route element={<Gate active keys={['user.read']}/>}>
        <Route path="users/:userId" element={<EmployeePage/>}/>
      </Route>
      <Route element={<Gate keys={['unit.read','unit.manage']}/>}>
        <Route path="units" element={<UnitsPage/>}/>
      </Route>
      <Route element={<Gate systemOnly/>}>
        <Route path="roles" element={<RolesPage/>}/>
        <Route path="roles/:roleKey" element={<RolePage/>}/>
        <Route path="system/setup" element={<SetupPage/>}/>
        <Route path="system/overview" element={<SystemOverviewPage/>}/>
        <Route path="system/profile-fields" element={<ProfileFieldsPage/>}/>
        <Route path="system/policies" element={<ReasonPoliciesPage/>}/>
      </Route>
      <Route element={<Gate active keys={['workflow.read_config']}/>}>
        <Route path="workflows" element={<WorkflowList/>}/>
      </Route>
      <Route element={<Gate ordinaryOnly active keys={['workflow.read_config']}/>}>
        <Route path="workflows/:workflowId/versions/:versionId" element={<WorkflowEditorPage/>}/>
      </Route>
      <Route element={<Gate active keys={['audit.read']}/>}>
        <Route path="audit" element={<AuditPage/>}/>
      </Route>
      <Route element={<ResetGate/>}><Route path="system/factory-reset" element={<FactoryResetPage/>}/></Route>
      <Route element={<Gate/>}><Route path="account" element={<AccountPage/>}/></Route>
      <Route path="*" element={<EmptyState size="page" title="Page not found"/>}/>
    </Route>
  </Routes>
}
export default function AuthenticatedApp({theme}:{theme:ThemeControls}){return <AuthProvider><AppRoutes theme={theme}/></AuthProvider>}
