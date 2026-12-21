import { API_BASE } from './api'

const RAW_IMAGE_PROXY = import.meta.env.VITE_IMAGE_PROXY as string | undefined
const IMAGE_PROXY = RAW_IMAGE_PROXY === undefined ? 'https://wsrv.nl/?url=' : RAW_IMAGE_PROXY.trim()

/**
 * 云端既有图片是 HuggingFace 外链，经 wsrv 代理加载；
 * 后端本地图片返回 `/api/uploads/...`，需按 API 源拼成可访问地址。非法 URL 返回 null，由调用方渲染占位。
 */
export function resolveImageUrl(raw: string | null | undefined): string | null {
  if (!raw) return null
  if (raw.startsWith('/api/')) {
    if (/^https?:\/\//i.test(API_BASE)) {
      return `${new URL(API_BASE).origin}${raw}`
    }
    return raw
  }
  if (raw.startsWith('/')) return null
  try {
    const parsed = new URL(raw)
    const isHttp = parsed.protocol === 'http:' || parsed.protocol === 'https:'
    if (!isHttp) return null
    if (IMAGE_PROXY && parsed.hostname === 'huggingface.co') {
      const suffix = IMAGE_PROXY.includes('wsrv.nl') ? '&w=900&output=webp' : ''
      return `${IMAGE_PROXY}${encodeURIComponent(raw)}${suffix}`
    }
    return raw
  } catch {
    return null
  }
}
