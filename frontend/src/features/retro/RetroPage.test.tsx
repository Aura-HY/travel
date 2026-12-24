import { fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { RetroPage } from './RetroPage'

const api = vi.hoisted(() => ({ fetchRetro: vi.fn(), generateRetro: vi.fn() }))
vi.mock('../../lib/retro', () => api)
afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals() })

it('复制回顾正文成功和失败均给出反馈', async () => {
  api.fetchRetro.mockResolvedValue({ exists: true, content: '一路的风景', outdated: false, generatedAt: null, selectedEntries: [],
    stats: { ledgerTotal: 0, ledgerCount: 0, byCategory: [], checklistTotal: 0, checklistChecked: 0, journalCount: 0, journalImages: 0 } })
  const writeText = vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
  vi.stubGlobal('navigator', { ...navigator, clipboard: { writeText } })
  render(<RetroPage token="test" tripId={1} onBack={vi.fn()} />)
  fireEvent.click(await screen.findByRole('button', { name: '复制回顾正文' }))
  expect(await screen.findByText('回顾正文已复制')).toBeInTheDocument()
  expect(writeText).toHaveBeenCalledWith('一路的风景')
  fireEvent.click(screen.getByRole('button', { name: '复制回顾正文' }))
  expect(await screen.findByText('复制失败，请长按正文手动复制')).toBeInTheDocument()
})
