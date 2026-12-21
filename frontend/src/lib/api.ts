export interface MeProfile {
  id: string
  email: string | null
  nickname: string
  createdAt: string
}

export const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '/api'

export class ApiRequestError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'ApiRequestError'
    this.status = status
    this.code = code
  }
}

type RequestOptions = Omit<RequestInit, 'body'> & { body?: unknown }

/**
 * 业务数据统一经 Spring Boot API（D-004），并携带 Supabase access token。
 */
export async function apiFetch<T>(path: string, accessToken: string | null, options: RequestOptions = {}): Promise<T> {
  const headers = new Headers(options.headers)
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
  if (options.body !== undefined) headers.set('Content-Type', 'application/json')

  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  if (!response.ok) {
    let code = 'REQUEST_FAILED'
    let message = '操作未完成，请重试'
    try {
      const data = (await response.json()) as { code?: string; message?: string }
      if (data.code) code = data.code
      if (data.message) message = data.message
    } catch {
      // 保留默认提示
    }
    throw new ApiRequestError(response.status, code, message)
  }

  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

export async function fetchMe(accessToken: string | null): Promise<MeProfile> {
  return apiFetch<MeProfile>('/me', accessToken)
}

export async function updateMyNickname(
  accessToken: string | null,
  nickname: string,
): Promise<MeProfile> {
  return apiFetch<MeProfile>('/me', accessToken, { method: 'PATCH', body: { nickname } })
}
