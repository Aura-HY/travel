import { useState } from 'react'
import type { FormEvent } from 'react'
import { AuthProvider } from './features/auth/AuthProvider'
import { AuthPage } from './features/auth/AuthPage'
import { useAuth } from './features/auth/useAuth'

type QuickIconName = 'map' | 'wallet' | 'note'

type QuickAction = {
  label: string
  hint: string
  tone: 'sky' | 'grass' | 'cream'
  icon: QuickIconName
}

const quickActions: QuickAction[] = [
  { label: '新建旅程', hint: '从一句话开始', tone: 'sky', icon: 'map' },
  { label: '记一笔', hint: '随手记下花费', tone: 'grass', icon: 'wallet' },
  { label: '备忘录', hint: '收纳灵感与清单', tone: 'cream', icon: 'note' },
]

function QuickIcon({ name }: { name: QuickIconName }) {
  if (name === 'map') {
    return (
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d="M4 6.5 9 4l6 2.5L20 4v13.5L15 20l-6-2.5L4 20V6.5Z" />
        <path d="M9 4v13.5M15 6.5V20" />
      </svg>
    )
  }

  if (name === 'wallet') {
    return (
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <rect x="3.5" y="6" width="17" height="13" rx="3.5" />
        <path d="M3.5 10h17" />
        <circle cx="16.5" cy="14.5" r="1.1" fill="currentColor" stroke="none" />
      </svg>
    )
  }

  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <rect x="5" y="4" width="14" height="17" rx="3.5" />
      <path d="M9 9h6M9 13h6M9 17h3.5" />
    </svg>
  )
}

function HomeShell() {
  const { user, profile, profileError, signOut, saveNickname } = useAuth()
  const [nickname, setNickname] = useState('')
  const [syncedNickname, setSyncedNickname] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saveMessage, setSaveMessage] = useState<string | null>(null)

  // 官方推荐的“渲染期间根据 props/state 同步”模式，避免在 effect 里直接 setState。
  const profileNickname = profile?.nickname ?? ''
  if (profileNickname !== syncedNickname) {
    setSyncedNickname(profileNickname)
    setNickname(profileNickname)
  }

  const handleSaveNickname = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSaving(true)
    setSaveMessage(null)
    try {
      await saveNickname(nickname)
      setSaveMessage('昵称已更新')
    } catch (error) {
      setSaveMessage(error instanceof Error ? error.message : '保存昵称失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true" />
          <span>AITravel</span>
        </div>
        <button type="button" className="chip chip-button" onClick={() => void signOut()}>
          退出登录
        </button>
      </header>

      <section className="hero-card" aria-labelledby="hero-title">
        <span className="hero-blob" aria-hidden="true" />
        <p className="eyebrow">慢慢游 · 轻量旅行</p>
        <h1 id="hero-title">{profile?.nickname ?? '旅行者'}，今天也适合出门走走</h1>
        <p className="tagline">{profileError ?? '把每一次出发，安排得松弛一点。'}</p>
        {user?.email ? <p className="account-email">{user.email}</p> : null}
        <span className="hero-sticker">轻装出发</span>
      </section>

      <form className="nickname-form" onSubmit={handleSaveNickname}>
        <label className="field">
          <span className="field-label">昵称</span>
          <input
            type="text"
            value={nickname}
            onChange={(event) => setNickname(event.target.value)}
            maxLength={24}
          />
        </label>
        <button type="submit" className="primary-button" disabled={saving}>
          {saving ? '保存中…' : '保存昵称'}
        </button>
        {saveMessage ? (
          <p className="auth-notice" role="status">
            {saveMessage}
          </p>
        ) : null}
      </form>

      <ul className="quick-grid" aria-label="快捷入口预览">
        {quickActions.map((action) => (
          <li key={action.label} className={`quick-card quick-card--${action.tone}`}>
            <span className={`icon-tile icon-tile--${action.tone}`}>
              <QuickIcon name={action.icon} />
            </span>
            <span className="quick-label">{action.label}</span>
            <span className="quick-hint">{action.hint}</span>
          </li>
        ))}
      </ul>

      <p className="status">工程基线已就绪</p>
    </>
  )
}

function Shell() {
  const { user, loading } = useAuth()

  if (loading) {
    return (
      <main className="app-shell">
        <p className="status">正在加载…</p>
      </main>
    )
  }

  return <main className="app-shell">{user ? <HomeShell /> : <AuthPage />}</main>
}

function App() {
  return (
    <AuthProvider>
      <Shell />
    </AuthProvider>
  )
}

export default App
