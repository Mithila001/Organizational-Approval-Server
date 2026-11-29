import { Bell, Building2, ClipboardCheck, FileText, GitFork, History, LayoutDashboard, Settings, ShieldCheck, Users, Workflow } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'

export interface NavigationItem {
  label: string
  to: string
  icon: LucideIcon
  end?: boolean
}

export const navigationGroups: { label: string; items: NavigationItem[] }[] = [
  {
    label: 'Workspace',
    items: [
      { label: 'Dashboard', to: '/', icon: LayoutDashboard, end: true },
      { label: 'Work Queue', to: '/work-queue', icon: ClipboardCheck },
      { label: 'Letters', to: '/letters', icon: FileText },
      { label: 'My Workflows', to: '/my-workflows', icon: GitFork },
    ],
  },
  {
    label: 'Administration',
    items: [
      { label: 'Users', to: '/users', icon: Users },
      { label: 'Units', to: '/units', icon: Building2 },
      { label: 'Roles & Permissions', to: '/roles', icon: ShieldCheck },
      { label: 'Workflows', to: '/workflows', icon: Workflow },
      { label: 'Audit History', to: '/audit', icon: History },
      { label: 'Settings', to: '/settings', icon: Settings },
    ],
  },
]

export const notificationNavigation = { label: 'Notifications', to: '/notifications', icon: Bell }
