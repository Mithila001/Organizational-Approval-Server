import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { parseEnv } from 'node:util'
import { defineConfig } from 'vite'

export default defineConfig(({ mode, command }) => {
  const profile = mode === 'development' ? 'dev' : mode === 'production' ? 'prod' : mode
  if (!['dev', 'demo', 'prod'].includes(profile)) {
    throw new Error('Select Vite mode dev, demo or prod.')
  }
  const envPath = fileURLToPath(new URL('../.env.' + profile, import.meta.url))
  const exists = existsSync(envPath)
  const env = exists ? parseEnv(readFileSync(envPath, 'utf8')) : {}
  // Deployment builds use the relative API path. Only native Dev reads runtime client settings.
  if (command === 'serve' && profile === 'dev') {
    for (const key of ['OAS_PROFILE', 'OAS_API_PORT', 'OAS_FRONTEND_PORT', 'OAS_API_PROXY_TARGET',
      'VITE_API_BASE_URL', 'OAS_DEV_SEED_PASSWORD', 'OAS_BOOTSTRAP_USERNAME', 'OAS_BOOTSTRAP_DISPLAY_NAME']) {
      if (process.env[key] !== undefined) env[key] = process.env[key]
    }
    if (env.OAS_PROFILE && env.OAS_PROFILE !== profile) {
      throw new Error('OAS_PROFILE must match the Vite runtime profile.')
    }
  }
  // The account picker is compiled only into the loopback development server.
  // Never expose a runtime account list or embed shared credentials in a deployment build.
  const proxyTarget = env.OAS_API_PROXY_TARGET || ('http://127.0.0.1:' + (env.OAS_API_PORT || '8080'))
  const localApi = (env.VITE_API_BASE_URL || '/api/v1') === '/api/v1'
    && ['127.0.0.1', 'localhost', '[::1]'].includes(new URL(proxyTarget).hostname)
  let quickLogin: { organization: string; password: string; groups: { role: string; accounts: { username: string; displayName: string; unit: string; password?: string }[] }[]; manual?: { password: string; groups: { role: string; accounts: { username: string; displayName: string; unit: string; password?: string }[] }[] } } | null = null
  if (command === 'serve' && profile === 'dev' && localApi && env.OAS_DEV_SEED_PASSWORD) {
    const fixture = JSON.parse(readFileSync(new URL('../server/config/dev-organization.seed.json', import.meta.url), 'utf8')) as {
      organization: { name: string }
      roles: { key: string; name: string }[]
      units: { key: string; name: string }[]
      employees: { username: string; displayName: string; role: string; unit: string }[]
    }
    quickLogin = {
      organization: fixture.organization.name,
      password: env.OAS_DEV_SEED_PASSWORD,
      groups: [
        { role: 'Super User', accounts: [{ username: env.OAS_BOOTSTRAP_USERNAME || 'system', displayName: env.OAS_BOOTSTRAP_DISPLAY_NAME || 'Administrator', unit: 'Protected account' }] },
        ...fixture.roles.map(role => ({
          role: role.name,
          accounts: fixture.employees.filter(employee => employee.role === role.key).map(employee => ({
            username: employee.username, displayName: employee.displayName,
            unit: fixture.units.find(unit => unit.key === employee.unit)?.name || employee.unit,
          })),
        })),
      ],
    }
    const manualPath = fileURLToPath(new URL('../.env.m1.json', import.meta.url))
    if (existsSync(manualPath)) quickLogin.manual = JSON.parse(readFileSync(manualPath, 'utf8'))
  }
  return {
    envDir: false,
    define: {
      'import.meta.env.VITE_API_BASE_URL': JSON.stringify(command === 'serve' && profile === 'dev' ? env.VITE_API_BASE_URL || '/api/v1' : '/api/v1'),
      'import.meta.env.VITE_DEV_LOGIN': JSON.stringify(quickLogin),
    },
    plugins: [react(), tailwindcss()],
    server: {
      host: '127.0.0.1',
      port: Number(env.OAS_FRONTEND_PORT || 5173),
      strictPort: true,
      proxy: {
        '/api/v1': {
          target: proxyTarget,
          changeOrigin: true,
        },
      },
    },
  }
})
