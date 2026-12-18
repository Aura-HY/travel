import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from 'react'
import type { FormEvent, Ref } from 'react'
import { ApiRequestError } from '../../lib/api'
import { addNoteComment, deleteNoteComment, fetchComments } from '../../lib/notes'
import type { CommentPage, NoteComment } from '../../lib/notes'

const COMMENT_LIMIT = 300

function formatTime(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日 ${date.getHours()}:${minutes}`
}

function errorMessage(reason: unknown): string {
  return reason instanceof ApiRequestError ? reason.message : '操作未完成，请重试'
}

export function NoteComments({ sectionRef, noteId, count, accessToken, onLogin, onCountChange, onInitialLoadComplete }: {
  sectionRef: Ref<HTMLElement>
  noteId: number
  count: number
  accessToken: string | null
  onLogin: () => void
  onCountChange: (count: number | ((previous: number) => number)) => void
  onInitialLoadComplete: () => void
}) {
  const [items, setItems] = useState<NoteComment[]>([])
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [draft, setDraft] = useState('')
  const [pending, setPending] = useState<'load' | 'submit' | 'delete' | null>('load')
  const [failedPage, setFailedPage] = useState<number | null>(null)
  const [operationError, setOperationError] = useState<string | null>(null)
  const active = useRef(false)
  const inFlight = useRef(true)
  const firstLoadComplete = useRef(false)
  const trimmed = draft.trim()
  const length = Array.from(trimmed).length
  const canSend = length > 0 && length <= COMMENT_LIMIT

  const applyPage = (data: CommentPage) => {
    setItems((current) => {
      if (data.page === 1) return data.items
      const known = new Set(current.map((item) => item.id))
      return [...current, ...data.items.filter((item) => !known.has(item.id))]
    })
    setPage(data.page)
    setHasMore(data.hasMore)
    onCountChange(data.totalCount)
    setFailedPage(null)
  }

  const initialLoad = useEffectEvent((signal: AbortSignal) => fetchComments(noteId, 1, accessToken, signal))
  const applyInitialPage = useEffectEvent((data: CommentPage) => applyPage(data))

  useEffect(() => {
    const controller = new AbortController()
    active.current = true
    initialLoad(controller.signal)
      .then((result) => {
        if (!controller.signal.aborted) applyInitialPage(result)
      })
      .catch(() => {
        if (!controller.signal.aborted) setFailedPage(1)
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          inFlight.current = false
          setPending(null)
        }
      })
    return () => {
      active.current = false
      controller.abort()
    }
  }, [noteId])

  useLayoutEffect(() => {
    if (pending === null && !firstLoadComplete.current) {
      firstLoadComplete.current = true
      onInitialLoadComplete()
    }
  }, [pending, onInitialLoadComplete])

  const loadPage = async (nextPage: number) => {
    try {
      const result = await fetchComments(noteId, nextPage, accessToken)
      if (active.current) applyPage(result)
    } catch {
      if (active.current) setFailedPage(nextPage)
    }
  }

  const retryPage = async (nextPage: number) => {
    if (inFlight.current) return
    inFlight.current = true
    setPending('load')
    await loadPage(nextPage)
    inFlight.current = false
    if (active.current) setPending(null)
  }

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (!accessToken || !canSend || inFlight.current) return
    inFlight.current = true
    setPending('submit')
    setOperationError(null)
    try {
      const comment = await addNoteComment(noteId, trimmed, accessToken)
      if (!active.current) return
      setItems((current) => [comment, ...current])
      onCountChange((previous) => previous + 1)
      setDraft('')
      await loadPage(1)
    } catch (reason) {
      if (active.current) setOperationError(errorMessage(reason))
    } finally {
      inFlight.current = false
      if (active.current) setPending(null)
    }
  }

  const remove = async (comment: NoteComment) => {
    if (!accessToken || !comment.mine || inFlight.current || !window.confirm('确定删除这条评论吗？')) return
    inFlight.current = true
    setPending('delete')
    setOperationError(null)
    try {
      await deleteNoteComment(comment.id, accessToken)
      if (!active.current) return
      setItems((current) => current.filter((item) => item.id !== comment.id))
      onCountChange((previous) => Math.max(0, previous - 1))
      await loadPage(1)
    } catch (reason) {
      if (active.current) setOperationError(errorMessage(reason))
    } finally {
      inFlight.current = false
      if (active.current) setPending(null)
    }
  }

  return (
    <section ref={sectionRef} className="note-comments" aria-labelledby="note-comments-heading">
      <header className="note-comments-heading">
        <h2 id="note-comments-heading">评论 <span>{count}</span></h2>
        <span className="note-comments-order">最新在前</span>
      </header>
      {accessToken ? (
        <form className="comment-composer" onSubmit={submit}>
          <label htmlFor="comment-draft" className="comment-label">写下你的旅行感受</label>
          <textarea
            id="comment-draft"
            value={draft}
            rows={3}
            disabled={pending === 'submit'}
            onChange={(event) => setDraft(event.target.value)}
            placeholder="说说你的想法…"
            aria-describedby="comment-length"
            aria-invalid={length > COMMENT_LIMIT}
          />
          <div className="comment-composer-footer">
            <span id="comment-length" className={length > COMMENT_LIMIT ? 'interaction-error' : ''}>{length}/{COMMENT_LIMIT} 字</span>
            <button className="comment-send" type="submit" disabled={!canSend || pending !== null}>
              {pending === 'submit' ? '发送中…' : '发表评论'}
            </button>
          </div>
        </form>
      ) : (
        <button className="comment-login" type="button" onClick={onLogin}>登录后发表评论 <span aria-hidden="true">→</span></button>
      )}

      {operationError ? <p className="interaction-error" role="alert">{operationError}</p> : null}
      {items.length ? (
        <ul className="comment-list" aria-label="评论列表">
          {items.map((item) => (
            <li key={item.id} className="comment-item">
              <span className="comment-avatar" aria-hidden="true">{item.authorNickname.slice(0, 1)}</span>
              <div className="comment-main">
                <div className="comment-meta">
                  <strong>{item.authorNickname}</strong>
                  <time dateTime={item.createdAt}>{formatTime(item.createdAt)}</time>
                </div>
                <p>{item.content}</p>
                {item.mine ? (
                  <button type="button" className="comment-delete" disabled={pending !== null} onClick={() => void remove(item)}>删除</button>
                ) : null}
              </div>
            </li>
          ))}
        </ul>
      ) : pending === 'load' ? (
        <p className="load-more-state" role="status">正在加载评论…</p>
      ) : page > 0 && failedPage === null ? (
        <div className="comment-empty">{count > 0 ? '暂无可显示的评论，来分享你的旅行感受吧。' : '还没有评论，来分享第一份旅行感受吧。'}</div>
      ) : null}
      {failedPage !== null ? (
        <div className="comment-retry" role="alert">
          <span>评论加载失败，请重试</span>
          <button type="button" className="text-button" disabled={pending !== null} onClick={() => void retryPage(failedPage)}>重新加载</button>
        </div>
      ) : hasMore ? (
        <button type="button" className="comment-more" disabled={pending !== null} onClick={() => void retryPage(page + 1)}>
          {pending === 'load' ? '正在加载…' : '加载更多评论'}
        </button>
      ) : null}
    </section>
  )
}
