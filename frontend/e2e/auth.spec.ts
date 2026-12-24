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

async function createIsolationTrip(page: import('@playwright/test').Page, twoPoints = false) {
  await page.getByRole('button', { name: 'AI规划' }).click()
  await page.getByLabel('旅行需求').fill('杭州一天')
  await page.route('**/api/planning/messages', async (route) => {
    await route.fulfill({ status: 200, json: {
      reply: '杭州一天慢游',
      conditions: { destination: '杭州', days: 1, transport: '步行', date: null, budget: null, interests: null },
      kind: 'itinerary', sources: [],
      plan: { destination: '杭州', days: 1, transport: '步行', dayPlans: [
        { day: 1, items: [{ title: '西湖', detail: '湖边散步', noteId: null }, ...(twoPoints ? [{ title: '灵隐寺', detail: '慢慢逛', noteId: null }] : [])] },
      ] },
      tips: ['出发前请核验开放时间与票价。'], notice: null, options: [],
    } })
  }, { times: 1 })
  await page.getByRole('button', { name: '发送', exact: true }).click()
  await expect(page.getByText('杭州一天慢游')).toBeVisible()
  const lifecycleResponse = page.waitForResponse((response) => /\/api\/trips\/\d+\/lifecycle$/.test(response.url()))
  await page.getByRole('button', { name: '保存行程' }).click()
  await expect(page.getByRole('heading', { name: '杭州 1 天行程' })).toBeVisible()
  return lifecycleResponse
}

