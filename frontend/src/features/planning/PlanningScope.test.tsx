import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { PlanningScopePanel } from './PlanningScope'

const api = vi.hoisted(() => ({ fetchFavoriteCategories: vi.fn(), fetchFavorites: vi.fn() }))
vi.mock('../../lib/favorites', () => api)

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = function () { this.open = true }
  HTMLDialogElement.prototype.close = function () { this.open = false }
})

beforeEach(() => {
  api.fetchFavoriteCategories.mockReset()
  api.fetchFavorites.mockReset()
  api.fetchFavoriteCategories.mockResolvedValue({ allCount: 11, uncategorizedCount: 1, categories: [{ id: 7, name: '杭州', noteCount: 10 }] })
  api.fetchFavorites.mockResolvedValue({ items: Array.from({ length: 11 }, (_, index) => ({ note: { id: index + 1, title: `笔记${index + 1}`, city: '杭州' } })), hasMore: false })
})

describe('资料范围', () => {
  it('取消不应用，手选最多十篇并可确认', async () => {
    const onApply = vi.fn()
    render(<PlanningScopePanel token="test" scope={{ mode: 'normal' }} onApply={onApply} />)
    await waitFor(() => expect(api.fetchFavorites).toHaveBeenCalled())
    fireEvent.click(screen.getByRole('button', { name: /资料范围：普通规划/ }))
    const dialog = screen.getByRole('dialog', { name: '选择资料范围' })
    fireEvent.click(within(dialog).getByRole('button', { name: '手选笔记' }))
    for (let i = 1; i <= 10; i += 1) fireEvent.click(within(dialog).getByLabelText(`笔记${i}杭州`))
    fireEvent.click(within(dialog).getByLabelText('笔记11杭州'))
    expect(within(dialog).getByRole('alert')).toHaveTextContent('最多选择 10 篇笔记')
    fireEvent.click(within(dialog).getByRole('button', { name: '取消' }))
    expect(onApply).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: /资料范围：普通规划/ }))
    fireEvent.click(screen.getByRole('button', { name: '收藏分类' }))
    fireEvent.click(screen.getByLabelText('杭州 · 10 篇'))
    fireEvent.click(screen.getByRole('button', { name: '应用范围' }))
    expect(onApply).toHaveBeenCalledWith({ mode: 'category', id: 7, name: '杭州' })
  })

  it('提示已删除分类和部分失效的手选笔记', async () => {
    const { rerender } = render(<PlanningScopePanel token="test" scope={{ mode: 'category', id: 99, name: '旧分类' }} onApply={vi.fn()} />)
    expect(await screen.findByRole('alert')).toHaveTextContent('该资料范围已不可用')
    rerender(<PlanningScopePanel token="test" scope={{ mode: 'selected', ids: [1, 99] }} onApply={vi.fn()} />)
    expect(screen.getByRole('alert')).toHaveTextContent('1 篇笔记已不可用')
  })
})
