import { useLayoutEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { AuthProvider } from './features/auth/AuthProvider'
import { AuthPage } from './features/auth/AuthPage'
import { useAuth } from './features/auth/useAuth'
import { DiscoverPage } from './features/discover/DiscoverPage'
import { NoteDetailPage } from './features/discover/NoteDetailPage'
import { HomePage } from './features/home/HomePage'
import { FavoritesPage } from './features/favorites/FavoritesPage'
import type { PlanningCategory } from './features/favorites/FavoritesPage'
import type { FavoriteCategories } from './lib/favorites'
import { PlanningScopePanel } from './features/planning/PlanningScope'
import type { PlanningScope, PlanningScopeHandle } from './features/planning/PlanningScope'
import { PlanningChat } from './features/planning/PlanningChat'
import { TripListPage } from './features/trips/TripListPage'
import { TripDetailPage } from './features/trips/TripDetailPage'
import { HistoryPage } from './features/history/HistoryPage'
import { PublishPage } from './features/publish/PublishPage'
import { MyPublishedPage } from './features/publish/MyPublishedPage'
import { LedgerPage } from './features/ledger/LedgerPage'
import { ChecklistPage } from './features/checklist/ChecklistPage'
import { JournalPage } from './features/journal/JournalPage'
import { RetroPage } from './features/retro/RetroPage'

type Tab = 'home' | 'discover' | 'ai' | 'me'

const tabs: Array<{ id: Tab; label: string; icon: 'home' | 'compass' | 'sparkle' | 'user' }> = [
  { id: 'home', label: '首页', icon: 'home' },
  { id: 'discover', label: '发现', icon: 'compass' },
  { id: 'ai', label: 'AI规划', icon: 'sparkle' },
  { id: 'me', label: '我的', icon: 'user' },
]

function TabIcon({ name }: { name: 'home' | 'compass' | 'sparkle' | 'user' }) {
  if (name === 'home') {
    return (
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="m4 11 8-7 8 7v8.5a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 19.5Z" />
        <path d="M9.5 21v-6h5v6" />
      </svg>
    )
  }
  if (name === 'compass') {
    return (
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <circle cx="12" cy="12" r="8.5" />
        <path d="m15.5 8.5-2 5-5 2 2-5z" />
      </svg>
    )
  }
  if (name === 'sparkle') {
    return (
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path d="m12 3 1.7 5.3L19 10l-5.3 1.7L12 17l-1.7-5.3L5 10l5.3-1.7Z" />
        <path d="m18.5 16 .7 2.3 2.3.7-2.3.7-.7 2.3-.7-2.3-2.3-.7 2.3-.7Z" />
      </svg>
    )
  }
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="8" r="3.4" />
      <path d="M5 20c.7-3.6 3.2-5.4 7-5.4s6.3 1.8 7 5.4" />
    </svg>
  )
}

function BrandBar({ guest = false, onLogin }: { guest?: boolean; onLogin?: () => void }) {
  return (
    <header className="topbar">
      <div className="brand">
        <span className="brand-mark" aria-hidden="true" />
        <span>AITravel</span>
      </div>
      {guest ? (
        <button type="button" className="chip chip-button" onClick={onLogin}>
          登录 / 注册
        </button>
      ) : (
        <span className="chip">慢慢游</span>
      )}
    </header>
  )
}

function TabBar({ active, onChange }: { active: Tab; onChange: (tab: Tab) => void }) {
  return (
    <nav className="tab-bar" aria-label="主导航">
      {tabs.map((tab) => (
        <button
          type="button"
          key={tab.id}
          className={`tab-item ${active === tab.id ? 'tab-item--active' : ''}`}
          onClick={() => onChange(tab.id)}
          aria-current={active === tab.id ? 'page' : undefined}
        >
          <TabIcon name={tab.icon} />
          <span>{tab.label}</span>
        </button>
      ))}
    </nav>
  )
}

function LoginPrompt({ message, onLogin }: { message: string; onLogin: () => void }) {
  return (
    <div className="empty-state">
      <span className="empty-orb" aria-hidden="true" />
      <h2>登录后再出发</h2>
      <p>{message}</p>
      <button type="button" className="primary-button" onClick={onLogin}>
        登录 / 注册
      </button>
    </div>
  )
}

