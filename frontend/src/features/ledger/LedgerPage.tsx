import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiRequestError } from '../../lib/api'
import {
  LEDGER_CATEGORIES, addLedgerEntry, confirmLedgerEntry, deleteLedgerEntry, fetchLedger, parseLedger, setLedgerBudget,
} from '../../lib/ledger'
import type { LedgerView } from '../../lib/ledger'

export function LedgerPage({ token, tripId, onBack }: {
  token: string
  tripId: number
  onBack: () => void
}) {
  const [view, setView] = useState<LedgerView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [sentence, setSentence] = useState('')
  const [amount, setAmount] = useState('')
  const [category, setCategory] = useState('餐饮')
  const [note, setNote] = useState('')
  const [occurredOn, setOccurredOn] = useState(() => new Date().toLocaleDateString('en-CA'))
  const [budgetInput, setBudgetInput] = useState('')
  const [pendingAmounts, setPendingAmounts] = useState<Record<number, string>>({})
  const [warningVisible, setWarningVisible] = useState(true)
  const [busy, setBusy] = useState(false)
  const [reload, setReload] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    fetchLedger(tripId, token)
      .then((data) => {
        if (controller.signal.aborted) return
        setView(data)
        setError(null)
        setBudgetInput(data.budget ? String(data.budget) : '')
      })
      .catch((reason) => {
        if (!controller.signal.aborted) setError(reason instanceof Error ? reason.message : '账本加载失败')
      })
    return () => controller.abort()
  }, [tripId, token, reload])

  const run = async (action: () => Promise<LedgerView | unknown>) => {
    if (busy) return
    setBusy(true)
    setError(null)
    try {
      const result = await action()
      if (result && typeof result === 'object' && 'entries' in result) {
        setView(result as LedgerView)
      } else {
        setReload((value) => value + 1)
      }
    } catch (reason) {
      setError(reason instanceof ApiRequestError ? reason.message : '操作未完成，请重试')
    } finally {
      setBusy(false)
    }
  }

  const submitSentence = (event: FormEvent) => {
    event.preventDefault()
    const text = sentence.trim()
    if (!text) {
      setError('请先输入一句话账单')
      return
    }
    void run(async () => {
      const next = await parseLedger(tripId, token, text)
      setSentence('')
      return next
    })
  }

  const submitManual = (event: FormEvent) => {
    event.preventDefault()
    const value = Number(amount)
    if (!Number.isFinite(value) || value <= 0) {
      setError('请输入正确的金额')
      return
    }
    void run(async () => {
      const next = await addLedgerEntry(tripId, token, {
        amount: value, category, note, occurredOn: occurredOn || undefined,
      })
      setAmount('')
      setNote('')
      return next
    })
  }

  const submitBudget = (event: FormEvent) => {
    event.preventDefault()
    const value = Number(budgetInput)
    if (!Number.isFinite(value) || value < 0) {
      setError('请输入正确的预算金额')
      return
    }
    void run(() => setLedgerBudget(tripId, token, value))
  }

  return (
    <main className="app-shell ledger-page">
      <header className="detail-topbar">
        <button type="button" className="text-button" onClick={onBack}>← 返回行程</button>
        <span>旅行账本</span>
        <span className="detail-topbar-spacer" aria-hidden="true" />
      </header>
      <p className="eyebrow">TRAVEL LEDGER</p>
      <h1>旅行账本</h1>
      {error ? (
        <div role="alert" className="interaction-error ledger-error">
          <span>{error}</span>
          {view === null ? <button type="button" className="text-button" onClick={() => setReload((value) => value + 1)}>重试</button> : null}
        </div>
      ) : null}

      <section className="ledger-section">
        <h2>手动记一笔</h2>
        <form className="ledger-manual" onSubmit={submitManual}>
          <input aria-label="金额" type="number" min="0" step="0.01" placeholder="金额" value={amount}
            onChange={(event) => setAmount(event.target.value)} />
          <select aria-label="分类" value={category} onChange={(event) => setCategory(event.target.value)}>
            {LEDGER_CATEGORIES.map((item) => <option key={item} value={item}>{item}</option>)}
          </select>
          <input aria-label="消费日期" type="date" value={occurredOn} onChange={(event) => setOccurredOn(event.target.value)} />
          <input aria-label="备注" type="text" maxLength={100} placeholder="备注（可选）" value={note}
            onChange={(event) => setNote(event.target.value)} />
          <button type="submit" className="secondary-button" disabled={busy}>添加</button>
        </form>
      </section>

      {view === null ? (!error ? <p className="load-more-state">正在加载账本…</p> : null) : (
        <>
          {view.warning && warningVisible ? (
            <div className={`ledger-warning ledger-warning--${view.warning}`} role="alert">
              <span>{view.warning === '100' ? '预算已用完或超支，注意控制后续花费。' : '花费已达到预算的 80%，请留意后续支出。'}</span>
              <button type="button" className="text-button" onClick={() => setWarningVisible(false)}>知道了</button>
            </div>
          ) : null}

          <section className="ledger-stats" aria-label="账本统计">
            <div><small>已确认支出</small><strong>¥{Number(view.total).toFixed(2)}</strong></div>
            <div><small>预算</small><strong>¥{Number(view.budget).toFixed(2)}</strong></div>
            <div><small>剩余预算</small><strong>¥{Number(view.remaining).toFixed(2)}</strong></div>
          </section>

          <form className="ledger-budget-form" onSubmit={submitBudget}>
            <label className="field">
              <span className="field-label">设置预算（元）</span>
              <input type="number" min="0" step="0.01" value={budgetInput}
                onChange={(event) => setBudgetInput(event.target.value)} />
            </label>
            <button type="submit" className="secondary-button" disabled={busy}>保存预算</button>
          </form>

          <section className="ledger-section">
            <h2>一句话记账</h2>
            <form className="ledger-sentence" onSubmit={submitSentence}>
              <textarea aria-label="一句话记账" value={sentence} rows={2} maxLength={200}
                onChange={(event) => setSentence(event.target.value)} placeholder="例如：午饭58，打车20" />
              <button type="submit" className="primary-button" disabled={busy}>识别并记账</button>
            </form>
            <p className="preference-help">一句话最多 10 笔；缺少金额的记录会标为待确认，确认后才计入统计与预算。</p>
          </section>

          {view.byCategory.length > 0 ? (
            <section className="ledger-section">
              <h2>分类统计</h2>
              <ul className="ledger-category-stats">
                {view.byCategory.map((item) => (
                  <li key={item.category}><span>{item.category} · {item.count} 笔</span><strong>¥{Number(item.total).toFixed(2)}</strong></li>
                ))}
              </ul>
            </section>
          ) : null}

          {view.byDay.length > 0 ? (
            <section className="ledger-section">
              <h2>按天统计</h2>
              <ul className="ledger-category-stats">
                {view.byDay.map((item) => (
                  <li key={item.date}><span>{item.date}</span><strong>¥{Number(item.total).toFixed(2)}</strong></li>
                ))}
              </ul>
            </section>
          ) : null}

          <section className="ledger-section">
            <h2>账单明细</h2>
            {view.entries.length === 0 ? <p className="preference-help">还没有账单，试试一句话记账。</p> : (
              <ul className="ledger-entries">
                {view.entries.map((entry) => (
                  <li className="ledger-entry" key={entry.id}>
                    <div>
                      <strong>{entry.category} · {entry.note || '未备注'}</strong>
                      <small>{entry.occurredOn} {entry.confirmed ? '' : '· 待确认'}</small>
                    </div>
                    <div className="ledger-entry-right">
                      <span>¥{Number(entry.amount).toFixed(2)}</span>
                      {!entry.confirmed ? (
                        <div className="ledger-confirm">
                          <input aria-label={`确认金额 ${entry.id}`} type="number" min="0" step="0.01"
                            placeholder="金额" value={pendingAmounts[entry.id] ?? ''}
                            onChange={(event) => setPendingAmounts((current) => ({ ...current, [entry.id]: event.target.value }))} />
                          <button type="button" className="text-button" disabled={busy}
                            onClick={() => {
                              const value = Number(pendingAmounts[entry.id])
                              if (!Number.isFinite(value) || value <= 0) {
                                setError('请输入确认金额')
                                return
                              }
                              void run(async () => {
                                await confirmLedgerEntry(entry.id, token, value)
                                return null
                              })
                            }}>确认</button>
                        </div>
                      ) : null}
                      <button type="button" className="text-button" disabled={busy}
                        onClick={() => { if (window.confirm('删除这笔账单？删除后不可恢复。')) void run(() => deleteLedgerEntry(entry.id, token)) }}>删除</button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      )}
    </main>
  )
}
