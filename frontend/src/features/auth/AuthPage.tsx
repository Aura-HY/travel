import { useState } from 'react'
import type { FormEvent } from 'react'
import { useAuth } from './useAuth'

type Mode = 'login' | 'register'

export function AuthPage() {
  const { signIn, signUp } = useAuth()
  const [mode, setMode] = useState<Mode>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const switchMode = (nextMode: Mode) => {
    setMode(nextMode)
    setFieldError(null)
    setNotice(null)
    setPassword('')
    setConfirmPassword('')
  }

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setNotice(null)

    const normalizedEmail = email.trim().toLowerCase()
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail)) {
      setFieldError('请输入正确的邮箱地址')
      return
    }
    if (password.length < 8 || password.length > 64) {
      setFieldError('密码需为 8–64 位')
      return
    }
    if (mode === 'register' && password !== confirmPassword) {
      setFieldError('两次输入的密码不一致')
      return
    }
    setFieldError(null)
    setSubmitting(true)
    try {
      const result =
        mode === 'login'
          ? await signIn(normalizedEmail, password)
          : await signUp(normalizedEmail, password)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      if (mode === 'register' && 'needsEmailConfirmation' in result && result.needsEmailConfirmation) {
        setNotice('注册成功，请查收验证邮件并完成邮箱验证后再登录。')
        setPassword('')
        setConfirmPassword('')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="auth-card" aria-labelledby="auth-title">
      <p className="eyebrow">慢慢游 · 轻量旅行</p>
      <h1 id="auth-title">{mode === 'login' ? '欢迎回来' : '创建账号'}</h1>
      <p className="tagline">{mode === 'login' ? '登录后继续你的旅行计划。' : '用一个邮箱，收纳你的旅行灵感。'}</p>

      {notice ? (
        <p className="auth-notice" role="status">
          {notice}
        </p>
      ) : null}

      <form className="auth-form" onSubmit={handleSubmit} noValidate>
        <label className="field">
          <span className="field-label">邮箱</span>
          <input
            type="email"
            name="email"
            autoComplete="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            placeholder="you@example.com"
          />
        </label>
        <label className="field">
          <span className="field-label">密码</span>
          <input
            type="password"
            name="password"
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            placeholder="8–64 位"
          />
        </label>
        {mode === 'register' ? (
          <label className="field">
            <span className="field-label">确认密码</span>
            <input
              type="password"
              name="confirmPassword"
              autoComplete="new-password"
              value={confirmPassword}
              onChange={(event) => setConfirmPassword(event.target.value)}
              placeholder="再输入一次密码"
            />
          </label>
        ) : null}

        {fieldError ? (
          <p className="auth-error" role="alert">
            {fieldError}
          </p>
        ) : null}

        <button type="submit" className="primary-button" disabled={submitting}>
          {submitting ? '请稍候…' : mode === 'login' ? '登录' : '注册'}
        </button>
      </form>

      <button type="button" className="switch-mode" onClick={() => switchMode(mode === 'login' ? 'register' : 'login')}>
        {mode === 'login' ? '还没有账号？去注册' : '已有账号？去登录'}
      </button>
    </section>
  )
}
