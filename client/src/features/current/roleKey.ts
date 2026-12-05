export function normalizeRoleKey(value: string) {
  const upper = value.replace(/[a-z]/g, c => c.toUpperCase())
  return upper.replace(/[^A-Z0-9_]/g, '').replace(/^[^A-Z]+/, '')
}
