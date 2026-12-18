import { createContext } from 'react'
import type { Session, User } from '@supabase/supabase-js'
import type { MeProfile } from '../../lib/api'

export type AuthActionResult = { ok: true } | { ok: false; message: string; code?: string }

export interface AuthContextValue {
  user: User | null
  session: Session | null
  profile: MeProfile | null
  loading: boolean
  profileError: string | null
  flashMessage: string | null
  authRequested: boolean
  clearAuthRequest: () => void
  clearFlash: () => void
  signIn: (email: string, password: string) => Promise<AuthActionResult>
  signUp: (
    email: string,
    password: string,
  ) => Promise<{ ok: true; needsEmailConfirmation: boolean } | { ok: false; message: string; code?: string }>
  verifyEmailOtp: (email: string, token: string) => Promise<AuthActionResult>
  resendVerification: (email: string) => Promise<AuthActionResult>
  sendPasswordReset: (email: string) => Promise<AuthActionResult>
  resetPasswordWithOtp: (email: string, token: string, password: string) => Promise<AuthActionResult>
  signOut: () => Promise<void>
  refreshProfile: () => Promise<void>
  saveNickname: (nickname: string) => Promise<MeProfile | null>
}

export const AuthContext = createContext<AuthContextValue | null>(null)