test.describe('认证页面（移动端视口）', () => {
  test('首页真实行程入口与快捷记账', async ({ page }) => {
    test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''), '需要隔离本地环境')
    test.setTimeout(90_000)
    const email = `e2e-home-${Date.now()}@example.com`
    await signUpAndVerify(email, PASSWORD)
    await openLogin(page)
    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码').fill(PASSWORD)
    await page.getByRole('button', { name: '登录', exact: true }).click()
    await expect(page.getByRole('button', { name: /新建旅程/ })).toBeVisible()
    await page.getByRole('button', { name: /新建旅程/ }).click()
    await expect(page.getByRole('heading', { name: 'AI 规划' })).toBeVisible()
    await page.getByRole('button', { name: '首页', exact: true }).click()
    await page.getByRole('button', { name: /查看全部/ }).click()
    await expect(page.getByRole('heading', { name: '已存行程' })).toBeVisible()
    await page.getByRole('button', { name: '去规划行程' }).click()
    await createIsolationTrip(page)
    await page.getByRole('button', { name: '← 返回', exact: true }).click()
    // Add a second list item to exercise selection; the chosen trip and ledger remain real local data.
    await page.route(/\/api\/trips$/, async (route) => {
      if (route.request().method() !== 'GET') return route.continue()
      const response = await route.fetch()
      const items = await response.json() as Array<{ id: number; title: string }>
      await route.fulfill({ response, json: [{ ...items[0], id: -1, title: '另一段旅程' }, ...items] })
    })
    await page.getByRole('button', { name: '首页', exact: true }).click()
    await expect(page.getByRole('button', { name: /另一段旅程/ })).toBeVisible()
    await page.getByRole('button', { name: /记一笔/ }).click()
    await expect(page.getByRole('heading', { name: '选择行程' })).toBeVisible()
    await page.locator('.trip-card').filter({ hasText: '杭州 1 天行程' }).getByRole('button', { name: '选择' }).click()
    await expect(page.getByRole('heading', { name: '旅行账本' })).toBeVisible()
  })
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

  test('游客点赞登录后回到笔记，完成点赞、收藏和评论', async ({ page }) => {
    test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''),
      '需要显式启用隔离本地后端的数据库写操作测试')
    test.setTimeout(60_000)
    const email = `e2e-note-${Date.now()}@example.com`
    await signUpAndVerify(email, PASSWORD)
    await page.goto('/')

    const city = page.locator('.city-chips button').nth(1)
    const cityName = (await city.textContent())?.trim() ?? ''
    await city.click()
    const card = page.locator('.note-card:not(.note-card--skeleton)').first()
    await expect(card.locator('.note-meta')).toContainText(cityName)
    const noteTitle = (await card.locator('h2').textContent())?.trim() ?? ''
    await card.click()
    const like = page.getByRole('button', { name: /^点赞 \d+$/ })
    await expect(like).toBeVisible()
    const initialLikes = Number((await like.textContent())?.match(/\d+/)?.[0])

    const commentAction = page.getByRole('button', { name: /^评论 \d+$/ })
    await commentAction.click()
    await expect(page.getByRole('heading', { name: /^评论 \d+$/ })).toBeVisible()
    await expect(page.getByRole('button', { name: '登录后发表评论' })).toBeVisible()
    await expect(page.getByRole('button', { name: '删除', exact: true })).toHaveCount(0)

    await like.click()
    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await page.getByRole('button', { name: '← 先逛逛' }).click()
    await expect(page.getByRole('heading', { name: noteTitle })).toBeVisible()
    await expect(like).toHaveText(`点赞 ${initialLikes}`)

    await like.click()
    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码').fill(PASSWORD)
    await page.getByRole('button', { name: '登录' }).click()
    await expect(page.getByRole('heading', { name: noteTitle })).toBeVisible()
    await expect(like).toHaveText(`点赞 ${initialLikes}`)
    await like.click()
    await expect(page.getByRole('button', { name: `已赞 ${initialLikes + 1}` })).toHaveAttribute('aria-pressed', 'true')

    const favorite = page.getByRole('button', { name: /^收藏 \d+$/ })
    const initialFavorites = Number((await favorite.textContent())?.match(/\d+/)?.[0])
    await favorite.click()
    await expect(page.getByRole('button', { name: `已收藏 ${initialFavorites + 1}` })).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByText('已保存到「未分类」')).toBeVisible()
    await page.getByRole('button', { name: `已收藏 ${initialFavorites + 1}` }).click()
    await expect(favorite).toHaveText(`收藏 ${initialFavorites}`)

    const textbox = page.getByRole('textbox', { name: '写下你的旅行感受' })
    const send = page.getByRole('button', { name: '发表评论' })
    const initialComments = Number((await commentAction.textContent())?.match(/\d+/)?.[0])
    await textbox.fill('   ')
    await expect(send).toBeDisabled()
    await textbox.fill('旅'.repeat(301))
    await expect(send).toBeDisabled()
    const comment = '这条慢慢游评论用于本地交互验证。'
    await textbox.fill(`  ${comment}  `)
    await page.route('**/api/notes/*/comments', async (route) => {
      await route.fulfill({ status: 503, json: { message: '操作未完成，请重试' } })
    }, { times: 1 })
    await send.click()
    await expect(page.getByRole('alert')).toHaveText('操作未完成，请重试')
    await expect(textbox).toHaveValue(`  ${comment}  `)
    await send.click()
    await expect(page.locator('.comment-list .comment-item').first()).toContainText(comment)
    await expect(textbox).toHaveValue('')
    await expect(send).toBeVisible()
    await expect(commentAction).toHaveText(`评论 ${initialComments + 1}`)
    await page.screenshot({ path: 'test-results/note-interactions.png', fullPage: true })

    const ownComment = page.locator('.comment-item').filter({ hasText: comment })
    page.once('dialog', (dialog) => dialog.dismiss())
    await ownComment.getByRole('button', { name: '删除' }).click()
    await expect(ownComment).toBeVisible()
    page.once('dialog', (dialog) => dialog.accept())
    await ownComment.getByRole('button', { name: '删除' }).click()
    await expect(ownComment).toHaveCount(0)
    await expect(commentAction).toHaveText(`评论 ${initialComments}`)

    await page.getByRole('button', { name: '← 返回' }).click()
    await expect(page.getByRole('heading', { name: '发现' })).toBeVisible()
    await expect(city).toHaveClass(/chip--active/)
    await expect(card.locator('.note-likes')).toHaveText(`♥ ${initialLikes + 1}`)
    await card.click()
    await page.getByRole('button', { name: `已赞 ${initialLikes + 1}` }).click()
    await expect(page.getByRole('button', { name: `点赞 ${initialLikes}` })).toHaveAttribute('aria-pressed', 'false')

    await page.setViewportSize({ width: 1280, height: 800 })
    const detail = page.locator('.detail-page')
    const bounds = await detail.boundingBox()
    expect(bounds).not.toBeNull()
    expect(bounds!.width).toBeLessThanOrEqual(460)
    expect(Math.abs(bounds!.x + bounds!.width / 2 - 640)).toBeLessThan(10)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
    await page.screenshot({ path: 'test-results/note-interactions-desktop.png', fullPage: true })
  })

  test('我的收藏分类、确认移动、删除归入未分类与切换账号', async ({ page }) => {
    test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''),
      '需要显式启用隔离本地后端的数据库写操作测试')
    test.setTimeout(90_000)
    const emailA = `e2e-fav-a-${Date.now()}@example.com`
    const emailB = `e2e-fav-b-${Date.now()}@example.com`
    await signUpAndVerify(emailA, PASSWORD)
    await signUpAndVerify(emailB, PASSWORD)

    const login = async (email: string) => {
      await openLogin(page)
      await page.getByLabel('邮箱').fill(email)
      await page.getByLabel('密码').fill(PASSWORD)
      await page.getByRole('button', { name: '登录', exact: true }).click()
      await expect(page.getByRole('navigation', { name: '主导航' })).toBeVisible({ timeout: 15_000 })
    }
    const openFavorites = async () => {
      await page.getByRole('button', { name: '我的', exact: true }).click()
      await page.getByRole('button', { name: /^我的收藏/ }).click()
      await expect(page.getByRole('heading', { name: '我的收藏', exact: true })).toBeVisible()
    }
    const categoryButton = (name: string) => page.getByRole('group', { name: '收藏分类' }).getByRole('button', { name: new RegExp(`^${name} `) })

    await login(emailA)
    await page.getByRole('button', { name: '发现', exact: true }).click()
    const card = page.locator('.note-card:not(.note-card--skeleton)').first()
    await expect(card).toBeVisible()
    const title = (await card.locator('h2').textContent())?.trim() ?? ''
    await card.click()
    await page.getByRole('button', { name: /^收藏 \d+$/ }).click()
    await expect(page.getByRole('button', { name: /^已收藏 \d+$/ })).toBeVisible()
    await expect(page.locator('.detail-favorite-category')).toContainText('未分类')

    await page.getByRole('button', { name: '更改分类', exact: true }).click()
    const picker = page.getByRole('dialog', { name: '更改分类' })
    await picker.getByRole('button', { name: /新建分类/ }).click()
    await picker.getByLabel('分类名称').fill('杭州Weekend')
    await picker.getByRole('button', { name: '保存分类' }).click()
    await expect(picker.getByRole('radio', { name: '杭州Weekend' })).toBeChecked()
    await picker.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.locator('.detail-favorite-category')).toContainText('未分类')
    await page.getByRole('button', { name: '更改分类', exact: true }).click()
    await picker.getByRole('radio', { name: '杭州Weekend' }).check()
    await page.route('**/api/favorites/*', async (route) => {
      await route.fulfill({ status: 503, json: { message: '操作未完成，请重试' } })
    }, { times: 1 })
    await picker.getByRole('button', { name: '确认移动' }).click()
    await expect(picker.getByRole('alert')).toHaveText('操作未完成，请重试')
    await picker.getByRole('button', { name: '确认移动' }).click()
    await expect(page.locator('.detail-favorite-category')).toContainText('杭州Weekend')
    await page.getByRole('button', { name: '← 返回' }).click()

    await openFavorites()
    const note = page.getByRole('button', { name: `打开笔记：${title}` })
    await expect(note).toBeVisible()
    await expect(categoryButton('全部收藏')).toContainText('1 篇')
    await expect(categoryButton('未分类')).toContainText('0 篇')
    await categoryButton('杭州Weekend').click()
    await expect(note).toBeVisible()
    await page.getByRole('button', { name: '重命名' }).click()
    let editor = page.getByRole('dialog', { name: '重命名分类' })
    await editor.getByLabel('分类名称').fill('全部收藏')
    await editor.getByRole('button', { name: '保存分类' }).click()
    await expect(editor.getByRole('alert')).toContainText('保留名称')
    await editor.getByLabel('分类名称').fill('周末轻旅行')
    await editor.getByRole('button', { name: '保存分类' }).click()
    await expect(categoryButton('周末轻旅行')).toHaveAttribute('aria-pressed', 'true')
    await page.getByRole('button', { name: /新建分类/ }).click()
    editor = page.getByRole('dialog', { name: '新建分类' })
    await editor.getByLabel('分类名称').fill('CityWalk')
    await editor.getByRole('button', { name: '保存分类' }).click()
    await expect(categoryButton('CityWalk')).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByRole('heading', { name: '这个分类还没有笔记' })).toBeVisible()
    await page.getByRole('button', { name: /新建分类/ }).click()
    await editor.getByLabel('分类名称').fill('citywalk')
    await editor.getByRole('button', { name: '保存分类' }).click()
    await expect(editor.getByRole('alert')).toContainText('已存在')
    await editor.getByRole('button', { name: '取消' }).click()

    await categoryButton('全部收藏').click()
    await page.getByRole('button', { name: `更改分类：${title}` }).click()
    await picker.getByRole('radio', { name: 'CityWalk' }).check()
    await picker.getByRole('button', { name: '确认移动' }).click()
    await expect(page.locator('.favorite-entry-footer').getByText('CityWalk')).toBeVisible()
    await categoryButton('CityWalk').click()
    await expect(note).toBeVisible()
    await page.screenshot({ path: 'test-results/favorites-mobile.png', fullPage: true })
    await page.setViewportSize({ width: 1280, height: 800 })
    const bounds = await page.locator('.favorites-page').boundingBox()
    expect(bounds).not.toBeNull()
    expect(bounds!.width).toBeLessThanOrEqual(460)
    expect(Math.abs(bounds!.x + bounds!.width / 2 - 640)).toBeLessThan(10)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
    await page.screenshot({ path: 'test-results/favorites-desktop.png', fullPage: true })
    await page.setViewportSize({ width: 390, height: 844 })

    await page.getByRole('button', { name: '用此分类规划' }).click()
    await expect(page.getByText('资料范围：CityWalk')).toBeVisible()
    await page.getByRole('button', { name: /资料范围：CityWalk/ }).click()
    const scopeDialog = page.getByRole('dialog', { name: '选择资料范围' })
    await scopeDialog.getByRole('button', { name: '手选笔记' }).click()
    await scopeDialog.getByRole('checkbox', { name: new RegExp(title) }).check()
    await scopeDialog.getByRole('button', { name: '取消' }).click()
    await expect(page.getByText('资料范围：CityWalk')).toBeVisible()
    await page.getByRole('button', { name: /资料范围：CityWalk/ }).click()
    await scopeDialog.getByRole('button', { name: '手选笔记' }).click()
    await scopeDialog.getByRole('checkbox', { name: new RegExp(title) }).check()
    await scopeDialog.getByRole('button', { name: '应用范围' }).click()
    await expect(page.getByText('资料范围：手选 1 篇')).toBeVisible()
    await page.getByLabel('旅行需求').fill('想去杭州')
    await page.route('**/api/planning/messages', async (route) => {
      await route.fulfill({ status: 503, json: { message: '规划服务暂不可用，请稍后重试' } })
    }, { times: 1 })
    await page.getByRole('button', { name: '发送', exact: true }).click()
    await expect(page.getByRole('alert')).toContainText('规划服务暂不可用')
    await expect(page.getByLabel('旅行需求')).toHaveValue('想去杭州')
    await page.route('**/api/planning/messages', async (route) => {
      await route.fulfill({
        status: 200,
        json: {
          reply: '杭州两天慢游',
          conditions: { destination: '杭州', days: 2, transport: '步行和公共交通', date: null, budget: null, interests: null },
          kind: 'itinerary',
          sources: [{ noteId: 1, title, city: '杭州' }],
          plan: {
            destination: '杭州',
            days: 2,
            transport: '步行和公共交通',
            dayPlans: [
              { day: 1, items: [{ title: '西湖清晨', detail: '从断桥出发', noteId: 1 }] },
              { day: 2, items: [{ title: '自由安排', detail: '慢慢逛', noteId: null }] },
            ],
          },
          tips: ['出发前请核验开放时间与票价。'],
          notice: null,
          options: [],
        },
      })
    }, { times: 1 })
    await page.getByRole('button', { name: '发送', exact: true }).click()
    await expect(page.getByText('杭州两天慢游')).toBeVisible()
    await expect(page.getByText('第 1 天')).toBeVisible()
    await expect(page.getByText('补充建议')).toBeVisible()
    await page.getByRole('button', { name: title }).first().click()
    await expect(page.getByRole('heading', { name: title, level: 1 })).toBeVisible()
    await page.getByRole('button', { name: '← 返回' }).click()
    await expect(page.getByText('杭州两天慢游')).toBeVisible()
    await expect(page.getByText('资料范围：手选 1 篇')).toBeVisible()
    await page.getByRole('button', { name: '保存行程' }).click()
    await expect(page.getByRole('heading', { name: '杭州 2 天行程' })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('button', { name: '第 1 天' })).toBeVisible()
    await page.getByRole('button', { name: '← 返回' }).click()
    await expect(page.getByText('杭州两天慢游')).toBeVisible()
    await page.getByRole('button', { name: '我的', exact: true }).click()
    await page.getByRole('button', { name: /我的旅程/ }).click()
    await expect(page.getByRole('heading', { name: '已存行程' })).toBeVisible()
    await expect(page.getByText('杭州 2 天行程')).toBeVisible()
    await page.getByRole('button', { name: '← 返回我的' }).click()
    await page.getByRole('button', { name: /规划历史与偏好/ }).click()
    await expect(page.getByRole('heading', { name: '规划历史与偏好' })).toBeVisible()
    await expect(page.getByRole('heading', { name: '还没有规划历史' })).toBeVisible()
    await page.getByRole('checkbox', { name: /使用旅行偏好/ }).check()
    await page.getByLabel('偏好内容').fill('喜欢步行和公共交通')
    await page.getByRole('button', { name: '保存偏好' }).click()
    await expect(page.getByRole('status')).toContainText('旅行偏好已保存')
    await page.getByRole('button', { name: '← 返回我的' }).click()
    await openFavorites()
    await categoryButton('CityWalk').click()
    await expect(note).toBeVisible()
    page.once('dialog', (dialog) => dialog.accept())
    await page.getByRole('button', { name: '删除分类' }).click()
    await expect(categoryButton('未分类')).toHaveAttribute('aria-pressed', 'true')
    await expect(note).toBeVisible()
    await expect(categoryButton('全部收藏')).toContainText('1 篇')
    await page.getByRole('button', { name: `取消收藏：${title}` }).click()
    await expect(note).toHaveCount(0)
    await expect(categoryButton('全部收藏')).toContainText('0 篇')
    await page.getByRole('button', { name: '← 返回我的' }).click()
    await page.getByRole('button', { name: '退出登录' }).click()
    await expect(page.getByRole('button', { name: '登录 / 注册' })).toBeVisible()
    await login(emailB)
    await openFavorites()
    await expect(categoryButton('全部收藏')).toContainText('0 篇')
    await expect(page.getByRole('heading', { name: '还没有收藏的笔记' })).toBeVisible()
    await expect(categoryButton('周末轻旅行')).toHaveCount(0)
    await page.getByRole('button', { name: 'AI规划' }).click()
    await expect(page.locator('.favorite-planning-scope')).toHaveCount(0)
  })

  test('游客点击发布跳登录，发布笔记后可查看并撤回', async ({ page }) => {
    test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''),
      '需要显式启用隔离本地后端的数据库写操作测试')
    test.setTimeout(90_000)
    const email = `e2e-publish-${Date.now()}@example.com`
    await signUpAndVerify(email, PASSWORD)

    await page.goto('/')
    await expect(page.getByRole('heading', { name: '发现' })).toBeVisible()
    await page.getByRole('button', { name: '发布笔记' }).click()
    await expect(page.getByRole('heading', { name: '欢迎回来' })).toBeVisible()
    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
    await page.getByRole('button', { name: '登录', exact: true }).click()
    await expect(page.getByRole('heading', { name: '发布旅行笔记' })).toBeVisible({ timeout: 15_000 })

    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nGQAAAAASUVORK5CYII=', 'base64')
    await page.locator('input[type="file"]').setInputFiles({ name: 'cover.png', mimeType: 'image/png', buffer: png })
    await expect(page.getByText('已上传')).toBeVisible({ timeout: 15_000 })
    await page.getByLabel('城市').fill('杭州')
    await page.getByLabel('标题').fill('周末西湖慢走')
    await page.getByLabel('正文').fill('清晨从断桥走到苏堤，人少安静。')
    await page.getByLabel(/标签/).fill('西湖, 散步')
    await page.getByRole('button', { name: '发布笔记' }).click()
    await expect(page.getByRole('heading', { name: '周末西湖慢走', level: 1 })).toBeVisible({ timeout: 15_000 })

    await page.getByRole('button', { name: '← 返回' }).click()
    await page.getByRole('button', { name: '我的', exact: true }).click()
    await page.getByRole('button', { name: /我的发布/ }).click()
    await expect(page.getByRole('heading', { name: '我的发布' })).toBeVisible()
    await expect(page.getByRole('heading', { name: '周末西湖慢走' })).toBeVisible()
    page.once('dialog', (dialog) => dialog.accept())
    await page.getByRole('button', { name: '撤回' }).click()
    await expect(page.getByRole('heading', { name: '还没有发布的笔记' })).toBeVisible()

    await page.getByRole('button', { name: '发现', exact: true }).click()
    await page.getByLabel('搜索旅行笔记').fill('周末西湖慢走')
    await page.getByRole('button', { name: '搜索' }).click()
    await expect(page.getByRole('heading', { name: '没有匹配的笔记' })).toBeVisible()
  })

  test('记账、清单、随途记与行程回顾闭环', async ({ page }) => {
    test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''),
      '需要显式启用隔离本地后端的数据库写操作测试')
    test.setTimeout(150_000)
    let weatherReady = false
    await page.route(/\/api\/weather\?/, (route) => route.fulfill({ status: 200, json: weatherReady
      ? { city: '杭州', available: true, current: { condition: '晴', temperature: 22, windDirection: null }, forecast: [], notice: null }
      : { city: '杭州', available: false, current: null, forecast: [], notice: '天气暂不可用' } }))
    const email = `e2e-journey-${Date.now()}@example.com`
    await signUpAndVerify(email, PASSWORD)
    await page.goto('/')
    await page.getByRole('button', { name: '登录 / 注册' }).click()
    await page.getByLabel('邮箱').fill(email)
    await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
    await page.getByRole('button', { name: '登录', exact: true }).click()
    await expect(page.getByRole('button', { name: 'AI规划' })).toBeVisible({ timeout: 15_000 })

    await page.getByRole('button', { name: 'AI规划' }).click()
    await page.getByLabel('旅行需求').fill('杭州两天')
    await page.route('**/api/planning/messages', async (route) => {
      await route.fulfill({
        status: 200,
        json: {
          reply: '杭州两天慢游',
          conditions: { destination: '杭州', days: 2, transport: '步行和公共交通', date: null, budget: null, interests: null },
          kind: 'itinerary',
          sources: [],
          plan: {
            destination: '杭州',
            days: 2,
            transport: '步行和公共交通',
            dayPlans: [
              { day: 1, items: [{ title: '西湖清晨', detail: '从断桥出发', noteId: null }] },
              { day: 2, items: [{ title: '灵隐寺', detail: '慢慢逛', noteId: null }] },
            ],
          },
          tips: ['出发前请核验开放时间与票价。'],
          notice: null,
          options: [],
        },
      })
    }, { times: 1 })
    await page.getByRole('button', { name: '发送', exact: true }).click()
    await expect(page.getByText('杭州两天慢游')).toBeVisible()
    await page.getByRole('button', { name: '保存行程' }).click()
    await expect(page.getByRole('heading', { name: '杭州 2 天行程' })).toBeVisible({ timeout: 15_000 })

    await expect(page.getByText('天气暂不可用')).toBeVisible()
    weatherReady = true
    await page.getByRole('button', { name: '重新查询天气' }).click()
    await expect(page.getByText('晴 22℃')).toBeVisible()

    await page.getByRole('button', { name: '开始旅行' }).click()
    await expect(page.getByText('旅行状态：旅行中')).toBeVisible()
    page.once('dialog', (dialog) => dialog.accept())
    await page.getByRole('button', { name: '结束旅行' }).click()
    await expect(page.getByText('旅行状态：已结束')).toBeVisible()

    await page.getByRole('button', { name: '去记账' }).click()
    await expect(page.getByRole('heading', { name: '旅行账本' })).toBeVisible()
    await page.getByLabel('一句话记账').fill('午饭 58，打车 20')
    await page.getByRole('button', { name: '识别并记账' }).click()
    await expect(page.locator('.ledger-entries')).toContainText('午饭')
    await expect(page.locator('.ledger-entries')).toContainText('打车')
    await expect(page.locator('.ledger-stats')).toContainText('¥78.00')
    const lunch = page.locator('.ledger-entry').filter({ hasText: '午饭' })
    page.once('dialog', (dialog) => dialog.dismiss())
    await lunch.getByRole('button', { name: '删除' }).click()
    await expect(lunch).toBeVisible()
    await page.getByLabel('设置预算（元）').fill('80')
    await page.getByRole('button', { name: '保存预算' }).click()
    await expect(page.getByText('花费已达到预算的 80%，请留意后续支出。')).toBeVisible()
    await page.getByRole('button', { name: '← 返回行程' }).click()

    await page.getByRole('button', { name: '行李清单' }).click()
    await expect(page.getByRole('heading', { name: '行李清单' })).toBeVisible()
    await page.getByRole('button', { name: '按当前勾选重新生成' }).click()
    await expect(page.getByText(/已打包 0\//)).toBeVisible()
    await page.locator('.checklist-group input[type="checkbox"]').first().click()
    await expect(page.getByText(/已打包 1\//)).toBeVisible()
    await page.getByLabel('物品名称').fill('折叠伞')
    await page.getByLabel('物品数量').fill('2')
    await page.getByRole('button', { name: '添加', exact: true }).click()
    await expect(page.getByText('折叠伞 ×2')).toBeVisible()
    const umbrellaRow = page.locator('.checklist-group li').filter({ hasText: '折叠伞' })
    await umbrellaRow.getByRole('button', { name: '编辑' }).click()
    await page.getByLabel('编辑物品名称').fill('便携折叠伞')
    await page.locator('.checklist-edit').getByRole('button', { name: '保存', exact: true }).click()
    await expect(page.getByText('便携折叠伞 ×2')).toBeVisible()
    await page.getByRole('button', { name: '← 返回行程' }).click()

    await page.getByRole('button', { name: '随途记' }).click()
    await expect(page.getByRole('heading', { name: '随途记' })).toBeVisible()
    await page.getByLabel('随途记内容').fill('西湖边散步，风很舒服')
    await page.getByPlaceholder('例如：杭州').fill('杭州')
    await page.getByLabel('随途记类型').selectOption('景点')
    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nGQAAAAASUVORK5CYII=', 'base64')
    await page.locator('input[aria-label="选择随途记图片"]').setInputFiles({ name: 'westlake.png', mimeType: 'image/png', buffer: png })
    await expect(page.getByText('已上传')).toBeVisible({ timeout: 15_000 })
    await page.getByRole('button', { name: '发布随途记' }).click()
    await expect(page.getByText('西湖边散步，风很舒服')).toBeVisible()
    const journalImage = page.locator('img[alt="随途记图片"]').first()
    await expect(journalImage).toBeVisible()
    await expect.poll(() => journalImage.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)).toBe(true)
    await page.getByRole('button', { name: '编辑', exact: true }).click()
    await expect(page.getByRole('button', { name: '保存修改' })).toBeVisible()
    await page.getByLabel('随途记内容').fill('西湖边散步，风很舒服，傍晚看了日落')
    await page.getByRole('button', { name: '保存修改' }).click()
    await expect(page.getByText('西湖边散步，风很舒服，傍晚看了日落')).toBeVisible()
    await page.getByLabel('按类型筛选').selectOption('景点')
    await page.getByRole('button', { name: '筛选' }).click()
    await expect(page.getByText('西湖边散步，风很舒服')).toBeVisible()
    await page.getByRole('button', { name: '← 返回行程' }).click()

    await page.getByRole('button', { name: '行程回顾' }).click()
    await expect(page.getByRole('heading', { name: '行程回顾' })).toBeVisible()
    await expect(page.getByRole('heading', { name: '还没有行程回顾' })).toBeVisible()
    await page.getByRole('button', { name: '生成行程回顾' }).click()
    await expect(page.getByRole('heading', { name: '旅途小结' })).toBeVisible({ timeout: 15_000 })
    await page.context().grantPermissions(['clipboard-write'])
    await page.getByRole('button', { name: '复制回顾正文' }).click()
    await expect(page.getByText('回顾正文已复制')).toBeVisible()
    const ledgerStat = page.locator('.retro-stat').filter({ hasText: '已确认支出' })
    await expect(ledgerStat).toContainText('¥78.00')
    await expect(page.locator('.retro-stat').filter({ hasText: '随途记' })).toContainText('1')
    const retroText = await page.locator('.retro-content p').innerText()
    expect(retroText.length).toBeGreaterThanOrEqual(300)
    expect(retroText.length).toBeLessThanOrEqual(800)
    await expect(page.locator('.retro-entry-list')).toContainText('西湖边散步，风很舒服')
    const retroImage = page.locator('.retro-images img').first()
    await expect(retroImage).toBeVisible()
    await expect.poll(() => retroImage.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth > 0)).toBe(true)
    await page.screenshot({ path: 'test-results/retro-mobile.png', fullPage: true })
    await page.getByRole('button', { name: '← 返回行程' }).click()

    await page.getByRole('button', { name: '随途记' }).click()
    await page.getByLabel('随途记内容').fill('第二天去了灵隐寺')
    await page.getByRole('button', { name: '发布随途记' }).click()
    await expect(page.getByText('第二天去了灵隐寺')).toBeVisible()
    await page.getByRole('button', { name: '← 返回行程' }).click()
    await page.getByRole('button', { name: '行程回顾' }).click()
    await expect(page.getByText('账本、清单或随途记有更新，当前回顾可能已过期。')).toBeVisible()
    page.once('dialog', (dialog) => dialog.accept())
    await page.getByRole('button', { name: '更新回顾' }).click()
    await expect(page.getByText('账本、清单或随途记有更新，当前回顾可能已过期。')).toHaveCount(0)
    await expect(page.locator('.retro-stat').filter({ hasText: '随途记' })).toContainText('2')
  })
})

