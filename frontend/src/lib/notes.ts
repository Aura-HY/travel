import { apiFetch } from './api'

export interface NoteSummary {
  id: number
  authorNickname: string
  city: string
  title: string
  coverImageUrl: string | null
  tags: string[]
  likeCount: number
  createdAt: string
}

export interface NotePage {
  items: NoteSummary[]
  page: number
  size: number
  hasMore: boolean
}

export interface NoteQuery {
  city?: string
  keyword?: string
  page?: number
  size?: number
}

export async function fetchNotes(query: NoteQuery = {}): Promise<NotePage> {
  const params = new URLSearchParams()
  if (query.city && query.city !== '全部城市') params.set('city', query.city)
  if (query.keyword) params.set('keyword', query.keyword)
  params.set('page', String(query.page ?? 1))
  params.set('size', String(query.size ?? 12))
  return apiFetch<NotePage>(`/notes?${params.toString()}`, null)
}

export interface NoteLocation {
  location: string
  count: number
}

export interface NoteDetail {
  id: number
  authorNickname: string
  authorAvatarUrl: string | null
  city: string
  title: string
  body: string
  images: string[]
  tags: string[]
  likeCount: number
  commentCount: number
  collectedCount: number
  createdAt: string
}

export async function fetchNoteDetail(id: number): Promise<NoteDetail> {
  return apiFetch<NoteDetail>(`/notes/${id}`, null)
}

export async function fetchLocations(): Promise<NoteLocation[]> {
  return apiFetch<NoteLocation[]>('/notes/locations', null)
}
