import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { Plus } from 'lucide-react'
import { useAuth } from '../../auth/AuthContext'
import { Button } from '../../components/ui'
import { ErrorMessage } from '../../components/QueryState'
import { letterApi } from './api'

export function NewLetterButton() {
  const { profile } = useAuth()
  const cache = useQueryClient()
  const navigate = useNavigate()
  const create = useMutation({ meta: { successMessage: 'Draft created' }, mutationFn: letterApi.create, onSuccess: letter => {
    cache.setQueryData(['letters', letter.id], letter)
    void cache.invalidateQueries({ queryKey: ['letters', 'list'] }); void cache.invalidateQueries({ queryKey: ['work-queue'] })
    navigate('/letters/' + letter.id)
  } })
  if (!profile?.capabilities.includes('letter.create')) return null
  return <div className="flex flex-wrap items-center gap-2"><ErrorMessage error={create.error} /><Button variant="primary" loading={create.isPending} onClick={() => create.mutate()}><Plus size={16} /> New Letter</Button></div>
}
