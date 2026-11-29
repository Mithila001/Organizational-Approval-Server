import { PageHeader, Panel, State } from './ui'

export function PendingPage({ title }: { title: string }) {
  return <><PageHeader title={title} /><Panel><State title="Not implemented yet" /></Panel></>
}
