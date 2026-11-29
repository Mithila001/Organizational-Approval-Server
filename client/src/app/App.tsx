import { lazy, Suspense } from 'react'
import { BrowserRouter } from 'react-router-dom'
import { useTheme } from '../styles/useTheme'
import { State } from '../components/ui'

const PreviewApp = import.meta.env.DEV && import.meta.env.VITE_DEV_PREVIEW === 'true' ? lazy(() => import('../dev/PreviewApp')) : null
const AuthenticatedApp = lazy(() => import('./AuthenticatedApp'))

export function App() {
  const theme = useTheme()
  return <BrowserRouter><Suspense fallback={<State title="Loading application" loading />}>
    {PreviewApp ? <PreviewApp theme={theme} /> : <AuthenticatedApp theme={theme} />}
  </Suspense></BrowserRouter>
}
