import { useEffect, useState } from 'react'
import { Avatar, Button, Tag } from 'animal-island-ui'
import { resolveImageUrl } from '../../lib/images'
import { fetchNoteDetail } from '../../lib/notes'
import type { NoteDetail } from '../../lib/notes'

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

function DetailImage({ url, index }: { url: string; index: number }) {
  const source = resolveImageUrl(url)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    if (!source) return
    const timer = window.setTimeout(() => setFailed(true), 10_000)
    return () => window.clearTimeout(timer)
  }, [source])

  if (!source || failed) {
    return (
      <div className={`detail-image detail-image--fallback detail-image--${index % 3}`}>
        <span>旅途影像</span>
      </div>
    )
  }
  return (
    <div className="detail-image">
      <img src={source} alt="" loading={index === 0 ? 'eager' : 'lazy'} onError={() => setFailed(true)} />
    </div>
  )
}

export function NoteDetailPage({ noteId, onBack }: { noteId: number; onBack: () => void }) {
  const [note, setNote] = useState<NoteDetail | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    window.scrollTo(0, 0)
    fetchNoteDetail(noteId)
      .then((data) => {
        if (!active) return
        setNote(data)
        setLoading(false)
      })
      .catch((reason: unknown) => {
        if (!active) return
        setError(reason instanceof Error ? reason.message : '笔记不可用')
        setLoading(false)
      })
    return () => {
      active = false
    }
  }, [noteId])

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
          <h2>笔记不可用</h2>
          <p>{error ?? '这篇笔记可能已撤回或不存在。'}</p>
          <Button type="primary" onClick={onBack}>
            返回发现
          </Button>
        </div>
      ) : (
        <article className="detail-content">
          {note.images.length ? (
            <div className="detail-gallery" aria-label="笔记图片">
              {note.images.map((url, index) => (
                <DetailImage url={url} index={index} key={`${url}-${index}`} />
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
            <Button type="primary" block onClick={() => setToast('点赞功能将在下一步接入')}>
              ♥ {note.likeCount}
            </Button>
            <Button type="default" block onClick={() => setToast('评论功能将在下一步接入')}>
              评论 {note.commentCount}
            </Button>
            <Button type="default" block onClick={() => setToast('收藏功能将在收藏 story 接入')}>
              收藏 {note.collectedCount}
            </Button>
          </div>
          {toast ? (
            <p className="auth-notice" role="status">
              {toast}
            </p>
          ) : null}
        </article>
      )}
    </main>
  )
}
