import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from 'react'
import { Avatar, Button, Tag } from 'animal-island-ui'
import { resolveImageUrl } from '../../lib/images'
import { ApiRequestError } from '../../lib/api'
import { fetchNoteDetail, setNoteCollected, setNoteLiked } from '../../lib/notes'
import type { NoteDetail } from '../../lib/notes'
import { useAuth } from '../auth/useAuth'
import { NoteComments } from './NoteComments'
import { CategoryPicker } from '../favorites/CategoryPicker'

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

function DetailImage({ url, index, onPreview }: { url: string; index: number; onPreview: (source: string) => void }) {
  const source = resolveImageUrl(url)
  const [failed, setFailed] = useState(false)
  const [loaded, setLoaded] = useState(false)

  useEffect(() => {
    if (!source || loaded) return
    const timer = window.setTimeout(() => setFailed(true), 10_000)
    return () => window.clearTimeout(timer)
  }, [source, loaded])

  if (!source || failed) {
    return (
      <div className={`detail-image detail-image--fallback detail-image--${index % 3}`}>
        <span>旅途影像</span>
      </div>
    )
  }
  return (
    <button type="button" className="detail-image detail-image-button" disabled={!loaded} aria-label={`查看第 ${index + 1} 张图片`} onClick={() => onPreview(source)}>
      <img src={source} alt="" loading={index === 0 ? 'eager' : 'lazy'} onLoad={() => setLoaded(true)} onError={() => setFailed(true)} />
    </button>
  )
}

function ImagePreview({ source, onClose }: { source: string; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    return () => element?.close()
  }, [])

  return (
    <dialog ref={dialog} className="detail-image-preview" aria-label="旅途大图" onCancel={onClose}>
      <button type="button" className="preview-close" onClick={onClose} aria-label="关闭大图">×</button>
      <img src={source} alt="旅途影像" />
    </dialog>
  )
}

function ActionIcon({ name }: { name: 'heart' | 'comment' | 'bookmark' }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round">
      {name === 'heart' ? <path d="M12 20S3.5 15.6 3.5 9.6a4.6 4.6 0 0 1 8.5-2.5 4.6 4.6 0 0 1 8.5 2.5C20.5 15.6 12 20 12 20Z" /> : null}
      {name === 'comment' ? <path d="M20.5 11.4a8.5 8.5 0 0 1-12 7.8l-4.8 1.3 1.4-4.6a8.5 8.5 0 1 1 15.4-4.5Z" /> : null}
      {name === 'bookmark' ? <path d="M6 4.5h12v15l-6-4.1-6 4.1Z" /> : null}
    </svg>
  )
}

