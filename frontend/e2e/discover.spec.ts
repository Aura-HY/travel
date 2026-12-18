import { expect, test } from '@playwright/test'

test.describe('发现页（移动端）', () => {
  test('游客可以浏览、按地点筛选并搜索', async ({ page }) => {
    await page.goto('/')

    await expect(page.getByRole('heading', { name: '发现' })).toBeVisible()
    await expect(page.locator('.note-card:not(.note-card--skeleton)').first()).toBeVisible({ timeout: 20_000 })

    const locationButton = page.locator('.city-chips button').nth(1)
    const location = (await locationButton.textContent())?.trim() ?? ''
    await locationButton.click()
    await expect(page.locator('.note-card .note-meta').first()).toContainText(location, { timeout: 15_000 })

    await page.getByLabel('搜索旅行笔记').fill('zzz-no-such-note-xyz')
    await page.getByRole('button', { name: '搜索' }).click()
    await expect(page.getByRole('heading', { name: '没有匹配的笔记' })).toBeVisible({ timeout: 15_000 })

    await page.getByRole('button', { name: '重置筛选' }).click()
    await expect(page.locator('.note-card:not(.note-card--skeleton)').first()).toBeVisible({ timeout: 15_000 })

    const firstCard = page.locator('.note-card:not(.note-card--skeleton)').first()
    const firstTitle = (await firstCard.locator('h2').textContent())?.trim() ?? ''
    await firstCard.click()
    await expect(page.getByRole('heading', { name: firstTitle })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('button', { name: '← 返回' })).toBeVisible()

    await page.getByRole('button', { name: '← 返回' }).click()
    await expect(page.getByRole('heading', { name: '发现' })).toBeVisible({ timeout: 15_000 })

    await page.screenshot({ path: 'test-results/discover.png', fullPage: true })
  })
})
