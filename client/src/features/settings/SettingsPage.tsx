import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api/client'
import { useAuth } from '../../auth/AuthContext'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, PageHeader, Panel } from '../../components/ui'
import { ReasonDialog } from '../../components/ReasonDialog'

interface Policy { requireRejectionAck: boolean; requireApprovalAck: boolean }
interface Preference { inAppEnabled: boolean }

function PreferenceEditor({ initial }: { initial: Preference }) {
  const cache = useQueryClient()
  const [enabled, setEnabled] = useState(initial.inAppEnabled)
  const mutation = useMutation({ mutationFn: () => api.put<Preference>('/me/notification-preferences', { inAppEnabled: enabled }).then(r => r.data), onSuccess: value => cache.setQueryData(['notification-preferences'], value) })
  return <div className="grid gap-3"><label className="flex items-center gap-2"><input type="checkbox" checked={enabled} onChange={e => setEnabled(e.target.checked)} /> In-app notifications</label>
    <p className="text-sm text-muted">Turning off notifications does not remove work queue items or acknowledgement duties.</p>
    <Button className="w-fit" variant="primary" disabled={enabled === initial.inAppEnabled || mutation.isPending} onClick={() => mutation.mutate()}>Save preferences</Button><ErrorMessage error={mutation.error} />
  </div>
}
function PolicyEditor({ initial }: { initial: Policy }) {
  const cache = useQueryClient()
  const [value, setValue] = useState(initial)
  const [open, setOpen] = useState(false)
  const changed = value.requireApprovalAck !== initial.requireApprovalAck || value.requireRejectionAck !== initial.requireRejectionAck
  return <div className="grid gap-3">
    <label className="flex items-center gap-2"><input type="checkbox" checked={value.requireApprovalAck} onChange={e => setValue(v => ({ ...v, requireApprovalAck: e.target.checked }))} /> Require approval acknowledgements</label>
    <label className="flex items-center gap-2"><input type="checkbox" checked={value.requireRejectionAck} onChange={e => setValue(v => ({ ...v, requireRejectionAck: e.target.checked }))} /> Require rejection acknowledgements</label>
    <p className="text-sm text-muted">Changes apply to future outcomes only.</p><Button className="w-fit" variant="primary" disabled={!changed} onClick={() => setOpen(true)}>Save policy</Button>
    {open && <ReasonDialog title="Update acknowledgement policy" onClose={() => setOpen(false)} onSubmit={async reason => {
      const result = await api.put<Policy>('/settings/acknowledgement-policy', { ...value, reason })
      cache.setQueryData(['acknowledgement-policy'], result.data)
    }} />}
  </div>
}
export function SettingsPage() {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'SUPER_USER'
  const prefs = useQuery({ queryKey: ['notification-preferences'], queryFn: () => api.get<Preference>('/me/notification-preferences').then(r => r.data) })
  const policy = useQuery({ queryKey: ['acknowledgement-policy'], queryFn: () => api.get<Policy>('/settings/acknowledgement-policy').then(r => r.data), enabled: su })
  return <><PageHeader title="Settings" /><div className="grid gap-4 xl:grid-cols-2">
    <Panel className="p-4"><h2 className="mb-3 font-semibold">Notifications</h2><QueryState pending={prefs.isPending} error={prefs.error}>{prefs.data && <PreferenceEditor key={String(prefs.data.inAppEnabled)} initial={prefs.data} />}</QueryState></Panel>
    {su && <Panel className="p-4"><h2 className="mb-3 font-semibold">Acknowledgement policy</h2><QueryState pending={policy.isPending} error={policy.error}>{policy.data && <PolicyEditor key={JSON.stringify(policy.data)} initial={policy.data} />}</QueryState></Panel>}
  </div></>
}
