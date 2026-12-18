import { useEffect, useState } from 'react'
import { Button } from 'animal-island-ui'
import type { FormEvent } from 'react'
import { useAuth } from './useAuth'

type View = 'login' | 'register' | 'verify' | 'forgot' | 'reset'

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function useResendCountdown() {
  const [seconds, setSeconds] = useState(0)

  useEffect(() => {
    if (seconds <= 0) return
    const timer = window.setTimeout(() => setSeconds((value) => value - 1), 1000)
    return () => window.clearTimeout(timer)
  }, [seconds])

  return {
    seconds,
    start(initial = 60) {
      setSeconds(initial)
    },
  }
}

export function AuthPage() {
  const {
    signIn,
    signUp,
    verifyEmailOtp,
    resendVerification,
    sendPasswordReset,
    resetPasswordWithOtp,
    flashMessage,
    clearFlash,
  } = useAuth()
  const [view, setView] = useState<View>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [otp, setOtp] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmNewPassword, setConfirmNewPassword] = useState('')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const resend = useResendCountdown()
  const displayedNotice = notice ?? flashMessage

  const resetFeedback = () => {
    clearFlash()
    setFieldError(null)
    setNotice(null)
  }

  const goTo = (next: View, nextNotice: string | null = null) => {
    setView(next)
    setFieldError(null)
    setNotice(nextNotice)
    setPassword('')
    setConfirmPassword('')
    setOtp('')
    setNewPassword('')
    setConfirmNewPassword('')
  }

  const readEmail = (): string | null => {
    const normalized = email.trim().toLowerCase()
    if (!EMAIL_PATTERN.test(normalized)) {
      setFieldError('请输入正确的邮箱地址')
      return null
    }
    return normalized
  }

  const handleLogin = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    if (password.length < 8 || password.length > 64) {
      setFieldError('密码需为 8–64 位')
      return
    }
    setSubmitting(true)
    try {
      const result = await signIn(normalizedEmail, password)
      if (result.ok) return
      if (result.code === 'email_not_confirmed') {
        setEmail(normalizedEmail)
        setView('verify')
        setNotice('请先完成邮箱验证，验证码已发送到你的邮箱。')
        return
      }
      setFieldError(result.message)
    } finally {
      setSubmitting(false)
    }
  }

  const handleRegister = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    if (password.length < 8 || password.length > 64) {
      setFieldError('密码需为 8–64 位')
      return
    }
    if (password !== confirmPassword) {
      setFieldError('两次输入的密码不一致')
      return
    }
    setSubmitting(true)
    try {
      const result = await signUp(normalizedEmail, password)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      if (result.needsEmailConfirmation) {
        setEmail(normalizedEmail)
        setOtp('')
        setView('verify')
        setNotice('注册成功，请输入邮件中的 6 位验证码完成验证。')
        resend.start()
      }
    } finally {
      setSubmitting(false)
    }
  }

  const handleVerify = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    if (!/^\d{6}$/.test(otp)) {
      setFieldError('请输入 6 位验证码')
      return
    }
    setSubmitting(true)
    try {
      const result = await verifyEmailOtp(normalizedEmail, otp)
      if (!result.ok) {
        setFieldError(result.message)
      }
    } finally {
      setSubmitting(false)
    }
  }

  const handleResendVerification = async () => {
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    setSubmitting(true)
    try {
      const result = await resendVerification(normalizedEmail)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      setNotice('验证码已重新发送，请查收邮件。')
      resend.start()
    } finally {
      setSubmitting(false)
    }
  }

  const handleSendReset = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    setSubmitting(true)
    try {
      const result = await sendPasswordReset(normalizedEmail)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      setView('reset')
      setEmail(normalizedEmail)
      setNotice('如果该邮箱已注册，验证码已发送，请查收邮件。')
      resend.start()
    } finally {
      setSubmitting(false)
    }
  }

  const handleResetPassword = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    if (!/^\d{6}$/.test(otp)) {
      setFieldError('请输入 6 位验证码')
      return
    }
    if (newPassword.length < 8 || newPassword.length > 64) {
      setFieldError('新密码需为 8–64 位')
      return
    }
    if (newPassword !== confirmNewPassword) {
      setFieldError('两次输入的新密码不一致')
      return
    }
    setSubmitting(true)
    try {
      const result = await resetPasswordWithOtp(normalizedEmail, otp, newPassword)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      goTo('login')
    } finally {
      setSubmitting(false)
    }
  }

  const handleResendReset = async () => {
    resetFeedback()
    const normalizedEmail = readEmail()
    if (!normalizedEmail) return
    setSubmitting(true)
    try {
      const result = await sendPasswordReset(normalizedEmail)
      if (!result.ok) {
        setFieldError(result.message)
        return
      }
      setNotice('验证码已重新发送，请查收邮件。')
      resend.start()
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="auth-card" aria-labelledby="auth-title">
      <p className="eyebrow">慢慢游 · 轻量旅行</p>
      <h1 id="auth-title">{titleFor(view)}</h1>
      <p className="tagline">{subtitleFor(view, email)}</p>

      {displayedNotice ? (
        <p className="auth-notice" role="status">
          {displayedNotice}
        </p>
      ) : null}

      {view === 'login' ? (
        <form className="auth-form" onSubmit={handleLogin} noValidate>
          <EmailField email={email} onChange={setEmail} />
          <PasswordField
            label="密码"
            value={password}
            onChange={setPassword}
            autoComplete="current-password"
            placeholder="8–64 位"
          />
          <FormError message={fieldError} />
          <Button type="primary" htmlType="submit" block loading={submitting} disabled={submitting}>
            {submitting ? '请稍候…' : '登录'}
          </Button>
          <Button type="text" className="switch-mode" onClick={() => goTo('forgot')}>
            忘记密码？
          </Button>
        </form>
      ) : null}

      {view === 'register' ? (
        <form className="auth-form" onSubmit={handleRegister} noValidate>
          <EmailField email={email} onChange={setEmail} />
          <PasswordField
            label="密码"
            value={password}
            onChange={setPassword}
            autoComplete="new-password"
            placeholder="8–64 位"
          />
          <PasswordField
            label="确认密码"
            value={confirmPassword}
            onChange={setConfirmPassword}
            autoComplete="new-password"
            placeholder="再输入一次密码"
          />
          <FormError message={fieldError} />
          <Button type="primary" htmlType="submit" block loading={submitting} disabled={submitting}>
            {submitting ? '请稍候…' : '注册'}
          </Button>
        </form>
      ) : null}

      {view === 'verify' ? (
        <form className="auth-form" onSubmit={handleVerify} noValidate>
          <OtpField value={otp} onChange={setOtp} />
          <FormError message={fieldError} />
          <Button type="primary" htmlType="submit" block loading={submitting} disabled={submitting}>
            {submitting ? '验证中…' : '完成验证'}
          </Button>
          <Button type="text" className="switch-mode"
            onClick={() => void handleResendVerification()}
            disabled={submitting || resend.seconds > 0}
          >
            {resend.seconds > 0 ? `重新发送（${resend.seconds}s）` : '重新发送验证码'}
          </Button>
        </form>
      ) : null}

      {view === 'forgot' ? (
        <form className="auth-form" onSubmit={handleSendReset} noValidate>
          <EmailField email={email} onChange={setEmail} />
          <FormError message={fieldError} />
          <Button type="primary" htmlType="submit" block loading={submitting} disabled={submitting}>
            {submitting ? '发送中…' : '发送验证码'}
          </Button>
        </form>
      ) : null}

      {view === 'reset' ? (
        <form className="auth-form" onSubmit={handleResetPassword} noValidate>
          <OtpField value={otp} onChange={setOtp} />
          <PasswordField
            label="新密码"
            value={newPassword}
            onChange={setNewPassword}
            autoComplete="new-password"
            placeholder="8–64 位"
          />
          <PasswordField
            label="确认新密码"
            value={confirmNewPassword}
            onChange={setConfirmNewPassword}
            autoComplete="new-password"
            placeholder="再输入一次新密码"
          />
          <FormError message={fieldError} />
          <Button type="primary" htmlType="submit" block loading={submitting} disabled={submitting}>
            {submitting ? '提交中…' : '设置新密码'}
          </Button>
          <Button type="text" className="switch-mode"
            onClick={() => void handleResendReset()}
            disabled={submitting || resend.seconds > 0}
          >
            {resend.seconds > 0 ? `重新发送（${resend.seconds}s）` : '重新发送验证码'}
          </Button>
        </form>
      ) : null}

      {view !== 'login' ? (
        <Button type="text" className="switch-mode" onClick={() => goTo('login')}>
          返回登录
        </Button>
      ) : (
        <Button type="text" className="switch-mode" onClick={() => goTo('register')}>
          还没有账号？去注册
        </Button>
      )}
    </section>
  )
}

