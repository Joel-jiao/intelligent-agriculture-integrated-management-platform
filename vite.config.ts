import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    vueDevTools(),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  // 开发代理：前端默认以 /api/v1 为接口前缀（见 src/api/http.ts），
  // 由 Vite 转发到 Spring Boot（默认 3001），避免跨域与端口不一致。
  server: {
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:3001',
        changeOrigin: true,
      },
      // WebRTC/WHEP 信令：去掉 /webrtc 前缀后转发到 MediaMTX
      '/webrtc': {
        target: 'http://127.0.0.1:8889',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/webrtc/, ''),
      },
    },
  },
})
