import { expect, test } from '@playwright/test'
import fs from 'node:fs'

const MAILPIT_URL = 'http://127.0.0.1:54324'
const SUPABASE_URL = 'http://127.0.0.1:54321'
const PASSWORD = 'Passw0rd!123'
const NEW_PASSWORD = 'NewPassw0rd!456'

function localPublishableKey(): string {
  const source = fs.readFileSync('src/lib/supabase.ts', 'utf8')
  const match = source.match(/sb_publishable_[A-Za-z0-9_]+/)
  if (!match) throw new Error('local Supabase publishable key not found')
  return match[0]
}

async function waitForOtp(email: string, subjectIncludes: string): Promise<string> {
  for (let attempt = 0; attempt < 30; attempt += 1) {
    const response = await fetch(`${MAILPIT_URL}/api/v1/messages?limit=50`)
    if (response.ok) {
      const data = (await response.json()) as {
        messages?: Array<{ ID: string; Subject?: string; To?: Array<{ Address?: string }> }>
      }
      const candidates = (data.messages ?? []).filter(
        (message) =>
          (message.Subject ?? '').includes(subjectIncludes) &&
          (message.To ?? []).some(
            (to) => (to.Address ?? '').toLowerCase() === email.toLowerCase(),
          ),
      )
      const message = candidates[0]
      if (message) {
        const detail = (await (
          await fetch(`${MAILPIT_URL}/api/v1/message/${message.ID}`)
        ).json()) as { Text?: string; HTML?: string }
        const code = `${detail.Text ?? ''}\n${detail.HTML ?? ''}`.match(/(\d{6})/)?.[1]
        if (code) return code
      }
    }
    await new Promise((resolve) => setTimeout(resolve, 500))
  }
  throw new Error(`未在 Mailpit 中找到 ${email} 的验证码`)
}

async function signUpAndVerify(email: string, password: string): Promise<void> {
  const key = localPublishableKey()
  const signup = await fetch(`${SUPABASE_URL}/auth/v1/signup`, {
    method: 'POST',
    headers: { apikey: key, 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })
  if (!signup.ok) throw new Error(`signup failed: ${signup.status}`)
  const code = await waitForOtp(email, '请验证')
  const verify = await fetch(`${SUPABASE_URL}/auth/v1/verify`, {
    method: 'POST',
    headers: { apikey: key, 'content-type': 'application/json' },
    body: JSON.stringify({ type: 'signup', email, token: code }),
  })
  if (!verify.ok) throw new Error(`verify failed: ${verify.status}`)
}

async function openLogin(page: import('@playwright/test').Page) {
  await page.goto('/')
  await page.getByRole('button', { name: '登录 / 注册' }).click()
}

test.describe('认证页面（移动端视口）', () => {
  test('展示登录页并校验邮箱格式', async ({ page }) => {
    await openLogin(page)

    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await expect(page.getByText('慢慢游 · 轻量旅行')).toBeVisible()

    await page.getByLabel('邮箱').fill('not-an-email')
    await page.getByLabel('密码').fill(PASSWORD)
    await page.getByRole('button', { name: '登录' }).click()

    await expect(page.getByRole('alert')).toHaveText('请输入正确的邮箱地址')
    await page.screenshot({ path: 'test-results/auth-page.png', fullPage: true })
  })

  test('登录失败时显示统一错误提示', async ({ page }) => {
    await openLogin(page)

    await page.getByLabel('邮箱').fill(`e2e-nonexistent-${Date.now()}@example.com`)
    await page.getByLabel('密码').fill(PASSWORD)
    await page.getByRole('button', { name: '登录' }).click()

    await expect(page.getByRole('alert')).toHaveText('邮箱或密码不正确', { timeout: 15_000 })
  })

  test('注册模式校验两次密码一致', async ({ page }) => {
    await openLogin(page)
    await page.getByRole('button', { name: '还没有账号？去注册' }).click()

    await page.getByLabel('邮箱').fill('e2e-register@example.com')
    await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
    await page.getByLabel('确认密码').fill('Passw0rd!999')
    await page.getByRole('button', { name: '注册' }).click()

    await expect(page.getByRole('alert')).toHaveText('两次输入的密码不一致')
  })

  test('注册后使用邮件 OTP 完成验证并登录', async ({ page }) => {
    test.setTimeout(60_000)
    const email = `e2e-signup-${Date.now()}@example.com`

    await openLogin(page)
    await page.getByRole('button', { name: '还没有账号？去注册' }).click()
    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
    await page.getByLabel('确认密码').fill(PASSWORD)
    await page.getByRole('button', { name: '注册' }).click()

    await expect(page.getByRole('heading', { name: '验证邮箱' })).toBeVisible()
    expect(page.getByRole('status')).toHaveText(/注册成功/)

    const code = await waitForOtp(email, '请验证')
    await page.getByLabel('验证码').fill(code)
    await page.getByRole('button', { name: '完成验证' }).click()

    await expect(page.getByRole('navigation', { name: '主导航' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('新建旅程')).toBeVisible()
  })

  test('忘记密码后使用邮件 OTP 重置并登录', async ({ page }) => {
    test.setTimeout(60_000)
    const email = `e2e-reset-${Date.now()}@example.com`
    await signUpAndVerify(email, PASSWORD)

    await openLogin(page)
    await page.getByRole('button', { name: '忘记密码？' }).click()
    await page.getByLabel('邮箱').fill(email)
    await page.getByRole('button', { name: '发送验证码' }).click()

    await expect(page.getByRole('heading', { name: '重置密码' })).toBeVisible()
    const code = await waitForOtp(email, '重置密码')
    await page.getByLabel('验证码').fill(code)
    await page.getByLabel('新密码', { exact: true }).fill(NEW_PASSWORD)
    await page.getByLabel('确认新密码').fill(NEW_PASSWORD)
    await page.getByRole('button', { name: '设置新密码' }).click()

    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await expect(page.getByRole('status')).toHaveText('密码已重置，请使用新密码登录。')

    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码').fill(NEW_PASSWORD)
    await page.getByRole('button', { name: '登录' }).click()
    await expect(page.getByRole('navigation', { name: '主导航' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByText('新建旅程')).toBeVisible()
  })
})
