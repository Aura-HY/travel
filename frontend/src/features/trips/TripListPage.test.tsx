import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { TripListPage } from './TripListPage'

const api = vi.hoisted(() => ({ fetchTrips: vi.fn(), deleteTrip: vi.fn() }))
vi.mock('../../lib/trips', () => api)

const trip = {
  id: 7, title: '杭州 2 天行程', destination: '杭州', days: 2,
  transport: '步行和公共交通', updatedAt: '2026-12-21T10:00:00Z', sourceCount: 1,
}

beforeEach(() => {
  api.fetchTrips.mockReset()
  api.deleteTrip.mockReset()
})

describe('已存行程列表', () => {
  it('展示行程并打开详情', async () => {
    api.fetchTrips.mockResolvedValue([trip])
    const onOpenTrip = vi.fn()
    render(<TripListPage token="test" onBack={vi.fn()} onOpenTrip={onOpenTrip} />)

    expect(await screen.findByRole('heading', { name: '杭州 2 天行程' })).toBeInTheDocument()
    expect(screen.getByText(/1 个引用来源/)).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '查看' }))
    expect(onOpenTrip).toHaveBeenCalledWith(7)
  })

  it('空态提示去 AI 规划保存', async () => {
    api.fetchTrips.mockResolvedValue([])
    render(<TripListPage token="test" onBack={vi.fn()} onOpenTrip={vi.fn()} />)
    expect(await screen.findByRole('heading', { name: '还没有保存的行程' })).toBeInTheDocument()
  })

  it('加载失败后可以重试，空态可直接前往规划', async () => {
    api.fetchTrips.mockRejectedValueOnce(new Error('网络错误')).mockResolvedValueOnce([])
    const onNewTrip = vi.fn()
    render(<TripListPage token="test" onBack={vi.fn()} onOpenTrip={vi.fn()} onNewTrip={onNewTrip} selectTool />)
    fireEvent.click(await screen.findByRole('button', { name: '重新加载' }))
    expect(await screen.findByRole('heading', { name: '还没有保存的行程' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '去规划行程' }))
    expect(onNewTrip).toHaveBeenCalled()
  })

  it('删除前确认并从列表刷新', async () => {
    api.fetchTrips.mockResolvedValueOnce([trip]).mockResolvedValueOnce([])
    api.deleteTrip.mockResolvedValue(undefined)
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    render(<TripListPage token="test" onBack={vi.fn()} onOpenTrip={vi.fn()} />)
    await screen.findByRole('heading', { name: '杭州 2 天行程' })
    fireEvent.click(screen.getByRole('button', { name: '删除' }))
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining('行李清单、预算和回顾将永久删除'))
    await waitFor(() => expect(api.deleteTrip).toHaveBeenCalledWith('test', 7))
    expect(await screen.findByRole('heading', { name: '还没有保存的行程' })).toBeInTheDocument()
  })
})
