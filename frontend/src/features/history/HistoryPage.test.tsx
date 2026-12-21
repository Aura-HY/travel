import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { HistoryPage } from './HistoryPage'

const api = vi.hoisted(() => ({
  fetchHistorySessions: vi.fn(),
  fetchHistorySession: vi.fn(),
  deleteHistorySession: vi.fn(),
  fetchPreference: vi.fn(),
  savePreference: vi.fn(),
}))
vi.mock('../../lib/history', () => api)

const session = {
  id: 3, title: '杭州 · 2 天', destination: '杭州', updatedAt: '2026-12-21T10:00:00Z', messageCount: 4,
}

beforeEach(() => {
  Object.values(api).forEach((fn) => fn.mockReset())
  api.fetchHistorySessions.mockResolvedValue([session])
  api.fetchPreference.mockResolvedValue({ content: '喜欢步行', enabled: false, updatedAt: null })
})

describe('规划历史与偏好', () => {
  it('展示历史会话并能打开或开始新对话', async () => {
    const onOpenSession = vi.fn()
    const onNewSession = vi.fn()
    render(<HistoryPage token="test" onBack={vi.fn()} onOpenSession={onOpenSession} onNewSession={onNewSession} />)

    expect(await screen.findByRole('heading', { name: '杭州 · 2 天' })).toBeInTheDocument()
    expect(screen.getByLabelText('偏好内容')).toHaveValue('喜欢步行')
    fireEvent.click(screen.getByRole('button', { name: '打开' }))
    expect(onOpenSession).toHaveBeenCalledWith(3)
    fireEvent.click(screen.getByRole('button', { name: '新对话' }))
    expect(onNewSession).toHaveBeenCalledTimes(1)
  })

  it('保存开启的旅行偏好', async () => {
    api.savePreference.mockResolvedValue({ content: '喜欢步行和公共交通', enabled: true, updatedAt: '2026-12-21T10:00:00Z' })
    render(<HistoryPage token="test" onBack={vi.fn()} onOpenSession={vi.fn()} onNewSession={vi.fn()} />)
    await screen.findByRole('heading', { name: '杭州 · 2 天' })
    fireEvent.click(screen.getByLabelText(/使用旅行偏好/))
    fireEvent.change(screen.getByLabelText('偏好内容'), { target: { value: '喜欢步行和公共交通' } })
    fireEvent.click(screen.getByRole('button', { name: '保存偏好' }))
    await waitFor(() => expect(api.savePreference).toHaveBeenCalledWith('test', '喜欢步行和公共交通', true))
    expect(await screen.findByText('旅行偏好已保存，下一轮规划生效')).toBeInTheDocument()
  })

  it('删除会话后刷新列表', async () => {
    api.fetchHistorySessions.mockResolvedValueOnce([session]).mockResolvedValueOnce([])
    api.deleteHistorySession.mockResolvedValue(undefined)
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    render(<HistoryPage token="test" onBack={vi.fn()} onOpenSession={vi.fn()} onNewSession={vi.fn()} />)
    await screen.findByRole('heading', { name: '杭州 · 2 天' })
    fireEvent.click(screen.getByRole('button', { name: '删除' }))
    await waitFor(() => expect(api.deleteHistorySession).toHaveBeenCalledWith('test', 3))
    expect(await screen.findByRole('heading', { name: '还没有规划历史' })).toBeInTheDocument()
  })
})
