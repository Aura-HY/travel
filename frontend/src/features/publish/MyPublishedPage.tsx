import { useEffect, useState } from 'react'
import { resolveImageUrl } from '../../lib/images'
import { fetchMyNotes, withdrawNote } from '../../lib/notes'
import type { MyNote } from '../../lib/notes'

export function MyPublishedPage({ token, onBack, onOpenNote, onChanged }: {
  token: string
  onBack: () => void
  onOpenNote: (noteId: number) => void
  onChanged?: () => void
}) {
  const [notes, setNotes] = useState<MyNote[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetchMyNotes(token)
      .then((items) => {
        if (!controller.signal.aborted) {
          setNotes(items)
          setError(null)
        }
      })
      .catch(() => { if (!controller.signal.aborted) setError('发布列表加载失败，请重试') })
    return () => controller.abort()
  }, [token, reload])

  const withdraw = async (note: MyNote) => {
    if (!window.confirm(`撤回「${note.title}」？撤回后会退出发现在收藏资料选择，旧引用将显示原文已不可用。`)) return
    try {
      await withdrawNote(token, note.id)
      setReload((value) => value + 1)
      onChanged?.()
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '撤回失败，请重试')
    }
  }

  return (
    <section className="page my-published-page">
      <button type="button" className="text-button trip-back" onClick={onBack}>← 返回我的</button>
      <p className="eyebrow">MY STORIES</p>
      <h1>我的发布</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}
      {notes === null ? (error ? null : <p className="load-more-state">正在加载…</p>) : notes.length === 0 ? (
        <div className="empty-state">
          <span className="empty-orb" aria-hidden="true" />
          <h2>还没有发布的笔记</h2>
          <p>在发现页点击「发布笔记」分享你的旅行。</p>
        </div>
      ) : (
        <ul className="trip-list">
          {notes.map((note) => {
            const cover = resolveImageUrl(note.coverImageUrl)
            return (
              <li className="trip-card my-note-card" key={note.id}>
                {cover ? <img className="my-note-cover" src={cover} alt={note.title} /> : null}
                <div className="trip-card-main">
                  <h2>{note.title}</h2>
                  <p>{note.city ?? '未填写城市'} · {formatDate(note.createdAt)}</p>
                </div>
                <div className="trip-card-actions">
                  <button type="button" className="primary-button" onClick={() => onOpenNote(note.id)}>查看</button>
                  <button type="button" className="secondary-button" onClick={() => void withdraw(note)}>撤回</button>
                </div>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}

function formatDate(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : `${date.getMonth() + 1}月${date.getDate()}日`
}
