import { lazy, Suspense } from 'react'
import { createBrowserRouter, RouterProvider } from 'react-router-dom'
import { App as AntApp, ConfigProvider, theme as antTheme } from 'antd'
import { useTheme } from '../styles/useTheme'
import { State } from '../components/ui'
import { ToastViewport } from '../components/ToastViewport'

const AuthenticatedApp = lazy(() => import('./AuthenticatedApp'))

function AppRoot() {
  const theme = useTheme()
  const dark = theme.theme === 'dark'
  return <ConfigProvider theme={{ algorithm: [dark ? antTheme.darkAlgorithm : antTheme.defaultAlgorithm, antTheme.compactAlgorithm], token: {
    colorPrimary: dark ? '#82acdf' : '#2c619b', colorBgLayout: dark ? '#192331' : '#edf2f7',
    colorBgContainer: dark ? '#243142' : '#fdfefe', colorBgElevated: dark ? '#243142' : '#fdfefe',
    colorBorder: dark ? '#3d4e62' : '#ced9e6', colorText: dark ? '#e2e8f0' : '#24364c',
    colorTextSecondary: dark ? '#aab9cc' : '#536479', colorSuccess: dark ? '#8acba6' : '#246e4b',
    colorWarning: dark ? '#e4ba72' : '#815a16', colorError: dark ? '#f4a1a1' : '#a63434',
    colorTextLightSolid: dark ? '#142539' : '#ffffff',
    fontFamily: 'Segoe UI, system-ui, sans-serif', fontSize: 15, controlHeight: 36, borderRadius: 6,
  } }}><AntApp notification={{stack:false}}><ToastViewport/><Suspense fallback={<State title="Loading application" loading />}>
    <AuthenticatedApp theme={theme} />
  </Suspense></AntApp></ConfigProvider>
}

const router = createBrowserRouter([{ path: '*', element: <AppRoot /> }])
export function App() { return <RouterProvider router={router} /> }
