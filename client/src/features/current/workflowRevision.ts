// Ignore late responses; only a strictly newer authoritative revision can replace a clean draft.
export function incomingRevision(
  baselineVersion: number,
  serverVersion: number,
  hasLocalWork: boolean,
): 'ignore' | 'adopt' | 'conflict' {
  if (serverVersion <= baselineVersion) return 'ignore'
  return hasLocalWork ? 'conflict' : 'adopt'
}
