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

function App() {
  return (
    <main className="app-shell">
      <header className="topbar">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true" />
          <span>AITravel</span>
        </div>
        <span className="chip">工程基线</span>
      </header>

      <section className="hero-card" aria-labelledby="hero-title">
        <span className="hero-blob" aria-hidden="true" />
        <p className="eyebrow">慢慢游 · 轻量旅行</p>
        <h1 id="hero-title">AITravel</h1>
        <p className="tagline">把每一次出发，安排得松弛一点。</p>
        <span className="hero-sticker">轻装出发</span>
      </section>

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
    </main>
  )
}

export default App
