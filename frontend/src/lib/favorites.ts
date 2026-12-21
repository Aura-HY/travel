import { apiFetch } from './api'
import type { NoteSummary } from './notes'

export type FavoriteFilter = 'all' | 'uncategorized' | number

export interface FavoriteCategory {
  id: number
  name: string
  noteCount: number
}

export interface FavoriteCategories {
  allCount: number
  uncategorizedCount: number
  categories: FavoriteCategory[]
}

export interface FavoriteItem {
  note: NoteSummary
  categoryId: number | null
  collectedAt: string
}

export interface FavoritePage {
  items: FavoriteItem[]
  page: number
  size: number
  hasMore: boolean
}

export const CATEGORY_LIMIT = 20

export function fetchFavoriteCategories(token: string, signal?: AbortSignal) {
  return apiFetch<FavoriteCategories>('/favorite-categories', token, { signal })
}

export function fetchFavorites(token: string, filter: FavoriteFilter, page = 1, signal?: AbortSignal) {
  return apiFetch<FavoritePage>(`/favorites?category=${encodeURIComponent(filter)}&page=${page}&size=12`, token, { signal })
}

export function createFavoriteCategory(token: string, name: string) {
  return apiFetch<FavoriteCategory>('/favorite-categories', token, { method: 'POST', body: { name } })
}

export function renameFavoriteCategory(token: string, id: number, name: string) {
  return apiFetch<FavoriteCategory>(`/favorite-categories/${id}`, token, { method: 'PATCH', body: { name } })
}

export function deleteFavoriteCategory(token: string, id: number) {
  return apiFetch<void>(`/favorite-categories/${id}`, token, { method: 'DELETE' })
}

export function moveFavorite(token: string, noteId: number, categoryId: number | null) {
  return apiFetch<void>(`/favorites/${noteId}`, token, { method: 'PATCH', body: { categoryId } })
}

export function categoryNameError(value: string, categories: FavoriteCategory[], excludingId?: number) {
  const name = value.trim()
  const normalized = name.toLowerCase()
  if (Array.from(name).length < 1 || Array.from(name).length > 20) return '分类名称须为 1–20 字'
  if (name === '全部收藏' || name === '未分类') return '该分类名称为保留名称'
  if (categories.some((category) => category.id !== excludingId && category.name.toLowerCase() === normalized)) return '分类名称已存在'
  return null
}
