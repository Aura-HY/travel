import { forwardRef, useEffect, useImperativeHandle, useState } from 'react'
import { FavoriteDialog } from '../favorites/CategoryPicker'
import { fetchFavoriteCategories, fetchFavorites } from '../../lib/favorites'
import type { FavoriteCategories, FavoriteItem } from '../../lib/favorites'

export interface PlanningScopeHandle {
  openSelector: () => void
}

export type PlanningScope =
  | { mode: 'normal' }
  | { mode: 'category'; id: number | null; name: string }
  | { mode: 'selected'; ids: number[] }

const normalScope: PlanningScope = { mode: 'normal' }

export const PlanningScopePanel = forwardRef<PlanningScopeHandle, {
  token: string
  scope: PlanningScope
  onApply: (scope: PlanningScope) => void
  refreshVersion?: number
}>(function PlanningScopePanel({ token, scope, onApply, refreshVersion = 0 }, ref) {
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState<PlanningScope>(scope)
  const [catalog, setCatalog] = useState<FavoriteCategories | null>(null)
  const [notes, setNotes] = useState<FavoriteItem[]>([])
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [reload, setReload] = useState(0)
  const [limitNotice, setLimitNotice] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      const categories = await fetchFavoriteCategories(token, controller.signal)
      const all: FavoriteItem[] = []
      let page = 1
      let hasMore = true
      while (hasMore) {
        const result = await fetchFavorites(token, 'all', page, controller.signal)
        all.push(...result.items)
        hasMore = result.hasMore
        page += 1
      }
      if (!controller.signal.aborted) {
        setCatalog(categories)
        setNotes(all)
        setError(null)
        setLoading(false)
      }
    }
    void load().catch(() => {
      if (!controller.signal.aborted) {
        setError('资料加载失败，请重试')
        setLoading(false)
      }
    })
    return () => controller.abort()
  }, [token, reload, refreshVersion])

  const category = scope.mode === 'category' && scope.id !== null
    ? catalog?.categories.find((item) => item.id === scope.id) : null
  const count = scope.mode === 'category'
    ? scope.id === null ? catalog?.uncategorizedCount : category?.noteCount
    : undefined
  const availableIds = new Set(notes.map((item) => item.note.id))
  const missing = scope.mode === 'selected' ? scope.ids.filter((id) => !availableIds.has(id)).length : 0
  const invalidCategory = scope.mode === 'category' && !loading && !error && (count === undefined || count === 0)
  const label = scope.mode === 'normal' ? '普通规划' : scope.mode === 'category'
    ? category?.name ?? scope.name : `手选 ${scope.ids.length} 篇`

  const draftCount = draft.mode === 'category'
    ? draft.id === null ? catalog?.uncategorizedCount : catalog?.categories.find((item) => item.id === draft.id)?.noteCount
    : undefined
  const canApply = draft.mode === 'normal' || (draft.mode === 'category' && (draftCount ?? 0) > 0)
    || (draft.mode === 'selected' && draft.ids.length > 0 && draft.ids.every((id) => availableIds.has(id)))

  const toggleNote = (id: number) => {
    if (draft.mode !== 'selected') return
    if (draft.ids.includes(id)) {
      setDraft({ mode: 'selected', ids: draft.ids.filter((item) => item !== id) })
      setLimitNotice(false)
    } else if (draft.ids.length >= 10) {
      setLimitNotice(true)
    } else {
      setDraft({ mode: 'selected', ids: [...draft.ids, id] })
      setLimitNotice(false)
    }
  }

  const openSelector = () => {
    setDraft(scope)
    setLimitNotice(false)
    setOpen(true)
  }
  useImperativeHandle(ref, () => ({ openSelector }))

  return (
    <div className="planning-scope">
      <button type="button" className="planning-scope-trigger" onClick={openSelector}>
        <span>资料范围：{label}</span><span aria-hidden="true">⌄</span>
      </button>
      {loading ? <p role="status">正在检查资料范围…</p> : null}
      {error ? <p role="alert">{error} <button type="button" className="text-button" onClick={() => { setLoading(true); setReload((value) => value + 1) }}>重试</button></p> : null}
      {invalidCategory ? <p role="alert">该资料范围已不可用，请重新选择。</p> : null}
      {!loading && !error && scope.mode === 'selected' && missing > 0 ? <p role="alert">{missing} 篇笔记已不可用{missing === scope.ids.length ? '，请重新选择。' : '，其余笔记仍可使用。'}</p> : null}
      {open ? <FavoriteDialog title="选择资料范围" onClose={() => setOpen(false)}>
        <div className="scope-modes" role="group" aria-label="资料范围模式">
          <button type="button" aria-pressed={draft.mode === 'normal'} onClick={() => setDraft(normalScope)}>普通规划</button>
          <button type="button" aria-pressed={draft.mode === 'category'} onClick={() => setDraft({ mode: 'category', id: null, name: '未分类' })}>收藏分类</button>
          <button type="button" aria-pressed={draft.mode === 'selected'} onClick={() => setDraft({ mode: 'selected', ids: [] })}>手选笔记</button>
        </div>
        {loading ? <p role="status">正在加载资料…</p> : null}
        {error ? <p role="alert">{error}</p> : null}
        {draft.mode === 'category' && catalog ? <fieldset className="scope-options"><legend>选择一个分类</legend>
          {[{ id: null, name: '未分类', noteCount: catalog.uncategorizedCount }, ...catalog.categories].map((item) => (
            <label key={item.id ?? 'uncategorized'}><input type="radio" name="scope-category" checked={draft.id === item.id} onChange={() => setDraft({ mode: 'category', id: item.id, name: item.name })} />
              <span>{item.name} · {item.noteCount} 篇</span></label>
          ))}
          {draftCount === 0 ? <p>当前分类没有可用笔记，请重新选择。</p> : null}
        </fieldset> : null}
        {draft.mode === 'selected' ? <fieldset className="scope-options"><legend>选择 1–10 篇笔记（已选 {draft.ids.length}）</legend>
          {notes.length === 0 && !loading ? <p>还没有可用的收藏笔记，请先去发现。</p> : null}
          {notes.map((item) => <label key={item.note.id}>
            <input type="checkbox" checked={draft.ids.includes(item.note.id)} onChange={() => toggleNote(item.note.id)} />
            <span>{item.note.title}<small>{item.note.city}</small></span>
          </label>)}
          {limitNotice ? <p role="alert">最多选择 10 篇笔记</p> : null}
          {draft.ids.some((id) => !availableIds.has(id)) && !loading ? <button type="button" className="text-button" onClick={() => setDraft({ mode: 'selected', ids: draft.ids.filter((id) => availableIds.has(id)) })}>移除不可用笔记</button> : null}
        </fieldset> : null}
        <div className="favorite-dialog-actions">
          <button type="button" className="secondary-button" onClick={() => setOpen(false)}>取消</button>
          <button type="button" className="primary-button" disabled={!canApply || (draft.mode !== 'normal' && (loading || Boolean(error)))} onClick={() => { onApply(draft); setOpen(false) }}>应用范围</button>
        </div>
      </FavoriteDialog> : null}
    </div>
  )
})
