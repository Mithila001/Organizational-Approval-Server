import { lazy, Suspense } from 'react'
import { createBrowserRouter, RouterProvider } from 'react-router-dom'
import { App as AntApp, ConfigProvider, theme as antTheme } from 'antd'
import { useTheme } from '../styles/useTheme'
import { palettes } from '../styles/palette'
import { State } from '../components/ui'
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
    fontFamily: 'Segoe UI, system-ui, sans-serif', fontSize: 15, controlHeight: 36, borderRadius: 6,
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

const router = createBrowserRouter([{ path: '*', element: <AppRoot /> }])
export function App() { return <RouterProvider router={router} /> }
