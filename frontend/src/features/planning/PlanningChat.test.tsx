import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../lib/api'
import { PlanningChat } from './PlanningChat'
import type { PlanningConditions } from './PlanningChat'

const api = vi.hoisted(() => ({ apiFetch: vi.fn() }))
vi.mock('../../lib/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../lib/api')>()
  return { ...actual, apiFetch: api.apiFetch }
})

const emptyConditions: PlanningConditions = {
  destination: null, days: null, transport: null, date: null, budget: null, interests: null,
}
const nextConditions: PlanningConditions = { ...emptyConditions, destination: '杭州', days: 2 }

beforeEach(() => {
  api.apiFetch.mockReset()
})

describe('AI 规划对话', () => {
  it('发送成功显示回复、更新条件并清空输入', async () => {
    api.apiFetch.mockResolvedValue({
      reply: '打算旅行几天？首版支持 1–7 天。',
      conditions: { ...emptyConditions, destination: '杭州' },
    })
    render(<PlanningChat token="test-token" scope={{ mode: 'normal' }} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '想去杭州' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByText('打算旅行几天？首版支持 1–7 天。')).toBeInTheDocument()
    expect(screen.getByText('想去杭州')).toBeInTheDocument()
    expect(screen.getByLabelText('旅行需求')).toHaveValue('')
    expect(api.apiFetch).toHaveBeenCalledTimes(1)
    expect(api.apiFetch).toHaveBeenCalledWith('/planning/messages', 'test-token', expect.objectContaining({
      method: 'POST',
      body: {
        message: '想去杭州',
        conditions: emptyConditions,
        scope: { mode: 'normal' },
      },
    }))
  })

  it('失败显示错误并保留输入和已确认条件', async () => {
    api.apiFetch
      .mockResolvedValueOnce({ reply: '打算旅行几天？首版支持 1–7 天。', conditions: nextConditions })
      .mockRejectedValueOnce(new ApiRequestError(503, 'SERVICE_UNAVAILABLE', '规划服务暂不可用，请稍后重试'))
    render(<PlanningChat token="test-token" scope={{ mode: 'normal' }} />)

    const input = screen.getByLabelText('旅行需求')
    fireEvent.change(input, { target: { value: '杭州两天' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('打算旅行几天？首版支持 1–7 天。')).toBeInTheDocument()

    fireEvent.change(input, { target: { value: '坐高铁' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('规划服务暂不可用，请稍后重试')
    expect(input).toHaveValue('坐高铁')
    expect(api.apiFetch.mock.calls[1][2].body).toEqual({
      message: '坐高铁',
      conditions: nextConditions,
      scope: { mode: 'normal' },
    })
  })

  it('请求进行中禁用发送并防止重复提交', async () => {
    let resolveRequest!: (value: { reply: string; conditions: PlanningConditions }) => void
    api.apiFetch.mockReturnValue(new Promise((resolve) => { resolveRequest = resolve }))
    render(<PlanningChat token="test-token" scope={{ mode: 'normal' }} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '想去杭州' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    const pendingButton = await screen.findByRole('button', { name: '发送中…' })
    expect(pendingButton).toBeDisabled()
    fireEvent.submit(pendingButton.closest('form')!)
    expect(api.apiFetch).toHaveBeenCalledTimes(1)

    await act(async () => {
      resolveRequest({ reply: '打算旅行几天？首版支持 1–7 天。', conditions: { ...emptyConditions, destination: '杭州' } })
    })
    expect(await screen.findByText('打算旅行几天？首版支持 1–7 天。')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('button', { name: '发送' })).toBeEnabled())
  })
})
