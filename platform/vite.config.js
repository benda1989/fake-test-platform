import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  // Prevent a full page reload when an editor opens for the first time in dev.
  optimizeDeps: {
    include: [
      '@tiptap/pm/state',
      '@tiptap/vue-3',
      '@tiptap/starter-kit',
      '@tiptap/extension-image',
      '@tiptap/extension-table',
      'dompurify',
    ],
  },
  server: {
    host: process.env.WEB_HOST || '127.0.0.1',
    port: Number(process.env.WEB_PORT || 3106),
    strictPort: true,
    headers:
      process.env.COMMUNITY_E2E === '1' && process.env.COMMUNITY_BACKEND === (process.env.COMMUNITY_R6_TEST === '1' ? 'http://127.0.0.1:18166' : 'http://127.0.0.1:18086')
        ? { 'X-Community-E2E': 'isolated' }
        : {},
    proxy: { '/jeecg-boot': process.env.COMMUNITY_BACKEND || 'http://127.0.0.1:8086' },
  },
})
