import { createContext } from 'react'
import type { Session, User } from '@supabase/supabase-js'
import type { MeProfile } from '../../lib/api'

export interface AuthContextValue {
  user: User | null
  session: Session | null
  profile: MeProfile | null
  loading: boolean
  profileError: string | null
  signIn: (email: string, password: string) => Promise<{ ok: true } | { ok: false; message: string }>
  signUp: (email: string, password: string) => Promise<
    { ok: true; needsEmailConfirmation: boolean } | { ok: false; message: string }
  >
  signOut: () => Promise<void>
  refreshProfile: () => Promise<void>
  saveNickname: (nickname: string) => Promise<MeProfile | null>
}

export const AuthContext = createContext<AuthContextValue | null>(null)
