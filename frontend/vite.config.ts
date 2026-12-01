import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [vue()],
  server: {
    proxy: {
      '/api': process.env.WXILINK_API_PROXY ?? 'http://localhost:8080',
    },
  },
})
