import { render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { PrivateJournalImage } from './PrivateJournalImage'

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks() })

it('切换账号时立即隐藏上一账号的图片', async () => {
  const create = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:first')
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce({ ok: true, blob: async () => new Blob(['image']) })
    .mockImplementationOnce(() => new Promise(() => {})))
  const view = render(<PrivateJournalImage url="/api/uploads/old.png" token="owner" alt="照片" />)
  await screen.findByRole('img', { name: '照片' })
  view.rerender(<PrivateJournalImage url="/api/uploads/old.png" token="other" alt="照片" />)
  expect(screen.queryByRole('img', { name: '照片' })).not.toBeInTheDocument()
  await waitFor(() => expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:first'))
  expect(create).toHaveBeenCalledTimes(1)
})