function EmailField({ email, onChange }: { email: string; onChange: (value: string) => void }) {
  return (
    <label className="field">
      <span className="field-label">邮箱</span>
      <input
        type="email"
        name="email"
        autoComplete="email"
        value={email}
        onChange={(event) => onChange(event.target.value)}
        placeholder="you@example.com"
      />
    </label>
  )
}

function PasswordField({
  label,
  value,
  onChange,
  autoComplete,
  placeholder,
}: {
  label: string
  value: string
  onChange: (value: string) => void
  autoComplete: string
  placeholder: string
}) {
  const name = label === '密码' ? 'password' : label === '确认密码' ? 'confirmPassword' : label
  return (
    <label className="field">
      <span className="field-label">{label}</span>
      <input
        type="password"
        name={name}
        autoComplete={autoComplete}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
      />
    </label>
  )
}

function OtpField({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  return (
    <label className="field">
      <span className="field-label">验证码</span>
      <input
        type="text"
        name="otp"
        inputMode="numeric"
        autoComplete="one-time-code"
        maxLength={6}
        value={value}
        onChange={(event) => onChange(event.target.value.replace(/\D/g, '').slice(0, 6))}
        placeholder="6 位数字"
      />
    </label>
  )
}

function FormError({ message }: { message: string | null }) {
  return message ? (
    <p className="auth-error" role="alert">
      {message}
    </p>
  ) : null
}

function titleFor(view: View): string {
  switch (view) {
    case 'register':
      return '创建账号'
    case 'verify':
      return '验证邮箱'
    case 'forgot':
      return '找回密码'
    case 'reset':
      return '重置密码'
    default:
      return '欢迎回来'
  }
}

function subtitleFor(view: View, email: string): string {
  switch (view) {
    case 'register':
      return '用一个邮箱，收纳你的旅行灵感。'
    case 'verify':
      return `验证码已发送至 ${email}，请输入 6 位数字完成验证。`
    case 'forgot':
      return '输入注册邮箱，我们会发送重置验证码。'
    case 'reset':
      return `验证码已发送至 ${email}，设置新密码后会退出所有旧会话。`
    default:
      return '登录后继续你的旅行计划。'
  }
}
