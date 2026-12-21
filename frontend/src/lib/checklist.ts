import { apiFetch } from './api'

export interface ChecklistItem {
  id: number
  category: string
  name: string
  quantity: number
  checked: boolean
}

export interface ChecklistGroup {
  category: string
  items: ChecklistItem[]
}

export interface ChecklistView {
  tripId: number
  groups: ChecklistGroup[]
  total: number
  checked: number
  progress: number
}

export const CHECKLIST_CATEGORIES = ['证件', '衣物', '洗护', '电子', '药品', '其他']

export function fetchChecklist(tripId: number, token: string): Promise<ChecklistView> {
  return apiFetch<ChecklistView>(`/trips/${tripId}/checklist`, token)
}

export function generateChecklist(tripId: number, token: string, input: {
  season: string; scenes: string[]; keepChecked: boolean
}): Promise<ChecklistView> {
  return apiFetch<ChecklistView>(`/trips/${tripId}/checklist/generate`, token, { method: 'POST', body: input })
}

export function addChecklistItem(tripId: number, token: string, input: {
  category: string; name: string; quantity: number
}): Promise<ChecklistView> {
  return apiFetch<ChecklistView>(`/trips/${tripId}/checklist`, token, { method: 'POST', body: input })
}

export function updateChecklistItem(itemId: number, token: string, input: {
  checked?: boolean; name?: string; quantity?: number
}): Promise<ChecklistView> {
  return apiFetch<ChecklistView>(`/checklist/${itemId}`, token, { method: 'PATCH', body: input })
}

export function setAllChecklist(tripId: number, token: string, checked: boolean): Promise<ChecklistView> {
  return apiFetch<ChecklistView>(`/trips/${tripId}/checklist/check-all`, token, { method: 'PATCH', body: { checked } })
}

export function deleteChecklistItem(itemId: number, token: string): Promise<void> {
  return apiFetch<void>(`/checklist/${itemId}`, token, { method: 'DELETE' })
}
