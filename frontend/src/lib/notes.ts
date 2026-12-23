import { API_BASE, ApiRequestError, apiFetch } from './api'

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
  liked: boolean
  collected: boolean
  categoryId: number | null
  categoryName: string | null
  createdAt: string
}

export interface LikeState {
  liked: boolean
  likeCount: number
}

export interface FavoriteState {
  collected: boolean
  collectedCount: number
}

export interface NoteComment {
  id: number
  authorNickname: string
  content: string
  createdAt: string
  mine: boolean
}

export interface CommentPage {
  items: NoteComment[]
  page: number
  size: number
  hasMore: boolean
  totalCount: number
}

export async function fetchNoteDetail(id: number, accessToken: string | null, signal?: AbortSignal): Promise<NoteDetail> {
  return apiFetch<NoteDetail>(`/notes/${id}`, accessToken, { signal })
}

export async function setNoteLiked(id: number, liked: boolean, accessToken: string): Promise<LikeState> {
  return apiFetch<LikeState>(`/notes/${id}/like`, accessToken, { method: liked ? 'POST' : 'DELETE' })
}

export async function setNoteCollected(id: number, collected: boolean, accessToken: string): Promise<FavoriteState> {
  return collected
    ? apiFetch<FavoriteState>('/favorites', accessToken, { method: 'POST', body: { noteId: id } })
    : apiFetch<FavoriteState>(`/favorites/${id}`, accessToken, { method: 'DELETE' })
}

export async function fetchComments(id: number, page: number, accessToken: string | null, signal?: AbortSignal): Promise<CommentPage> {
  return apiFetch<CommentPage>(`/notes/${id}/comments?page=${page}&size=20`, accessToken, { signal })
}

export async function addNoteComment(id: number, content: string, accessToken: string): Promise<NoteComment> {
  return apiFetch<NoteComment>(`/notes/${id}/comments`, accessToken, { method: 'POST', body: { content } })
}

export async function deleteNoteComment(id: number, accessToken: string): Promise<void> {
  return apiFetch<void>(`/comments/${id}`, accessToken, { method: 'DELETE' })
}

export async function fetchLocations(): Promise<NoteLocation[]> {
  return apiFetch<NoteLocation[]>('/notes/locations', null)
}

export interface PublishNoteInput {
  city: string
  title: string
  content: string
  tags: string[]
  images: string[]
}

export interface MyNote {
  id: number
  title: string
  city: string | null
  createdAt: string
  coverImageUrl: string | null
}

export function uploadImage(
  file: File,
  token: string,
  onProgress?: (percent: number) => void,
  privateJournal = false,
): Promise<string> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('POST', `${API_BASE}${privateJournal ? '/journal/images' : '/uploads/images'}`)
    xhr.setRequestHeader('Authorization', `Bearer ${token}`)
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) {
        onProgress?.(Math.round((event.loaded / event.total) * 100))
      }
    }
    xhr.onerror = () => reject(new Error('图片上传失败，请重试'))
    xhr.onload = () => {
      let data: { url?: string; code?: string; message?: string } = {}
      try {
        data = JSON.parse(xhr.responseText) as typeof data
      } catch {
        // 使用默认错误提示。
      }
      if (xhr.status >= 200 && xhr.status < 300 && data.url) {
        resolve(data.url)
      } else {
        reject(new ApiRequestError(xhr.status, data.code ?? 'UPLOAD_FAILED', data.message ?? '图片上传失败，请重试'))
      }
    }
    const form = new FormData()
    form.append('file', file)
    xhr.send(form)
  })
}

export function publishNote(token: string, input: PublishNoteInput): Promise<NoteDetail> {
  return apiFetch<NoteDetail>('/my/notes', token, { method: 'POST', body: input })
}

export function fetchMyNotes(token: string): Promise<MyNote[]> {
  return apiFetch<MyNote[]>('/my/notes', token)
}

export function withdrawNote(token: string, id: number): Promise<void> {
  return apiFetch<void>(`/my/notes/${id}/withdraw`, token, { method: 'POST' })
}
