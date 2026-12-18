import react from '@vitejs/plugin-react'
import { configDefaults, defineConfig } from 'vitest/config'
import { loadEnv } from 'vite'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '')
  return {
    plugins: [react()],
    server: {
      // 本地开发把业务 API 代理到 Spring Boot（D-004：业务数据全部经后端）。
      proxy: {
        '/api': {
          target: env.VITE_API_PROXY_TARGET ?? 'http://127.0.0.1:8080',
          changeOrigin: true,
        },
      },
    },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      // e2e 由 Playwright 运行（需要浏览器），不要被 Vitest 当成单元测试收集。
      exclude: [...configDefaults.exclude, 'e2e/**', 'test-results/**', 'playwright-report/**'],
    },
  }
})
