import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  getSession: vi.fn(),
  onAuthStateChange: vi.fn(),
  signUp: vi.fn(),
  signInWithPassword: vi.fn(),
  verifyOtp: vi.fn(),
  resend: vi.fn(),
  resetPasswordForEmail: vi.fn(),
  updateUser: vi.fn(),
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
    Object.values(mocks).forEach((mock) => mock.mockReset())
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

  it('moves to email verification when login says email is not confirmed', async () => {
    mocks.signInWithPassword.mockResolvedValue({
      error: { code: 'email_not_confirmed', message: 'Email not confirmed' },
    })
    renderAuthPage()

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码'), { target: { value: 'Passw0rd!123' } })
    await submitLoginForm()

    expect(await screen.findByRole('heading', { name: '验证邮箱' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('请先完成邮箱验证')
  })

  it('rejects register when passwords differ', async () => {
    renderAuthPage()
    fireEvent.click(screen.getByRole('button', { name: '还没有账号？去注册' }))

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码', { exact: true }), { target: { value: 'Passw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认密码'), { target: { value: 'Passw0rd!999' } })
    fireEvent.click(screen.getByRole('button', { name: '注册' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('两次输入的密码不一致')
    expect(mocks.signUp).not.toHaveBeenCalled()
  })

  it('verifies the 6-digit email OTP after signup', async () => {
    mocks.signUp.mockResolvedValue({ data: { session: null }, error: null })
    mocks.verifyOtp.mockResolvedValue({ error: null })
    renderAuthPage()
    fireEvent.click(screen.getByRole('button', { name: '还没有账号？去注册' }))

    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码', { exact: true }), { target: { value: 'Passw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.click(screen.getByRole('button', { name: '注册' }))

    expect(await screen.findByRole('heading', { name: '验证邮箱' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('注册成功')
    fireEvent.change(screen.getByLabelText('验证码'), { target: { value: '123456' } })
    fireEvent.click(screen.getByRole('button', { name: '完成验证' }))

    await waitFor(() =>
      expect(mocks.verifyOtp).toHaveBeenCalledWith({
        email: 'dev@example.com',
        token: '123456',
        type: 'signup',
      }),
    )
  })

  it('sends a reset code and sets a new password with recovery OTP', async () => {
    mocks.resetPasswordForEmail.mockResolvedValue({ error: null })
    mocks.verifyOtp.mockResolvedValue({ error: null })
    mocks.updateUser.mockResolvedValue({ error: null })
    renderAuthPage()

    fireEvent.click(screen.getByRole('button', { name: '忘记密码？' }))
    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.click(screen.getByRole('button', { name: '发送验证码' }))

    await waitFor(() => expect(mocks.resetPasswordForEmail).toHaveBeenCalledWith('dev@example.com'))
    expect(await screen.findByRole('heading', { name: '重置密码' })).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('验证码'), { target: { value: '654321' } })
    fireEvent.change(screen.getByLabelText('新密码'), { target: { value: 'NewPassw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认新密码'), { target: { value: 'NewPassw0rd!123' } })
    fireEvent.click(screen.getByRole('button', { name: '设置新密码' }))

    await waitFor(() =>
      expect(mocks.verifyOtp).toHaveBeenCalledWith({
        email: 'dev@example.com',
        token: '654321',
        type: 'recovery',
      }),
    )
    expect(mocks.updateUser).toHaveBeenCalledWith({ password: 'NewPassw0rd!123' })
    expect(mocks.signOut).toHaveBeenCalledWith({ scope: 'global' })
  })

  it('shows a re-request hint when the OTP is expired', async () => {
    mocks.signUp.mockResolvedValue({ data: { session: null }, error: null })
    mocks.verifyOtp.mockResolvedValue({
      error: { code: 'otp_expired', message: 'Token has expired or is invalid' },
    })
    renderAuthPage()
    fireEvent.click(screen.getByRole('button', { name: '还没有账号？去注册' }))
    fireEvent.change(screen.getByLabelText('邮箱'), { target: { value: 'dev@example.com' } })
    fireEvent.change(screen.getByLabelText('密码', { exact: true }), { target: { value: 'Passw0rd!123' } })
    fireEvent.change(screen.getByLabelText('确认密码'), { target: { value: 'Passw0rd!123' } })
    fireEvent.click(screen.getByRole('button', { name: '注册' }))
    await screen.findByRole('heading', { name: '验证邮箱' })

    fireEvent.change(screen.getByLabelText('验证码'), { target: { value: '111111' } })
    fireEvent.click(screen.getByRole('button', { name: '完成验证' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('验证码已失效，请重新获取')
  })
})
