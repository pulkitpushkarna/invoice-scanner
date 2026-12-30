import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const backend = process.env.BACKEND_URL ?? 'http://127.0.0.1:8080'

// The backend is reached through this server, so the browser sees one site: no CORS, and the sign-in
// cookie is a first-party one. The Host header must stay as it is, or the backend's redirects would
// leave this address.
const proxy = { target: backend, changeOrigin: false }

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': proxy,
      '/oauth2': proxy,
      '/logout': proxy,
      '/login': {
        ...proxy,
        // This app shows the sign-in page; only its form and CSRF token come from the backend.
        bypass: (req) => (req.method === 'GET' && !req.url?.startsWith('/login/csrf') ? '/index.html' : undefined),
      },
    },
  },
})
