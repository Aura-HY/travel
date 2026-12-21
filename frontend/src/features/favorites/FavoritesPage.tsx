import { useEffect, useEffectEvent, useRef, useState } from 'react'
import {
  CATEGORY_LIMIT, createFavoriteCategory, deleteFavoriteCategory, fetchFavoriteCategories, fetchFavorites, renameFavoriteCategory,
} from '../../lib/favorites'
import type { FavoriteCategories, FavoriteCategory, FavoriteFilter, FavoriteItem } from '../../lib/favorites'
import { setNoteCollected } from '../../lib/notes'
import { NoteCard } from '../discover/NoteCard'
import { CategoryNameFields, CategoryPicker, FavoriteDialog } from './CategoryPicker'

export interface PlanningCategory {
  id: number | null
  name: string
}

export function FavoritesPage({ token, refreshVersion, onBack, onOpenNote, onDiscover, onUseCategory, onCategories }: {
  token: string
  refreshVersion: number
  onBack: () => void
  onOpenNote: (id: number) => void
  onDiscover: () => void
  onUseCategory: (category: PlanningCategory) => void
  onCategories: (summary: FavoriteCategories) => void
}) {
  const [filter, setFilter] = useState<FavoriteFilter>('all')
  const [summary, setSummary] = useState<FavoriteCategories | null>(null)
  const [items, setItems] = useState<FavoriteItem[]>([])
  const [loadedPage, setLoadedPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [reloadVersion, setReloadVersion] = useState(0)
  const [loadingMore, setLoadingMore] = useState(false)
  const [loadMoreError, setLoadMoreError] = useState<string | null>(null)
  const [editor, setEditor] = useState<'create' | FavoriteCategory | null>(null)
  const [picker, setPicker] = useState<FavoriteItem | null>(null)
  const [busy, setBusy] = useState(false)
  const [mutationError, setMutationError] = useState<string | null>(null)
  const active = useRef(false)
  const generation = useRef(0)
  const pendingMore = useRef(false)
  const mutationPending = useRef(false)

  const reload = () => setReloadVersion((version) => version + 1)
  const currentCategory = summary?.categories.find((item) => item.id === filter)
  const categoryTitle = filter === 'all' ? '全部收藏' : filter === 'uncategorized' ? '未分类' : currentCategory?.name ?? '收藏分类'
  const categoryCount = filter === 'all' ? summary?.allCount : filter === 'uncategorized' ? summary?.uncategorizedCount : currentCategory?.noteCount

  const readList = useEffectEvent(async (signal: AbortSignal) => {
    const expectedPages = Math.max(loadedPage, 1)
    const result = await fetchFavoriteCategories(token, signal)
    if (typeof filter === 'number' && !result.categories.some((category) => category.id === filter)) {
      return { summary: result, page: null, items: [] }
    }
    let response = await fetchFavorites(token, filter, 1, signal)
    const collected = [...response.items]
    while (response.hasMore && response.page < expectedPages) {
      response = await fetchFavorites(token, filter, response.page + 1, signal)
      collected.push(...response.items)
    }
    return { summary: result, page: response, items: collected }
  })
  const notifyCategories = useEffectEvent((summary: FavoriteCategories) => onCategories(summary))

  useEffect(() => {
    active.current = true
    const controller = new AbortController()
    const request = ++generation.current
    void readList(controller.signal).then((result) => {
      if (controller.signal.aborted || request !== generation.current) return
      setSummary(result.summary)
      notifyCategories(result.summary)
      if (!result.page) {
        setFilter('all')
        setLoadedPage(0)
        return
      }
      setItems(result.items)
      setLoadedPage(result.page.page)
      setHasMore(result.page.hasMore)
      setLoading(false)
      setError(null)
      setLoadingMore(false)
      setLoadMoreError(null)
    }).catch((reason: unknown) => {
      if (controller.signal.aborted) return
      setError(reason instanceof Error ? reason.message : '收藏加载失败，请重试')
      setLoading(false)
      setLoadingMore(false)
    })
    return () => {
      active.current = false
      controller.abort()
      generation.current += 1
      pendingMore.current = false
    }
  }, [filter, reloadVersion, refreshVersion])

  const selectFilter = (next: FavoriteFilter) => {
    if (next === filter) return
    setFilter(next)
    setItems([])
    setLoadedPage(0)
    setHasMore(false)
    setLoading(true)
    setError(null)
    setLoadingMore(false)
    setLoadMoreError(null)
    setMutationError(null)
    window.scrollTo(0, 0)
  }

  const loadMore = async () => {
    if (pendingMore.current || !hasMore || loading || error) return
    pendingMore.current = true
    const request = generation.current
    setLoadingMore(true)
    setLoadMoreError(null)
    try {
      const response = await fetchFavorites(token, filter, loadedPage + 1)
      if (!active.current || request !== generation.current) return
      setItems((current) => {
        const existing = new Set(current.map((item) => item.note.id))
        return [...current, ...response.items.filter((item) => !existing.has(item.note.id))]
      })
      setLoadedPage(response.page)
      setHasMore(response.hasMore)
    } catch (reason) {
      if (active.current && request === generation.current) setLoadMoreError(reason instanceof Error ? reason.message : '加载更多失败，请重试')
    } finally {
      if (active.current && request === generation.current) {
        pendingMore.current = false
        setLoadingMore(false)
      }
    }
  }

  const saveCategory = async (name: string) => {
    if (editor === null) return
    const category = editor === 'create' ? await createFavoriteCategory(token, name) : await renameFavoriteCategory(token, editor.id, name)
    if (!active.current) return
    setSummary((current) => current && ({ ...current, categories: editor === 'create'
      ? [...current.categories, category] : current.categories.map((item) => item.id === category.id ? category : item) }))
    setEditor(null)
    if (editor === 'create') selectFilter(category.id)
    reload()
  }

  const mutate = async (operation: () => Promise<void>, onSuccess: () => void) => {
    if (mutationPending.current) return
    mutationPending.current = true
    setBusy(true)
    setMutationError(null)
    try {
      await operation()
      if (!active.current) return
      onSuccess()
      reload()
    } catch (reason) {
      if (active.current) setMutationError(reason instanceof Error ? reason.message : '操作未完成，请重试')
    } finally {
      mutationPending.current = false
      if (active.current) setBusy(false)
    }
  }

  const removeCategory = (category: FavoriteCategory) => {
    if (!window.confirm('此分类中的笔记会移到未分类，确认删除分类？')) return
    void mutate(() => deleteFavoriteCategory(token, category.id), () => {
      setSummary((current) => current && ({ ...current,
        uncategorizedCount: current.uncategorizedCount + category.noteCount,
        categories: current.categories.filter((item) => item.id !== category.id),
      }))
      selectFilter('uncategorized')
    })
  }

  const uncollect = (item: FavoriteItem) => {
    void mutate(async () => { await setNoteCollected(item.note.id, false, token) }, () => {
      setItems((current) => current.filter((entry) => entry.note.id !== item.note.id))
      setSummary((current) => current && ({ ...current, allCount: Math.max(0, current.allCount - 1),
        uncategorizedCount: item.categoryId === null ? Math.max(0, current.uncategorizedCount - 1) : current.uncategorizedCount,
        categories: current.categories.map((category) => category.id === item.categoryId
          ? { ...category, noteCount: Math.max(0, category.noteCount - 1) } : category),
      }))
    })
  }

  const moved = (categoryId: number | null) => {
    if (picker && picker.categoryId !== categoryId) {
      const noteId = picker.note.id
      const belongs = filter === 'all' || (filter === 'uncategorized' ? categoryId === null : filter === categoryId)
      setItems((current) => belongs ? current.map((item) => item.note.id === noteId ? { ...item, categoryId } : item) : current.filter((item) => item.note.id !== noteId))
      setSummary((current) => current && ({ ...current,
        uncategorizedCount: Math.max(0, current.uncategorizedCount + Number(categoryId === null) - Number(picker.categoryId === null)),
        categories: current.categories.map((category) => ({ ...category,
          noteCount: Math.max(0, category.noteCount + Number(category.id === categoryId) - Number(category.id === picker.categoryId)),
        })),
      }))
    }
    setPicker(null)
    reload()
  }

  return (
    <section className="favorites-page" aria-labelledby="favorites-title">
      <header className="favorites-heading">
        <button type="button" className="text-button favorite-back" onClick={onBack}>← 返回我的</button>
        <h1 id="favorites-title">我的收藏</h1>
        <p>留住一路上的旅行灵感。</p>
      </header>
      <div className="favorite-category-panel">
        <div className="favorite-section-head">
          <h2>收藏分类</h2>
          <button type="button" className="favorite-create-inline" disabled={!summary || busy || summary.categories.length >= CATEGORY_LIMIT} onClick={() => { setEditor('create'); setMutationError(null) }}>＋ 新建分类</button>
        </div>
        <div className="favorite-categories" role="group" aria-label="收藏分类">
          {([
            { id: 'all', name: '全部收藏', count: summary?.allCount },
            { id: 'uncategorized', name: '未分类', count: summary?.uncategorizedCount },
            ...(summary?.categories ?? []).map((category) => ({ id: category.id, name: category.name, count: category.noteCount })),
          ] as { id: FavoriteFilter; name: string; count?: number }[]).map((category) => (
            <button type="button" className="favorite-category" key={category.id} aria-pressed={filter === category.id}
              aria-label={`${category.name} ${category.count === undefined ? '' : `${category.count} 篇`}`}
              disabled={busy} onClick={() => selectFilter(category.id)}>
              <span>{category.name}</span><small>{category.count === undefined ? '…' : `${category.count} 篇`}</small>
            </button>
          ))}
        </div>
        {summary ? <p className="category-name-hint">自建分类 {summary.categories.length}/20{summary.categories.length >= CATEGORY_LIMIT ? ' · 已达到上限' : ''}</p> : null}
      </div>

      <div className="favorite-list-heading">
        <div className="favorite-section-head"><h2>{categoryTitle}</h2>{categoryCount !== undefined ? <small>{categoryCount} 篇笔记 · 最近收藏</small> : null}</div>
        {currentCategory ? <div className="favorite-category-actions">
          <button type="button" className="secondary-button" disabled={busy} onClick={() => setEditor(currentCategory)}>重命名</button>
          <button type="button" className="secondary-button" disabled={busy} onClick={() => removeCategory(currentCategory)}>删除分类</button>
        </div> : null}
      </div>
      {filter !== 'all' && (categoryCount ?? 0) > 0 && !error ? (
        <button type="button" className="favorite-plan-button" onClick={() => onUseCategory({ id: currentCategory?.id ?? null, name: categoryTitle })}>
          <span className="favorite-plan-icon" aria-hidden="true">✧</span><span>用此分类规划</span><span aria-hidden="true">→</span>
        </button>
      ) : null}
      {mutationError ? <p className="interaction-error" role="alert">{mutationError}</p> : null}
      {error ? <div className="favorite-inline-state" role="alert"><p>{error}</p><button className="secondary-button" type="button" onClick={() => { setError(null); setLoading(true); reload() }}>重新加载</button></div> : null}
      {loading ? <p className="load-more-state" role="status">正在加载收藏…</p> : !error && items.length === 0 ? (
        <div className="empty-state favorites-empty">
          <span className="empty-orb" aria-hidden="true" />
          <h2>{filter === 'all' ? '还没有收藏的笔记' : '这个分类还没有笔记'}</h2>
          <button type="button" className="primary-button" onClick={onDiscover}>去发现</button>
        </div>
      ) : null}
      {items.length > 0 ? <div className="favorite-note-list">
        {items.map((item) => (
          <article className="favorite-entry" key={item.note.id}>
            <NoteCard note={item.note} onOpen={() => onOpenNote(item.note.id)} />
            <div className="favorite-entry-footer">
              <span className="chip">{summary?.categories.find((category) => category.id === item.categoryId)?.name ?? '未分类'}</span>
              <button type="button" className="text-button" disabled={busy} onClick={() => setPicker(item)} aria-label={`更改分类：${item.note.title}`}>更改分类</button>
              <button type="button" className="text-button" disabled={busy} onClick={() => uncollect(item)} aria-label={`取消收藏：${item.note.title}`}>取消收藏</button>
            </div>
          </article>
        ))}
      </div> : null}
      {hasMore ? <div className="favorite-load-more">{loadMoreError ? <p role="alert" className="interaction-error">{loadMoreError}</p> : null}<button type="button" className="secondary-button" disabled={loadingMore || loading} onClick={() => void loadMore()}>{loadingMore ? '加载中…' : loadMoreError ? '重试加载' : '加载更多'}</button></div> : null}

      {editor && summary ? <FavoriteDialog title={editor === 'create' ? '新建分类' : '重命名分类'} busy={busy} onClose={() => setEditor(null)}>
        <CategoryNameFields categories={summary.categories} editing={editor === 'create' ? undefined : editor} onSave={saveCategory} onCancel={() => setEditor(null)} onBusyChange={setBusy} />
      </FavoriteDialog> : null}
      {picker ? <CategoryPicker token={token} noteId={picker.note.id} categoryId={picker.categoryId} onClose={() => setPicker(null)} onMoved={moved} onCategoriesChanged={reload} /> : null}
    </section>
  )
}
