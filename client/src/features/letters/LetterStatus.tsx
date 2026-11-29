import { StatusBadge } from '../../components/ui'
import type { LetterState } from './types'

const labels: Record<LetterState, string> = { DRAFT: 'Draft', UNDER_APPROVAL: 'Under approval', APPROVED: 'Approved', REJECTED: 'Rejected', TERMINATED: 'Terminated' }
export const letterStates = Object.keys(labels) as LetterState[]
export function LetterStatus({ state }: { state: LetterState }) {
  return <StatusBadge tone={state === 'APPROVED' ? 'success' : state === 'REJECTED' || state === 'TERMINATED' ? 'danger' : state === 'UNDER_APPROVAL' ? 'info' : 'neutral'}>{labels[state]}</StatusBadge>
}
