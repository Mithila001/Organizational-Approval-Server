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
  // Read exactly one file. Never merge a plain .env, .env.local or client config.
  const exists = existsSync(envPath)
  if (!exists && command === 'serve') {
    throw new Error('Missing root .env.' + profile + '. Copy .env.example or run scripts/setup.ps1 for development.')
  }
  // CI can build the public client without a deployment secret file.
  const env = exists ? parseEnv(readFileSync(envPath, 'utf8')) : {}
  if (exists && env.OAS_PROFILE !== profile) {
    throw new Error('OAS_PROFILE must match .env.' + profile)
  }
  return {
    envDir: false,
    define: {
      'import.meta.env.VITE_API_BASE_URL': JSON.stringify(env.VITE_API_BASE_URL || '/api/v1'),
    },
    plugins: [react(), tailwindcss()],
    server: {
      host: '127.0.0.1',
      port: Number(env.OAS_FRONTEND_PORT || 5173),
      strictPort: true,
      proxy: {
        '/api/v1': {
          target: env.OAS_API_PROXY_TARGET || ('http://127.0.0.1:' + (env.OAS_API_PORT || '8080')),
          changeOrigin: true,
        },
      },
    },
  }
})
