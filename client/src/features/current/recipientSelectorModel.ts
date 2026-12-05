// The server continues to receive a JSON string, not a new API object.
export type RecipientSelector = {
  originatingCreator?: true
  actualParticipants?: true
  accountIds?: string[]
  roleIds?: string[]
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const MAX_RECIPIENT_SELECTION = 100

export function readRecipientSelector(value: string | null): RecipientSelector | null {
  if (!value) return null
  try {
    const parsed: unknown = JSON.parse(value)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return null
    const selector: RecipientSelector = {}
    for (const [key, item] of Object.entries(parsed)) {
      if (key === 'originatingCreator' || key === 'actualParticipants') {
        if (item !== true) return null
        selector[key] = true
      } else if (key === 'accountIds' || key === 'roleIds') {
        if (!Array.isArray(item) || !item.length || item.length > MAX_RECIPIENT_SELECTION ||
            !item.every(id => typeof id === 'string' && uuid.test(id))) return null
        selector[key] = [...new Set<string>(item)]
      } else return null
    }
    return selector
  } catch { return null }
}

export function writeRecipientSelector(value: RecipientSelector): string {
  const selector: RecipientSelector = {}
  if (value.originatingCreator) selector.originatingCreator = true
  if (value.actualParticipants) selector.actualParticipants = true
  if (value.accountIds?.length) selector.accountIds = [...new Set(value.accountIds)]
  if (value.roleIds?.length) selector.roleIds = [...new Set(value.roleIds)]
  return JSON.stringify(selector)
}

export function recipientSelectorError(value: string | null): string {
  const selector = readRecipientSelector(value)
  if (!selector) return 'Recipient configuration is invalid.'
  if (!Object.keys(selector).length) return 'Select at least one recipient source.'
  return ''
}
