import { useEffect, useEffectEvent, useRef, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import {
  CATEGORY_LIMIT, categoryNameError, createFavoriteCategory, fetchFavoriteCategories, moveFavorite,
} from '../../lib/favorites'
import type { FavoriteCategory } from '../../lib/favorites'

export function FavoriteDialog({ title, busy = false, onClose, children }: {
  title: string
  busy?: boolean
  onClose: () => void
  children: ReactNode
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const element = dialog.current
    element?.showModal()
    return () => element?.close()
  }, [])

  return (
    <dialog ref={dialog} className="favorite-dialog" aria-label={title} onCancel={(event) => {
      event.preventDefault()
      if (!busy) onClose()
    }}>
      <div className="favorite-dialog-body">
        <header className="favorite-dialog-header">
          <h2>{title}</h2>
          <button type="button" className="favorite-icon-button" aria-label="关闭" disabled={busy} onClick={onClose}>×</button>
        </header>
        {children}
      </div>
    </dialog>
  )
}

export function CategoryNameFields({ categories, editing, onSave, onCancel, onBusyChange }: {
  categories: FavoriteCategory[]
  editing?: FavoriteCategory
  onSave: (name: string) => Promise<void>
  onCancel: () => void
  onBusyChange: (busy: boolean) => void
}) {
  const [name, setName] = useState(editing?.name ?? '')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const pending = useRef(false)
  const count = Array.from(name.trim()).length

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (pending.current) return
    const reason = categoryNameError(name, categories, editing?.id)
    if (reason || (!editing && categories.length >= CATEGORY_LIMIT)) {
      setError(reason ?? '最多创建 20 个分类')
      return
    }
    pending.current = true
    setBusy(true)
    onBusyChange(true)
    setError(null)
    try {
      await onSave(name.trim())
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '操作未完成，请重试')
    } finally {
      pending.current = false
      setBusy(false)
      onBusyChange(false)
    }
  }

  return (
    <form className="category-name-form" onSubmit={submit}>
      <label className="field">
        <span className="field-label">分类名称</span>
        <input autoFocus value={name} disabled={busy} placeholder="例如：杭州周末" aria-invalid={Boolean(error)}
          onChange={(event) => { setName(event.target.value); setError(null) }} />
      </label>
      <div className="category-name-hint"><span>1–20 字</span><span>{count}/20</span></div>
      {error ? <p className="interaction-error" role="alert">{error}</p> : null}
      <div className="favorite-dialog-actions">
        <button type="button" className="secondary-button" onClick={onCancel} disabled={busy}>取消</button>
        <button type="submit" className="primary-button" disabled={busy}>{busy ? '保存中…' : '保存分类'}</button>
      </div>
    </form>
  )
}

export function CategoryPicker({ token, noteId, categoryId, onClose, onMoved, onCategoriesChanged }: {
  token: string
  noteId: number
  categoryId: number | null
  onClose: () => void
  onMoved: (categoryId: number | null, categoryName: string | null) => void
  onCategoriesChanged?: () => void
}) {
  const [categories, setCategories] = useState<FavoriteCategory[] | null>(null)
  const [selected, setSelected] = useState(categoryId)
  const [creating, setCreating] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [loadFailed, setLoadFailed] = useState(false)
  const [requestVersion, setRequestVersion] = useState(0)
  const active = useRef(false)
  const moving = useRef(false)
  const read = useEffectEvent((signal: AbortSignal) => fetchFavoriteCategories(token, signal))

  useEffect(() => {
    active.current = true
    const controller = new AbortController()
    read(controller.signal).then((data) => {
      if (controller.signal.aborted) return
      setCategories(data.categories)
      setSelected((current) => current !== null && !data.categories.some((category) => category.id === current) ? null : current)
      setLoadFailed(false)
    }).catch(() => {
      if (!controller.signal.aborted) setLoadFailed(true)
    })
    return () => { active.current = false; controller.abort() }
  }, [requestVersion])

  const saveCategory = async (name: string) => {
    const category = await createFavoriteCategory(token, name)
    if (!active.current) return
    setCategories((current) => [...(current ?? []), category])
    setSelected(category.id)
    setCreating(false)
    onCategoriesChanged?.()
  }

  const confirm = async () => {
    if (!categories || moving.current || busy) return
    if (selected === categoryId) { onClose(); return }
    moving.current = true
    setBusy(true)
    setError(null)
    try {
      await moveFavorite(token, noteId, selected)
      if (active.current) onMoved(selected, categories.find((category) => category.id === selected)?.name ?? null)
    } catch (reason) {
      if (active.current) setError(reason instanceof Error ? reason.message : '操作未完成，请重试')
    } finally {
      moving.current = false
      if (active.current) setBusy(false)
    }
  }

  return (
    <FavoriteDialog title="更改分类" busy={busy} onClose={onClose}>
      {loadFailed ? (
        <div className="favorite-inline-state" role="alert">
          <p>分类加载失败，请重试</p>
          <button type="button" className="secondary-button" onClick={() => { setLoadFailed(false); setRequestVersion((value) => value + 1) }}>重新加载</button>
        </div>
      ) : categories === null ? <p role="status" className="load-more-state">正在加载分类…</p> : (
        <>
          <p className="favorite-dialog-intro">选择分类，确认后移动此笔记。</p>
          <fieldset className="category-options" disabled={busy || creating}>
            <legend className="visually-hidden">收藏分类</legend>
            {[{ id: null, name: '未分类' }, ...categories].map((category) => (
              <label className="category-option" key={category.id ?? 'uncategorized'}>
                <span className="category-option-name">{category.name}</span>
                <input type="radio" name="favorite-category" checked={selected === category.id} onChange={() => setSelected(category.id)} />
              </label>
            ))}
          </fieldset>
          {creating ? (
            <CategoryNameFields categories={categories} onSave={saveCategory} onCancel={() => setCreating(false)} onBusyChange={setBusy} />
          ) : (
            <>
              <button type="button" className="favorite-create-inline" disabled={busy || categories.length >= CATEGORY_LIMIT} onClick={() => setCreating(true)}>＋ 新建分类 <small>{categories.length}/20</small></button>
              {categories.length >= CATEGORY_LIMIT ? <p className="category-name-hint">最多创建 20 个分类</p> : null}
              {error ? <p className="interaction-error" role="alert">{error}</p> : null}
              <div className="favorite-dialog-actions">
                <button type="button" className="secondary-button" onClick={onClose} disabled={busy}>取消</button>
                <button type="button" className="primary-button" onClick={() => void confirm()} disabled={busy}>{busy ? '移动中…' : '确认移动'}</button>
              </div>
            </>
          )}
        </>
      )}
    </FavoriteDialog>
  )
}