test('私人图片与行程状态跨账号隔离', async ({ page }) => {
  test.skip(process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' || !process.env.AITRAVEL_E2E_PORT ||
    !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''), '需要隔离本地环境')
  test.setTimeout(150_000)
  const owner = `e2e-private-owner-${Date.now()}@example.com`
  const other = `e2e-private-other-${Date.now()}@example.com`
  await signUpAndVerify(owner, PASSWORD)
  await openLogin(page)
  await page.getByLabel('邮箱').fill(owner)
  await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  const ownerLifecycle = await createIsolationTrip(page)
  expect(ownerLifecycle.status()).toBe(200)
  const ownerLifecycleUrl = ownerLifecycle.url()
  expect((await page.request.get(ownerLifecycleUrl)).status()).toBe(401)
  await page.getByRole('button', { name: '开始旅行' }).click()
  await expect(page.getByText('旅行状态：旅行中')).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: '结束旅行' }).click()
  await expect(page.getByText('旅行状态：已结束')).toBeVisible()

  await page.getByRole('button', { name: '随途记' }).click()
  await page.getByLabel('随途记内容').fill('私人照片')
  const uploaded = page.waitForResponse((response) => response.url().endsWith('/api/journal/images') && response.request().method() === 'POST')
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nGQAAAAASUVORK5CYII=', 'base64')
  await page.getByLabel('选择随途记图片').setInputFiles({ name: 'private.png', mimeType: 'image/png', buffer: png })
  const imageUrl = ((await (await uploaded).json()) as { url: string }).url
  await expect(page.getByText('已上传')).toBeVisible()
  await page.getByRole('button', { name: '发布随途记' }).click()
  const image = page.getByRole('img', { name: '随途记图片' })
  await expect(image).toBeVisible()
  await expect.poll(() => image.evaluate((element: HTMLImageElement) => element.complete && element.naturalWidth > 0)).toBe(true)
  expect((await page.request.get(imageUrl)).status()).toBe(401)
  expect((await page.request.get(imageUrl.replace('/api/journal/images/', '/api/uploads/'))).status()).toBe(404)
  await page.getByRole('button', { name: '← 返回行程' }).click()
  await expect(page.getByText('旅行状态：已结束')).toBeVisible()
  await page.getByRole('button', { name: '← 返回', exact: true }).click()
  await page.getByRole('button', { name: '我的', exact: true }).click()
  await page.getByRole('button', { name: '退出登录' }).click()

  await signUpAndVerify(other, PASSWORD)
  await openLogin(page)
  await page.getByLabel('邮箱').fill(other)
  await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()

  // Keep the second account's actual Authorization header while requesting the first account's trip.
  const lifecycleRoute = '**/api/trips/*/lifecycle'
  await page.route(lifecycleRoute, (route) => route.continue({ url: ownerLifecycleUrl }))
  const otherLifecycle = await createIsolationTrip(page)
  expect(otherLifecycle.url()).toBe(ownerLifecycleUrl)
  expect(otherLifecycle.status()).toBe(404)
  await expect(page.getByText('行程状态加载失败')).toBeVisible()
  await page.unroute(lifecycleRoute)
  await page.getByRole('button', { name: '重试' }).click()
  await expect(page.getByText('旅行状态：待出发')).toBeVisible()
  const startRoute = '**/api/trips/*/lifecycle/start'
  await page.route(startRoute, (route) => route.continue({ url: `${ownerLifecycleUrl}/start` }))
  const deniedStart = page.waitForResponse((response) => response.url() === `${ownerLifecycleUrl}/start`)
  await page.getByRole('button', { name: '开始旅行' }).click()
  expect((await deniedStart).status()).toBe(404)
  await expect(page.getByText('操作未完成，请重试')).toBeVisible()
  await page.unroute(startRoute)

  // Simulate an attacker knowing the first image URL; the image request itself remains real.
  await page.route(/\/api\/trips\/\d+\/journal\?/, (route) => route.fulfill({ status: 200, json: {
    items: [{ id: 1, tripId: null, content: '隔离测试', occurredAt: new Date().toISOString(), location: null,
      type: '其他', elements: {}, images: [imageUrl], createdAt: new Date().toISOString() }],
    page: 1, size: 20, hasMore: false,
  } }))
  const denied = page.waitForResponse((response) => response.url().endsWith(imageUrl), { timeout: 15_000 })
  await page.getByRole('button', { name: '随途记' }).click()
  expect((await denied).status()).toBe(404)
  await expect(page.getByText('图片不可用')).toBeVisible()
  await expect(page.getByRole('img', { name: '随途记图片' })).toHaveCount(0)
})

