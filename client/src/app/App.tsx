import { lazy, Suspense } from 'react'
import { createBrowserRouter, Link, RouterProvider } from 'react-router-dom'
import { App as AntApp, ConfigProvider, theme as antTheme } from 'antd'
import { useTheme } from '../styles/useTheme'
import { palettes } from '../styles/palette'
import { Button, State } from '../components/ui'
import { ToastViewport } from '../components/ToastViewport'

const AuthenticatedApp = lazy(() => import('./AuthenticatedApp'))

function AppRoot() {
  const theme = useTheme()
  const dark = theme.theme === 'dark'
  const palette = palettes[theme.theme]
  return <ConfigProvider theme={{ algorithm: [dark ? antTheme.darkAlgorithm : antTheme.defaultAlgorithm, antTheme.compactAlgorithm], token: {
    colorPrimary: palette['primary-action'], colorBgLayout: palette.page,
    colorBgContainer: palette.surface, colorBgElevated: dark ? palette['muted-surface'] : palette.surface,
    colorBorder: palette['control-border'], colorText: palette.text,
    colorTextSecondary: palette.muted, colorSuccess: palette.success,
    colorWarning: palette.warning, colorError: palette.danger,
    colorTextLightSolid: palette['on-primary'],
    colorInfo: palette.primary, colorLink: palette.primary, colorLinkHover: palette['primary-hover'],
    colorPrimaryHover: palette['primary-action-hover'], colorPrimaryActive: palette['primary-action-active'],
    colorPrimaryBg: palette['primary-soft'], colorBorderSecondary: palette.border,
    colorSuccessBg: palette['success-soft'], colorWarningBg: palette['warning-soft'], colorErrorBg: palette['danger-soft'],
    ...(dark ? {
      colorPrimaryText: palette.primary, colorPrimaryTextHover: palette['primary-hover'], colorPrimaryTextActive: palette.primary,
      colorPrimaryBorder: palette['control-border'], colorPrimaryBorderHover: palette.primary,
      colorPrimaryBgHover: palette.hover, colorLinkActive: palette.primary,
      controlOutline: palette['primary-soft'],
    } : {}),
    fontFamily: 'Segoe UI, system-ui, sans-serif', fontSize: {compact:14,balanced:15,larger:16}[theme.textSize], controlHeight: 36, borderRadius: 6,
  }, components: {
    ...(dark ? { Button: {
      defaultHoverColor: palette.primary, defaultHoverBorderColor: palette.primary,
      defaultActiveColor: palette.primary, defaultActiveBorderColor: palette.primary,
    } } : {}),
    Table: {
      headerBg: palette['muted-surface'], headerColor: palette.muted,
      borderColor: palette.divider, headerSplitColor: palette.divider, rowHoverBg: palette.hover,
    },
  } }}><AntApp notification={{stack:false}}><ToastViewport/><Suspense fallback={<State title="Loading application" loading />}>
    <AuthenticatedApp theme={theme} />
  </Suspense></AntApp></ConfigProvider>
}

function RouteFailure() {
  return <main className="min-h-screen flex items-center justify-center p-6">
    <State title="Unable to display this page" description="An unexpected error occurred. Reload the page to retry. Unsaved workflow changes may be available for recovery."
      action={<div className="flex flex-wrap justify-center items-center gap-3"><Button variant="primary" onClick={()=>window.location.reload()}>Reload page</Button><Link to="/workflows" className="font-medium text-primary">Workflows</Link></div>}/>
  </main>
}
const router = createBrowserRouter([{ path: '*', element: <AppRoot />, errorElement: <RouteFailure /> }])
export function App() { return <RouterProvider router={router} /> }
