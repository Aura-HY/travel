import { apiFetch } from './api'

export interface RetroCategoryStat {
  category: string
  total: number
}

export interface RetroStats {
  ledgerTotal: number
  ledgerCount: number
  byCategory: RetroCategoryStat[]
  checklistTotal: number
  checklistChecked: number
  journalCount: number
  journalImages: number
}

export interface RetroSelectedEntry {
  entryId: number
  contentSnippet: string
  imageUrls: string[]
  deleted: boolean
}

export interface RetroView {
  exists: boolean
  content: string | null
  stats: RetroStats
  selectedEntries: RetroSelectedEntry[]
  generatedAt: string | null
  outdated: boolean
}

export function fetchRetro(tripId: number, token: string): Promise<RetroView> {
  return apiFetch<RetroView>(`/trips/${tripId}/retro`, token)
}

export function generateRetro(tripId: number, token: string): Promise<RetroView> {
  return apiFetch<RetroView>(`/trips/${tripId}/retro/generate`, token, { method: 'POST' })
}