test('行程地点与路线通过本地地图服务联调', async ({ page }) => {
  test.skip(process.env.AITRAVEL_E2E_MAP_MOCK !== '1' || process.env.AITRAVEL_E2E_LOCAL_WRITES !== '1' ||
    !process.env.AITRAVEL_E2E_PORT || !/^http:\/\/127\.0\.0\.1:\d+$/.test(process.env.VITE_API_PROXY_TARGET ?? ''),
  '需要本地后端及隔离地图模拟服务')
  test.setTimeout(90_000)
  const email = `e2e-map-${Date.now()}@example.com`
  await signUpAndVerify(email, PASSWORD)
  await openLogin(page)
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码', { exact: true }).fill(PASSWORD)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  const mapResponse = page.waitForResponse((response) => response.url().endsWith('/api/travel/map') && response.status() === 200)
  await createIsolationTrip(page, true)
  const mapResult = await mapResponse
  expect((mapResult.request().postDataJSON() as { geometry: unknown[] }).geometry.length).toBeGreaterThan(0)
  const mapImage = page.getByRole('img', { name: '高德地图与所选路段' })
  await expect(mapImage).toBeVisible()
  await expect.poll(() => mapImage.evaluate((image: HTMLImageElement) => image.complete && image.naturalWidth > 0)).toBe(true)
  await expect(page.getByText(/西湖 → 灵隐寺：约 15 分钟/)).toBeVisible()
  await page.getByRole('button', { name: '驾车' }).click()
  await expect(page.getByText(/西湖 → 灵隐寺：约 8 分钟/)).toBeVisible()
  await page.getByRole('button', { name: /2\. 灵隐寺/ }).click()
  await expect(page.getByRole('button', { name: /2\. 灵隐寺/ })).toHaveAttribute('aria-pressed', 'true')
})
