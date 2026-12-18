import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  getSession: vi.fn(),
  onAuthStateChange: vi.fn(),
  signUp: vi.fn(),
  signInWithPassword: vi.fn(),
  signOut: vi.fn(),
}))

vi.mock('../../lib/supabase', () => ({
  supabase: {
    auth: mocks,
  },
}))

import { AuthProvider } from './AuthProvider'
import { AuthPage } from './AuthPage'

function renderAuthPage() {
  return render(
    <AuthProvider>
      <AuthPage />
    </AuthProvider>,
  )
}

async function submitLoginForm() {
  fireEvent.click(screen.getByRole('button', { name: '登录' }))
  await waitFor(() => expect(mocks.signInWithPassword).toHaveBeenCalled())
}

describe('AuthPage', () => {
  beforeEach(() => {
    mocks.signInWithPassword.mockReset()
    mocks.signUp.mockReset()
    mocks.getSession.mockResolvedValue({ data: { session: null } })
    mocks.onAuthStateChange.mockReturnValue({
      data: { subscription: { unsubscribe: vi.fn() } },
    })
  })

  it('submits normalized email with password', async () => {
    mocks.signInWithPassword.mockResolvedValue({ error: null })
    renderAuthPage()

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: '  Dev@Example.com ' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    await submitLoginForm()

    expect(mocks.signInWithPassword).toHaveBeenCalledWith({
      email: 'dev@example.com',
      password: 'Passw0rd!123',
    })
  })

  it('shows a unified message for invalid credentials', async () => {
    mocks.signInWithPassword.mockResolvedValue({
      error: { code: 'invalid_credentials', message: 'Invalid login credentials' },
    })
    renderAuthPage()

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    await submitLoginForm()

    expect(await screen.findByRole('alert')).toHaveTextContent('邮箱或密码不正确')
  })

  it('guides the user to confirm email before login', async () => {
    mocks.signInWithPassword.mockResolvedValue({
      error: { code: 'email_not_confirmed', message: 'Email not confirmed' },
    })
    renderAuthPage()

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    await submitLoginForm()

    expect(await screen.findByRole('alert')).toHaveTextContent('请先查收验证邮件并完成邮箱验证')
  })

  it('rejects register when passwords differ', async () => {
    renderAuthPage()
    fireEvent.click(screen.getByRole('button', { name: '还没有账号？去注册' }))

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认密码'), { target: { value: 'Passw0rd!999' } })
    fireEvent.click(screen.getByRole('button', { name: '注册' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('两次输入的密码不一致')
    expect(mocks.signUp).not.toHaveBeenCalled()
  })

  it('tells the user to verify email after signup without a session', async () => {
    mocks.signUp.mockResolvedValue({ data: { session: null }, error: null })
    renderAuthPage()
    fireEvent.click(screen.getByRole('button', { name: '还没有账号？去注册' }))

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.click(screen.getByRole('button', { name: '注册' }))

    expect(await screen.findByRole('status')).toHaveTextContent(
      '注册成功，请查收验证邮件并完成邮箱验证后再登录。',
    )
  })
})
