import { useEffect, useState } from 'react'
import { ApiRequestError } from '../../lib/api'
import { PrivateJournalImage } from '../../components/PrivateJournalImage'
import { fetchRetro, generateRetro } from '../../lib/retro'
import type { RetroView } from '../../lib/retro'

export function RetroPage({ token, tripId, onBack }: {
  token: string
  tripId: number
  onBack: () => void
}) {
  const [view, setView] = useState<RetroView | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [failedAction, setFailedAction] = useState<'load' | 'generate' | null>(null)
  const [busy, setBusy] = useState(false)
  const [copyMessage, setCopyMessage] = useState<string | null>(null)

  const load = () => {
    setLoading(true)
    setFailedAction(null)
    fetchRetro(tripId, token)
      .then((next) => { setView(next); setError(null) })
      .catch((reason) => {
        setError(reason instanceof ApiRequestError ? reason.message : '行程回顾加载失败')
        setFailedAction('load')
      })
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    let active = true
    fetchRetro(tripId, token)
      .then((next) => { if (active) { setView(next); setError(null); setFailedAction(null) } })
      .catch((reason) => {
        if (active) {
          setError(reason instanceof ApiRequestError ? reason.message : '行程回顾加载失败')
          setFailedAction('load')
        }
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tripId, token])

  const generate = async (skipConfirm = false) => {
    if (!skipConfirm && view?.exists && !window.confirm('重新生成会替换当前回顾内容，确定继续吗？')) return
    setBusy(true)
    setError(null)
    setCopyMessage(null)
    setFailedAction(null)
    try {
      const next = await generateRetro(tripId, token)
      setView(next)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '回顾生成失败，请稍后重试')
      setFailedAction('generate')
    } finally {
      setBusy(false)
    }
  }

  const stats = view?.stats

  const copyContent = async () => {
    if (!view?.content) return
    try {
      if (!navigator.clipboard?.writeText) throw new Error('clipboard unavailable')
      await navigator.clipboard.writeText(view.content)
      setCopyMessage('回顾正文已复制')
    } catch { setCopyMessage('复制失败，请长按正文手动复制') }
  }

  return (
    <main className="app-shell retro-page" aria-label="行程回顾">
      <button type="button" className="back-button" onClick={onBack} disabled={busy}>← 返回行程</button>
      <div className="section-heading">
        <div>
          <span className="eyebrow">TRIP RETROSPECTIVE</span>
          <h1>行程回顾</h1>
        </div>
        {view?.exists ? (
          <button type="button" className="secondary-button" onClick={() => void generate()} disabled={busy}>
            {busy ? '生成中…' : view.outdated ? '重新生成本次回顾' : '重新生成回顾'}
          </button>
        ) : null}
      </div>

      {loading ? <p className="form-hint">正在加载回顾…</p> : null}
      {error ? (
        <div className="status-banner status-banner--error">
          <span>{error}</span>
          {!busy ? <button type="button" className="text-button"
            onClick={() => failedAction === 'generate' ? void generate(true) : load()}>重试</button> : null}
        </div>
      ) : null}

      {!loading && !error && view && !view.exists ? (
        <div className="empty-state">
          <h2>还没有行程回顾</h2>
          <p className="form-hint">根据已确认的账本、行李清单和随途记，生成一段 300–800 字的旅行总结。</p>
          <button type="button" className="primary-button" onClick={() => void generate()} disabled={busy}>
            {busy ? '生成中…' : '生成行程回顾'}
          </button>
        </div>
      ) : null}

      {!loading && view?.exists && stats ? (
        <>
          {view.outdated ? (
            <div className="status-banner status-banner--warning">
              <span>账本、清单或随途记有更新，当前回顾可能已过期。</span>
              <button type="button" className="text-button" onClick={() => void generate()} disabled={busy}>更新回顾</button>
            </div>
          ) : null}
          <div className="retro-stats">
            <div className="retro-stat">
              <span className="retro-stat-label">已确认支出</span>
              <strong>¥{Number(stats.ledgerTotal).toFixed(2)}</strong>
              <span className="form-hint">{stats.ledgerCount} 笔记录</span>
            </div>
            <div className="retro-stat">
              <span className="retro-stat-label">行李打包</span>
              <strong>{stats.checklistChecked}/{stats.checklistTotal}</strong>
              <span className="form-hint">已勾选物品</span>
            </div>
            <div className="retro-stat">
              <span className="retro-stat-label">随途记</span>
              <strong>{stats.journalCount}</strong>
              <span className="form-hint">{stats.journalImages} 张照片</span>
            </div>
          </div>

          {stats.byCategory.length > 0 ? (
            <div className="retro-categories">
              {stats.byCategory.slice(0, 4).map((item) => (
                <span className="tag" key={item.category}>{item.category} ¥{Number(item.total).toFixed(2)}</span>
              ))}
            </div>
          ) : null}

          <article className="retro-content">
            <h2>旅途小结</h2>
            <p>{view.content}</p>
            {view.content ? <button type="button" className="text-button" onClick={() => void copyContent()}>复制回顾正文</button> : null}
            {copyMessage ? <span role="status" className="form-hint">{copyMessage}</span> : null}
            {view.generatedAt ? (
              <span className="form-hint">生成于 {new Date(view.generatedAt).toLocaleString('zh-CN')}</span>
            ) : null}
          </article>

          {view.selectedEntries.length > 0 ? (
            <section className="retro-entries">
              <h2>精选随途记</h2>
              <ul className="retro-entry-list">
                {view.selectedEntries.map((entry) => (
                  <li key={entry.entryId} className={entry.deleted ? 'retro-entry retro-entry--deleted' : 'retro-entry'}>
                    <div className="retro-entry-head">
                      <strong>{entry.deleted ? '原记录已删除' : '随途记'}</strong>
                      {entry.deleted ? <span className="tag">已失效</span> : null}
                    </div>
                    {entry.contentSnippet ? <p>{entry.contentSnippet}</p> : null}
                    {entry.imageUrls.length > 0 ? (
                      <div className="retro-images">
                        {entry.imageUrls.map((url, index) => <PrivateJournalImage key={`${url}-${index}`} url={url} token={token} alt="随途记照片" />)}
                      </div>
                    ) : null}
                  </li>
                ))}
              </ul>
            </section>
          ) : null}
        </>
      ) : null}
    </main>
  )
}
