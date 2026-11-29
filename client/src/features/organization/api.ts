import { api } from '../../api/client'
import type { Employee, HrScope, Page, Permission, Role, Unit } from '../../api/types'

export const identityApi = {
  units: (page = 0, size = 20) => api.get<Page<Unit>>('/units', { params: { page, size } }).then(r => r.data),
  roles: (page = 0, size = 20) => api.get<Page<Role>>('/roles', { params: { page, size } }).then(r => r.data),
  users: (params: { page?: number; size?: number; search?: string; unitId?: string; roleId?: string; status?: string }, signal?: AbortSignal) => api.get<Page<Employee>>('/users', { params, signal }).then(r => r.data),
  user: (id: string) => api.get<Employee>('/users/' + id).then(r => r.data),
  permissions: () => api.get<Permission[]>('/permissions').then(r => r.data),
  rolePermissions: (id: string) => api.get<string[]>('/roles/' + id + '/permissions').then(r => r.data),
  userPermissions: (id: string) => api.get<string[]>('/users/' + id + '/individual-permissions').then(r => r.data),
  scope: (id: string) => api.get<HrScope>('/users/' + id + '/hr-scope').then(r => r.data),
}

export async function allPages<T>(load: (page: number, size: number) => Promise<Page<T>>): Promise<T[]> {
  const first = await load(0, 100)
  const result = [...first.items]
  for (let page = 1; page < first.totalPages; page++) result.push(...(await load(page, 100)).items)
  return result
}
