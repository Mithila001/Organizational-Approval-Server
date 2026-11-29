import { lazy, Suspense } from 'react'
import { BrowserRouter } from 'react-router-dom'
import { useTheme } from '../styles/useTheme'
import { State } from '../components/ui'

// Never mount the preview router or fixtures in a production build.
const PreviewApp = import.meta.env.DEV ? lazy(() => import('../dev/PreviewApp')) : null

export function App() {
  const theme = useTheme()

  if (!PreviewApp) {
    return <main className="grid min-h-screen place-items-center p-6">
      <State title="Application setup incomplete" description="Sign-in and authenticated application routes are not connected yet." />
    </main>
  }

  return <BrowserRouter>
    <Suspense fallback={<State title="Loading application" loading />}>
      <PreviewApp theme={theme} />
    </Suspense>
  </BrowserRouter>
}
