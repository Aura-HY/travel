import { useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { Button, Card } from 'animal-island-ui'
import { TravelScene } from '../../components/TravelScene'
import { useAuth } from '../auth/useAuth'
import { DestinationCarousel } from './DestinationCarousel'
import { fetchTrips } from '../../lib/trips'
import type { TripSummary } from '../../lib/trips'

type HomeTab = 'home' | 'discover' | 'ai' | 'me'

interface HomePageProps {
  onOpenTab: (tab: HomeTab) => void
  onOpenDiscover: (city?: string) => void
  onOpenTrips: () => void
  onChooseToolTrip: (tool: 'ledger' | 'checklist' | 'journal') => void
  onOpenTrip: (id: number) => void
  onOpenTool: (id: number, tool: 'ledger' | 'checklist' | 'journal') => void
  refreshVersion: number
}

const quickActions = [
  { label: '记一笔', hint: '随手记账', tone: 'grass', icon: 'wallet', cardColor: 'app-green' as const },
  { label: '行李清单', hint: '出发前检查', tone: 'sky', icon: 'list', cardColor: 'app-blue' as const },
  { label: '随途记', hint: '留住这一刻', tone: 'cream', icon: 'note', cardColor: 'app-yellow' as const },
  { label: '我的旅程', hint: '查看已存行程', tone: 'sky', icon: 'compass', cardColor: 'app-teal' as const },
]

function QuickIcon({ name }: { name: string }) {
  const paths: Record<string, ReactNode> = {
    wallet: (
      <>
        <rect x="3.5" y="6" width="17" height="13" rx="3.5" />
        <path d="M3.5 10h17" />
        <circle cx="16.5" cy="14.5" r="1.1" fill="currentColor" stroke="none" />
      </>
    ),
    list: (
      <>
        <rect x="5" y="4" width="14" height="17" rx="3.5" />
        <path d="M9 9h6M9 13h6M9 17h3.5" />
      </>
    ),
    note: (
      <>
        <path d="M5 4.5h9l5 5V20H5z" />
        <path d="M14 4.5V10h5M8 14h8M8 17h5" />
      </>
    ),
    compass: (
      <>
        <circle cx="12" cy="12" r="8.5" />
        <path d="m15.5 8.5-2 5-5 2 2-5z" />
      </>
    ),
  }
  return <svg viewBox="0 0 24 24" aria-hidden="true">{paths[name]}</svg>
}

export function HomePage({ onOpenTab, onOpenDiscover, onOpenTrips, onChooseToolTrip, onOpenTrip, onOpenTool, refreshVersion }: HomePageProps) {
  const { profile, user, session } = useAuth()
  const [trips, setTrips] = useState<TripSummary[] | null>(null)
  const [error, setError] = useState(false)
  const [reload, setReload] = useState(0)
  const nickname = profile?.nickname ?? user?.email?.split('@')[0] ?? '旅行者'

  useEffect(() => {
    let active = true
    if (!session?.access_token) return
    fetchTrips(session.access_token).then((items) => {
      if (active) { setTrips(items); setError(false) }
    }).catch(() => { if (active) setError(true) })
    return () => { active = false }
  }, [session?.access_token, refreshVersion, reload])

  const openNewTrip = () => onOpenTab('ai')
  const openQuickAction = (index: number) => {
    if (index === 3) { onOpenTrips(); return }
    const tool = (['ledger', 'checklist', 'journal'] as const)[index]
    if (trips?.length === 1) onOpenTool(trips[0].id, tool)
    else onChooseToolTrip(tool)
  }

  return (
    <section className="home-page" aria-labelledby="home-title">
      <div className="home-greeting">
        <p className="eyebrow">A SOFT PLACE TO START</p>
        <h1 id="home-title">嗨，{nickname}</h1>
        <p className="tagline">今天想去哪里走走？</p>
      </div>

      <button type="button" className="home-primary" onClick={openNewTrip}>
        <TravelScene className="home-primary-scene" />
        <span className="home-primary-copy">
          <span className="home-primary-kicker">START A LITTLE JOURNEY</span>
          <strong>新建旅程</strong>
          <small>写下目的地，慢慢规划</small>
        </span>
        <span className="home-primary-arrow" aria-hidden="true">
          →
        </span>
      </button>

      <ul className="quick-grid home-quick-grid" aria-label="快捷功能">
        {quickActions.map((action, index) => (
          <li key={action.label} className="quick-card-slot">
            <Card color={action.cardColor} hoverable className="library-quick-card">
              <button type="button" className="quick-button" onClick={() => openQuickAction(index)}>
                <span className={`icon-tile icon-tile--${action.tone}`}>
                  <QuickIcon name={action.icon} />
                </span>
                <span className="quick-label">{action.label}</span>
                <span className="quick-hint">{action.hint}</span>
              </button>
            </Card>
          </li>
        ))}
      </ul>

      <DestinationCarousel onSelect={(city) => onOpenDiscover(city)} />

      <div className="section-heading home-section-heading">
        <div>
          <h2>我的旅程</h2>
          <p className="section-subtitle">每一趟，都值得慢慢记住</p>
        </div>
        <Button type="text" size="small" onClick={onOpenTrips}>
          查看全部
        </Button>
      </div>

      {error ? <div className="empty-state empty-state--compact"><p role="alert">行程加载失败，请重试</p><button type="button" className="secondary-button" onClick={() => setReload((value) => value + 1)}>重新加载</button></div> : trips === null ? <p role="status">正在加载旅程…</p> : trips.length > 0 ? (
        <button type="button" className="secondary-button full-width" onClick={() => onOpenTrip(trips[0].id)}>
          {trips[0].title} · {trips[0].days} 天 →
        </button>
      ) : <div className="empty-state empty-state--compact">
        <span className="empty-orb" aria-hidden="true" />
        <h3>还没有旅程</h3>
        <p>从一句话开始，把想去的地方变成一段行程。</p>
        <Button type="default" block onClick={openNewTrip}>
          新建一段旅程
        </Button>
      </div>}

      <div className="home-reminder">
        <span className="icon-tile icon-tile--grass">
          <QuickIcon name="list" />
        </span>
        <div>
          <strong>出发前，检查一下必备物品</strong>
          <p>行李清单会帮你记住证件、充电器和常用药。</p>
        </div>
      </div>
    </section>
  )
}
