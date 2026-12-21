import { apiFetch } from './api'

export interface JournalEntry {
  id: number
  tripId: number | null
  content: string
  occurredAt: string
  location: string | null
  type: string
  elements: Record<string, unknown>
  images: string[]
  createdAt: string
}

export interface JournalPageData {
  items: JournalEntry[]
  page: number
  size: number
  hasMore: boolean
}

export interface CreateJournalInput {
  content: string
  images: string[]
  occurredAt?: string
  location?: string
  type?: string
}

export const JOURNAL_TYPES = ['美食', '景点', '交通', '住宿', '购物', '其他']

export function fetchJournal(tripId: number, token: string, params: {
  location?: string; type?: string; page?: number; size?: number
} = {}): Promise<JournalPageData> {
  const search = new URLSearchParams()
  if (params.location) search.set('location', params.location)
  if (params.type) search.set('type', params.type)
  search.set('page', String(params.page ?? 1))
  search.set('size', String(params.size ?? 20))
  return apiFetch<JournalPageData>(`/trips/${tripId}/journal?${search.toString()}`, token)
}

export function createJournalEntry(tripId: number, token: string, input: CreateJournalInput): Promise<JournalEntry> {
  return apiFetch<JournalEntry>(`/trips/${tripId}/journal`, token, { method: 'POST', body: input })
}

export function updateJournalEntry(entryId: number, token: string, input: {
  content?: string; occurredAt?: string; location?: string; type?: string
}): Promise<JournalEntry> {
  return apiFetch<JournalEntry>(`/journal/${entryId}`, token, { method: 'PATCH', body: input })
}

export function deleteJournalEntry(entryId: number, token: string): Promise<void> {
  return apiFetch<void>(`/journal/${entryId}`, token, { method: 'DELETE' })
}
