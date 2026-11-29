import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Input, PageHeader, Panel } from '../../components/ui'
import { previewTasks, taskKinds } from '../../dev/fixtures'
import { TaskTable } from './TaskTable'

export function WorkQueuePage() {
  const [params, setParams] = useSearchParams()
  const [search, setSearch] = useState('')
  const kind = params.get('kind')
  const selected = taskKinds.find(item => item.id === kind)?.id ?? 'ALL'
  const query = search.trim().toLowerCase()
  const tasks = previewTasks.filter(task =>
    (selected === 'ALL' || selected === task.kind) &&
    (task.title + ' ' + task.workflow).toLowerCase().includes(query),
  )

  return <>
    <PageHeader title="Work Queue" />
    <Panel>
      <div className="flex flex-wrap items-end justify-between gap-3 p-3">
        <div className="flex flex-wrap gap-1" role="group" aria-label="Filter by task kind">
          {[{ id: 'ALL', label: 'All' }, ...taskKinds].map(item => <button type="button" key={item.id} aria-pressed={selected === item.id}
            className={'min-h-9 rounded-md px-3 text-sm font-medium ' + (selected === item.id ? 'bg-primary-soft text-primary' : 'text-muted hover:bg-hover')}
            onClick={() => setParams(item.id === 'ALL' ? {} : { kind: item.id })}>{item.label}</button>)}
        </div>
        <div className="w-full sm:w-64"><Input label="Search" value={search} onChange={event => setSearch(event.target.value)} placeholder="Letter or workflow" /></div>
      </div>
      <TaskTable tasks={tasks} />
      <div className="border-t border-line px-3 py-2 text-xs text-muted">{tasks.length} work items</div>
    </Panel>
  </>
}
