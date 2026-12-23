import { fireEvent, render, screen } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { HomePage } from './HomePage'

vi.mock('../auth/useAuth', () => ({ useAuth: () => ({ user: { id: 'a' }, profile: { nickname: '小满' }, session: { access_token: 'test' } }) }))
vi.mock('../../lib/trips', () => ({ fetchTrips: async () => [{ id: 3, title: '杭州之旅', days: 3 }] }))

it('首页展示已存旅程并接通规划、列表和记账入口', async () => {
  const onOpenTab = vi.fn()
  const onOpenTrips = vi.fn()
  const onOpenTrip = vi.fn()
  const onOpenTool = vi.fn()
  render(<HomePage onOpenTab={onOpenTab} onOpenDiscover={vi.fn()} onOpenTrips={onOpenTrips} onOpenTrip={onOpenTrip} onOpenTool={onOpenTool} refreshVersion={0} />)
  fireEvent.click(await screen.findByRole('button', { name: /杭州之旅/ }))
  expect(onOpenTrip).toHaveBeenCalledWith(3)
  fireEvent.click(screen.getByRole('button', { name: /记一笔/ }))
  expect(onOpenTool).toHaveBeenCalledWith(3, 'ledger')
  fireEvent.click(screen.getByRole('button', { name: /查看全部/ }))
  expect(onOpenTrips).toHaveBeenCalled()
  fireEvent.click(screen.getByRole('button', { name: /新建旅程/ }))
  expect(onOpenTab).toHaveBeenCalledWith('ai')
})
