import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// base '/' + 默认 dist 输出，由 FastAPI StaticFiles(html=True) 托管根路径
export default defineConfig({
  plugins: [vue()],
  base: '/',
  build: {
    outDir: 'dist',
    emptyOutDir: true
  },
  server: {
    proxy: {
      '/api': 'http://127.0.0.1:8080'
    }
  }
})
