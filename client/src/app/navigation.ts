import { Building2, ClipboardCheck, FileText, GitFork, History, LayoutDashboard, Settings, ShieldCheck, Users, Workflow } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import type { Profile } from '../api/types'

export interface NavigationItem {
  label: string
  to: string
  icon: LucideIcon
  end?: boolean
  capabilities?: string[]
  superOnly?: boolean
}
export const navigationGroups: { label: string; items: NavigationItem[] }[] = [
  { label: 'Workspace', items: [
    { label: 'Dashboard', to: '/', icon: LayoutDashboard, end: true },
    { label: 'Work Queue', to: '/work-queue', icon: ClipboardCheck },
    { label: 'Letters', to: '/letters', icon: FileText },
    { label: 'My Workflows', to: '/my-workflows', icon: GitFork },
  ] },
  { label: 'Administration', items: [
    { label: 'Users', to: '/users', icon: Users, capabilities: ['user.manage'] },
    { label: 'Units', to: '/units', icon: Building2, superOnly: true },
    { label: 'Roles & Permissions', to: '/roles', icon: ShieldCheck, capabilities: ['user.manage','access.historical_read_manage'] },
    { label: 'Workflows', to: '/workflows', icon: Workflow, capabilities: ['workflow.occupant_manage','workflow.leaf_manage','workflow.pause'] },
    { label: 'Audit History', to: '/audit', icon: History, capabilities: ['audit.read'] },
    { label: 'Settings', to: '/settings', icon: Settings },
  ] },
]
export function visibleNavigation(profile?: Profile) {
  if (!profile || profile.roleKey === 'SUPER_USER') return navigationGroups
  return navigationGroups.map(group => ({ ...group, items: group.items.filter(item => !item.superOnly && (!item.capabilities || item.capabilities.some(key => profile.capabilities.includes(key)))) })).filter(group => group.items.length)
}
