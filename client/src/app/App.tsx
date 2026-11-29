import { lazy, Suspense } from 'react'
import { BrowserRouter } from 'react-router-dom'
import { useTheme } from '../styles/useTheme'
import { State } from '../components/ui'

const AuthenticatedApp = lazy(() => import('./AuthenticatedApp'))

export function App() {
  const theme = useTheme()
  return <BrowserRouter><Suspense fallback={<State title="Loading application" loading />}>
    <AuthenticatedApp theme={theme} />
  </Suspense></BrowserRouter>
}
