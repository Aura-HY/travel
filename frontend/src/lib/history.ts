import { apiFetch } from './api'

export interface HistorySessionSummary {
  id: number
  title: string
  destination: string | null
  updatedAt: string
  messageCount: number
}

export interface HistoryMessage {
  id: number
  role: 'user' | 'assistant'
  content: string
  kind: string | null
  payload: Record<string, unknown> | null
  createdAt: string
}

export interface HistorySession {
  id: number
  title: string
  destination: string | null
  conditions: Record<string, unknown>
  createdAt: string
  updatedAt: string
  messages: HistoryMessage[]
}

export interface TravelPreference {
  content: string
  enabled: boolean
  updatedAt: string | null
}

export function fetchHistorySessions(token: string): Promise<HistorySessionSummary[]> {
  return apiFetch<HistorySessionSummary[]>('/history/sessions', token)
}

export function fetchHistorySession(id: number, token: string): Promise<HistorySession> {
  return apiFetch<HistorySession>(`/history/sessions/${id}`, token)
}

export function deleteHistorySession(token: string, id: number): Promise<void> {
  return apiFetch<void>(`/history/sessions/${id}`, token, { method: 'DELETE' })
}

export function fetchPreference(token: string): Promise<TravelPreference> {
  return apiFetch<TravelPreference>('/history/preferences', token)
}

export function savePreference(token: string, content: string, enabled: boolean): Promise<TravelPreference> {
  return apiFetch<TravelPreference>('/history/preferences', token, {
    method: 'PUT', body: { content, enabled },
  })
}
