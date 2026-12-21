import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { apiFetch, ApiRequestError } from '../../lib/api'
import type { PlanningScope } from './PlanningScope'

export interface PlanningConditions {
  destination: string | null
  days: number | null
  transport: string | null
  date: string | null
  budget: string | null
  interests: string | null
}

interface PlanningMessage {
  role: 'user' | 'assistant'
  content: string
}

interface PlanningResponse {
  reply: string
  conditions: PlanningConditions
}

const emptyConditions: PlanningConditions = {
  destination: null, days: null, transport: null, date: null, budget: null, interests: null,
}

export function PlanningChat({ token, scope }: { token: string; scope: PlanningScope }) {
  const [messages, setMessages] = useState<PlanningMessage[]>([])
  const [conditions, setConditions] = useState(emptyConditions)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const pendingRef = useRef(false)
  const activeRequest = useRef<AbortController | null>(null)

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
    const controller = new AbortController()
    activeRequest.current = controller
    const timeout = window.setTimeout(() => controller.abort(), 30_000)
    try {
      const response = await apiFetch<PlanningResponse>('/planning/messages', token, {
        method: 'POST', body: { message: content, conditions, scope }, signal: controller.signal,
      })
      setMessages((current) => [...current, { role: 'user', content }, { role: 'assistant', content: response.reply }])
      setConditions(response.conditions)
      setDraft('')
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '暂时无法完成规划，请重试。已输入的内容会保留。')
    } finally {
      window.clearTimeout(timeout)
      if (activeRequest.current === controller) activeRequest.current = null
      pendingRef.current = false
      setPending(false)
    }
  }

  return (
    <div className="planning-chat">
      <div className="planning-messages" aria-live="polite">
        {messages.length === 0 ? <p>说说想去的地方，一起安排旅程。</p> : messages.map((message, index) => (
          <p className={`planning-message planning-message--${message.role}`} key={index}>{message.content}</p>
        ))}
        {pending ? <p role="status">正在思考，请稍候…</p> : null}
      </div>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}
      <form onSubmit={send} className="planning-input">
        <label className="visually-hidden" htmlFor="planning-message">旅行需求</label>
        <textarea id="planning-message" value={draft} onChange={(event) => setDraft(event.target.value)}
          placeholder="下一站，想去哪里？" rows={2} disabled={pending} />
        <button className="primary-button" type="submit" disabled={pending}>{pending ? '发送中…' : '发送'}</button>
      </form>
    </div>
  )
}
