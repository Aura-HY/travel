import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { LedgerPage } from './LedgerPage'

const api = vi.hoisted(() => ({ fetchLedger: vi.fn(), deleteLedgerEntry: vi.fn(), LEDGER_CATEGORIES: ['餐饮'] }))
vi.mock('../../lib/ledger', () => api)
afterEach(() => vi.restoreAllMocks())

it('删除账单前确认，取消时保留记录', async () => {
  api.fetchLedger.mockResolvedValue({ tripId: 1, total: 12, budget: 0, warning: null, remaining: 0, byCategory: [], byDay: [],
    entries: [{ id: 9, tripId: 1, amount: 12, category: '餐饮', note: '午餐', occurredOn: '2026-12-23', confirmed: true }] })
  api.deleteLedgerEntry.mockResolvedValue(undefined)
  const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
  render(<LedgerPage token="test" tripId={1} onBack={vi.fn()} />)
  fireEvent.click(await screen.findByRole('button', { name: '删除' }))
  expect(api.deleteLedgerEntry).not.toHaveBeenCalled()
  expect(screen.getByText('餐饮 · 午餐')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '删除' }))
  await waitFor(() => expect(api.deleteLedgerEntry).toHaveBeenCalledWith(9, 'test'))
  expect(confirm).toHaveBeenCalledTimes(2)
})
