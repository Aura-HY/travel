import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiRequestError } from '../../lib/api'
import { PlanningChat } from './PlanningChat'
import type { PlanningConditions } from './PlanningChat'

const api = vi.hoisted(() => ({ apiFetch: vi.fn() }))
const tripApi = vi.hoisted(() => ({ saveTrip: vi.fn() }))
const historyApi = vi.hoisted(() => ({ fetchHistorySession: vi.fn() }))
vi.mock('../../lib/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../lib/api')>()
  return { ...actual, apiFetch: api.apiFetch }
})
vi.mock('../../lib/trips', () => tripApi)
vi.mock('../../lib/history', () => historyApi)

const emptyConditions: PlanningConditions = {
  destination: null, days: null, transport: null, date: null, budget: null, interests: null,
}
const nextConditions: PlanningConditions = { ...emptyConditions, destination: '杭州', days: 2 }

beforeEach(() => {
  api.apiFetch.mockReset()
  tripApi.saveTrip.mockReset()
  historyApi.fetchHistorySession.mockReset()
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
        sessionId: null,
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
      sessionId: null,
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

  it('展示逐日行程、实际引用、补充建议和核验提示', async () => {
    api.apiFetch.mockResolvedValue({
      reply: '杭州两天慢游',
      conditions: nextConditions,
      kind: 'itinerary',
      sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州' }],
      plan: {
        destination: '杭州',
        days: 2,
        transport: '步行和公共交通',
        dayPlans: [
          {
            day: 1,
            items: [
              { title: '西湖清晨', detail: '从断桥出发', noteId: 1 },
              { title: '午后休息', detail: '找家咖啡店坐下', noteId: null },
            ],
          },
          { day: 2, items: [{ title: '龙井茶山', detail: '轻徒步', noteId: null }] },
        ],
      },
      tips: ['出发前核验开放时间与票价。'],
      notice: '本轮未直接引用所选资料，以下为通用补充建议。',
      options: [],
    })
    const onOpenNote = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [1] }} onOpenNote={onOpenNote} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '杭州两天，步行和公共交通' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByText('杭州两天慢游')).toBeInTheDocument()
    expect(screen.getByText('第 1 天')).toBeInTheDocument()
    expect(screen.getByText('第 2 天')).toBeInTheDocument()
    expect(screen.getAllByText('补充建议')).toHaveLength(2)
    expect(screen.getByRole('status')).toHaveTextContent('本轮未直接引用所选资料')
    expect(screen.getByText('出发前核验开放时间与票价。')).toBeInTheDocument()
    const citations = screen.getAllByRole('button', { name: '西湖清晨，从断桥走到苏堤' })
    expect(citations).toHaveLength(2)
    fireEvent.click(citations[0])
    await waitFor(() => expect(onOpenNote).toHaveBeenCalledWith(1))
    expect(screen.getByLabelText('旅行需求')).toHaveValue('')
  })

  it('无匹配时保留问题并提供三个可操作入口', async () => {
    api.apiFetch.mockResolvedValue({
      reply: '所选资料里没有找到相关内容',
      conditions: emptyConditions,
      kind: 'no_match',
      sources: [],
      plan: null,
      tips: [],
      notice: null,
      options: [
        { id: 'change_scope', label: '更改资料范围' },
        { id: 'adjust_question', label: '调整问法' },
        { id: 'switch_normal', label: '切换普通规划' },
      ],
    })
    const onOpenScope = vi.fn()
    const onSwitchNormal = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [2] }}
      onOpenScope={onOpenScope} onSwitchNormal={onSwitchNormal} />)

    const input = screen.getByLabelText('旅行需求')
    fireEvent.change(input, { target: { value: '西湖清晨从哪段开始走' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByText('所选资料里没有找到相关内容')).toBeInTheDocument()
    expect(input).toHaveValue('西湖清晨从哪段开始走')
    fireEvent.click(screen.getByRole('button', { name: '更改资料范围' }))
    expect(onOpenScope).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: '切换普通规划' }))
    expect(onSwitchNormal).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: '调整问法' }))
    expect(input).toHaveFocus()
  })

  it('回答只展示服务端返回的实际引用笔记', async () => {
    api.apiFetch.mockResolvedValue({
      reply: '从断桥出发，沿白堤走到苏堤。',
      conditions: emptyConditions,
      kind: 'answer',
      sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州' }],
      plan: null,
      tips: [],
      notice: null,
      options: [],
    })
    const onOpenNote = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [1] }} onOpenNote={onOpenNote} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '西湖清晨从哪段开始走' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByText('从断桥出发，沿白堤走到苏堤。')).toBeInTheDocument()
    const cite = screen.getByRole('button', { name: '西湖清晨，从断桥走到苏堤' })
    fireEvent.click(cite)
    await waitFor(() => expect(onOpenNote).toHaveBeenCalledWith(1))
    expect(screen.queryByText(/^第 \d+ 天$/)).not.toBeInTheDocument()
  })

  it('引用原文不可用时显示原文已不可用且不再跳转', async () => {
    api.apiFetch.mockResolvedValueOnce({
      reply: '从断桥出发。',
      conditions: emptyConditions,
      kind: 'answer',
      sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州', available: false }],
      plan: null,
      tips: [],
      notice: '部分引用的笔记在生成过程中已不可用，请重试。',
      options: [],
    })
    const onOpenNote = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [1] }} onOpenNote={onOpenNote} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '西湖清晨从哪段开始走' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByText('从断桥出发。')).toBeInTheDocument()
    expect(screen.getAllByText('原文已不可用')).toHaveLength(1)
    expect(screen.queryByRole('button', { name: '西湖清晨，从断桥走到苏堤' })).not.toBeInTheDocument()
    expect(onOpenNote).not.toHaveBeenCalled()
  })

  it('点击引用时详情返回 404 会标记原文已不可用且不跳转', async () => {
    api.apiFetch
      .mockResolvedValueOnce({
        reply: '从断桥出发。',
        conditions: emptyConditions,
        kind: 'answer',
        sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州', available: true }],
        plan: null,
        tips: [],
        notice: null,
        options: [],
      })
      .mockRejectedValueOnce(new ApiRequestError(404, 'NOTE_NOT_FOUND', '该笔记已不可用'))
    const onOpenNote = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [1] }} onOpenNote={onOpenNote} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '西湖清晨从哪段开始走' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('从断桥出发。')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: '西湖清晨，从断桥走到苏堤' }))
    expect(await screen.findByText('原文已不可用')).toBeInTheDocument()
    expect(onOpenNote).not.toHaveBeenCalled()
  })

  it('资料范围失效时保留输入并提供重选或切换普通规划入口', async () => {
    api.apiFetch.mockRejectedValue(
      new ApiRequestError(409, 'SCOPE_UNAVAILABLE', '所选资料范围中的笔记均不可用，请重新选择或切换普通规划。'),
    )
    const onOpenScope = vi.fn()
    const onSwitchNormal = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [2] }}
      onOpenScope={onOpenScope} onSwitchNormal={onSwitchNormal} />)

    const input = screen.getByLabelText('旅行需求')
    fireEvent.change(input, { target: { value: '两天' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('所选资料范围中的笔记均不可用')
    expect(input).toHaveValue('两天')
    fireEvent.click(screen.getByRole('button', { name: '更改资料范围' }))
    expect(onOpenScope).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByRole('button', { name: '切换普通规划' }))
    expect(onSwitchNormal).toHaveBeenCalledTimes(1)
  })

  it('切换资料范围后旧回复保留，新发送沿用已确认条件并携带新范围', async () => {
    api.apiFetch.mockResolvedValueOnce({
      reply: '打算旅行几天？首版支持 1–7 天。',
      conditions: { ...emptyConditions, destination: '杭州' },
    })
    const { rerender } = render(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [1] }} />)
    const input = screen.getByLabelText('旅行需求')
    fireEvent.change(input, { target: { value: '想去杭州' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('打算旅行几天？首版支持 1–7 天。')).toBeInTheDocument()

    rerender(<PlanningChat token="test-token" scope={{ mode: 'selected', ids: [2] }} />)
    expect(screen.getByText('想去杭州')).toBeInTheDocument()
    api.apiFetch.mockResolvedValueOnce({
      reply: '从断桥出发。',
      conditions: { ...emptyConditions, destination: '杭州', days: 2 },
      kind: 'answer',
      sources: [{ noteId: 2, title: '龙井村的茶山轻徒步', city: '杭州' }],
      plan: null,
      tips: [],
      notice: null,
      options: [],
    })
    fireEvent.change(input, { target: { value: '西湖清晨从哪段开始走' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('从断桥出发。')).toBeInTheDocument()
    expect(api.apiFetch).toHaveBeenCalledTimes(2)
    expect(api.apiFetch.mock.calls[1][2].body).toEqual({
      message: '西湖清晨从哪段开始走',
      conditions: { ...emptyConditions, destination: '杭州' },
      scope: { mode: 'selected', ids: [2] },
      sessionId: null,
    })
  })

  it('保存行程后调用保存接口并打开详情', async () => {
    api.apiFetch.mockResolvedValue({
      reply: '杭州两天慢游',
      conditions: nextConditions,
      kind: 'itinerary',
      sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州' }],
      plan: {
        destination: '杭州',
        days: 2,
        transport: '步行和公共交通',
        dayPlans: [
          { day: 1, items: [{ title: '西湖清晨', detail: '从断桥出发', noteId: 1 }] },
          { day: 2, items: [{ title: '自由安排', detail: '慢慢逛', noteId: null }] },
        ],
      },
      tips: ['出发前核验开放时间与票价。'],
      notice: null,
      options: [],
    })
    tripApi.saveTrip.mockResolvedValue({ id: 42 })
    const onOpenTrip = vi.fn()
    render(<PlanningChat token="test-token" scope={{ mode: 'normal' }} onOpenTrip={onOpenTrip} />)

    fireEvent.change(screen.getByLabelText('旅行需求'), { target: { value: '杭州两天，步行和公共交通' } })
    fireEvent.click(screen.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('杭州两天慢游')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '保存行程' }))

    await waitFor(() => expect(tripApi.saveTrip).toHaveBeenCalledTimes(1))
    expect(tripApi.saveTrip).toHaveBeenCalledWith('test-token', expect.objectContaining({
      destination: '杭州',
      days: 2,
      transport: '步行和公共交通',
      tips: ['出发前核验开放时间与票价。'],
      sources: [{ noteId: 1, title: '西湖清晨，从断桥走到苏堤', city: '杭州' }],
    }))
    expect(onOpenTrip).toHaveBeenCalledWith(42)
    expect(await screen.findByRole('button', { name: '已保存' })).toBeDisabled()
  })

  it('加载历史会话并可继续提问，同时显示已使用偏好', async () => {
    historyApi.fetchHistorySession.mockResolvedValue({
      id: 7,
      title: '杭州 · 2 天',
      destination: '杭州',
      conditions: { destination: '杭州' },
      createdAt: '2026-12-21T10:00:00Z',
      updatedAt: '2026-12-21T10:00:00Z',
      messages: [
        { id: 1, role: 'user', content: '想去杭州', kind: null, payload: null, createdAt: '2026-12-21T10:00:00Z' },
        {
          id: 2, role: 'assistant', content: '打算旅行几天？', kind: 'message',
          payload: {
            reply: '打算旅行几天？', conditions: { destination: '杭州' },
            kind: 'message', sources: [], plan: null, tips: [], notice: null, options: [], usedPreference: true,
          },
          createdAt: '2026-12-21T10:00:01Z',
        },
      ],
    })
    api.apiFetch.mockResolvedValue({
      reply: '两天行程已记录。', conditions: nextConditions, kind: 'message',
      sources: [], plan: null, tips: [], notice: null, options: [], sessionId: 7, usedPreference: true,
    })
    const view = render(<PlanningChat token="test-token" scope={{ mode: 'normal' }} sessionId={7} />)

    expect(await screen.findByText('想去杭州')).toBeInTheDocument()
    expect(await screen.findByText('打算旅行几天？')).toBeInTheDocument()
    expect(screen.getByText('已使用旅行偏好')).toBeInTheDocument()
    fireEvent.change(view.getByLabelText('旅行需求'), { target: { value: '两天' } })
    fireEvent.click(view.getByRole('button', { name: '发送' }))
    expect(await screen.findByText('两天行程已记录。')).toBeInTheDocument()
    expect(api.apiFetch.mock.calls[0][2].body).toMatchObject({ sessionId: 7, message: '两天' })
  })
})
