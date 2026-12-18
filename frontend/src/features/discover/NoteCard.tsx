import { useEffect, useState } from 'react'
import type { NoteSummary } from '../../lib/notes'

const IMAGE_PROXY = (import.meta.env.VITE_IMAGE_PROXY as string | undefined)?.trim() || 'https://wsrv.nl/?url='

function resolveCoverUrl(raw: string | null): string | null {
  if (!raw) return null
  if (raw.startsWith('/')) return null
  try {
    const parsed = new URL(raw)
    const isHttp = parsed.protocol === 'http:' || parsed.protocol === 'https:'
    if (!isHttp) return null
    if (IMAGE_PROXY && parsed.hostname === 'huggingface.co') {
      const suffix = IMAGE_PROXY.includes('wsrv.nl') ? '&w=640&output=webp' : ''
      return `${IMAGE_PROXY}${encodeURIComponent(raw)}${suffix}`
    }
    return raw
  } catch {
    return null
  }
}

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getMonth() + 1}月${date.getDate()}日`
}

function NoteCover({ note }: { note: NoteSummary }) {
  const source = resolveCoverUrl(note.coverImageUrl)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    if (!source) return
    const timer = window.setTimeout(() => setFailed(true), 8000)
    return () => window.clearTimeout(timer)
  }, [source])

  if (source && !failed) {
    return (
      <div className="note-cover">
        <img src={source} alt="" loading="lazy" onError={() => setFailed(true)} />
      </div>
    )
  }
  return (
    <div className={`note-cover note-cover--fallback note-cover--${note.city.length % 3}`}>
      <span>{note.city}</span>
    </div>
  )
}

export function NoteCard({ note }: { note: NoteSummary }) {
  return (
    <article className="note-card">
      <NoteCover note={note} />
      <div className="note-card-body">
        <p className="note-meta">
          <span>{note.city}</span>
          <span>·</span>
          <span>{note.authorNickname}</span>
        </p>
        <h2>{note.title}</h2>
        <div className="note-card-foot">
          <div className="note-tags">
            {note.tags.slice(0, 2).map((tag) => (
              <span key={tag}>{tag}</span>
            ))}
          </div>
          <span className="note-likes">♥ {note.likeCount}</span>
        </div>
        <time dateTime={note.createdAt}>{formatDate(note.createdAt)}</time>
      </div>
    </article>
  )
}
