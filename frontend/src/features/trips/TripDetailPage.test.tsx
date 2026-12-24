import { fireEvent, render, screen } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { TripDetailPage } from './TripDetailPage'

const api = vi.hoisted(() => ({ fetchTrip: vi.fn(), fetchWeather: vi.fn(), fetchTripLifecycle: vi.fn(), changeTripLifecycle: vi.fn(), geocodePlace: vi.fn(), fetchRoute: vi.fn() }))
vi.mock('../../lib/trips', () => api)

const trip = {
  id: 7,
  title: '杭州 2 天行程',
  destination: '杭州',
  days: 2,
  transport: '步行和公共交通',
  createdAt: '2026-12-21T10:00:00Z',
  updatedAt: '2026-12-21T10:00:00Z',
  plan: {
    destination: '杭州', days: 2, transport: '步行和公共交通',
    tips: ['出发前核验开放时间与票价。'],
    dayPlans: [
      { day: 1, items: [
        { title: '西湖清晨', detail: '从断桥出发', noteId: 1 },
        { title: '午后休息', detail: '找家咖啡店', noteId: null },
      ] },
      { day: 2, items: [{ title: '龙井茶山', detail: '轻徒步', noteId: 2 }] },
    ],
  },
  sources: [
    { noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州', available: true },
    { noteId: 2, title: '龙井村的茶山轻徒步', city: '杭州', available: false },
  ],
}

beforeEach(() => {
  api.fetchTrip.mockReset()
  api.fetchWeather.mockReset()
  api.geocodePlace.mockReset().mockResolvedValue({ available: false, latitude: null, longitude: null })
  api.fetchRoute.mockReset()
  api.fetchTrip.mockResolvedValue(trip)
  api.fetchTripLifecycle.mockResolvedValue({ status: 'planned' })
  api.changeTripLifecycle.mockResolvedValue({ status: 'active' })
  api.fetchWeather.mockResolvedValue({ city: '杭州', available: false, current: null, forecast: [], notice: '实时天气暂不可用' })
})

describe('行程详情', () => {
  it('切换日期、展示引用与不可用状态', async () => {
    const onOpenNote = vi.fn()
    render(<TripDetailPage tripId={7} token="test" onBack={vi.fn()} onOpenNote={onOpenNote} />)

    expect(await screen.findByRole('heading', { name: '杭州 2 天行程' })).toBeInTheDocument()
    expect(screen.getAllByText('西湖清晨').length).toBeGreaterThan(0)
    expect(screen.getByText('补充建议')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '第 2 天' }))
    expect(screen.getAllByText('龙井茶山').length).toBeGreaterThan(0)
    expect(screen.getByText('原文已不可用')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: '第 1 天' }))
    fireEvent.click(screen.getByRole('button', { name: '西湖清晨，从断桥走到苏堤' }))
    expect(onOpenNote).toHaveBeenCalledWith(1)
    expect(await screen.findByText('实时天气暂不可用')).toBeInTheDocument()
    expect(screen.getByText('出发前核验开放时间与票价。')).toBeInTheDocument()
  })

  it('可以开始旅行并显示旅行中状态', async () => {
    render(<TripDetailPage tripId={7} token="test" onBack={vi.fn()} onOpenNote={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: '开始旅行' }))
    expect(await screen.findByText('旅行状态：旅行中')).toBeInTheDocument()
    expect(api.changeTripLifecycle).toHaveBeenCalledWith(7, 'test', 'start')
    vi.spyOn(window, 'confirm').mockReturnValueOnce(true)
    api.changeTripLifecycle.mockResolvedValueOnce({ status: 'ended' })
    fireEvent.click(screen.getByRole('button', { name: '结束旅行' }))
    expect(await screen.findByText('旅行状态：已结束')).toBeInTheDocument()
    expect(api.changeTripLifecycle).toHaveBeenCalledWith(7, 'test', 'end')
  })

  it('行程加载失败后可直接重试', async () => {
    api.fetchTrip.mockReset().mockRejectedValueOnce(new Error('网络错误')).mockResolvedValueOnce(trip)
    render(<TripDetailPage tripId={7} token="test" onBack={vi.fn()} onOpenNote={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: '重新加载' }))
    expect(await screen.findByRole('heading', { name: '杭州 2 天行程' })).toBeInTheDocument()
  })

  it('天气不可用时可重试且不丢失行程', async () => {
    api.fetchWeather.mockResolvedValueOnce({ city: '杭州', available: false, current: null, forecast: [], notice: '天气暂不可用' })
      .mockResolvedValueOnce({ city: '杭州', available: true, current: { condition: '晴', temperature: 22 }, forecast: [], notice: null })
    render(<TripDetailPage tripId={7} token="test" onBack={vi.fn()} onOpenNote={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: '重新查询天气' }))
    expect(await screen.findByText(/晴 22℃/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '杭州 2 天行程' })).toBeInTheDocument()
  })
})
