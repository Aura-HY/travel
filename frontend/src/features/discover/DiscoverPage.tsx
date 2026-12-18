import { useCallback, useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { fetchLocations, fetchNotes } from '../../lib/notes'
import type { NoteLocation, NoteSummary } from '../../lib/notes'

const ALL_CITIES = '全部城市'
const IMAGE_PROXY = (import.meta.env.VITE_IMAGE_PROXY as string | undefined)?.trim() || 'https://wsrv.nl/?url='

function resolveCoverUrl(raw: string | null): string | null {
  if (!raw) return null
  // 现有两条历史数据是相对路径，云端没有对应的 uploads 文件，直接走兜底。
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

export function DiscoverPage() {
  const [locations, setLocations] = useState<NoteLocation[]>([])
  const [city, setCity] = useState(ALL_CITIES)
  const [keywordInput, setKeywordInput] = useState('')
  const [keyword, setKeyword] = useState('')
  const [notes, setNotes] = useState<NoteSummary[]>([])
  const [page, setPage] = useState(1)
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [loadingMore, setLoadingMore] = useState(false)
  const [loadMoreError, setLoadMoreError] = useState<string | null>(null)
  const requestRef = useRef(0)
  const sentinelRef = useRef<HTMLDivElement | null>(null)

  const startQuery = (nextCity: string, nextKeyword: string) => {
    setCity(nextCity)
    setKeyword(nextKeyword)
    setPage(1)
    setNotes([])
    setHasMore(false)
    setError(null)
    setLoadMoreError(null)
    setLoading(true)
  }

  useEffect(() => {
    fetchLocations()
      .then(setLocations)
      .catch(() => setLocations([]))
  }, [])

  useEffect(() => {
    const request = requestRef.current + 1
    requestRef.current = request
    let active = true
    const cityParam = city === ALL_CITIES ? undefined : city
    fetchNotes({ city: cityParam, keyword, page: 1 })
      .then((data) => {
        if (!active || request !== requestRef.current) return
        setNotes(data.items)
        setHasMore(data.hasMore)
        setPage(1)
        setLoading(false)
      })
      .catch((reason: unknown) => {
        if (!active || request !== requestRef.current) return
        setError(reason instanceof Error ? reason.message : '笔记加载失败')
        setLoading(false)
      })
    return () => {
      active = false
    }
  }, [city, keyword])

  const loadMore = useCallback(async () => {
    if (loading || loadingMore || !hasMore) return
    setLoadingMore(true)
    setLoadMoreError(null)
    try {
      const nextPage = page + 1
      const data = await fetchNotes({
        city: city === ALL_CITIES ? undefined : city,
        keyword,
        page: nextPage,
      })
      setNotes((current) => [...current, ...data.items])
      setPage(nextPage)
      setHasMore(data.hasMore)
    } catch (reason) {
      setLoadMoreError(reason instanceof Error ? reason.message : '加载更多失败')
    } finally {
      setLoadingMore(false)
    }
  }, [city, hasMore, keyword, loading, loadingMore, page])

  useEffect(() => {
    const element = sentinelRef.current
    if (!element || typeof IntersectionObserver === 'undefined') return
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) void loadMore()
      },
      { rootMargin: '180px' },
    )
    observer.observe(element)
    return () => observer.disconnect()
  }, [loadMore])

  const handleSearch = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    startQuery(city, keywordInput.trim())
  }

  const clearSearch = () => {
    setKeywordInput('')
    startQuery(city, '')
  }

  const resetFilters = () => {
    setKeywordInput('')
    startQuery(ALL_CITIES, '')
  }

  return (
    <section className="discover-page" aria-labelledby="discover-title">
      <div className="section-heading">
        <div>
          <p className="eyebrow">FIND A LITTLE INSPIRATION</p>
          <h1 id="discover-title">发现</h1>
        </div>
        <span className="section-count">{notes.length ? `${notes.length} 篇` : '慢慢看'}</span>
      </div>

      <div className="city-chips" role="group" aria-label="按地点筛选">
        <button
          type="button"
          className={`chip chip-button ${city === ALL_CITIES ? 'chip--active' : ''}`}
          onClick={() => startQuery(ALL_CITIES, keyword)}
        >
          全部
        </button>
        {locations.slice(0, 10).map((item) => (
          <button
            type="button"
            key={item.location}
            className={`chip chip-button ${city === item.location ? 'chip--active' : ''}`}
            onClick={() => startQuery(item.location, keyword)}
          >
            {item.location}
          </button>
        ))}
      </div>

      <form className="search-bar" onSubmit={handleSearch} role="search">
        <input
          type="search"
          aria-label="搜索旅行笔记"
          placeholder="搜地点、标题、正文或标签"
          maxLength={50}
          value={keywordInput}
          onChange={(event) => setKeywordInput(event.target.value)}
        />
        <button type="submit" className="search-button">
          搜索
        </button>
      </form>
      {keyword ? (
        <button type="button" className="text-button clear-search" onClick={clearSearch}>
          清空关键词
        </button>
      ) : null}

      {loading ? (
        <div className="note-grid" aria-label="正在加载笔记">
          {Array.from({ length: 4 }, (_, index) => (
            <div className="note-card note-card--skeleton" key={index}>
              <div className="note-cover" />
              <span />
              <span />
            </div>
          ))}
        </div>
      ) : error ? (
        <div className="empty-state" role="alert">
          <h2>笔记加载失败</h2>
          <p>{error}</p>
          <button type="button" className="primary-button" onClick={() => startQuery(city, keyword)}>
            重新加载
          </button>
        </div>
      ) : notes.length === 0 ? (
        <div className="empty-state">
          <h2>没有匹配的笔记</h2>
          <p>换个关键词，或者回到全部地点看看。</p>
          <button type="button" className="primary-button" onClick={resetFilters}>
            重置筛选
          </button>
        </div>
      ) : (
        <>
          <div className="note-grid" aria-label="笔记列表">
            {notes.map((note) => (
              <article className="note-card" key={note.id}>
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
            ))}
          </div>

          <div ref={sentinelRef} className="load-more-sentinel" aria-hidden="true" />
          {loadMoreError ? (
            <div className="load-more-state" role="alert">
              <span>{loadMoreError}</span>
              <button type="button" className="text-button" onClick={() => void loadMore()}>
                重试
              </button>
            </div>
          ) : loadingMore ? (
            <p className="load-more-state">正在加载更多…</p>
          ) : hasMore ? (
            <button type="button" className="secondary-button" onClick={() => void loadMore()}>
              加载更多
            </button>
          ) : (
            <p className="load-more-state">已经到底啦</p>
          )}
        </>
      )}
    </section>
  )
}