export function NoteDetailPage({ noteId, initialScroll = 0, onBack, onLogin, onLikeCountChange, onFavoriteChange, unavailableBackLabel = '返回发现' }: {
  noteId: number
  initialScroll?: number
  onBack: () => void
  onLogin: () => void
  onLikeCountChange: (count: number) => void
  onFavoriteChange: () => void
  unavailableBackLabel?: string
}) {
  const { session } = useAuth()
  const accessToken = session?.access_token ?? null
  const [note, setNote] = useState<NoteDetail | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<{ message: string; unavailable: boolean } | null>(null)
  const [retry, setRetry] = useState(0)
  const [pending, setPending] = useState<'like' | 'favorite' | null>(null)
  const [notice, setNotice] = useState<{ text: string; error?: boolean } | null>(null)
  const [preview, setPreview] = useState<string | null>(null)
  const [showCategoryPicker, setShowCategoryPicker] = useState(false)
  const commentsRef = useRef<HTMLElement>(null)
  const active = useRef(false)
  const mutationPending = useRef(false)
  const pendingScrollRestore = useRef(false)

  const readDetail = useEffectEvent((signal: AbortSignal) => fetchNoteDetail(noteId, accessToken, signal))
  const syncLikeCount = useEffectEvent((count: number) => onLikeCountChange(count))

  useEffect(() => {
    const controller = new AbortController()
    active.current = true
    readDetail(controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return
        setNote(data)
        syncLikeCount(data.likeCount)
        setLoading(false)
      })
      .catch((reason: unknown) => {
        if (controller.signal.aborted) return
        setError({
          message: reason instanceof Error ? reason.message : '请稍后重试',
          unavailable: reason instanceof ApiRequestError && reason.status === 404,
        })
        setLoading(false)
      })
    return () => {
      active.current = false
      controller.abort()
    }
  }, [noteId, retry])

  useLayoutEffect(() => {
    window.scrollTo(0, loading ? 0 : initialScroll)
    pendingScrollRestore.current = !loading && window.scrollY < initialScroll
  }, [loading, initialScroll])

  const restoreAfterComments = () => {
    if (!pendingScrollRestore.current) return
    pendingScrollRestore.current = false
    window.scrollTo(0, initialScroll)
  }

  const changeInteraction = async (kind: 'like' | 'favorite') => {
    if (!accessToken) {
      onLogin()
      return
    }
    if (!note || mutationPending.current) return
    mutationPending.current = true
    setPending(kind)
    setNotice(null)
    try {
      if (kind === 'like') {
        const next = await setNoteLiked(note.id, !note.liked, accessToken)
        onLikeCountChange(next.likeCount)
        if (!active.current) return
        setNote((current) => current && { ...current, ...next })
      } else {
        const next = await setNoteCollected(note.id, !note.collected, accessToken)
        onFavoriteChange()
        if (!active.current) return
        setNote((current) => current && { ...current, ...next, categoryId: null, categoryName: null })
        setNotice({ text: next.collected ? '已保存到「未分类」' : '已取消收藏' })
      }
    } catch (reason) {
      if (active.current) setNotice({ text: reason instanceof ApiRequestError ? reason.message : '操作未完成，请重试', error: true })
    } finally {
      mutationPending.current = false
      if (active.current) setPending(null)
    }
  }

  return (
    <main className="app-shell detail-page">
      <header className="detail-topbar">
        <Button type="text" size="small" onClick={onBack}>
          ← 返回
        </Button>
        <span>笔记详情</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>

      {loading ? (
        <div className="detail-loading">
          <div className="detail-image detail-image--skeleton" />
          <p className="load-more-state">正在打开这篇笔记…</p>
        </div>
      ) : error || !note ? (
        <div className="empty-state">
          <span className="empty-orb" aria-hidden="true" />
          <h2>{error?.unavailable ? '该笔记已不可用' : '笔记加载失败'}</h2>
          <p>{error?.message ?? '请稍后重试'}</p>
          {error?.unavailable ? <Button type="primary" onClick={onBack}>{unavailableBackLabel}</Button> : (
            <Button type="primary" onClick={() => { setError(null); setLoading(true); setRetry((value) => value + 1) }}>重新加载</Button>
          )}
        </div>
      ) : (
        <article className="detail-content">
          {note.images.length ? (
            <div className="detail-gallery" aria-label="笔记图片">
              {note.images.map((url, index) => (
                <DetailImage url={url} index={index} key={`${url}-${index}`} onPreview={setPreview} />
              ))}
            </div>
          ) : (
            <div className="detail-image detail-image--fallback detail-image--0">
              <span>{note.city}</span>
            </div>
          )}

          <div className="detail-meta">
            <span className="chip">{note.city}</span>
            <time dateTime={note.createdAt}>{formatDate(note.createdAt)}</time>
          </div>

          <h1 className="detail-title">{note.title}</h1>

          <div className="detail-author">
            <Avatar
              size={40}
              shape="circle"
              src={note.authorAvatarUrl ? resolveImageUrl(note.authorAvatarUrl) ?? undefined : undefined}
              alt={note.authorNickname}
            >
              {note.authorNickname.slice(0, 1)}
            </Avatar>
            <span>
              <strong>{note.authorNickname}</strong>
              <small>旅行笔记作者</small>
            </span>
          </div>

          <div className="detail-tags">
            {note.tags.map((tag) => (
              <Tag key={tag} size="small" variant="soft" color="app-blue">
                {tag}
              </Tag>
            ))}
          </div>

          <div className="detail-body">{note.body}</div>

          <div className="detail-actions">
            <button type="button" aria-pressed={note.liked} disabled={pending !== null} onClick={() => void changeInteraction('like')}>
              <ActionIcon name="heart" />
              <span>{note.liked ? '已赞' : '点赞'} {note.likeCount}</span>
            </button>
            <button type="button" onClick={() => commentsRef.current?.scrollIntoView({ block: 'start' })}>
              <ActionIcon name="comment" />
              <span>评论 {note.commentCount}</span>
            </button>
            <button type="button" aria-pressed={note.collected} disabled={pending !== null} onClick={() => void changeInteraction('favorite')}>
              <ActionIcon name="bookmark" />
              <span>{note.collected ? '已收藏' : '收藏'} {note.collectedCount}</span>
            </button>
          </div>
          {note.collected && accessToken ? (
            <div className="detail-favorite-category">
              <span>收藏分类：<strong>{note.categoryName ?? '未分类'}</strong></span>
              <button type="button" className="text-button" disabled={pending !== null} onClick={() => setShowCategoryPicker(true)}>更改分类</button>
            </div>
          ) : null}
          {notice ? (
            <p className={notice.error ? 'interaction-error' : 'auth-notice'} role={notice.error ? 'alert' : 'status'}>
              {notice.text}
            </p>
          ) : null}
          <NoteComments
            sectionRef={commentsRef}
            noteId={note.id}
            count={note.commentCount}
            accessToken={accessToken}
            onLogin={onLogin}
            onInitialLoadComplete={restoreAfterComments}
            onCountChange={(update) => setNote((current) => current && {
              ...current,
              commentCount: typeof update === 'number' ? update : update(current.commentCount),
            })}
          />
        </article>
      )}
      {preview ? <ImagePreview source={preview} onClose={() => setPreview(null)} /> : null}
      {showCategoryPicker && accessToken && note?.collected ? <CategoryPicker
        token={accessToken}
        noteId={note.id}
        categoryId={note.categoryId}
        onClose={() => setShowCategoryPicker(false)}
        onCategoriesChanged={onFavoriteChange}
        onMoved={(categoryId, categoryName) => {
          setNote((current) => current && { ...current, categoryId, categoryName })
          setNotice({ text: `已移动到「${categoryName ?? '未分类'}」` })
          setShowCategoryPicker(false)
          onFavoriteChange()
        }}
      /> : null}
    </main>
  )
}
