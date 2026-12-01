import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'
import { defineConfig, loadEnv } from 'vite'

const envDir = fileURLToPath(new URL('..', import.meta.url))

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, envDir, 'OAS_')
  return {
    envDir,
    plugins: [react(), tailwindcss()],
    server: {
      host: '127.0.0.1',
      port: Number(env.OAS_DEV_FRONTEND_PORT || 5173),
      strictPort: true,
      proxy: {
        '/api/v1': {
          target: env.OAS_API_PROXY_TARGET || ('http://127.0.0.1:' + (env.OAS_DEV_API_PORT || '8080')),
          changeOrigin: true,
        },
      },
    },
  }
})
