import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import { TripMap } from './TripMap'

const api = vi.hoisted(() => ({ geocodePlace: vi.fn(), fetchRoute: vi.fn() }))
vi.mock('../../lib/trips', () => api)
const items = [{ title: '断桥', detail: '', noteId: null }, { title: '苏堤', detail: '', noteId: null }]

beforeEach(() => {
  api.geocodePlace.mockReset()
  api.fetchRoute.mockReset()
})

it('按地点顺序定位并切换交通方式查询真实估算', async () => {
  api.geocodePlace.mockImplementation(async (title: string) => ({ available: true, latitude: 30, longitude: title === '断桥' ? 120 : 121 }))
  api.fetchRoute.mockResolvedValue({ available: true, distanceMeters: 2500, durationMinutes: 25 })
  render(<TripMap items={items} city="杭州" token="test" />)
  expect(await screen.findByRole('img', { name: '地点相对位置示意图' })).toBeInTheDocument()
  expect(await screen.findByText(/约 25 分钟 · 2.5 公里/)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: /2\. 苏堤/ }))
  expect(screen.getByRole('button', { name: /2\. 苏堤/ })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('link', { name: /在高德地图查看苏堤/ })).toHaveAttribute('href', expect.stringContaining('position=121%2C30'))
  fireEvent.click(screen.getByRole('button', { name: '驾车' }))
  await waitFor(() => expect(api.fetchRoute).toHaveBeenLastCalledWith(expect.anything(), expect.anything(), 'driving', '杭州', 'test', expect.any(AbortSignal)))
})

it('定位或路线不可用时可分别重试', async () => {
  api.geocodePlace.mockResolvedValueOnce({ available: false, latitude: null, longitude: null })
    .mockResolvedValueOnce({ available: true, latitude: 30, longitude: 120 })
    .mockResolvedValue({ available: true, latitude: 30, longitude: 120 })
  api.fetchRoute.mockResolvedValueOnce({ available: false, durationMinutes: -1, distanceMeters: 0 })
    .mockResolvedValue({ available: true, durationMinutes: 10, distanceMeters: 1000 })
  render(<TripMap items={items} city="杭州" token="test" />)
  expect(await screen.findByText(/暂无坐标/)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '重新查找地点' }))
  expect(await screen.findByText(/路线暂不可用/)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '重新查询路线' }))
  expect(await screen.findByText(/约 10 分钟/)).toBeInTheDocument()
})

it('全部地点不可用时提示查看文字行程且不请求路线', async () => {
  api.geocodePlace.mockRejectedValue(new Error('network'))
  render(<TripMap items={items} city="杭州" token="test" />)
  expect(await screen.findByText('地点暂时无法定位，请继续查看下方文字行程。')).toBeInTheDocument()
  expect(api.fetchRoute).not.toHaveBeenCalled()
  expect(screen.getByRole('button', { name: '重新查找地点' })).toBeInTheDocument()
})
