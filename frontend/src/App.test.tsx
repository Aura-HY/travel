import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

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
  })

  it('shows the auth page when there is no session', async () => {
    render(<App />)

    expect(await screen.findByRole('heading', { name: '欢迎回来' })).toBeInTheDocument()
    expect(screen.getByText('慢慢游 · 轻量旅行')).toBeInTheDocument()
  })

  it('submits login credentials through the auth provider', async () => {
    mocks.signInWithPassword.mockResolvedValue({ error: null })
    render(<App />)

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
