import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  getSession: vi.fn(),
  onAuthStateChange: vi.fn(),
  signUp: vi.fn(),
  signInWithPassword: vi.fn(),
  signOut: vi.fn(),
}))

vi.mock('./lib/supabase', () => ({
  supabase: {
    auth: mocks,
  },
}))

import App from './App'

describe('App', () => {
  beforeEach(() => {
    mocks.getSession.mockResolvedValue({ data: { session: null } })
    mocks.onAuthStateChange.mockReturnValue({
      data: { subscription: { unsubscribe: vi.fn() } },
    })
    mocks.signInWithPassword.mockReset()
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input)
        if (url.includes('/notes/locations')) {
          return new Response(JSON.stringify([]), {
            status: 200,
            headers: { 'content-type': 'application/json' },
          })
        }
        return new Response(
          JSON.stringify({ items: [], page: 1, size: 12, hasMore: false }),
          { status: 200, headers: { 'content-type': 'application/json' } },
        )
      }),
    )
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('shows discovery for guests and opens login', async () => {
    render(<App />)

    expect(await screen.findByRole('heading', { name: '发现' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '登录 / 注册' })).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: '登录 / 注册' }))
    expect(await screen.findByRole('heading', { name: '欢迎回来' })).toBeInTheDocument()
  })

  it('submits login credentials through the auth provider', async () => {
    mocks.signInWithPassword.mockResolvedValue({ error: null })
    render(<App />)

    fireEvent.click(await screen.findByRole('button', { name: '登录 / 注册' }))
    fireEvent.change(await screen.findByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.click(screen.getByRole('button', { name: '登录' }))

    await waitFor(() => expect(mocks.signInWithPassword).toHaveBeenCalled())
    expect(mocks.signInWithPassword).toHaveBeenCalledWith({
      email: 'dev@example.com',
      password: 'Passw0rd!123',
    })
  })
})
