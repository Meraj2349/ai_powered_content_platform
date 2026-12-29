import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // Same-origin API in development, as in the bundled production build
    proxy: { '/api': 'http://localhost:8080' },
  },
})
