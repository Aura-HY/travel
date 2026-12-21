import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiRequestError } from '../../lib/api'
import { resolveImageUrl } from '../../lib/images'
import { createJournalEntry, deleteJournalEntry, fetchJournal, JOURNAL_TYPES, updateJournalEntry } from '../../lib/journal'
import type { JournalEntry, JournalPageData } from '../../lib/journal'
import { uploadImage } from '../../lib/notes'

interface PendingImage {
  key: string
  file: File
  preview: string
  status: 'uploading' | 'done' | 'failed'
  progress: number
  url?: string
  error?: string
}

const MAX_IMAGES = 9
const MAX_BYTES = 5 * 1024 * 1024
const TYPES = ['image/jpeg', 'image/png', 'image/webp']

function localNow(): string {
  const now = new Date()
  now.setMinutes(now.getMinutes() - now.getTimezoneOffset())
  return now.toISOString().slice(0, 16)
}

function localInput(iso: string): string {
  const date = new Date(iso)
  date.setMinutes(date.getMinutes() - date.getTimezoneOffset())
  return date.toISOString().slice(0, 16)
}

export function JournalPage({ token, tripId, onBack }: {
  token: string
  tripId: number
  onBack: () => void
}) {
  const [data, setData] = useState<JournalPageData | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [content, setContent] = useState('')
  const [occurredAt, setOccurredAt] = useState(localNow())
  const [location, setLocation] = useState('')
  const [type, setType] = useState('自动')
  const [images, setImages] = useState<PendingImage[]>([])
  const [filterType, setFilterType] = useState('')
  const [filterLocation, setFilterLocation] = useState('')
  const [appliedType, setAppliedType] = useState('')
  const [appliedLocation, setAppliedLocation] = useState('')
  const [newEntryId, setNewEntryId] = useState<number | null>(null)
  const [editingId, setEditingId] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [working, setWorking] = useState(false)
  const [loadingMore, setLoadingMore] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const counter = useRef(0)
  const fileInput = useRef<HTMLInputElement>(null)

  const reloadFirst = async (locationFilter: string, typeFilter: string) => {
    const next = await fetchJournal(tripId, token, {
      location: locationFilter || undefined, type: typeFilter || undefined, page: 1,
    })
    setData(next)
    setError(null)
  }

  const loadMore = async () => {
    if (!data || loadingMore || !data.hasMore) return
    setLoadingMore(true)
    try {
      const next = await fetchJournal(tripId, token, {
        location: appliedLocation || undefined, type: appliedType || undefined, page: data.page + 1,
      })
      setData((current) => {
        if (!current) return next
        const seen = new Set(current.items.map((item) => item.id))
        return { ...next, items: [...current.items, ...next.items.filter((item) => !seen.has(item.id))] }
      })
      setError(null)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '随途记加载失败')
    } finally {
      setLoadingMore(false)
    }
  }

  useEffect(() => {
    let active = true
    fetchJournal(tripId, token, { location: appliedLocation || undefined, type: appliedType || undefined, page: 1 })
      .then((next) => { if (active) { setData(next); setError(null) } })
      .catch((reason) => { if (active) setError(reason instanceof Error ? reason.message : '随途记加载失败') })
    return () => { active = false }
  }, [tripId, token, appliedLocation, appliedType])

  const updateImage = (key: string, patch: Partial<PendingImage>) => {
    setImages((current) => current.map((item) => item.key === key ? { ...item, ...patch } : item))
  }

  const uploadOne = async (key: string, file: File) => {
    updateImage(key, { status: 'uploading', progress: 0, error: undefined, url: undefined })
    try {
      const url = await uploadImage(file, token, (progress) => updateImage(key, { progress }))
      updateImage(key, { status: 'done', progress: 100, url })
    } catch (reason) {
      updateImage(key, { status: 'failed', error: reason instanceof Error ? reason.message : '图片上传失败' })
    }
  }

  const chooseImages = (files: FileList | null) => {
    if (!files) return
    let count = images.length
    for (const file of Array.from(files)) {
      if (count >= MAX_IMAGES) {
        setError('最多上传 9 张图片')
        break
      }
      if (!TYPES.includes(file.type)) {
        setError('仅支持 JPG、PNG 或 WebP 图片')
        continue
      }
      if (file.size > MAX_BYTES) {
        setError('单张图片不能超过 5MB')
        continue
      }
      const key = `journal-${counter.current++}`
      const preview = URL.createObjectURL(file)
      count += 1
      setImages((current) => [...current, { key, file, preview, status: 'uploading', progress: 0 }])
      void uploadOne(key, file)
    }
  }

  const removeImage = (key: string) => {
    setImages((current) => {
      const target = current.find((item) => item.key === key)
      if (target) URL.revokeObjectURL(target.preview)
      return current.filter((item) => item.key !== key)
    })
  }

  const resetForm = () => {
    setContent('')
    setLocation('')
    images.forEach((image) => URL.revokeObjectURL(image.preview))
    setImages([])
    setOccurredAt(localNow())
    setType('自动')
    setEditingId(null)
  }

  const startEdit = (entry: JournalEntry) => {
    setEditingId(entry.id)
    setContent(entry.content)
    setOccurredAt(localInput(entry.occurredAt))
    setLocation(entry.location ?? '')
    setType(entry.type)
    images.forEach((image) => URL.revokeObjectURL(image.preview))
    setImages([])
    setError(null)
    setNotice(null)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (busy || working) return
    const text = content.trim()
    if (editingId === null && !text && images.length === 0) {
      setError('至少填写文字或添加图片')
      return
    }
    if (editingId === null && images.some((image) => image.status !== 'done' || !image.url)) {
      setError('请等待图片全部上传成功，或移除失败图片')
      return
    }
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      if (editingId !== null) {
        const updated = await updateJournalEntry(editingId, token, {
          content: text,
          occurredAt: occurredAt ? new Date(occurredAt).toISOString() : undefined,
          location: location.trim(),
          type: type === '自动' ? '自动' : type,
        })
        setNewEntryId(updated.id)
        resetForm()
        await reloadFirst(appliedLocation, appliedType)
      }
      else {
        const created = await createJournalEntry(tripId, token, {
          content: text,
          images: images.map((image) => image.url as string),
          occurredAt: occurredAt ? new Date(occurredAt).toISOString() : undefined,
          location: location.trim() || undefined,
          type: type === '自动' ? undefined : type,
        })
        setNewEntryId(created.id)
        resetForm()
        setFilterLocation('')
        setFilterType('')
        setAppliedLocation('')
        setAppliedType('')
        await reloadFirst('', '')
      }
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '随途记保存失败，请重试')
    } finally {
      setBusy(false)
    }
  }

  const removeEntry = async (entry: JournalEntry) => {
    if (!window.confirm('删除这条随途记？删除后不可恢复。')) return
    setWorking(true)
    try {
      await deleteJournalEntry(entry.id, token)
      if (editingId === entry.id) resetForm()
      if (newEntryId === entry.id) setNewEntryId(null)
      await reloadFirst(appliedLocation, appliedType)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '删除失败，请重试')
    } finally {
      setWorking(false)
    }
  }

  const locationOptions = Array.from(new Set((data?.items ?? []).map((item) => item.location).filter(Boolean))) as string[]
  const uploading = images.some((image) => image.status === 'uploading')

  return (
    <main className="app-shell journal-page">
      <header className="detail-topbar">
        <button type="button" className="text-button" onClick={onBack}>← 返回行程</button>
        <span>随途记</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>
      <p className="eyebrow">ON THE ROAD</p>
      <h1>随途记</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}
      {notice ? <p role="status" className="form-hint">{notice}</p> : null}

      <form className="journal-form" onSubmit={submit}>
        <div className="journal-form-head">
          <strong>{editingId === null ? '写一条随途记' : '编辑随途记'}</strong>
          {editingId !== null ? (
            <button type="button" className="text-button" disabled={busy} onClick={() => { resetForm(); setError(null) }}>取消编辑</button>
          ) : null}
        </div>
        <textarea aria-label="随途记内容" rows={3} maxLength={1000} value={content}
          onChange={(event) => setContent(event.target.value)} placeholder="记录此刻的风景、美食或心情…" />
        <div className="journal-form-row">
          <label className="field">
            <span className="field-label">时间</span>
            <input type="datetime-local" value={occurredAt} onChange={(event) => setOccurredAt(event.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">地点（可选）</span>
            <input value={location} maxLength={50} onChange={(event) => setLocation(event.target.value)} placeholder="例如：杭州" />
          </label>
        </div>
        <div className="journal-form-row">
          <label className="field">
            <span className="field-label">类型</span>
            <select aria-label="随途记类型" value={type} onChange={(event) => setType(event.target.value)}>
              <option value="自动">自动识别</option>
              {JOURNAL_TYPES.map((item) => <option key={item} value={item}>{item}</option>)}
            </select>
          </label>
          {editingId === null ? (
            <>
              <button type="button" className="secondary-button" disabled={images.length >= MAX_IMAGES}
                onClick={() => fileInput.current?.click()}>添加图片（{images.length}/9）</button>
              <input ref={fileInput} className="visually-hidden" type="file" multiple accept="image/jpeg,image/png,image/webp"
                aria-label="选择随途记图片" onChange={(event) => { chooseImages(event.target.files); event.target.value = '' }} />
            </>
          ) : <span className="form-hint">编辑时保留原有图片</span>}
        </div>
        {images.length > 0 ? (
          <ul className="publish-image-list">
            {images.map((image) => (
              <li className="publish-image-item" key={image.key}>
                <img src={image.preview} alt="待上传随途记图片" />
                <div className="publish-image-meta">
                  {image.status === 'uploading' ? <span>上传中 {image.progress}%</span>
                    : image.status === 'done' ? <span className="publish-done">已上传</span>
                      : <span className="interaction-error">{image.error}</span>}
                  <div className="publish-image-actions">
                    {image.status === 'failed' ? (
                      <button type="button" className="text-button" onClick={() => void uploadOne(image.key, image.file)}>重试</button>
                    ) : null}
                    <button type="button" className="text-button" onClick={() => removeImage(image.key)}>移除</button>
                  </div>
                </div>
              </li>
            ))}
          </ul>
        ) : null}
        <button type="submit" className="primary-button" disabled={busy || uploading || working}>
          {editingId !== null ? (busy ? '保存中…' : '保存修改') : (busy ? '保存中…' : uploading ? '图片上传中…' : '发布随途记')}
        </button>
      </form>

      <section className="journal-timeline">
        <div className="journal-filters">
          <input aria-label="按地点筛选" value={filterLocation} list="journal-location-options"
            onChange={(event) => setFilterLocation(event.target.value)} placeholder="按地点筛选" />
          <datalist id="journal-location-options">{locationOptions.map((item) => <option key={item} value={item} />)}</datalist>
          <select aria-label="按类型筛选" value={filterType} onChange={(event) => setFilterType(event.target.value)}>
            <option value="">全部类型</option>
            {JOURNAL_TYPES.map((item) => <option key={item} value={item}>{item}</option>)}
          </select>
          <button type="button" className="secondary-button" onClick={() => {
            setAppliedLocation(filterLocation.trim())
            setAppliedType(filterType)
          }}>筛选</button>
        </div>
        {data === null ? (!error ? <p className="load-more-state">正在加载随途记…</p> : null) : data.items.length === 0 ? (
          <div className="empty-state"><span className="empty-orb" aria-hidden="true" /><h3>还没有随途记</h3><p>记录下路上的第一刻。</p></div>
        ) : (
          <ul className="journal-list">
            {data.items.map((entry) => (
              <li className={`journal-card${entry.id === newEntryId ? ' journal-card--new' : ''}`} key={entry.id}>
                <div className="journal-card-head">
                  <span className="chip">{entry.type}</span>
                  <time dateTime={entry.occurredAt}>{formatTime(entry.occurredAt)}</time>
                </div>
                {(entry.content || String(entry.elements.event ?? '')) ? (
                  <p className="journal-content">{entry.content || String(entry.elements.event ?? '')}</p>
                ) : null}
                {entry.images.length > 0 ? (
                  <div className="journal-images">
                    {entry.images.map((url, index) => {
                      const resolved = resolveImageUrl(url)
                      return resolved ? <img key={`${url}-${index}`} src={resolved} alt="随途记图片" /> : <span key={index} className="planning-supplement">图片不可用</span>
                    })}
                  </div>
                ) : null}
                <div className="journal-card-foot">
                  {entry.location ? <span>📍 {entry.location}</span> : <span>未填写地点</span>}
                  <div className="journal-card-actions">
                    <button type="button" className="text-button" disabled={working || busy} onClick={() => startEdit(entry)}>编辑</button>
                    <button type="button" className="text-button" disabled={working || busy} onClick={() => void removeEntry(entry)}>删除</button>
                  </div>
                </div>
              </li>
            ))}
          </ul>
        )}
        {data?.hasMore ? (
          <button type="button" className="secondary-button full-width" disabled={loadingMore} onClick={() => void loadMore()}>
            {loadingMore ? '加载中…' : '加载更多'}
          </button>
        ) : null}
      </section>
    </main>
  )
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : `${date.getMonth() + 1}月${date.getDate()}日 ${date.getHours()}:${String(date.getMinutes()).padStart(2, '0')}`
}