function AiPlaceholder({ token, scope, onApply, active, onOpenNote, favoriteRevision, onOpenTrip, sessionId }: {
  token: string
  scope: PlanningScope
  onApply: (scope: PlanningScope) => void
  active: boolean
  onOpenNote: (noteId: number) => void
  favoriteRevision: number
  onOpenTrip: (tripId: number) => void
  sessionId: number | null
}) {
  const scopePanelRef = useRef<PlanningScopeHandle>(null)
  return (
    <section className="page ai-page" aria-labelledby="ai-title">
      <p className="eyebrow">PLAN IT SLOWLY</p>
      <h1 id="ai-title">AI 规划</h1>
      <PlanningChat
        token={token}
        scope={scope}
        onOpenNote={onOpenNote}
        onOpenScope={() => scopePanelRef.current?.openSelector()}
        onSwitchNormal={() => onApply({ mode: 'normal' })}
        onOpenTrip={onOpenTrip}
        sessionId={sessionId}
        scopeControl={active ? (
          <PlanningScopePanel
            ref={scopePanelRef}
            token={token}
            scope={scope}
            onApply={onApply}
            refreshVersion={favoriteRevision}
          />
        ) : null}
      />
    </section>
  )
}

function MePage({ onOpenFavorites, onOpenTrips, onOpenHistory, onOpenPublished }: {
  onOpenFavorites: () => void
  onOpenTrips: () => void
  onOpenHistory: () => void
  onOpenPublished: () => void
}) {
  const { user, profile, loading, signOut, saveNickname } = useAuth()
  const [nickname, setNickname] = useState(profile?.nickname ?? '')
  const [syncedNickname, setSyncedNickname] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState<string | null>(null)

  const profileNickname = profile?.nickname ?? ''
  if (profileNickname !== syncedNickname) {
    setSyncedNickname(profileNickname)
    setNickname(profileNickname)
  }

  const handleSave = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSaving(true)
    setMessage(null)
    try {
      await saveNickname(nickname)
      setMessage('昵称已更新')
    } catch (error) {
      setMessage(error instanceof Error ? error.message : '保存昵称失败')
    } finally {
      setSaving(false)
    }
  }

  return (
    <section className="me-page">
      <p className="eyebrow">MY LITTLE WORLD</p>
      <h1>{profile?.nickname ?? '旅行者'}的小世界</h1>
      <p className="tagline">{user?.email ?? '登录后，收藏你的旅行与小美好。'}</p>

      {loading ? <p className="load-more-state">正在加载…</p> : null}

      <form className="nickname-form" onSubmit={handleSave}>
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
        {message ? (
          <p className="auth-notice" role="status">
            {message}
          </p>
        ) : null}
      </form>

      <div className="menu-group">
        <button type="button" className="menu-row trip-menu-entry" onClick={onOpenTrips}>
          <span>我的旅程</span>
          <small>已存行程 ›</small>
        </button>
        <button type="button" className="menu-row history-menu-entry" onClick={onOpenHistory}>
          <span>规划历史与偏好</span>
          <small>会话与偏好 ›</small>
        </button>
        <button type="button" className="menu-row favorite-menu-entry" onClick={onOpenFavorites}>
          <span>我的收藏</span>
          <small>旅行灵感知识库 ›</small>
        </button>
        <button type="button" className="menu-row history-menu-entry" onClick={onOpenPublished}>
          <span>我的发布</span>
          <small>查看与撤回 ›</small>
        </button>
      </div>

      <button type="button" className="secondary-button full-width" onClick={() => void signOut()}>
        退出登录
      </button>
    </section>
  )
}

