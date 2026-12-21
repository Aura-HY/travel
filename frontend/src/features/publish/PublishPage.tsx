import { useEffect, useRef, useState } from 'react'
import type { ChangeEvent, FormEvent } from 'react'
import { ApiRequestError } from '../../lib/api'
import { publishNote, uploadImage } from '../../lib/notes'

interface PendingImage {
  key: string
  file: File
  preview: string
  status: 'uploading' | 'done' | 'failed'
  progress: number
  url?: string
  error?: string
}

const MAX_IMAGES = 6
const MAX_IMAGE_BYTES = 5 * 1024 * 1024
const ALLOWED_TYPES = ['image/jpeg', 'image/png', 'image/webp']

export function PublishPage({ token, onBack, onPublished }: {
  token: string
  onBack: () => void
  onPublished: (noteId: number) => void
}) {
  const [city, setCity] = useState('')
  const [title, setTitle] = useState('')
  const [content, setContent] = useState('')
  const [tagsInput, setTagsInput] = useState('')
  const [images, setImages] = useState<PendingImage[]>([])
  const [error, setError] = useState<string | null>(null)
  const [publishing, setPublishing] = useState(false)
  const counter = useRef(0)
  const fileInput = useRef<HTMLInputElement>(null)
  const dirty = Boolean(city.trim() || title.trim() || content.trim() || tagsInput.trim() || images.length)

  useEffect(() => {
    if (!dirty) return
    const handler = (event: BeforeUnloadEvent) => {
      event.preventDefault()
    }
    window.addEventListener('beforeunload', handler)
    return () => window.removeEventListener('beforeunload', handler)
  }, [dirty])

  const updateImage = (key: string, patch: Partial<PendingImage>) => {
    setImages((current) => current.map((item) => item.key === key ? { ...item, ...patch } : item))
  }

  const uploadOne = async (image: PendingImage) => {
    setError(null)
    updateImage(image.key, { status: 'uploading', progress: 0, error: undefined, url: undefined })
    try {
      const url = await uploadImage(image.file, token, (progress) => updateImage(image.key, { progress }))
      updateImage(image.key, { status: 'done', progress: 100, url })
    } catch (reason) {
      updateImage(image.key, {
        status: 'failed',
        error: reason instanceof ApiRequestError ? reason.message : '图片上传失败，请重试',
      })
    }
  }

  const chooseImages = (event: ChangeEvent<HTMLInputElement>) => {
    const selected = Array.from(event.target.files ?? [])
    event.target.value = ''
    if (selected.length === 0) return
    if (images.length + selected.length > MAX_IMAGES) {
      setError('最多上传 6 张图片')
      return
    }
    for (const file of selected) {
      if (!ALLOWED_TYPES.includes(file.type)) {
        setError('仅支持 JPG、PNG 或 WebP 图片')
        continue
      }
      if (file.size > MAX_IMAGE_BYTES) {
        setError('单张图片不能超过 5MB')
        continue
      }
      const key = `img-${counter.current++}`
      const preview = URL.createObjectURL(file)
      const image: PendingImage = { key, file, preview, status: 'uploading', progress: 0 }
      setImages((current) => [...current, image])
      void uploadOne(image)
    }
  }

  const removeImage = (key: string) => {
    setImages((current) => {
      const target = current.find((item) => item.key === key)
      if (target) URL.revokeObjectURL(target.preview)
      return current.filter((item) => item.key !== key)
    })
  }

  const leave = () => {
    if (dirty && !window.confirm('离开将丢失未发布的笔记，确定离开吗？')) return
    onBack()
  }

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (publishing) return
    setError(null)
    const cityValue = city.trim()
    const titleValue = title.trim()
    const contentValue = content.trim()
    const tags = tagsInput.split(/[,，\n]/).map((tag) => tag.trim()).filter(Boolean)
    if (Array.from(cityValue).length < 1 || Array.from(cityValue).length > 20) {
      setError('城市需为 1–20 字')
      return
    }
    if (Array.from(titleValue).length < 1 || Array.from(titleValue).length > 40) {
      setError('标题需为 1–40 字')
      return
    }
    if (Array.from(contentValue).length < 1 || Array.from(contentValue).length > 2000) {
      setError('正文需为 1–2000 字')
      return
    }
    if (tags.length > 5) {
      setError('标签最多 5 个')
      return
    }
    if (tags.some((tag) => Array.from(tag).length > 12)) {
      setError('每个标签需为 1–12 字')
      return
    }
    if (images.length < 1 || images.length > MAX_IMAGES) {
      setError('请上传 1–6 张图片')
      return
    }
    if (images.some((image) => image.status !== 'done' || !image.url)) {
      setError('请等待图片全部上传成功，或重试/移除失败图片')
      return
    }
    setPublishing(true)
    try {
      const note = await publishNote(token, {
        city: cityValue,
        title: titleValue,
        content: contentValue,
        tags,
        images: images.map((image) => image.url as string),
      })
      onPublished(note.id)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '发布失败，请重试')
    } finally {
      setPublishing(false)
    }
  }

  const uploading = images.some((image) => image.status === 'uploading')

  return (
    <main className="app-shell publish-page">
      <header className="detail-topbar">
        <button type="button" className="text-button" onClick={leave}>← 返回</button>
        <span>发布笔记</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>
      <p className="eyebrow">SHARE A LITTLE JOURNEY</p>
      <h1>发布旅行笔记</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}
      <form className="publish-form" onSubmit={submit} noValidate>
        <label className="field">
          <span className="field-label">城市</span>
          <input value={city} maxLength={20} onChange={(event) => setCity(event.target.value)} placeholder="例如：杭州" />
        </label>
        <label className="field">
          <span className="field-label">标题</span>
          <input value={title} maxLength={40} onChange={(event) => setTitle(event.target.value)} placeholder="一句话概括这趟旅程" />
        </label>
        <label className="field">
          <span className="field-label">正文</span>
          <textarea value={content} rows={6} onChange={(event) => setContent(event.target.value)}
            placeholder="写下路线、感受和给后来者的建议…" />
        </label>
        <label className="field">
          <span className="field-label">标签（逗号分隔，最多 5 个，每个 1–12 字）</span>
          <input value={tagsInput} onChange={(event) => setTagsInput(event.target.value)} placeholder="西湖, 散步, 晨间" />
        </label>

        <div className="publish-images">
          <div className="publish-images-head">
            <span className="field-label">图片（1–6 张，JPG/PNG/WebP，单张 ≤5MB）</span>
            <button type="button" className="secondary-button" disabled={images.length >= MAX_IMAGES}
              onClick={() => fileInput.current?.click()}>添加图片</button>
            <input ref={fileInput} className="visually-hidden" type="file" multiple accept="image/jpeg,image/png,image/webp"
              onChange={chooseImages} aria-label="选择图片" />
          </div>
          {images.length > 0 ? (
            <ul className="publish-image-list">
              {images.map((image) => (
                <li className="publish-image-item" key={image.key}>
                  <img src={image.preview} alt={`待上传图片 ${image.file.name}`} />
                  <div className="publish-image-meta">
                    <small>{image.file.name}</small>
                    {image.status === 'uploading' ? (
                      <div className="publish-progress" role="progressbar" aria-valuenow={image.progress} aria-valuemin={0} aria-valuemax={100}>
                        <span style={{ width: `${image.progress}%` }} />
                      </div>
                    ) : image.status === 'done' ? <span className="publish-done">已上传</span>
                      : <span className="interaction-error">{image.error ?? '上传失败'}</span>}
                    <div className="publish-image-actions">
                      {image.status === 'failed' ? (
                        <button type="button" className="text-button" onClick={() => void uploadOne(image)}>重试</button>
                      ) : null}
                      <button type="button" className="text-button" onClick={() => removeImage(image.key)}>移除</button>
                    </div>
                  </div>
                </li>
              ))}
            </ul>
          ) : <p className="preference-help">至少上传 1 张图片后才能发布。</p>}
        </div>

        <button type="submit" className="primary-button full-width" disabled={publishing || uploading}>
          {publishing ? '发布中…' : uploading ? '图片上传中…' : '发布笔记'}
        </button>
      </form>
    </main>
  )
}
