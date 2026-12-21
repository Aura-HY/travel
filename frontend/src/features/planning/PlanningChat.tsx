import { useEffect, useRef, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { apiFetch, ApiRequestError } from '../../lib/api'
import { fetchNoteDetail } from '../../lib/notes'
import { saveTrip } from '../../lib/trips'
import type { PlanningScope } from './PlanningScope'

export interface PlanningConditions {
  destination: string | null
  days: number | null
  transport: string | null
  date: string | null
  budget: string | null
  interests: string | null
}

export interface PlanningSource {
  noteId: number
  title: string
  city: string | null
  available?: boolean
}

export interface PlanningPlanItem {
  title: string
  detail: string
  noteId: number | null
}

export interface PlanningDayPlan {
  day: number
  items: PlanningPlanItem[]
}

export interface PlanningPlan {
  destination: string | null
  days: number
  transport: string | null
  dayPlans: PlanningDayPlan[]
}

export interface PlanningOption {
  id: string
  label: string
}

interface PlanningMessage {
  role: 'user' | 'assistant'
  content: string
  kind?: string
  sources?: PlanningSource[]
  plan?: PlanningPlan | null
  tips?: string[]
  notice?: string | null
  options?: PlanningOption[]
  saved?: boolean
}

interface PlanningResponse {
  reply: string
  conditions: PlanningConditions
  kind?: string
  sources?: PlanningSource[]
  plan?: PlanningPlan | null
  tips?: string[]
  notice?: string | null
  options?: PlanningOption[]
}

const emptyConditions: PlanningConditions = {
  destination: null, days: null, transport: null, date: null, budget: null, interests: null,
}

export function PlanningChat({ token, scope, onOpenNote, onOpenScope, onSwitchNormal, scopeControl, onOpenTrip }: {
  token: string
  scope: PlanningScope
  onOpenNote?: (noteId: number) => void
  onOpenScope?: () => void
  onSwitchNormal?: () => void
  scopeControl?: ReactNode
  onOpenTrip?: (tripId: number) => void
}) {
  const [messages, setMessages] = useState<PlanningMessage[]>([])
  const [conditions, setConditions] = useState(emptyConditions)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [errorOptions, setErrorOptions] = useState<PlanningOption[] | null>(null)
  const [unavailableIds, setUnavailableIds] = useState<Set<number>>(new Set())
  const [pending, setPending] = useState(false)
  const [savingIndex, setSavingIndex] = useState<number | null>(null)
  const pendingRef = useRef(false)
  const activeRequest = useRef<AbortController | null>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)

  useEffect(() => () => activeRequest.current?.abort(), [])

  const send = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const content = draft.trim()
    if (!content) {
      setError('请先输入旅行需求')
      return
    }
    if (pendingRef.current) return
    pendingRef.current = true
    setPending(true)
    setError(null)
    setErrorOptions(null)
    const controller = new AbortController()
    activeRequest.current = controller
    const timeout = window.setTimeout(() => controller.abort(), 90_000)
    try {
      const response = await apiFetch<PlanningResponse>('/planning/messages', token, {
        method: 'POST', body: { message: content, conditions, scope }, signal: controller.signal,
      })
      const assistant: PlanningMessage = {
        role: 'assistant',
        content: response.reply,
        kind: response.kind,
        sources: response.sources ?? [],
        plan: response.plan ?? null,
        tips: response.tips ?? [],
        notice: response.notice ?? null,
        options: response.options ?? [],
      }
      setMessages((current) => [...current, { role: 'user', content }, assistant])
      setConditions(response.conditions)
      if (response.kind !== 'no_match') setDraft('')
    } catch (reason) {
      if (reason instanceof ApiRequestError) {
        setError(reason.message)
        setErrorOptions(reason.code === 'SCOPE_UNAVAILABLE' ? [
          { id: 'change_scope', label: '更改资料范围' },
          { id: 'switch_normal', label: '切换普通规划' },
        ] : null)
      } else {
        setError('暂时无法完成规划，请重试。已输入的内容会保留。')
        setErrorOptions(null)
      }
    } finally {
      window.clearTimeout(timeout)
      if (activeRequest.current === controller) activeRequest.current = null
      pendingRef.current = false
      setPending(false)
    }
  }

  const handleOption = (id: string) => {
    if (id === 'change_scope') {
      onOpenScope?.()
      return
    }
    if (id === 'switch_normal') {
      onSwitchNormal?.()
      setError(null)
      setErrorOptions(null)
    }
    inputRef.current?.focus()
  }

  const isUnavailable = (source: PlanningSource | undefined) =>
    Boolean(source && (source.available === false || unavailableIds.has(source.noteId)))

  const openSource = async (source: PlanningSource | undefined, noteId: number | null) => {
    if (!source || noteId === null || isUnavailable(source)) return
    try {
      await fetchNoteDetail(noteId, token)
      onOpenNote?.(noteId)
    } catch (reason) {
      if (reason instanceof ApiRequestError && reason.status === 404) {
        setUnavailableIds((current) => new Set(current).add(noteId))
        return
      }
      onOpenNote?.(noteId)
    }
  }

  const saveMessage = async (message: PlanningMessage, index: number) => {
    if (!message.plan || message.saved) return
    setSavingIndex(index)
    setError(null)
    try {
      const trip = await saveTrip(token, {
        destination: message.plan.destination ?? '',
        days: message.plan.days,
        transport: message.plan.transport ?? '',
        tips: message.tips ?? [],
        dayPlans: message.plan.dayPlans,
        sources: (message.sources ?? []).map((source) => ({
          noteId: source.noteId, title: source.title, city: source.city,
        })),
      })
      setMessages((current) => current.map((item, itemIndex) =>
        itemIndex === index ? { ...item, saved: true } : item))
      onOpenTrip?.(trip.id)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '保存行程失败，请重试')
    } finally {
      setSavingIndex(null)
    }
  }

  return (
    <div className="planning-chat">
      <div className="planning-messages" aria-live="polite">
        {messages.length === 0 ? <p>说说想去的地方，一起安排旅程。</p> : messages.map((message, index) => (
          message.role === 'user' ? (
            <p className="planning-message planning-message--user" key={index}>{message.content}</p>
          ) : (
            <div className={`planning-message planning-message--assistant${message.plan ? ' planning-message--plan' : ''}`} key={index}>
              <p className="planning-reply">{message.content}</p>
              {message.notice ? <p className="planning-notice" role="status">{message.notice}</p> : null}
              {message.sources && message.sources.length > 0 ? (
                <div className="planning-sources" aria-label="引用资料">
                  <span>引用资料</span>
                  {message.sources.map((source) => (
                    isUnavailable(source) ? (
                      <span className="planning-supplement" key={source.noteId}>原文已不可用</span>
                    ) : (
                      <button type="button" className="planning-cite" key={source.noteId}
                        onClick={() => void openSource(source, source.noteId)}>
                        {source.title}
                      </button>
                    )
                  ))}
                </div>
              ) : null}
              {message.plan ? (
                <div className="planning-plan">
                  <div className="planning-plan-meta">
                    <span>{message.plan.destination}</span>
                    <span>{message.plan.days} 天</span>
                    <span>{message.plan.transport}</span>
                  </div>
                  {message.plan.dayPlans.map((day) => (
                    <section className="planning-day" key={day.day} aria-label={`第 ${day.day} 天`}>
                      <h4>第 {day.day} 天</h4>
                      <ul>
                        {day.items.map((item, itemIndex) => {
                          const source = item.noteId === null ? undefined
                            : message.sources?.find((entry) => entry.noteId === item.noteId)
                          return (
                            <li className="planning-plan-item" key={`${day.day}-${itemIndex}`}>
                              <div>
                                <strong>{item.title}</strong>
                                {item.detail ? <p>{item.detail}</p> : null}
                              </div>
                              {item.noteId !== null ? (
                                source && !isUnavailable(source) ? (
                                  <button type="button" className="planning-cite"
                                    onClick={() => void openSource(source, item.noteId)}>
                                    {source.title}
                                  </button>
                                ) : <span className="planning-supplement">原文已不可用</span>
                              ) : <span className="planning-supplement">补充建议</span>}
                            </li>
                          )
                        })}
                      </ul>
                    </section>
                  ))}
                </div>
              ) : null}
              {message.plan ? (
                <div className="planning-save">
                  <button type="button" className="primary-button"
                    disabled={message.saved || savingIndex === index}
                    onClick={() => void saveMessage(message, index)}>
                    {message.saved ? '已保存' : savingIndex === index ? '保存中…' : '保存行程'}
                  </button>
                </div>
              ) : null}
              {message.tips && message.tips.length > 0 ? (
                <ul className="planning-tips">
                  {message.tips.map((tip, tipIndex) => <li key={tipIndex}>{tip}</li>)}
                </ul>
              ) : null}
              {message.options && message.options.length > 0 ? (
                <div className="planning-options" role="group" aria-label="下一步选项">
                  {message.options.map((option) => (
                    <button type="button" className="planning-option" key={option.id}
                      onClick={() => handleOption(option.id)}>
                      {option.label}
                    </button>
                  ))}
                </div>
              ) : null}
            </div>
          )
        ))}
        {pending ? <p role="status">正在思考，请稍候…</p> : null}
      </div>
      {error ? (
        <div className="planning-error-block">
          <p role="alert" className="interaction-error">{error}</p>
          {errorOptions ? (
            <div className="planning-options" role="group" aria-label="资料范围操作">
              {errorOptions.map((option) => (
                <button type="button" className="planning-option" key={option.id}
                  onClick={() => handleOption(option.id)}>
                  {option.label}
                </button>
              ))}
            </div>
          ) : null}
        </div>
      ) : null}
      {scopeControl ? <div className="planning-scope-slot">{scopeControl}</div> : null}
      <form onSubmit={send} className="planning-input">
        <label className="visually-hidden" htmlFor="planning-message">旅行需求</label>
        <textarea id="planning-message" ref={inputRef} value={draft} onChange={(event) => setDraft(event.target.value)}
          placeholder="下一站，想去哪里？" rows={2} disabled={pending} />
        <button className="primary-button" type="submit" disabled={pending}>{pending ? '发送中…' : '发送'}</button>
      </form>
    </div>
  )
}
