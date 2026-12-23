import { useEffect, useState } from 'react'

export function PrivateJournalImage({ url, token, alt }: { url: string; token: string; alt: string }) {
  const [result, setResult] = useState<{ url: string; token: string; source: string | null } | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    let objectUrl: string | null = null
    const filename = url.startsWith('/api/uploads/') ? url.slice('/api/uploads/'.length)
      : url.startsWith('/api/journal/images/') ? url.slice('/api/journal/images/'.length) : null
    if (!filename || !/^[A-Za-z0-9._-]+$/.test(filename)) return () => controller.abort()
    const apiBase = import.meta.env.VITE_API_BASE_URL ?? '/api'
    void fetch(`${apiBase}/journal/images/${encodeURIComponent(filename)}`, {
      headers: { Authorization: `Bearer ${token}` }, signal: controller.signal,
    }).then((response) => {
      if (!response.ok) throw new Error('图片不可用')
      return response.blob()
    }).then((blob) => {
      if (controller.signal.aborted) return
      objectUrl = URL.createObjectURL(blob)
      setResult({ url, token, source: objectUrl })
    }).catch(() => { if (!controller.signal.aborted) setResult({ url, token, source: null }) })
    return () => { controller.abort(); if (objectUrl) URL.revokeObjectURL(objectUrl) }
  }, [url, token])

  if (!/^\/api\/(?:uploads|journal\/images)\/[A-Za-z0-9._-]+$/.test(url)) return <span className="planning-supplement">图片不可用</span>
  if (!result || result.url !== url || result.token !== token) return <span className="planning-supplement">图片加载中…</span>
  return result.source ? <img src={result.source} alt={alt} loading="lazy" /> : <span className="planning-supplement">图片不可用</span>
}
