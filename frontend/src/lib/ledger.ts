import { apiFetch } from './api'

export interface LedgerEntry {
  id: number
  tripId: number | null
  amount: number
  category: string
  note: string
  occurredOn: string
  confirmed: boolean
  createdAt: string
}

export interface LedgerView {
  tripId: number
  entries: LedgerEntry[]
  total: number
  budget: number
  warning: '80' | '100' | null
  remaining: number
  byCategory: Array<{ category: string; total: number; count: number }>
  byDay: Array<{ date: string; total: number }>
}

export function fetchLedger(tripId: number, token: string): Promise<LedgerView> {
  return apiFetch<LedgerView>(`/trips/${tripId}/ledger`, token)
}

export function parseLedger(tripId: number, token: string, text: string): Promise<LedgerView> {
  return apiFetch<LedgerView>(`/trips/${tripId}/ledger/parse`, token, { method: 'POST', body: { text } })
}

export function addLedgerEntry(tripId: number, token: string, input: {
  amount: number; category: string; note: string; occurredOn?: string
}): Promise<LedgerView> {
  return apiFetch<LedgerView>(`/trips/${tripId}/ledger`, token, { method: 'POST', body: input })
}

export function setLedgerBudget(tripId: number, token: string, amount: number): Promise<LedgerView> {
  return apiFetch<LedgerView>(`/trips/${tripId}/ledger/budget`, token, { method: 'PUT', body: { amount } })
}

export function confirmLedgerEntry(entryId: number, token: string, amount: number): Promise<LedgerEntry> {
  return apiFetch<LedgerEntry>(`/ledger/${entryId}/confirm`, token, { method: 'PATCH', body: { amount } })
}

export function deleteLedgerEntry(entryId: number, token: string): Promise<void> {
  return apiFetch<void>(`/ledger/${entryId}`, token, { method: 'DELETE' })
}

export const LEDGER_CATEGORIES = ['餐饮', '交通', '住宿', '门票', '购物', '其他']
