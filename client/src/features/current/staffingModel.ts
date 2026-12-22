import { LocalError } from '../../api/localError.ts'
import type { Action, CheckpointType, Paged, StaffingChoice, StaffingRole } from './contracts'

const incompatible = 'The staffing API response is incompatible with this frontend. Restart the backend from the current project version, then retry.'
function record(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}
function count(value: unknown): value is number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
}
function strings(value: unknown): value is string[] {
  return Array.isArray(value) && value.every(item => typeof item === 'string')
}
function readPage<T>(value: unknown, read: (row: unknown) => T): Paged<T> {
  if (!record(value) || !Array.isArray(value.items) || !count(value.page) ||
      !count(value.size) || !count(value.totalItems) || !count(value.totalPages)) throw new LocalError(incompatible)
  return { items: value.items.map(read), page: value.page, size: value.size,
    totalItems: value.totalItems, totalPages: value.totalPages }
}
export function readStaffingRoles(value: unknown): Paged<StaffingRole> {
  return readPage(value, row => {
    if (!record(row) || typeof row.id !== 'string' || typeof row.displayName !== 'string' ||
        typeof row.active !== 'boolean' || !count(row.eligibleCount)) throw new LocalError(incompatible)
    const units = row.units == null && row.eligibleCount === 0 ? [] : row.units
    if (!Array.isArray(units) || !units.every(u => record(u) && typeof u.id === 'string' &&
        typeof u.name === 'string' && count(u.count))) throw new LocalError(incompatible)
    return { id: row.id, displayName: row.displayName, active: row.active,
      eligibleCount: row.eligibleCount, units: units as StaffingRole['units'] }
  })
}
export function readStaffingChoices(value: unknown): Paged<StaffingChoice> {
  return readPage(value, row => {
    if (!record(row) || typeof row.id !== 'string' || typeof row.username !== 'string' ||
        typeof row.displayName !== 'string' || typeof row.unitName !== 'string' ||
        typeof row.eligible !== 'boolean' || typeof row.fullCapabilitiesVisible !== 'boolean' ||
        !strings(row.capabilities)) throw new LocalError(incompatible)
    const reasons = row.reasons == null && row.eligible ? [] : row.reasons
    if (!strings(reasons)) throw new LocalError(incompatible)
    return { id: row.id, username: row.username, displayName: row.displayName, unitName: row.unitName,
      eligible: row.eligible, accountStatus: typeof row.accountStatus === 'string' ? row.accountStatus : null,
      capabilities: row.capabilities, fullCapabilitiesVisible: row.fullCapabilitiesVisible, reasons }
  })
}
export function requiredPermissions(type: CheckpointType, actions: Action[], editing: boolean): string[] {
  return ['letter.read', ...(type === 'ENTRY' ? ['letter.create'] : []),
    ...actions.map(action => 'letter.' + action.toLowerCase()), ...(editing ? ['letter.edit'] : [])]
}
export function staffingLimit(type: CheckpointType, recipientLimit: number) {
  return type === 'PASSIVE_DELIVERY' ? Math.max(0, Math.min(100, recipientLimit)) : 100
}
export function invalidSelectedIds(ids: string[], choices: StaffingChoice[]): string[] {
  const eligible = new Set(choices.filter(choice => choice.eligible).map(choice => choice.id))
  return ids.filter(id => !eligible.has(id))
}
export function checkedSelection(value: unknown, ids: string[]): StaffingChoice[] {
  const page = readStaffingChoices(value)
  const requested = new Set(ids)
  if (page.items.some(row => !requested.has(row.id)) || page.totalPages > 1) throw new LocalError(incompatible)
  return page.items
}
