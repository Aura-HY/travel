import { useEffect, useState } from 'react'
import { changeTripLifecycle, fetchTrip, fetchTripLifecycle, fetchWeather } from '../../lib/trips'
import type { TripLifecycle } from '../../lib/trips'
import type { TripDetail, TripSource, WeatherResponse } from '../../lib/trips'

export function TripDetailPage({ tripId, token, onBack, onOpenNote, onOpenLedger, onOpenChecklist, onOpenJournal, onOpenRetro }: {
  tripId: number
  token: string
  onBack: () => void
  onOpenNote: (noteId: number) => void
  onOpenLedger?: (tripId: number) => void
  onOpenChecklist?: (tripId: number) => void
  onOpenJournal?: (tripId: number) => void
  onOpenRetro?: (tripId: number) => void
}) {
  const [trip, setTrip] = useState<TripDetail | null>(null)
  const [day, setDay] = useState(1)
  const [weather, setWeather] = useState<WeatherResponse | null>(null)
  const [weatherRetry, setWeatherRetry] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [lifecycle, setLifecycle] = useState<TripLifecycle | null>(null)
  const [lifecycleError, setLifecycleError] = useState<string | null>(null)
  const [lifecycleBusy, setLifecycleBusy] = useState(false)
  const [lifecycleRetry, setLifecycleRetry] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetchTripLifecycle(tripId, token).then((data) => { if (!controller.signal.aborted) { setLifecycle(data.status); setLifecycleError(null) } })
      .catch(() => { if (!controller.signal.aborted) setLifecycleError('行程状态加载失败') })
    fetchTrip(tripId, token)
      .then((data) => {
        if (controller.signal.aborted) return
        setTrip(data)
        setError(null)
      })
      .catch((reason) => { if (!controller.signal.aborted) setError(reason instanceof Error ? reason.message : '行程加载失败') })
    return () => controller.abort()
  }, [tripId, token, lifecycleRetry])

  useEffect(() => {
    if (!trip?.destination) return
    let active = true
    fetchWeather(trip.destination, trip.days, token)
      .then((result) => { if (active) setWeather(result) })
      .catch(() => { if (active) setWeather({ city: trip.destination, available: false, current: null, forecast: [], notice: '实时天气暂不可用' }) })
    return () => { active = false }
  }, [trip?.destination, trip?.days, token, weatherRetry])

  if (error || !trip) {
    return (
      <main className="app-shell trip-detail-page">
        <header className="detail-topbar">
          <button type="button" className="text-button" onClick={onBack}>← 返回</button>
          <span>行程详情</span>
          <span className="detail-topbar-spacer" aria-hidden="true" />
        </header>
        <div className="empty-state">
          <span className="empty-orb" aria-hidden="true" />
          <h2>{error ?? '正在加载行程…'}</h2>
          {error ? <button type="button" className="secondary-button" onClick={() => { setError(null); setLifecycleRetry((value) => value + 1) }}>重新加载</button> : null}
        </div>
      </main>
    )
  }

  const sourceMap = new Map<number, TripSource>(trip.sources.map((source) => [source.noteId, source]))
  const dayPlan = trip.plan.dayPlans.find((item) => item.day === day) ?? trip.plan.dayPlans[0]
  const changeLifecycle = async (action: 'start' | 'end') => {
    if (lifecycleBusy || (action === 'end' && !window.confirm('结束这趟旅行？结束后仍可补充账单和随途记。'))) return
    setLifecycleBusy(true)
    setLifecycleError(null)
    try { setLifecycle((await changeTripLifecycle(tripId, token, action)).status) }
    catch { setLifecycleError('操作未完成，请重试') }
    finally { setLifecycleBusy(false) }
  }

  return (
    <main className="app-shell trip-detail-page">
      <header className="detail-topbar">
        <button type="button" className="text-button" onClick={onBack}>← 返回</button>
        <span>行程详情</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>

      <section className="trip-head">
        <p className="eyebrow">ITINERARY</p>
        <h1>{trip.title}</h1>
        {lifecycle ? <p>旅行状态：{lifecycle === 'planned' ? '待出发' : lifecycle === 'active' ? '旅行中' : '已结束'}</p> : null}
        {lifecycle === 'planned' ? <button type="button" className="secondary-button" disabled={lifecycleBusy} onClick={() => void changeLifecycle('start')}>开始旅行</button> : null}
        {lifecycle === 'active' ? <button type="button" className="secondary-button" disabled={lifecycleBusy} onClick={() => void changeLifecycle('end')}>结束旅行</button> : null}
        {lifecycleError ? <p role="alert">{lifecycleError} {!lifecycle ? <button type="button" className="text-button" onClick={() => setLifecycleRetry((value) => value + 1)}>重试</button> : null}</p> : null}
        <div className="trip-meta">
          <span>{trip.destination}</span>
          <span>{trip.days} 天</span>
          <span>{trip.transport}</span>
        </div>
        {onOpenLedger || onOpenChecklist || onOpenJournal || onOpenRetro ? (
          <div className="trip-head-actions">
            {onOpenLedger ? <button type="button" className="secondary-button" onClick={() => onOpenLedger(trip.id)}>去记账</button> : null}
            {onOpenChecklist ? <button type="button" className="secondary-button" onClick={() => onOpenChecklist(trip.id)}>行李清单</button> : null}
            {onOpenJournal ? <button type="button" className="secondary-button" onClick={() => onOpenJournal(trip.id)}>随途记</button> : null}
            {onOpenRetro ? <button type="button" className="secondary-button" onClick={() => onOpenRetro(trip.id)}>行程回顾</button> : null}
          </div>
        ) : null}
      </section>

      <nav className="trip-day-tabs" aria-label="日期">
        {trip.plan.dayPlans.map((item) => (
          <button type="button" key={item.day} aria-pressed={item.day === day}
            className={item.day === day ? 'trip-day-tab trip-day-tab--active' : 'trip-day-tab'}
            onClick={() => setDay(item.day)}>
            第 {item.day} 天
          </button>
        ))}
      </nav>

      <section className="trip-map-card" aria-label="地图与路线">
        <h2>地图与路线</h2>
        <p>当前定位不可用，可先按文字安排浏览目的地；实时坐标与路线待地图服务配置后展示。</p>
        {dayPlan ? (
          <ul className="trip-map-points">
            {dayPlan.items.map((item, index) => <li key={index}><strong>{item.title}</strong></li>)}
          </ul>
        ) : null}
      </section>

      {dayPlan ? (
        <section className="trip-day" aria-label={`第 ${dayPlan.day} 天安排`}>
          <h2>第 {dayPlan.day} 天</h2>
          <ul className="trip-day-items">
            {dayPlan.items.map((item, index) => {
              const source = item.noteId === null ? undefined : sourceMap.get(item.noteId)
              return (
                <li className="trip-day-item" key={index}>
                  <div>
                    <strong>{item.title}</strong>
                    {item.detail ? <p>{item.detail}</p> : null}
                  </div>
                  {item.noteId !== null ? (
                    source && source.available ? (
                      <button type="button" className="planning-cite" onClick={() => onOpenNote(item.noteId!)}>{source.title}</button>
                    ) : <span className="planning-supplement">原文已不可用</span>
                  ) : <span className="planning-supplement">补充建议</span>}
                </li>
              )
            })}
          </ul>
        </section>
      ) : null}

      <section className="trip-weather" aria-label="天气">
        <h2>天气</h2>
        {weather === null ? <p className="load-more-state">正在查询天气…</p> : weather.available && weather.current ? (
          <>
            <p className="trip-weather-now">
              {weather.current.condition} {weather.current.temperature}℃
              {weather.current.windDirection
                ? ` · ${weather.current.windDirection}${weather.current.windDirection.endsWith('风') ? '' : '风'} ${weather.current.windSpeed}km/h`
                : ''}
            </p>
            {weather.forecast.length > 0 ? (
              <ul className="trip-weather-forecast">
                {weather.forecast.map((item) => (
                  <li key={item.date}>{item.date.slice(5)} {item.condition} {item.minTemp}~{item.maxTemp}℃</li>
                ))}
              </ul>
            ) : null}
          </>
        ) : <><p className="interaction-warn">{weather?.notice ?? '实时天气暂不可用'}</p><button type="button" className="text-button" onClick={() => { setWeather(null); setWeatherRetry((value) => value + 1) }}>重新查询天气</button></>}
      </section>

      {trip.plan.tips.length > 0 ? (
        <section className="trip-tips">
          <h2>出行提示</h2>
          <ul>{trip.plan.tips.map((tip, index) => <li key={index}>{tip}</li>)}</ul>
        </section>
      ) : null}
    </main>
  )
}
