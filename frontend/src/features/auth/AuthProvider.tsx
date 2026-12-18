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
  const [profile, setProfile] = useState<MeProfile | null>(null)
  const [loading, setLoading] = useState(true)
  const [profileError, setProfileError] = useState<string | null>(null)

  const accessToken = session?.access_token ?? null

  const refreshProfile = useCallback(async () => {
    if (!accessToken) {
      setProfile(null)
      setProfileError(null)
      return
    }
    try {
      setProfileError(null)
      setProfile(await fetchMe(accessToken))
    } catch (error) {
      setProfileError(error instanceof Error ? error.message : '加载用户资料失败')
    }
  }, [accessToken])

  useEffect(() => {
    if (!accessToken) {
      return
    }
    let active = true
    fetchMe(accessToken)
      .then((next) => {
        if (!active) return
        setProfile(next)
        setProfileError(null)
      })
      .catch((error) => {
        if (!active) return
        setProfileError(error instanceof Error ? error.message : '加载用户资料失败')
      })
    return () => {
      active = false
    }
  }, [accessToken])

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
      async signIn(email, password) {
        const { error } = await supabase.auth.signInWithPassword({ email, password })
        if (error) return { ok: false, message: toAuthMessage(error) }
        return { ok: true }
      },
      async signUp(email, password) {
        const { data, error } = await supabase.auth.signUp({ email, password })
        if (error) return { ok: false, message: toAuthMessage(error) }
        return { ok: true, needsEmailConfirmation: data.session === null }
      },
      async signOut() {
        await supabase.auth.signOut()
        setSession(null)
        setProfile(null)
      },
      refreshProfile,
      async saveNickname(nickname) {
        if (!accessToken) return null
        const next = await updateMyNickname(accessToken, nickname)
        setProfile(next)
        return next
      },
    }
  }, [accessToken, loading, profile, profileError, refreshProfile, session])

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
