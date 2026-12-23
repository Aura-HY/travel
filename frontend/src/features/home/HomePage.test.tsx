import { fireEvent, render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { HomePage } from './HomePage'

vi.mock('../auth/useAuth', () => ({ useAuth: () => ({ user: { id: 'a' }, profile: { nickname: '小满' }, session: { access_token: 'test' } }) }))
const trips = vi.hoisted(() => ({ fetch: vi.fn() }))
vi.mock('../../lib/trips', () => ({ fetchTrips: trips.fetch }))

it('首页展示已存旅程并接通规划、列表和记账入口', async () => {
  trips.fetch.mockResolvedValue([{ id: 3, title: '杭州之旅', days: 3 }])
  const onOpenTab = vi.fn()
  const onOpenTrips = vi.fn()
  const onOpenTrip = vi.fn()
  const onOpenTool = vi.fn()
  render(<HomePage onOpenTab={onOpenTab} onOpenDiscover={vi.fn()} onOpenTrips={onOpenTrips} onChooseToolTrip={vi.fn()} onOpenTrip={onOpenTrip} onOpenTool={onOpenTool} refreshVersion={0} />)
  fireEvent.click(await screen.findByRole('button', { name: /杭州之旅/ }))
  expect(onOpenTrip).toHaveBeenCalledWith(3)
  fireEvent.click(screen.getByRole('button', { name: /记一笔/ }))
  expect(onOpenTool).toHaveBeenCalledWith(3, 'ledger')
  fireEvent.click(screen.getByRole('button', { name: /查看全部/ }))
  expect(onOpenTrips).toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: /新建旅程/ }))
  expect(onOpenTab).toHaveBeenCalledWith('ai')
})

it('有多段行程时保留快捷功能并让用户选择行程', async () => {
  trips.fetch.mockResolvedValue([{ id: 3, title: '杭州之旅', days: 3 }, { id: 4, title: '苏州之旅', days: 2 }])
  const choose = vi.fn()
  render(<HomePage onOpenTab={vi.fn()} onOpenDiscover={vi.fn()} onOpenTrips={vi.fn()} onChooseToolTrip={choose} onOpenTrip={vi.fn()} onOpenTool={vi.fn()} refreshVersion={0} />)
  await screen.findByRole('button', { name: /杭州之旅/ })
  fireEvent.click(screen.getByRole('button', { name: /随途记/ }))
  expect(choose).toHaveBeenCalledWith('journal')
})
