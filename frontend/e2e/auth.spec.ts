import { expect, test } from '@playwright/test'

test.describe('认证页面（移动端视口）', () => {
  test('展示登录页并校验邮箱格式', async ({ page }) => {
    await page.goto('/')

    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await expect(page.getByText('慢慢游 · 轻量旅行')).toBeVisible()

    await page.getByLabel('邮箱').fill('not-an-email')
    await page.getByLabel('密码').fill('Passw0rd!123')
    await page.getByRole('button', { name: '登录' }).click()

    await expect(page.getByRole('alert')).toHaveText('请输入正确的邮箱地址')
    await page.screenshot({ path: 'test-results/auth-page.png', fullPage: true })
  })

  test('登录失败时显示统一错误提示', async ({ page }) => {
    await page.goto('/')

    await page.getByLabel('邮箱').fill(`e2e-nonexistent-${Date.now()}@example.com`)
    await page.getByLabel('密码').fill('Passw0rd!123')
    await page.getByRole('button', { name: '登录' }).click()

    await expect(page.getByRole('alert')).toHaveText('邮箱或密码不正确', { timeout: 15_000 })
  })

  test('注册模式校验两次密码一致', async ({ page }) => {
    await page.goto('/')
    await page.getByRole('button', { name: '还没有账号？去注册' }).click()

    await page.getByLabel('邮箱').fill('e2e-register@example.com')
    await page.getByLabel('密码', { exact: true }).fill('Passw0rd!123')
    await page.getByLabel('确认密码').fill('Passw0rd!999')
    await page.getByRole('button', { name: '注册' }).click()

    await expect(page.getByRole('alert')).toHaveText('两次输入的密码不一致')
  })
})
