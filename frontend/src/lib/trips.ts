import { API_BASE, apiFetch } from './api'

export interface TripItem {
  title: string
  detail: string
  noteId: number | null
}

export interface TripDay {
  day: number
  items: TripItem[]
}

export interface TripPlan {
  destination: string
  days: number
  transport: string
  tips: string[]
  dayPlans: TripDay[]
}

export interface TripSource {
  noteId: number
  title: string
  city: string | null
  available: boolean
}

export interface TripDetail {
  id: number
  title: string
  destination: string
  days: number
  transport: string
  plan: TripPlan
  sources: TripSource[]
  createdAt: string
  updatedAt: string
}

export interface TripSummary {
  id: number
  title: string
  destination: string
  days: number
  transport: string
  updatedAt: string
  sourceCount: number
}

export interface WeatherCurrent {
  condition: string | null
  temperature: number | null
  humidity: number | null
  windSpeed: number | null
  windDirection: string | null
  updateTime: string | null
}

export interface WeatherDaily {
  date: string
  maxTemp: number | null
  minTemp: number | null
  condition: string | null
}

export interface WeatherResponse {
  city: string
  available: boolean
  current: WeatherCurrent | null
  forecast: WeatherDaily[]
  notice: string | null
}

export interface SaveTripInput {
  destination: string
  days: number
  transport: string
  tips: string[]
  dayPlans: TripDay[]
  sources: Array<{ noteId: number; title: string; city: string | null }>
}

export function fetchTrips(token: string): Promise<TripSummary[]> {
  return apiFetch<TripSummary[]>('/trips', token)
}

export function fetchTrip(id: number, token: string): Promise<TripDetail> {
  return apiFetch<TripDetail>(`/trips/${id}`, token)
}

export type TripLifecycle = 'planned' | 'active' | 'ended'

export function fetchTripLifecycle(id: number, token: string): Promise<{ status: TripLifecycle }> {
  return apiFetch(`/trips/${id}/lifecycle`, token)
}

export function changeTripLifecycle(id: number, token: string, action: 'start' | 'end'): Promise<{ status: TripLifecycle }> {
  return apiFetch(`/trips/${id}/lifecycle/${action}`, token, { method: 'POST' })
}

export function saveTrip(token: string, input: SaveTripInput): Promise<TripDetail> {
  return apiFetch<TripDetail>('/trips', token, { method: 'POST', body: input })
}

export function deleteTrip(token: string, id: number): Promise<void> {
  return apiFetch<void>(`/trips/${id}`, token, { method: 'DELETE' })
}

export function fetchWeather(city: string, days: number, token: string): Promise<WeatherResponse> {
  return apiFetch<WeatherResponse>(`/weather?city=${encodeURIComponent(city)}&days=${days}`, token)
}

export type TravelMode = 'walking' | 'transit' | 'driving'
export interface MapPoint { available: boolean; latitude: number | null; longitude: number | null; notice: string | null }
export interface GeoCoordinate { latitude: number; longitude: number }
export interface RouteEstimate { available: boolean; distanceMeters: number; durationMinutes: number; notice: string | null; geometry?: GeoCoordinate[][] }

export async function fetchStaticMap(markers: GeoCoordinate[], geometry: GeoCoordinate[][], selected: number,
  token: string, signal?: AbortSignal): Promise<Blob> {
  const response = await fetch(`${API_BASE}/travel/map`, { method: 'POST', signal,
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ markers, geometry, selected }) })
  if (!response.ok || !response.headers.get('content-type')?.startsWith('image/png')) throw new Error('地图暂不可用')
  return response.blob()
}

export function geocodePlace(address: string, city: string, token: string, signal?: AbortSignal): Promise<MapPoint> {
  const query = new URLSearchParams({ address, city })
  return apiFetch(`/travel/geocode?${query}`, token, { signal })
}

export function fetchRoute(origin: { latitude: number; longitude: number }, destination: { latitude: number; longitude: number },
  mode: TravelMode, city: string, token: string, signal?: AbortSignal): Promise<RouteEstimate> {
  const query = new URLSearchParams({ originLat: String(origin.latitude), originLng: String(origin.longitude),
    destLat: String(destination.latitude), destLng: String(destination.longitude), mode, city })
  return apiFetch(`/travel/route?${query}`, token, { signal })
}
