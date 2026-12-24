import { useEffect, useState } from 'react'
import { fetchRoute, geocodePlace } from '../../lib/trips'
import type { MapPoint, RouteEstimate, TravelMode, TripItem } from '../../lib/trips'

type Coordinates = { latitude: number; longitude: number }
type Point = { item: TripItem; coordinates: Coordinates | null }
type Segment = { from: number; to: number; result: RouteEstimate | null }
const routeAvailable = (result: RouteEstimate | null) => Boolean(result?.available && Number.isFinite(result.durationMinutes) && result.durationMinutes >= 0)

function coordinates(point: MapPoint): Coordinates | null {
  const { latitude, longitude } = point
  return point.available && typeof latitude === 'number' && Number.isFinite(latitude) && Math.abs(latitude) <= 90 &&
    typeof longitude === 'number' && Number.isFinite(longitude) && Math.abs(longitude) <= 180 ? { latitude, longitude } : null
}

export function TripMap({ items, city, token }: { items: TripItem[]; city: string; token: string }) {
  const [points, setPoints] = useState<Point[] | null>(null)
  const [mode, setMode] = useState<TravelMode>('walking')
  const [selected, setSelected] = useState<number | null>(null)
  const [segments, setSegments] = useState<Segment[] | null>(null)
  const [pointRetry, setPointRetry] = useState(0)
  const [routeRetry, setRouteRetry] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void Promise.all(items.map(async (item) => {
      try { return { item, coordinates: coordinates(await geocodePlace(item.title, city, token, controller.signal)) } }
      catch { return { item, coordinates: null } }
    })).then((result) => { if (!controller.signal.aborted) setPoints(result) })
    return () => controller.abort()
  }, [items, city, token, pointRetry])

  useEffect(() => {
    if (!points) return
    const controller = new AbortController()
    const pairs = points.slice(1).map((point, index) => ({ from: index, to: index + 1, origin: points[index].coordinates, destination: point.coordinates }))
    void Promise.all(pairs.map(async ({ from, to, origin, destination }) => {
      if (!origin || !destination) return { from, to, result: null }
      try { return { from, to, result: await fetchRoute(origin, destination, mode, city, token, controller.signal) } }
      catch { return { from, to, result: null } }
    })).then((result) => { if (!controller.signal.aborted) setSegments(result) })
    return () => controller.abort()
  }, [points, mode, city, token, routeRetry])

  const available = points?.flatMap((point, index) => point.coordinates ? [{ index, ...point.coordinates }] : []) ?? []
  const lats = available.map((p) => p.latitude)
  const lngs = available.map((p) => p.longitude)
  const minLat = Math.min(...lats), maxLat = Math.max(...lats), minLng = Math.min(...lngs), maxLng = Math.max(...lngs)
  const focus = available.find((point) => point.index === selected) ?? available[0]
  const mapUrl = focus ? `https://uri.amap.com/marker?${new URLSearchParams({ position: `${focus.longitude},${focus.latitude}`,
    name: points?.[focus.index].item.title ?? '', coordinate: 'gaode', callnative: '0' })}` : null
  const position = (point: Coordinates) => ({ x: minLng === maxLng ? 150 : 25 + 250 * (point.longitude - minLng) / (maxLng - minLng),
    y: minLat === maxLat ? 75 : 125 - 100 * (point.latitude - minLat) / (maxLat - minLat) })

  return <section className="trip-map-card" aria-label="地图与路线">
    <h2>地图与路线</h2>
    <p>地点位置示意，连线仅表示游览顺序；距离和时间以路线查询结果为准。</p>
    {!points ? <p role="status">正在查找地点…</p> : available.length === 0 ? <p>地点暂时无法定位，请继续查看下方文字行程。</p> : <>
      <svg className="trip-map-diagram" viewBox="0 0 300 150" role="img" aria-label="地点相对位置示意图">
        {points.slice(1).map((point, index) => {
          const from = points[index].coordinates
          if (!from || !point.coordinates) return null
          const a = position(from), b = position(point.coordinates)
          return <line key={index} x1={a.x} y1={a.y} x2={b.x} y2={b.y} />
        })}
        {available.map((point) => { const p = position(point); return <g key={point.index}>
          <circle cx={p.x} cy={p.y} r={focus?.index === point.index ? 12 : 10} className={focus?.index === point.index ? 'is-selected' : ''} />
          <text x={p.x} y={p.y + 4} textAnchor="middle">{point.index + 1}</text>
        </g> })}
      </svg>
      <ul className="trip-map-points">{points.map((point, index) => <li key={index}>
        <button type="button" className="text-button" disabled={!point.coordinates} aria-pressed={focus?.index === index}
          onClick={() => setSelected(index)}>{index + 1}. {point.item.title}</button>{!point.coordinates ? ' · 暂无坐标' : null}
      </li>)}</ul>
      {mapUrl ? <a className="text-button trip-map-link" href={mapUrl} target="_blank" rel="noopener noreferrer">在高德地图查看{points[focus.index].item.title} ↗</a> : null}
    </>}
    {points && available.length < points.length ? <button type="button" className="text-button" onClick={() => { setPoints(null); setSegments(null); setSelected(null); setPointRetry((value) => value + 1) }}>重新查找地点</button> : null}
    {points && points.length > 1 ? <>
      <div className="trip-map-modes" aria-label="交通方式">{([['walking', '步行'], ['transit', '公共交通'], ['driving', '驾车']] as const).map(([value, label]) =>
        <button key={value} type="button" className="secondary-button" aria-pressed={mode === value} onClick={() => { if (mode !== value) { setSegments(null); setMode(value) } }}>{label}</button>)}</div>
      {!segments ? <p role="status">正在查询路线…</p> : <ul className="trip-route-list">{segments.map(({ from, to, result }) => <li key={from}>
        {points[from].item.title} → {points[to].item.title}：{routeAvailable(result) && result
          ? `约 ${result.durationMinutes} 分钟${Number.isFinite(result.distanceMeters) && result.distanceMeters > 0 ? ` · ${(result.distanceMeters / 1000).toFixed(1)} 公里` : ''}` : '路线暂不可用'}
      </li>)}</ul>}
      {segments?.some((segment) => !routeAvailable(segment.result)) ? <button type="button" className="text-button" onClick={() => { setSegments(null); setRouteRetry((value) => value + 1) }}>重新查询路线</button> : null}
    </> : null}
  </section>
}
