const IMAGE_PROXY = (import.meta.env.VITE_IMAGE_PROXY as string | undefined)?.trim() || 'https://wsrv.nl/?url='

/**
 * 云端既有图片是 HuggingFace 外链；当前网络经 wsrv 代理加载。
 * 相对路径/非法 URL 返回 null，由调用方渲染渐变占位。
 */
export function resolveImageUrl(raw: string | null | undefined): string | null {
  if (!raw) return null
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
