import { afterEach, describe, expect, it, vi } from 'vitest'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.resetModules()
})

describe('resolveImageUrl', () => {
  it('keeps backend local upload paths accessible through the API origin', async () => {
    const { resolveImageUrl } = await import('./images')
    expect(resolveImageUrl('/api/uploads/demo.png')).toBe('/api/uploads/demo.png')
  })

  it('allows disabling the image proxy with an empty env value', async () => {
    vi.stubEnv('VITE_IMAGE_PROXY', '')
    vi.resetModules()
    const { resolveImageUrl } = await import('./images')
    expect(resolveImageUrl('https://huggingface.co/demo.jpg')).toBe('https://huggingface.co/demo.jpg')
  })

  it('proxies HuggingFace images by default', async () => {
    vi.stubEnv('VITE_IMAGE_PROXY', undefined as unknown as string)
    vi.resetModules()
    const { resolveImageUrl } = await import('./images')
    expect(resolveImageUrl('https://huggingface.co/demo.jpg')).toBe(
      'https://wsrv.nl/?url=https%3A%2F%2Fhuggingface.co%2Fdemo.jpg&w=900&output=webp',
    )
  })

  it('rejects unsupported relative paths', async () => {
    const { resolveImageUrl } = await import('./images')
    expect(resolveImageUrl('/covers/demo.jpg')).toBeNull()
    expect(resolveImageUrl('javascript:alert(1)')).toBeNull()
  })
})
