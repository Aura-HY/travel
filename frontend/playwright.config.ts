import { defineConfig } from '@playwright/test'

const port = process.env.AITRAVEL_E2E_PORT ?? '5173'
const baseURL = `http://127.0.0.1:${port}`

export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  reporter: [['list']],
  use: {
    baseURL,
    channel: 'msedge',
    viewport: { width: 390, height: 844 },
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  webServer: {
    command: `npm run dev -- --host 127.0.0.1 --port ${port} --strictPort${process.env.AITRAVEL_E2E_PORT ? ' --bypass-lock' : ''}`,
    url: baseURL,
    reuseExistingServer: !process.env.AITRAVEL_E2E_PORT,
    timeout: 60_000,
  },
})
