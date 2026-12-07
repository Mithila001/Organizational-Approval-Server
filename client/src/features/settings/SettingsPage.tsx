import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bell, ClipboardCheck, Save } from 'lucide-react'
import { api } from '../../api/client'
import { useAuth } from '../../auth/AuthContext'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, PageHeader, Panel, PanelBody, PanelFooter, PanelHeader, SettingSwitch } from '../../components/ui'
import { ReasonDialog } from '../../components/ReasonDialog'

interface Policy { requireRejectionAck: boolean; requireApprovalAck: boolean }
interface Preference { inAppEnabled: boolean }

function PreferenceEditor({ initial }: { initial: Preference }) {
  const cache = useQueryClient()
  const [enabled, setEnabled] = useState(initial.inAppEnabled)
  const mutation = useMutation({ meta: { successMessage: 'Preferences saved' }, mutationFn: () => api.put<Preference>('/me/notification-preferences', { inAppEnabled: enabled }).then(r => r.data), onSuccess: value => cache.setQueryData(['notification-preferences'], value) })
  return <>
    <PanelBody className="grid content-start gap-3">
      <SettingSwitch label="In-app notifications" checked={enabled} onChange={setEnabled} disabled={mutation.isPending} />
      <p className="text-[13px] leading-relaxed text-muted">Turning off notifications does not remove work queue items or acknowledgement duties.</p>
      <ErrorMessage error={mutation.error} />
    </PanelBody>
    <PanelFooter><Button variant="primary" disabled={enabled === initial.inAppEnabled || mutation.isPending} onClick={() => mutation.mutate()}><Save />{mutation.isPending ? 'Saving…' : 'Save preferences'}</Button></PanelFooter>
  </>
}
function PolicyEditor({ initial }: { initial: Policy }) {
  const cache = useQueryClient()
  const [value, setValue] = useState(initial)
  const [open, setOpen] = useState(false)
  const changed = value.requireApprovalAck !== initial.requireApprovalAck || value.requireRejectionAck !== initial.requireRejectionAck
  return <>
    <PanelBody className="grid content-start gap-3">
      <SettingSwitch label="Require approval acknowledgements" checked={value.requireApprovalAck} onChange={enabled => setValue(v => ({ ...v, requireApprovalAck: enabled }))} />
      <SettingSwitch label="Require rejection acknowledgements" checked={value.requireRejectionAck} onChange={enabled => setValue(v => ({ ...v, requireRejectionAck: enabled }))} />
      <p className="text-[13px] leading-relaxed text-muted">Changes apply to future outcomes only.</p>
    </PanelBody>
    <PanelFooter><Button variant="primary" disabled={!changed} onClick={() => setOpen(true)}><Save />Save policy</Button></PanelFooter>
    {open && <ReasonDialog successMessage="Acknowledgement policy saved" title="Update acknowledgement policy" onClose={() => setOpen(false)} onSubmit={async reason => {
      const result = await api.put<Policy>('/settings/acknowledgement-policy', { ...value, reason })
      cache.setQueryData(['acknowledgement-policy'], result.data)
    }} />}
  </>
}
export function SettingsPage() {
  const { profile } = useAuth()
  const su = profile?.roleKey === 'super_user'
  const prefs = useQuery({ queryKey: ['notification-preferences'], queryFn: () => api.get<Preference>('/me/notification-preferences').then(r => r.data) })
  const policy = useQuery({ queryKey: ['acknowledgement-policy'], queryFn: () => api.get<Policy>('/settings/acknowledgement-policy').then(r => r.data), enabled: su })
  return <>
    <PageHeader title="Settings" />
    <div className="ui-panel-grid">
      <Panel className="flex flex-col">
        <PanelHeader title="Notifications" icon={<Bell size={18} />} />
        <QueryState pending={prefs.isPending} error={prefs.error} retry={() => void prefs.refetch()}>{prefs.data && <PreferenceEditor key={String(prefs.data.inAppEnabled)} initial={prefs.data} />}</QueryState>
      </Panel>
      {su && <Panel className="flex flex-col">
        <PanelHeader title="Acknowledgement policy" icon={<ClipboardCheck size={18} />} />
        <QueryState pending={policy.isPending} error={policy.error} retry={() => void policy.refetch()}>{policy.data && <PolicyEditor key={JSON.stringify(policy.data)} initial={policy.data} />}</QueryState>
      </Panel>}
    </div>
  </>
}