function TravelShell() {
  const { user, session, authRequested, clearAuthRequest } = useAuth()
  const userId = user?.id ?? null
  const [previousUserId, setPreviousUserId] = useState(userId)
  const [tab, setTab] = useState<Tab>(user ? 'home' : 'discover')
  const [discoverCity, setDiscoverCity] = useState<string | undefined>(undefined)
  const [showAuth, setShowAuth] = useState(false)
  const [openNoteId, setOpenNoteId] = useState<number | null>(null)
  const [likeUpdate, setLikeUpdate] = useState<{ id: number; likeCount: number } | null>(null)
  const listScroll = useRef(0)
  const restoreListScroll = useRef(false)
  const [detailScroll, setDetailScroll] = useState(0)
  const [favoriteOwnerId, setFavoriteOwnerId] = useState<string | null>(null)
  const [favoriteRevision, setFavoriteRevision] = useState(0)
  const [openedFromFavorites, setOpenedFromFavorites] = useState(false)
  const [planningScope, setPlanningScope] = useState<PlanningScope>({ mode: 'normal' })
  const [openTripId, setOpenTripId] = useState<number | null>(null)
  const [ledgerTripId, setLedgerTripId] = useState<number | null>(null)
  const [checklistTripId, setChecklistTripId] = useState<number | null>(null)
  const [journalTripId, setJournalTripId] = useState<number | null>(null)
  const [retroTripId, setRetroTripId] = useState<number | null>(null)
  const [tripsOpen, setTripsOpen] = useState(false)
  const [tripToolSelection, setTripToolSelection] = useState<'ledger' | 'checklist' | 'journal' | null>(null)
  const [tripsFromHome, setTripsFromHome] = useState(false)
  const [historyOpen, setHistoryOpen] = useState(false)
  const [publishedOpen, setPublishedOpen] = useState(false)
  const [publishOpen, setPublishOpen] = useState(false)
  const [pendingPublish, setPendingPublish] = useState(false)
  const [discoverRevision, setDiscoverRevision] = useState(0)
  const [planningSessionId, setPlanningSessionId] = useState<number | null>(null)
  const [planningSessionKey, setPlanningSessionKey] = useState(0)
  const [tripRevision, setTripRevision] = useState(0)
  const tripScroll = useRef(0)
  const restoreTripScroll = useRef(false)
  const favoritesOpen = userId !== null && favoriteOwnerId === userId

  if (previousUserId !== userId) {
    const resumePublish = Boolean(userId && pendingPublish)
    setPreviousUserId(userId)
    setShowAuth(false)
    setFavoriteOwnerId(null)
    setPlanningScope({ mode: 'normal' })
    setTripsOpen(false)
    setTripToolSelection(null)
    setTripsFromHome(false)
    setOpenTripId(null)
    setLedgerTripId(null)
    setChecklistTripId(null)
    setJournalTripId(null)
    setRetroTripId(null)
    setHistoryOpen(false)
    setPublishedOpen(false)
    setPublishOpen(resumePublish)
    setPendingPublish(false)
    setPlanningSessionId(null)
    setPlanningSessionKey((value) => value + 1)
    if (openedFromFavorites) {
      setOpenNoteId(null)
      setOpenedFromFavorites(false)
    }
    if (resumePublish) {
      setTab('discover')
    } else if (openNoteId === null || openedFromFavorites) {
      setTab(user ? 'home' : 'discover')
    }
  }

  const authVisible = !user && (showAuth || authRequested)
  useLayoutEffect(() => {
    if (authVisible) {
      window.scrollTo(0, 0)
    } else if (openNoteId === null && restoreListScroll.current) {
      restoreListScroll.current = false
      window.scrollTo(0, listScroll.current)
    }
  }, [authVisible, openNoteId])

  useLayoutEffect(() => {
    if (openTripId === null && restoreTripScroll.current) {
      restoreTripScroll.current = false
      window.scrollTo(0, tripScroll.current)
    }
  }, [openTripId])

  const openNote = (id: number) => {
    listScroll.current = window.scrollY
    setDetailScroll(0)
    setOpenedFromFavorites(favoritesOpen)
    setOpenNoteId(id)
  }

  const closeNote = () => {
    restoreListScroll.current = true
    setOpenNoteId(null)
    if (openedFromFavorites) setFavoriteRevision((version) => version + 1)
    setOpenedFromFavorites(false)
  }

  const openAuth = () => {
    if (openNoteId !== null) setDetailScroll(window.scrollY)
    setShowAuth(true)
  }

  const closeAuth = () => {
    setPendingPublish(false)
    setShowAuth(false)
    clearAuthRequest()
  }

  const openDiscover = (city?: string) => {
    setDiscoverCity(city)
    setFavoriteOwnerId(null)
    setTab('discover')
  }

  const changeTab = (next: Tab) => {
    setFavoriteOwnerId(null)
    setPublishedOpen(false)
    setTab(next)
  }

  const openPublish = () => {
    if (!user) {
      setPendingPublish(true)
      openAuth()
      return
    }
    setPublishOpen(true)
    window.scrollTo(0, 0)
  }

  const handlePublished = (noteId: number) => {
    setPublishOpen(false)
    setDiscoverRevision((value) => value + 1)
    openNote(noteId)
  }

  const openPublished = () => {
    if (!userId) return
    setFavoriteOwnerId(null)
    setTripsOpen(false)
    setHistoryOpen(false)
    setPublishedOpen(true)
    window.scrollTo(0, 0)
  }

  const openFavorites = () => {
    if (!userId) return
    setFavoriteOwnerId(userId)
    setTripsOpen(false)
    setHistoryOpen(false)
    setPublishedOpen(false)
    window.scrollTo(0, 0)
  }

  const openTrips = () => {
    if (!userId) return
    setFavoriteOwnerId(null)
    setHistoryOpen(false)
    setPublishedOpen(false)
    setTripToolSelection(null)
    setTripsFromHome(tab === 'home')
    setTripsOpen(true)
    setTab('me')
    window.scrollTo(0, 0)
  }

  const openHistory = () => {
    if (!userId) return
    setFavoriteOwnerId(null)
    setTripsOpen(false)
    setPublishedOpen(false)
    setHistoryOpen(true)
    window.scrollTo(0, 0)
  }

  const closeHistory = () => setHistoryOpen(false)

  const openHistorySession = (id: number) => {
    setPlanningSessionId(id)
    setPlanningSessionKey((value) => value + 1)
    setHistoryOpen(false)
    setFavoriteOwnerId(null)
    setTripsOpen(false)
    setTab('ai')
    window.scrollTo(0, 0)
  }

  const newPlanningSession = () => {
    setPlanningSessionId(null)
    setPlanningSessionKey((value) => value + 1)
    setHistoryOpen(false)
    setFavoriteOwnerId(null)
    setTripsOpen(false)
    setTab('ai')
    window.scrollTo(0, 0)
  }

  const closeTrips = () => {
    setTripsOpen(false)
    setTripToolSelection(null)
    if (tripsFromHome) setTab('home')
  }

  const openTrip = (id: number) => {
    tripScroll.current = window.scrollY
    setOpenTripId(id)
  }

  const closeTrip = () => {
    restoreTripScroll.current = true
    setLedgerTripId(null)
    setChecklistTripId(null)
    setJournalTripId(null)
    setRetroTripId(null)
    setOpenTripId(null)
    setTripRevision((version) => version + 1)
  }

  const useCategory = (category: PlanningCategory) => {
    setPlanningScope({ mode: 'category', id: category.id, name: category.name })
    changeTab('ai')
    window.scrollTo(0, 0)
  }

  const syncPlanningCategory = (summary: FavoriteCategories) => {
    setPlanningScope((current) => {
      if (current.mode !== 'category' || current.id === null) return current
      const category = summary.categories.find((item) => item.id === current.id)
      return category ? { mode: 'category', id: category.id, name: category.name } : current
    })
  }

  return (
    <>
      <main className="app-shell" hidden={authVisible || publishOpen || ledgerTripId !== null || checklistTripId !== null || journalTripId !== null || retroTripId !== null || openNoteId !== null || openTripId !== null}>
        <BrandBar guest={!user} onLogin={openAuth} />
        <div className="app-content">
          {tab === 'discover' ? (
            <DiscoverPage key={discoverRevision} initialCity={discoverCity} onOpenNote={openNote} likeUpdate={likeUpdate} onPublish={openPublish} />
          ) : null}
          {tab === 'home' ? (user ? <HomePage key={user.id} onOpenTab={changeTab} onOpenDiscover={openDiscover} onOpenTrips={openTrips} onChooseToolTrip={(tool) => { openTrips(); setTripToolSelection(tool) }} onOpenTrip={openTrip} onOpenTool={(id, tool) => { setOpenTripId(id); if (tool === 'ledger') setLedgerTripId(id); else if (tool === 'checklist') setChecklistTripId(id); else setJournalTripId(id) }} refreshVersion={tripRevision} /> : (
            <LoginPrompt message="登录后可以管理你的旅程和旅行记录。" onLogin={openAuth} />
          )) : null}
          {user && session ? <div hidden={tab !== 'ai'}><AiPlaceholder key={`${user.id}:${planningSessionKey}`} token={session.access_token} scope={planningScope} onApply={setPlanningScope} active={tab === 'ai'} onOpenNote={openNote} favoriteRevision={favoriteRevision} onOpenTrip={openTrip} sessionId={planningSessionId} /></div> : tab === 'ai' ? (
            <LoginPrompt message="登录后使用 AI 规划，保存属于你的行程。" onLogin={openAuth} />
          ) : null}
          {tab === 'me' ? (user && session ? (historyOpen ? <HistoryPage
            key={user.id}
            token={session.access_token}
            onBack={closeHistory}
            onOpenSession={openHistorySession}
            onNewSession={newPlanningSession}
          /> : tripsOpen ? <TripListPage
            key={user.id}
            token={session.access_token}
            refreshVersion={tripRevision}
            onBack={closeTrips}
            selectTool={tripToolSelection !== null}
            backToHome={tripsFromHome}
            onNewTrip={newPlanningSession}
            onOpenTrip={(id) => { openTrip(id); if (tripToolSelection === 'ledger') setLedgerTripId(id); else if (tripToolSelection === 'checklist') setChecklistTripId(id); else if (tripToolSelection === 'journal') setJournalTripId(id) }}
          /> : publishedOpen ? <MyPublishedPage
            key={user.id}
            token={session.access_token}
            onBack={() => setPublishedOpen(false)}
            onOpenNote={openNote}
            onChanged={() => setDiscoverRevision((value) => value + 1)}
          /> : favoritesOpen ? <FavoritesPage
            key={user.id}
            token={session.access_token}
            refreshVersion={favoriteRevision}
            onBack={() => setFavoriteOwnerId(null)}
            onOpenNote={openNote}
            onDiscover={() => openDiscover()}
            onUseCategory={useCategory}
            onCategories={syncPlanningCategory}
          /> : <MePage key={user.id} onOpenFavorites={openFavorites} onOpenTrips={openTrips} onOpenHistory={openHistory} onOpenPublished={openPublished} />) : (
            <LoginPrompt message="登录后查看收藏、发布和旅行偏好。" onLogin={openAuth} />
          )) : null}
        </div>
        <TabBar active={tab} onChange={changeTab} />
      </main>
      {authVisible ? (
        <main className="app-shell">
          <button type="button" className="text-button guest-back" onClick={closeAuth}>
            ← 先逛逛
          </button>
          <AuthPage />
        </main>
      ) : publishOpen && session ? (
        <PublishPage key={user?.id ?? 'guest'} token={session.access_token}
          onBack={() => setPublishOpen(false)} onPublished={handlePublished} />
      ) : ledgerTripId !== null && session ? (
        <LedgerPage token={session.access_token} tripId={ledgerTripId}
          onBack={() => setLedgerTripId(null)} />
      ) : checklistTripId !== null && session ? (
        <ChecklistPage token={session.access_token} tripId={checklistTripId}
          onBack={() => setChecklistTripId(null)} />
      ) : journalTripId !== null && session ? (
        <JournalPage token={session.access_token} tripId={journalTripId}
          onBack={() => setJournalTripId(null)} />
      ) : retroTripId !== null && session ? (
        <RetroPage token={session.access_token} tripId={retroTripId}
          onBack={() => setRetroTripId(null)} />
      ) : openNoteId !== null ? (
        <NoteDetailPage
          key={`${openNoteId}:${userId ?? 'guest'}`}
          noteId={openNoteId}
          initialScroll={detailScroll}
          onBack={closeNote}
          onLogin={openAuth}
          unavailableBackLabel={tab === 'ai' ? '返回规划' : openTripId !== null ? '返回行程' : openedFromFavorites ? '返回收藏' : '返回发现'}
          onLikeCountChange={(likeCount) => setLikeUpdate({ id: openNoteId, likeCount })}
          onFavoriteChange={() => setFavoriteRevision((version) => version + 1)}
        />
      ) : openTripId !== null && session ? (
        <TripDetailPage
          key={`${openTripId}:${userId ?? 'guest'}`}
          tripId={openTripId}
          token={session.access_token}
          onBack={closeTrip}
          onOpenNote={openNote}
          onOpenLedger={(id) => setLedgerTripId(id)}
          onOpenChecklist={(id) => setChecklistTripId(id)}
          onOpenJournal={(id) => setJournalTripId(id)}
          onOpenRetro={(id) => setRetroTripId(id)}
        />
      ) : null}
    </>
  )
}

function Shell() {
  const { loading } = useAuth()

  if (loading) {
    return (
      <main className="app-shell">
        <p className="status">正在加载…</p>
      </main>
    )
  }

  return <TravelShell />
}

function App() {
  return (
    <AuthProvider>
      <Shell />
    </AuthProvider>
  )
}

export default App
