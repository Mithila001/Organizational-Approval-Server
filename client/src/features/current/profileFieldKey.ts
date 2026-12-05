export function normalizeProfileFieldKey(value: string) {
  return value.replace(/[A-Z]/g, c => c.toLowerCase()).replace(/[^a-z0-9_]/g, '').replace(/^[^a-z]+/, '')
}
