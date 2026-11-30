export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export interface Profile {
  principalKind?: string
  setupState?: string
  administrativeScope?: { unitMode: string; workflowMode: string; unitIds: string[]; workflowIds: string[] }
  id: string
  username: string
  displayName: string
  roleKey: string
  roleName: string
  unitId: string
  unitName: string
  mustChangePassword: boolean
  capabilities: string[]
  memberships: { workflowId: string; nodeId: string; requiredRole: string }[]
}

export interface Unit { id: string; name: string; isHr: boolean; active: boolean }
export interface Role { id: string; key: string; displayName: string; active: boolean }
export interface Employee {
  id: string
  username: string
  displayName: string
  status: 'ACTIVE' | 'DISABLED'
  roleId: string
  roleKey: string
  roleName: string
  unitId: string
  unitName: string
  mustChange: boolean
  version: number
}
export interface Permission { id: string; key: string; individualGrantable: boolean }
export interface HrScope { kind: 'ALL_UNITS' | 'SELECTED_UNITS'; unitIds: string[] }
