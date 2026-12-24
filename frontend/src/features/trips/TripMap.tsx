import { useEffect, useState } from 'react'
import { fetchRoute, fetchStaticMap, geocodePlace } from '../../lib/trips'
import type { MapPoint, RouteEstimate, TravelMode, TripItem } from '../../lib/trips'
import { Capacitor } from '@capacitor/core'

type Coordinates = { latitude: number; longitude: number }
type Point = { item: TripItem; coordinates: Coordinates | null }
type Segment = { from: number; to: number; result: RouteEstimate | null }
const routeAvailable = (result: RouteEstimate | null) => Boolean(result?.available && Number.isFinite(result.durationMinutes) && result.durationMinutes >= 0)

function compactGeometry(paths: Coordinates[][]): Coordinates[][] | null {
  const joined: Coordinates[][] = []
  for (const path of paths) {
    if (!Array.isArray(path) || path.length < 2 || path.some((p) => !p || !Number.isFinite(p.latitude) || !Number.isFinite(p.longitude) || Math.abs(p.latitude) > 90 || Math.abs(p.longitude) > 180)) return null
    const previous = joined[joined.length - 1]
    const last = previous?.[previous.length - 1]
    if (last && last.latitude === path[0].latitude && last.longitude === path[0].longitude) previous.push(...path.slice(1))
    else joined.push([...path])
  }
  if (joined.length > 4) return null
  const simplified = joined.map((path) => {
    if (path.length <= 2) return path
    const cos = Math.cos(path[0].latitude * Math.PI / 180)
    const xy = (p: Coordinates) => ({ x: p.longitude * 111_320 * cos, y: p.latitude * 110_574 })
    const keep = new Set([0, path.length - 1])
    const pending: Array<[number, number]> = [[0, path.length - 1]]
    while (pending.length) {
      const [start, end] = pending.pop()!
      const a = xy(path[start]), b = xy(path[end]), dx = b.x - a.x, dy = b.y - a.y
      const lengthSquared = dx * dx + dy * dy
      let farthest = -1, maxDistance = 5
      for (let i = start + 1; i < end; i++) {
        const p = xy(path[i]), t = lengthSquared ? Math.max(0, Math.min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared)) : 0
        const distance = Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy))
        if (distance > maxDistance) { maxDistance = distance; farthest = i }
      }
      if (farthest >= 0) { keep.add(farthest); pending.push([start, farthest], [farthest, end]) }
    }
    return [...keep].sort((a, b) => a - b).map((index) => path[index])
  })
  return simplified.some((path) => path.length > 50) ? null : simplified
}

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
  const [mapRetry, setMapRetry] = useState(0)
  const [mapImage, setMapImage] = useState<{ request: string; url: string | null } | null>(null)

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
  const focusSegment = focus && segments ? segments[focus.index] ?? segments[focus.index - 1] : undefined
  const paths = focusSegment?.result?.geometry ?? []
  const mapGeometry = compactGeometry(paths)
  const mapRequest = focus && points && (points.length === 1 || segments) ? JSON.stringify({
    markers: available.map(({ latitude, longitude }) => ({ latitude, longitude })),
    geometry: mapGeometry ?? [], selected: available.findIndex((point) => point.index === focus.index),
  }) : null
  useEffect(() => {
    if (!mapRequest) return
    const controller = new AbortController()
    let objectUrl: string | null = null
    const input = JSON.parse(mapRequest) as { markers: Coordinates[]; geometry: Coordinates[][]; selected: number }
    void fetchStaticMap(input.markers, input.geometry, input.selected, token, controller.signal)
      .then((blob) => {
        if (controller.signal.aborted) return
        objectUrl = URL.createObjectURL(blob)
        setMapImage({ request: mapRequest, url: objectUrl })
      }).catch(() => { if (!controller.signal.aborted) setMapImage({ request: mapRequest, url: null }) })
    return () => { controller.abort(); if (objectUrl) URL.revokeObjectURL(objectUrl) }
  }, [mapRequest, token, mapRetry])
  const position = (point: Coordinates) => ({ x: minLng === maxLng ? 150 : 25 + 250 * (point.longitude - minLng) / (maxLng - minLng),
    y: minLat === maxLat ? 75 : 125 - 100 * (point.latitude - minLat) / (maxLat - minLat) })

  return <section className="trip-map-card" aria-label="地图与路线">
    <h2>地图与路线</h2>
    <p>显示所选地点附近路线；道路轨迹按约 5 米精度简化，距离和时间以路线查询结果为准。</p>
    {!points ? <p role="status">正在查找地点…</p> : available.length === 0 ? <p>地点暂时无法定位，请继续查看下方文字行程。</p> : <>
      {mapRequest && mapImage?.request === mapRequest && mapImage.url ? <img className="trip-real-map" src={mapImage.url} alt="高德地图与所选路段" /> : null}
      {mapRequest && mapImage?.request === mapRequest && !mapImage.url ? <><p>地图底图暂不可用，以下为地点位置示意。</p><button type="button" className="text-button" onClick={() => setMapRetry((value) => value + 1)}>重新加载地图</button></> : null}
      {(!mapRequest || mapImage?.request !== mapRequest) ? <p role="status">正在加载地图…</p> : null}
      {(!mapRequest || mapImage?.request !== mapRequest || !mapImage.url) ? <svg className="trip-map-diagram" viewBox="0 0 300 150" role="img" aria-label="地点相对位置示意图">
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
      </svg> : null}
      {focusSegment && routeAvailable(focusSegment.result) && (!paths.length || !mapGeometry) ? <p>该路段暂无法展示完整道路轨迹，请参考路线估算。</p> : null}
      <ul className="trip-map-points">{points.map((point, index) => <li key={index}>
        <button type="button" className="text-button" disabled={!point.coordinates} aria-pressed={focus?.index === index}
          onClick={() => setSelected(index)}>{point.coordinates ? `${available.findIndex((p) => p.index === index) + 1}. ` : ''}{point.item.title}</button>{!point.coordinates ? ' · 暂无坐标' : null}
      </li>)}</ul>
      {mapUrl ? <a className="text-button trip-map-link" href={mapUrl} target={Capacitor.isNativePlatform() ? undefined : '_blank'} rel="noopener noreferrer">在高德地图查看{points[focus.index].item.title} ↗</a> : null}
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
