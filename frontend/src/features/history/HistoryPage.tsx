import { useEffect, useState } from 'react'
import {
  deleteHistorySession, fetchHistorySessions, fetchPreference, savePreference,
} from '../../lib/history'
import type { HistorySessionSummary, TravelPreference } from '../../lib/history'

export function HistoryPage({ token, onBack, onOpenSession, onNewSession }: {
  token: string
  onBack: () => void
  onOpenSession: (id: number) => void
  onNewSession: () => void
}) {
  const [sessions, setSessions] = useState<HistorySessionSummary[] | null>(null)
  const [preference, setPreference] = useState<TravelPreference | null>(null)
  const [content, setContent] = useState('')
  const [enabled, setEnabled] = useState(false)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([fetchHistorySessions(token), fetchPreference(token)])
      .then(([history, pref]) => {
        if (controller.signal.aborted) return
        setSessions(history)
        setPreference(pref)
        setContent(pref.content)
        setEnabled(pref.enabled)
        setError(null)
      })
      .catch(() => { if (!controller.signal.aborted) setError('历史加载失败，请重试') })
    return () => controller.abort()
  }, [token, reload])

  const save = async () => {
    if (saving) return
    setSaving(true)
    setMessage(null)
    try {
      const saved = await savePreference(token, content, enabled)
      setPreference(saved)
      setContent(saved.content)
      setEnabled(saved.enabled)
      setMessage(saved.enabled ? '旅行偏好已保存，下一轮规划生效' : '旅行偏好已关闭')
    } catch (reason) {
      setMessage(reason instanceof Error ? reason.message : '偏好保存失败')
    } finally {
      setSaving(false)
    }
  }

  const remove = async (id: number, title: string) => {
    if (!window.confirm(`删除会话「${title}」？独立保存的行程不会受影响。`)) return
    try {
      await deleteHistorySession(token, id)
      setReload((value) => value + 1)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '删除失败，请重试')
    }
  }

  return (
    <section className="page history-page">
      <button type="button" className="text-button trip-back" onClick={onBack}>← 返回我的</button>
      <p className="eyebrow">MY MEMORY</p>
      <h1>规划历史与偏好</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}

      <section className="preference-card" aria-label="旅行偏好">
        <h2>旅行偏好</h2>
        <p className="preference-help">开启后从下一轮规划起参考；本次明确提出的条件优先。</p>
        <label className="preference-toggle">
          <input type="checkbox" checked={enabled} onChange={(event) => setEnabled(event.target.checked)} />
          <span>使用旅行偏好{preference?.enabled ? '（当前已开启）' : ''}</span>
        </label>
        <textarea aria-label="偏好内容" value={content} maxLength={300} rows={3}
          onChange={(event) => setContent(event.target.value)}
          placeholder="例如：喜欢步行和公共交通，行程节奏轻松一些。" />
        <button type="button" className="primary-button" disabled={saving} onClick={() => void save()}>
          {saving ? '保存中…' : '保存偏好'}
        </button>
        {message ? <p className="auth-notice" role="status">{message}</p> : null}
      </section>

      <section className="history-sessions">
        <div className="history-heading">
          <h2>历史会话</h2>
          <button type="button" className="secondary-button" onClick={onNewSession}>新对话</button>
        </div>
        {sessions === null ? <p className="load-more-state">正在加载…</p> : sessions.length === 0 ? (
          <div className="empty-state">
            <span className="empty-orb" aria-hidden="true" />
            <h3>还没有规划历史</h3>
            <p>在 AI 规划里发送第一条消息后，会自动保存到这里。</p>
          </div>
        ) : (
          <ul className="history-list">
            {sessions.map((session) => (
              <li className="history-card" key={session.id}>
                <div>
                  <h3>{session.title}</h3>
                  <p>{session.destination ?? '未确定目的地'} · {session.messageCount} 条消息</p>
                  <small>{formatDate(session.updatedAt)}</small>
                </div>
                <div className="history-actions">
                  <button type="button" className="primary-button" onClick={() => onOpenSession(session.id)}>打开</button>
                  <button type="button" className="secondary-button" onClick={() => void remove(session.id, session.title)}>删除</button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </section>
  )
}

function formatDate(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : `${date.getMonth() + 1}月${date.getDate()}日`
}
