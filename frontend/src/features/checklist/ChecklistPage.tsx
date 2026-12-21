import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiRequestError } from '../../lib/api'
import {
  CHECKLIST_CATEGORIES, addChecklistItem, deleteChecklistItem, fetchChecklist, generateChecklist, setAllChecklist,
  updateChecklistItem,
} from '../../lib/checklist'
import type { ChecklistView } from '../../lib/checklist'

const SCENES = ['徒步', '海边', '拍照']

export function ChecklistPage({ token, tripId, onBack }: {
  token: string
  tripId: number
  onBack: () => void
}) {
  const [view, setView] = useState<ChecklistView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [season, setSeason] = useState('春秋')
  const [scenes, setScenes] = useState<string[]>([])
  const [category, setCategory] = useState('其他')
  const [name, setName] = useState('')
  const [quantity, setQuantity] = useState('1')
  const [editingId, setEditingId] = useState<number | null>(null)
  const [editName, setEditName] = useState('')
  const [editQuantity, setEditQuantity] = useState('1')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    fetchChecklist(tripId, token)
      .then((data) => {
        if (!controller.signal.aborted) {
          setView(data)
          setError(null)
        }
      })
      .catch((reason) => { if (!controller.signal.aborted) setError(reason instanceof Error ? reason.message : '清单加载失败') })
    return () => controller.abort()
  }, [tripId, token])

  const run = async (action: () => Promise<ChecklistView | void>) => {
    if (busy) return
    setBusy(true)
    setError(null)
    try {
      const result = await action()
      if (result) setView(result)
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '操作未完成，请重试')
    } finally {
      setBusy(false)
    }
  }

  const generate = (keepChecked: boolean) => {
    if (!keepChecked && !window.confirm('重置清单会清空手动添加和已勾选状态，确定继续吗？')) return
    void run(() => generateChecklist(tripId, token, { season, scenes, keepChecked }))
  }

  const saveEdit = (itemId: number) => {
    const trimmed = editName.trim()
    if (!trimmed) {
      setError('请输入物品名称')
      return
    }
    const qty = Number(editQuantity)
    if (!Number.isInteger(qty) || qty < 1 || qty > 99) {
      setError('数量需为 1–99')
      return
    }
    void run(async () => {
      const next = await updateChecklistItem(itemId, token, { name: trimmed, quantity: qty })
      setEditingId(null)
      return next
    })
  }

  const add = (event: FormEvent) => {
    event.preventDefault()
    const trimmed = name.trim()
    if (!trimmed) {
      setError('请输入物品名称')
      return
    }
    const qty = Number(quantity)
    if (!Number.isInteger(qty) || qty < 1 || qty > 99) {
      setError('数量需为 1–99')
      return
    }
    void run(async () => {
      const next = await addChecklistItem(tripId, token, { category, name: trimmed, quantity: qty })
      setName('')
      setQuantity('1')
      return next
    })
  }

  return (
    <main className="app-shell checklist-page">
      <header className="detail-topbar">
        <button type="button" className="text-button" onClick={onBack}>← 返回行程</button>
        <span>行李清单</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>
      <p className="eyebrow">PACK LIGHT</p>
      <h1>行李清单</h1>
      {error ? <p role="alert" className="interaction-error">{error}</p> : null}

      {view === null ? (!error ? <p className="load-more-state">正在加载清单…</p> : null) : (
        <>
          <section className="checklist-progress-card" aria-label="打包进度">
            <div className="checklist-progress-head">
              <strong>已打包 {view.checked}/{view.total}</strong>
              {view.total > 0 ? (
                <button type="button" className="text-button" disabled={busy}
                  onClick={() => void run(() => setAllChecklist(tripId, token, view.checked < view.total))}>
                  {view.checked === view.total ? '全部取消' : '全部勾选'}
                </button>
              ) : null}
            </div>
            <div className="publish-progress"><span style={{ width: `${view.progress}%` }} /></div>
          </section>

          <section className="ledger-section">
            <h2>生成清单</h2>
            <div className="checklist-generate">
              <label className="field">
                <span className="field-label">季节</span>
                <select aria-label="季节" value={season} onChange={(event) => setSeason(event.target.value)}>
                  {['春秋', '夏', '冬'].map((item) => <option key={item} value={item}>{item}</option>)}
                </select>
              </label>
              <div className="checklist-scenes" role="group" aria-label="出行场景">
                {SCENES.map((scene) => (
                  <label key={scene}><input type="checkbox" checked={scenes.includes(scene)}
                    onChange={(event) => setScenes((current) => event.target.checked
                      ? [...current, scene] : current.filter((item) => item !== scene))} />{scene}</label>
                ))}
              </div>
              <div className="checklist-generate-actions">
                <button type="button" className="primary-button" disabled={busy} onClick={() => generate(true)}>按当前勾选重新生成</button>
                <button type="button" className="secondary-button" disabled={busy} onClick={() => generate(false)}>重置清单</button>
              </div>
            </div>
          </section>

          <section className="ledger-section">
            <h2>添加物品</h2>
            <form className="checklist-add" onSubmit={add}>
              <select aria-label="物品分类" value={category} onChange={(event) => setCategory(event.target.value)}>
                {CHECKLIST_CATEGORIES.map((item) => <option key={item} value={item}>{item}</option>)}
              </select>
              <input aria-label="物品名称" value={name} maxLength={20} onChange={(event) => setName(event.target.value)} placeholder="名称 1–20 字" />
              <input aria-label="物品数量" type="number" min="1" max="99" value={quantity}
                onChange={(event) => setQuantity(event.target.value)} />
              <button type="submit" className="secondary-button" disabled={busy}>添加</button>
            </form>
          </section>

          {view.total === 0 ? (
            <div className="empty-state">
              <span className="empty-orb" aria-hidden="true" />
              <h2>清单还是空的</h2>
              <p>点击「按当前勾选重新生成」生成基础清单，或手动添加物品。</p>
            </div>
          ) : view.groups.filter((group) => group.items.length > 0).map((group) => (
            <section className="checklist-group" key={group.category}>
              <h2>{group.category}（{group.items.length}/20）</h2>
              <ul>
                {group.items.map((item) => (
                  <li key={item.id}>
                    {editingId === item.id ? (
                      <div className="checklist-edit">
                        <input aria-label="编辑物品名称" value={editName} maxLength={20}
                          onChange={(event) => setEditName(event.target.value)} />
                        <input aria-label="编辑物品数量" type="number" min="1" max="99" value={editQuantity}
                          onChange={(event) => setEditQuantity(event.target.value)} />
                        <button type="button" className="text-button" disabled={busy} onClick={() => saveEdit(item.id)}>保存</button>
                        <button type="button" className="text-button" disabled={busy} onClick={() => setEditingId(null)}>取消</button>
                      </div>
                    ) : (
                      <>
                        <label>
                          <input type="checkbox" checked={item.checked} disabled={busy}
                            onChange={(event) => void run(() => updateChecklistItem(item.id, token, { checked: event.target.checked }))} />
                          <span>{item.name} ×{item.quantity}</span>
                        </label>
                        <div className="checklist-item-actions">
                          <button type="button" className="text-button" disabled={busy}
                            onClick={() => { setEditingId(item.id); setEditName(item.name); setEditQuantity(String(item.quantity)) }}>编辑</button>
                          <button type="button" className="text-button" disabled={busy}
                            onClick={() => void run(async () => {
                              await deleteChecklistItem(item.id, token)
                              return fetchChecklist(tripId, token)
                            })}>删除</button>
                        </div>
                      </>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </>
      )}
    </main>
  )
}
