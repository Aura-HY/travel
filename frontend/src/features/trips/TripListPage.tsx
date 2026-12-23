import { useEffect, useState } from 'react'
import { deleteTrip, fetchTrips } from '../../lib/trips'
import type { TripSummary } from '../../lib/trips'

export function TripListPage({ token, onBack, onOpenTrip, onNewTrip, selectTool = false, backToHome = false, refreshVersion = 0 }: {
  token: string
  onBack: () => void
  onOpenTrip: (id: number) => void
  onNewTrip?: () => void
  selectTool?: boolean
  backToHome?: boolean
  refreshVersion?: number
}) {
  const [trips, setTrips] = useState<TripSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetchTrips(token)
      .then((items) => {
        if (!controller.signal.aborted) {
          setTrips(items)
          setError(null)
        }
      })
      .catch(() => { if (!controller.signal.aborted) setError('行程加载失败，请重试') })
    return () => controller.abort()
  }, [token, reload, refreshVersion])

  const remove = async (id: number, title: string) => {
    if (!window.confirm(`删除「${title}」？行李清单、预算和回顾将永久删除；账本和随途记保留，但暂时无法通过行程查看。`)) return
    try {
      await deleteTrip(token, id)
      setReload((value) => value + 1)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '删除失败，请重试')
    }
  }

  return (
    <section className="page trip-list-page">
      <button type="button" className="text-button trip-back" onClick={onBack}>← 返回{backToHome ? '首页' : '我的'}</button>
      <p className="eyebrow">MY TRIPS</p>
      <h1>{selectTool ? '选择行程' : '已存行程'}</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}
      {error ? <button type="button" className="secondary-button" onClick={() => setReload((value) => value + 1)}>重新加载</button> : null}
      {trips === null ? (error ? null : <p className="load-more-state">正在加载…</p>) : trips.length === 0 ? (
        <div className="empty-state">
          <span className="empty-orb" aria-hidden="true" />
          <h2>还没有保存的行程</h2>
          <p>在 AI 规划生成行程后，点「保存行程」即可在这里查看。</p>
          {onNewTrip ? <button type="button" className="primary-button" onClick={onNewTrip}>去规划行程</button> : null}
        </div>
      ) : (
        <ul className="trip-list">
          {trips.map((trip) => (
            <li className="trip-card" key={trip.id}>
              <div className="trip-card-main">
                <h2>{trip.title}</h2>
                <p>{trip.destination} · {trip.days} 天 · {trip.transport}</p>
                <small>{trip.sourceCount} 个引用来源 · 更新于 {formatDate(trip.updatedAt)}</small>
              </div>
              <div className="trip-card-actions">
                <button type="button" className="primary-button" onClick={() => onOpenTrip(trip.id)}>{selectTool ? '选择' : '查看'}</button>
                {!selectTool ? <button type="button" className="secondary-button" onClick={() => void remove(trip.id, trip.title)}>删除</button> : null}
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

function formatDate(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : `${date.getMonth() + 1}月${date.getDate()}日`
}
