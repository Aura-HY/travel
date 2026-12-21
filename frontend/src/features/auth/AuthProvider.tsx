import { useCallback, useEffect, useMemo, useState } from 'react'
import type { ReactNode } from 'react'
import type { Session } from '@supabase/supabase-js'
import { fetchMe, updateMyNickname } from '../../lib/api'
import type { MeProfile } from '../../lib/api'
import { supabase } from '../../lib/supabase'
import { AuthContext } from './AuthContext'
import type { AuthContextValue } from './AuthContext'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [ownedProfile, setProfile] = useState<{ userId: string; data: MeProfile } | null>(null)
  const [loading, setLoading] = useState(true)
  const [profileError, setProfileError] = useState<string | null>(null)
  const [flashMessage, setFlashMessage] = useState<string | null>(null)
  const [authRequested, setAuthRequested] = useState(false)

  const accessToken = session?.access_token ?? null
  const userId = session?.user.id ?? null
  const profile = ownedProfile?.userId === userId ? ownedProfile?.data ?? null : null

  const refreshProfile = useCallback(async () => {
    if (!accessToken || !userId) {
      setProfile(null)
      setProfileError(null)
      return
    }
    try {
      setProfileError(null)
      setProfile({ userId, data: await fetchMe(accessToken) })
    } catch (error) {
      setProfileError(error instanceof Error ? error.message : '加载用户资料失败')
    }
  }, [accessToken, userId])

  useEffect(() => {
    if (!accessToken || !userId) {
      return
    }
    let active = true
    fetchMe(accessToken)
      .then((next) => {
        if (!active) return
        setProfile({ userId, data: next })
        setProfileError(null)
      })
      .catch((error) => {
        if (!active) return
        setProfileError(error instanceof Error ? error.message : '加载用户资料失败')
      })
    return () => {
      active = false
    }
  }, [accessToken, userId])

  useEffect(() => {
    let active = true

    supabase.auth.getSession().then(({ data }) => {
      if (!active) return
      setSession(data.session)
      setLoading(false)
    })

    const { data } = supabase.auth.onAuthStateChange((_event, nextSession) => {
      setSession(nextSession)
      if (!nextSession) {
        setProfile(null)
        setProfileError(null)
      }
    })

    return () => {
      active = false
      data.subscription.unsubscribe()
    }
  }, [])

  const value = useMemo<AuthContextValue>(() => {
    return {
      user: session?.user ?? null,
      session,
      profile,
      loading,
      profileError,
      flashMessage,
      authRequested,
      clearAuthRequest() {
        setAuthRequested(false)
      },
      clearFlash() {
        setFlashMessage(null)
      },
      async signIn(email, password) {
        const { error } = await supabase.auth.signInWithPassword({ email, password })
        if (error) return { ok: false, message: toAuthMessage(error), code: error.code }
        setAuthRequested(false)
        return { ok: true }
      },
      async signUp(email, password) {
        const { data, error } = await supabase.auth.signUp({ email, password })
        if (error) return { ok: false, message: toAuthMessage(error), code: error.code }
        return { ok: true, needsEmailConfirmation: data.session === null }
      },
      async verifyEmailOtp(email, token) {
        const { error } = await supabase.auth.verifyOtp({ email, token, type: 'signup' })
        if (error) return { ok: false, message: toOtpMessage(error), code: error.code }
        return { ok: true }
      },
      async resendVerification(email) {
        const { error } = await supabase.auth.resend({ type: 'signup', email })
        if (error) return { ok: false, message: toOtpMessage(error), code: error.code }
        return { ok: true }
      },
      async sendPasswordReset(email) {
        const { error } = await supabase.auth.resetPasswordForEmail(email)
        if (error) return { ok: false, message: toOtpMessage(error), code: error.code }
        // 不泄露邮箱是否存在：即使未注册也返回成功提示。
        return { ok: true }
      },
      async resetPasswordWithOtp(email, token, password) {
        const { error: verifyError } = await supabase.auth.verifyOtp({
          email,
          token,
          type: 'recovery',
        })
        if (verifyError) {
          return { ok: false, message: toOtpMessage(verifyError), code: verifyError.code }
        }
        const { error: updateError } = await supabase.auth.updateUser({ password })
        if (updateError) {
          return { ok: false, message: toPasswordMessage(updateError), code: updateError.code }
        }
        // 改密后撤销全部会话（含当前 recovery 会话），强制用新密码重新登录。
        await supabase.auth.signOut({ scope: 'global' })
        setSession(null)
        setProfile(null)
        setFlashMessage('密码已重置，请使用新密码登录。')
        setAuthRequested(true)
        return { ok: true }
      },
      async signOut() {
        await supabase.auth.signOut({ scope: 'global' })
        setSession(null)
        setProfile(null)
        setAuthRequested(false)
      },
      refreshProfile,
      async saveNickname(nickname) {
        if (!accessToken || !userId) return null
        const next = await updateMyNickname(accessToken, nickname)
        setProfile({ userId, data: next })
        return next
      },
    }
  }, [accessToken, authRequested, flashMessage, loading, profile, profileError, refreshProfile, session, userId])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

function toAuthMessage(error: { code?: string; message?: string }): string {
  const code = error.code ?? ''
  const message = (error.message ?? '').toLowerCase()
  if (code === 'email_not_confirmed' || message.includes('email not confirmed')) {
    return '请先查收验证邮件并完成邮箱验证'
  }
  if (code === 'invalid_credentials' || message.includes('invalid login credentials')) {
    return '邮箱或密码不正确'
  }
  if (code === 'user_already_exists' || message.includes('already registered')) {
    return '该邮箱已注册'
  }
  if (code === 'over_request_rate_limit' || message.includes('rate limit')) {
    return '操作过于频繁，请稍后重试'
  }
  if (message.includes('fetch') || message.includes('network')) {
    return '网络异常，请重试'
  }
  return '操作未完成，请重试'
}

function toOtpMessage(error: { code?: string; message?: string }): string {
  const code = error.code ?? ''
  const message = (error.message ?? '').toLowerCase()
  if (code === 'otp_expired' || message.includes('expired') || message.includes('invalid')) {
    return '验证码已失效，请重新获取'
  }
  if (code === 'over_email_send_rate_limit' || message.includes('email rate limit')) {
    return '发送过于频繁，请稍后再试'
  }
  if (code === 'over_request_rate_limit' || message.includes('rate limit')) {
    return '操作过于频繁，请稍后重试'
  }
  if (code === 'email_address_invalid' || message.includes('invalid email')) {
    return '邮箱地址无效'
  }
  if (message.includes('fetch') || message.includes('network')) {
    return '网络异常，请重试'
  }
  return '操作未完成，请重试'
}

function toPasswordMessage(error: { code?: string; message?: string }): string {
  const code = error.code ?? ''
  const message = (error.message ?? '').toLowerCase()
  if (code === 'same_password' || message.includes('same password')) {
    return '新密码不能与旧密码相同'
  }
  if (message.includes('password')) {
    return '密码不符合要求，请重新设置'
  }
  return toOtpMessage(error)
}
