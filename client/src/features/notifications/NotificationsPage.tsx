import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { api } from '../../api/client'
import type { Page } from '../../api/types'
import { DataTable } from '../../components/DataTable'
import { Pagination } from '../../components/Pagination'
import { ErrorMessage, QueryState } from '../../components/QueryState'
import { Button, PageHeader, Panel, StatusBadge } from '../../components/ui'
import { formatDate } from '../../utils/format'

interface Notice { id: string; eventKey: string; letterId: string; createdAt: string; readAt: string | null }
const eventLabels: Record<string,string> = { REVIEW_READY:'Review ready', RESPONSIBILITY_INHERITED:'Responsibility inherited', LETTER_APPROVED:'Letter approved', LETTER_REJECTED:'Letter rejected', WORKFLOW_TERMINATED:'Workflow terminated' }
export function NotificationsPage() {
  const cache = useQueryClient()
  const [page, setPage] = useState(0)
  const [unread, setUnread] = useState(false)
  const query = useQuery({ queryKey: ['notifications', page, unread], refetchOnWindowFocus: true, queryFn: () => api.get<Page<Notice>>('/me/notifications', { params: { page, unread: unread ? true : undefined } }).then(r => r.data) })
  const mark = useMutation({ meta: { successMessage: 'Notification marked as read' }, mutationFn: (id: string) => api.post('/me/notifications/' + id + '/read'), onSuccess: () => cache.invalidateQueries({ queryKey: ['notifications'] }) })
  return <><PageHeader title="Notifications" actions={<Button variant={unread ? 'primary' : 'secondary'} onClick={() => { setUnread(value => !value); setPage(0) }}>{unread ? 'Show all' : 'Unread only'}</Button>} /><Panel>
    <QueryState pending={query.isPending} error={query.error} retry={() => void query.refetch()}>{query.data && <>
      <DataTable label="Notifications" rows={query.data.items} rowKey={n => n.id} columns={[
        { id:'event', label:'Event', render:n => <Link to={'/letters/' + n.letterId} className="font-medium text-primary hover:underline">{eventLabels[n.eventKey] || n.eventKey.replaceAll('_',' ')}</Link> },
        { id:'date', label:'Received', render:n => formatDate(n.createdAt) },
        { id:'state', label:'Status', render:n => <StatusBadge tone={n.readAt ? 'neutral' : 'info'}>{n.readAt ? 'Read' : 'Unread'}</StatusBadge> },
        { id:'action', label:'Action', className:'text-right', render:n => !n.readAt && <Button disabled={mark.isPending} onClick={() => mark.mutate(n.id)}>Mark read</Button> },
      ]} /><Pagination {...query.data} onChange={setPage} />
    </>}</QueryState><div className="px-3"><ErrorMessage error={mark.error} /></div>
  </Panel></>
}
