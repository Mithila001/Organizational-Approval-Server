import { Route, Routes } from 'react-router-dom'
import { AppLayout } from '../layouts/AppLayout'
import { DashboardPage } from '../features/dashboard/DashboardPage'
import { WorkQueuePage } from '../features/work-queue/WorkQueuePage'
import type { ThemeControls } from '../styles/useTheme'
import { LetterPreview, MyWorkflowsPreview, PendingPage } from './PreviewPages'

export default function PreviewApp({ theme }: { theme: ThemeControls }) {
  return <Routes>
    <Route element={<AppLayout theme={theme} />}>
      <Route index element={<DashboardPage />} />
      <Route path="work-queue" element={<WorkQueuePage />} />
      <Route path="letters" element={<PendingPage title="Letters" />} />
      <Route path="letters/new" element={<PendingPage title="New Letter" />} />
      <Route path="letters/:letterId" element={<LetterPreview />} />
      <Route path="my-workflows" element={<MyWorkflowsPreview />} />
      <Route path="users" element={<PendingPage title="Users" />} />
      <Route path="users/new" element={<PendingPage title="New User" />} />
      <Route path="users/:userId" element={<PendingPage title="User Details" />} />
      <Route path="units" element={<PendingPage title="Organizational Units" />} />
      <Route path="roles" element={<PendingPage title="Roles & Permissions" />} />
      <Route path="roles/:roleId" element={<PendingPage title="Role Details" />} />
      <Route path="workflows" element={<PendingPage title="Workflows" />} />
      <Route path="workflows/new" element={<PendingPage title="New Workflow" />} />
      <Route path="workflows/:workflowId" element={<PendingPage title="Workflow Details" />} />
      <Route path="audit" element={<PendingPage title="Audit History" />} />
      <Route path="settings" element={<PendingPage title="Settings" />} />
      <Route path="notifications" element={<PendingPage title="Notifications" />} />
      <Route path="account" element={<PendingPage title="Account" />} />
      <Route path="*" element={<PendingPage title="Page not found" />} />
    </Route>
  </Routes>
}
