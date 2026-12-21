import { useEffect, useState } from 'react'
import { Tag } from 'animal-island-ui'
import { resolveImageUrl } from '../../lib/images'
import type { NoteSummary } from '../../lib/notes'

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getMonth() + 1}月${date.getDate()}日`
}

function NoteCover({ note }: { note: NoteSummary }) {
  const source = resolveImageUrl(note.coverImageUrl)
  const [failed, setFailed] = useState(false)
  const [loaded, setLoaded] = useState(false)

  useEffect(() => {
    if (!source || loaded) return
    const timer = window.setTimeout(() => setFailed(true), 8000)
    return () => window.clearTimeout(timer)
  }, [source, loaded])

  if (source && !failed) {
    return (
      <div className="note-cover">
        <img src={source} alt="" loading="lazy" onLoad={() => setLoaded(true)} onError={() => setFailed(true)} />
      </div>
    )
  }
  return (
    <div className={`note-cover note-cover--fallback note-cover--${note.city.length % 3}`}>
      <span>{note.city}</span>
    </div>
  )
}

export function NoteCard({ note, onOpen }: { note: NoteSummary; onOpen?: () => void }) {
  return (
    <button type="button" className="note-card" onClick={onOpen} aria-label={`打开笔记：${note.title}`}>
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
              <Tag key={tag} size="small" variant="soft" color="app-blue">
                {tag}
              </Tag>
            ))}
          </div>
          <span className="note-likes">♥ {note.likeCount}</span>
        </div>
        <time dateTime={note.createdAt}>{formatDate(note.createdAt)}</time>
      </div>
    </button>
  )
}
