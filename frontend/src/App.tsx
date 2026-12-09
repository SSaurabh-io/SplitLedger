import { InstallAppButton } from './components/InstallAppButton'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import UpiQrModal from './components/UpiQrModal'
import {
  authApi,
  formatInr,
  ledgerApi,
  type GroupDashboard,
  type GroupSummary,
  type SimplifiedTransfer,
  type SplitInput,
  type User,
} from './services/api'

const CATEGORIES = ['FOOD', 'TRAVEL', 'STAY', 'UTILITIES', 'SHOPPING', 'GENERAL'] as const

function formatUserId(raw: string): string {
  const base = raw.includes('@') ? raw.split('@')[0] : raw
  return `@${base}`
}

function initialTheme(): 'light' | 'dark' {
  const saved = localStorage.getItem('splitledger_theme')
  if (saved === 'light' || saved === 'dark') return saved
  const h = new Date().getHours()
  return h >= 19 || h < 6 ? 'dark' : 'light'
}

export default function App() {
  const [theme, setTheme] = useState<'light' | 'dark'>(initialTheme)
  const [user, setUser] = useState<User | null>(null)
  const [booting, setBooting] = useState(true)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const [authMode, setAuthMode] = useState<'login' | 'register'>('login')
  const [authName, setAuthName] = useState('')
  const [authEmail, setAuthEmail] = useState('')
  const [authPassword, setAuthPassword] = useState('')
  const [authUpi, setAuthUpi] = useState('')
  const [showPassword, setShowPassword] = useState(false)

  const [groups, setGroups] = useState<GroupSummary[]>([])
  const [activeGroupId, setActiveGroupId] = useState<number | null>(null)
  const [dashboard, setDashboard] = useState<GroupDashboard | null>(null)
  const [newGroupName, setNewGroupName] = useState('')
  const [upiDraft, setUpiDraft] = useState('')
  const [memberEmail, setMemberEmail] = useState('')
  const [expandedTxId, setExpandedTxId] = useState<number | null>(null)
  const [qrTransfer, setQrTransfer] = useState<SimplifiedTransfer | null>(null)
  const [liveSync, setLiveSync] = useState(false)

  const [desc, setDesc] = useState('')
  const [amountRupees, setAmountRupees] = useState('')
  const [category, setCategory] = useState<string>('FOOD')
  const [paidByUserId, setPaidByUserId] = useState<number>(0)
  const [splitType, setSplitType] = useState<'EQUAL' | 'EXACT' | 'PERCENTAGE'>('EQUAL')
  const [selectedMembers, setSelectedMembers] = useState<Record<number, boolean>>({})
  const [customValues, setCustomValues] = useState<Record<number, string>>({})

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme)
    localStorage.setItem('splitledger_theme', theme)
  }, [theme])

  async function loadDashboard(groupId: number) {
    const data = await ledgerApi.getDashboard(groupId)
    setDashboard(data)
    setPaidByUserId((p) => (data.members.some((m) => m.userId === p) ? p : (user?.id ?? data.members[0]?.userId ?? 0)))
    const next: Record<number, boolean> = {}
    for (const m of data.members) next[m.userId] = true
    setSelectedMembers(next)
  }

  async function refreshGroups(selectId?: number) {
    const knownId = selectId ?? activeGroupId
    if (knownId) {
      const [list] = await Promise.all([ledgerApi.listGroups(), loadDashboard(knownId)])
      setGroups(list)
      setActiveGroupId(knownId)
      return
    }
    const list = await ledgerApi.listGroups()
    setGroups(list)
    const target = list[0]?.id ?? null
    setActiveGroupId(target)
    if (target) await loadDashboard(target)
    else setDashboard(null)
  }

  useEffect(() => {
    ;(async () => {
      try {
        const me = await authApi.me()
        setUser(me)
        setUpiDraft(me.upiId ?? '')
        await refreshGroups()
      } catch {
        setUser(null)
      } finally {
        setBooting(false)
      }
    })()
  }, [])

  useEffect(() => {
    if (!user || !activeGroupId) {
      setLiveSync(false)
      return
    }
    const es = new EventSource(ledgerApi.streamUrl(activeGroupId), { withCredentials: true })
    es.addEventListener('connected', () => setLiveSync(true))
    es.addEventListener('ledger-update', () => { void refreshGroups(activeGroupId) })
    es.onerror = () => setLiveSync(false)
    return () => { es.close(); setLiveSync(false) }
  }, [user, activeGroupId])

  const myBalancePaise = useMemo(() => {
    if (!dashboard || !user) return 0
    return dashboard.members.find((m) => m.userId === user.id)?.netBalancePaise ?? 0
  }, [dashboard, user])

  const splitPreview = useMemo(() => {
    const shares: Record<number, number> = {}
    if (!dashboard) return { shares, status: '', ok: true }
    const totalPaise = Math.round(Number(amountRupees || '0') * 100)
    const ids = dashboard.members.filter((m) => selectedMembers[m.userId]).map((m) => m.userId).sort((a, b) => a - b)
    if (totalPaise <= 0 || ids.length === 0) return { shares, status: 'Enter amount & participants', ok: true }
    if (splitType === 'EQUAL') {
      const base = Math.floor(totalPaise / ids.length)
      const rem = totalPaise % ids.length
      ids.forEach((uid, i) => { shares[uid] = base + (i < rem ? 1 : 0) })
      return { shares, status: `Exact split across ${ids.length} · ₹0.00 remainder`, ok: true }
    }
    if (splitType === 'EXACT') {
      let sum = 0
      ids.forEach((uid) => {
        const p = Math.round(Number(customValues[uid] || '0') * 100)
        shares[uid] = Number.isFinite(p) ? p : 0
        sum += shares[uid]
      })
      const diff = totalPaise - sum
      return { shares, status: diff === 0 ? 'Matches total exactly' : `Remaining: ${formatInr(diff)}`, ok: diff === 0 }
    }
    let pctSum = 0
    ids.forEach((uid) => {
      const pct = Number(customValues[uid] || '0')
      pctSum += Number.isFinite(pct) ? pct : 0
      shares[uid] = Math.round((totalPaise * (Number.isFinite(pct) ? pct : 0)) / 100)
    })
    const ok = Math.abs(pctSum - 100) < 0.01
    return { shares, status: ok ? '100% allocated' : `Allocated: ${pctSum.toFixed(1)}% / 100%`, ok }
  }, [dashboard, amountRupees, selectedMembers, splitType, customValues])

  async function runAction(fn: () => Promise<void>) {
    setError(null)
    setNotice(null)
    setBusy(true)
    try {
      await fn()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Request failed')
    } finally {
      setBusy(false)
    }
  }

  function handleAuth(e: FormEvent) {
    e.preventDefault()
    void runAction(async () => {
      const me = authMode === 'register'
        ? await authApi.register({ name: authName.trim(), email: authEmail.trim(), password: authPassword, upiId: authUpi.trim() || undefined })
        : await authApi.login({ email: authEmail.trim(), password: authPassword })
      setUser(me)
      setUpiDraft(me.upiId ?? '')
      setAuthPassword('')
      await refreshGroups()
    })
  }

  function handleAddExpense(e: FormEvent) {
    e.preventDefault()
    if (!dashboard || !activeGroupId) return
    const totalPaise = Math.round(Number(amountRupees) * 100)
    if (!Number.isFinite(totalPaise) || totalPaise <= 0) { setError('Enter an amount greater than 0.'); return }
    const ids = dashboard.members.filter((m) => selectedMembers[m.userId]).map((m) => m.userId)
    if (ids.length === 0) { setError('Select at least one participant.'); return }
    const splits: SplitInput[] = ids.map((uid) =>
      splitType === 'EXACT'
        ? { userId: uid, exactPaise: Math.round(Number(customValues[uid] || '0') * 100) }
        : splitType === 'PERCENTAGE'
          ? { userId: uid, percentage: Number(customValues[uid] || '0') }
          : { userId: uid }
    )
    void runAction(async () => {
      await ledgerApi.addExpense(
        activeGroupId,
        { description: desc.trim(), totalPaise, paidByUserId: paidByUserId || dashboard.members[0].userId, splitType, category, splits },
        crypto.randomUUID()
      )
      setDesc('')
      setAmountRupees('')
      setCustomValues({})
      await refreshGroups(activeGroupId)
      setNotice('Expense recorded in double-entry ledger.')
    })
  }

  function handleSettle(t: SimplifiedTransfer) {
    if (!activeGroupId) return
    void runAction(async () => {
      await ledgerApi.settle(
        activeGroupId,
        { fromUserId: t.fromUserId, toUserId: t.toUserId, amountPaise: t.amountPaise, note: `Settled (${t.fromName} to ${t.toName})` },
        crypto.randomUUID()
      )
      await refreshGroups(activeGroupId)
      setNotice(`Recorded settlement of ${formatInr(t.amountPaise)}.`)
    })
  }

  if (booting) return <div className="auth-shell"><div className="muted">Loading SplitLedger...</div></div>

  if (!user) {
    return (
      <div className="auth-layout">
        <div className="auth-aside">
          <div>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', marginBottom: '24px' }}><div className="brand-mark" style={{ marginBottom: 0 }}><span className="brand-dot" />SplitLedger</div><InstallAppButton size="sm" /></div>
            <h1 className="auth-headline">Shared expenses, reconciled to the paise.</h1>
            <p className="auth-sub">
              Split trips, flat rent, and group bills without spreadsheet guesswork. Every rupee stays balanced, debts simplify automatically, and settling takes one UPI scan.
            </p>
            <div className="spec-list">
              <div className="spec-row"><span className="muted">Flexible splits</span><strong>Equal, exact, or percentage</strong></div>
              <div className="spec-row"><span className="muted">Fewer payments</span><strong>Automatic debt simplification</strong></div>
              <div className="spec-row"><span className="muted">Fast settlement</span><strong>Scannable UPI QR &amp; deep links</strong></div>
              <div className="spec-row"><span className="muted">Full transparency</span><strong>Complete history &amp; CSV export</strong></div>
            </div>
          </div>
          <div className="muted small">Built for trips, flats, and shared expenses.</div>
        </div>

        <div className="auth-panel">
          <div className="auth-card">
            <div className="brand-row">
              <strong>{authMode === 'login' ? 'Sign in to your ledger' : 'Create your account'}</strong>
              <button type="button" className="btn btn-sm" onClick={() => setTheme((t) => (t === 'light' ? 'dark' : 'light'))}>
                {theme === 'light' ? 'Dark' : 'Light'}
              </button>
            </div>
            <div className="tabs">
              <button type="button" className={`tab-btn ${authMode === 'login' ? 'active' : ''}`} onClick={() => { setAuthMode('login'); setError(null) }}>Sign in</button>
              <button type="button" className={`tab-btn ${authMode === 'register' ? 'active' : ''}`} onClick={() => { setAuthMode('register'); setError(null) }}>Create account</button>
            </div>
            {error && <div className="alert alert-error" style={{ marginBottom: 12 }}>{error}</div>}
            <form onSubmit={handleAuth}>
              {authMode === 'register' && (
                <div className="field"><label>Full name</label><input value={authName} onChange={(e) => setAuthName(e.target.value)} placeholder="Suman Saurabh" required /></div>
              )}
              <div className="field"><label>{authMode === 'register' ? 'Create your User ID' : 'User ID'}</label><input type="text" value={authEmail} onChange={(e) => setAuthEmail(e.target.value)} placeholder="saurabh_01" required /></div>
              <div className="field">
                <label>Password</label>
                <div className="password-wrap">
                  <input type={showPassword ? 'text' : 'password'} value={authPassword} onChange={(e) => setAuthPassword(e.target.value)} placeholder="Minimum 8 characters" minLength={8} required />
                  <button type="button" className="password-toggle" onClick={() => setShowPassword((v) => !v)}>{showPassword ? 'Hide' : 'Show'}</button>
                </div>
              </div>
              {authMode === 'register' && (
                <div className="field"><label>UPI ID (optional, enables UPI QR)</label><input value={authUpi} onChange={(e) => setAuthUpi(e.target.value)} placeholder="yourname@okaxis" /></div>
              )}
              <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={busy}>
                {busy ? 'Please wait...' : authMode === 'login' ? 'Sign in' : 'Create account'}
              </button>
              <button
                type="button"
                className="btn"
                style={{ width: '100%', marginTop: 10 }}
                disabled={busy}
                onClick={() => {
                  void runAction(async () => {
                    const me = await authApi.demoLogin()
                    setUser(me)
                    setUpiDraft(me.upiId ?? '')
                    await refreshGroups()
                    setNotice('Signed into isolated Goa Weekend demo workspace.')
                  })
                }}
              >
                Try Live Demo (Goa Trip)
              </button>
            </form>
          </div>
        </div>
      </div>
    )
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand-row" style={{ marginBottom: 0 }}>
          <div className="brand-mark"><span className="brand-dot" />SplitLedger</div>
          <button type="button" className="btn btn-sm" onClick={() => setTheme((t) => (t === 'light' ? 'dark' : 'light'))}>{theme === 'light' ? 'Dark' : 'Light'}</button>
        </div>
        <div>
          <div className="sidebar-section-title">Your Groups</div>
          <div className="group-list">
            {groups.length === 0 && <div className="muted small">No groups yet.</div>}
            {groups.map((g) => (
              <button key={g.id} type="button" className={`group-item ${g.id === activeGroupId ? 'active' : ''}`} onClick={() => { setActiveGroupId(g.id); setError(null); setNotice(null); void loadDashboard(g.id) }}>
                <div className="group-item-top">
                  <span>{g.name}</span>
                  <span className={`mono small ${g.myNetBalancePaise > 0 ? 'positive' : g.myNetBalancePaise < 0 ? 'negative' : 'muted'}`}>{formatInr(g.myNetBalancePaise)}</span>
                </div>
                <div className="muted small">{g.memberCount} member{g.memberCount === 1 ? '' : 's'} · {g.myRole}</div>
              </button>
            ))}
          </div>
        </div>
        <form onSubmit={(e) => { e.preventDefault(); if (!newGroupName.trim()) return; void runAction(async () => { const c = await ledgerApi.createGroup(newGroupName.trim()); setNewGroupName(''); await refreshGroups(c.id); setNotice(`Created group "${c.name}".`) }) }}>
          <div className="sidebar-section-title">New Group</div>
          <div className="row">
            <input value={newGroupName} onChange={(e) => setNewGroupName(e.target.value)} placeholder="Goa Trip / Flat 402" />
            <button type="submit" className="btn btn-primary btn-sm">Add</button>
          </div>
        </form>
        <div className="sidebar-footer">
          <div><div style={{ fontWeight: 600, fontSize: '0.9rem' }}>{user.name}</div><div className="muted small mono">{formatUserId(user.email)}</div></div>
          <form className="row" onSubmit={(e) => { e.preventDefault(); void runAction(async () => { const u = await authApi.updateUpi(upiDraft.trim()); setUser(u); setNotice('UPI ID updated.'); if (activeGroupId) await loadDashboard(activeGroupId) }) }}>
            <input value={upiDraft} onChange={(e) => setUpiDraft(e.target.value)} placeholder="yourname@upi" />
            <button type="submit" className="btn btn-sm">Save</button>
          </form>
          <button type="button" className="btn btn-sm" onClick={() => { void authApi.logout().then(() => { setUser(null); setGroups([]); setActiveGroupId(null); setDashboard(null) }) }}>Sign out</button>
        </div>
      </aside>

      <main className="main-content">
        {error && <div className="alert alert-error">{error}</div>}
        {notice && <div className="alert alert-ok">{notice}</div>}
        {!dashboard ? (
          <div className="card"><h2>Welcome to SplitLedger</h2><p className="muted">Create your first group in the sidebar to start recording double-entry expenses and simplified settlements.</p></div>
        ) : (
          <>
            <div className="topbar">
              <div>
                <h1>{dashboard.name}</h1>
                <div className="topbar-meta">
                  <span className="badge badge-neutral">{dashboard.myRole}</span>
                  <span className="badge badge-neutral mono">Ledger v{dashboard.version}</span>
                  <span className={`badge ${dashboard.auditProof.balanced ? 'badge-ok' : 'badge-danger'}`}>{dashboard.auditProof.balanced ? 'ZERO-SUM BALANCED' : 'UNBALANCED'}</span>
                  {liveSync && <span className="badge badge-ok">LIVE SYNC</span>}
                </div>
              </div>
              <div style={{ display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' }}><InstallAppButton size="md" /><a className="btn" href={ledgerApi.csvUrl(dashboard.id)} target="_blank" rel="noreferrer">Export CSV</a></div>
            </div>

            <div className="kpi-grid">
              <div className="kpi-card"><div className="kpi-label">Total Group Spend</div><div className="kpi-value mono">{formatInr(dashboard.totalSpendPaise)}</div></div>
              <div className="kpi-card"><div className="kpi-label">My Net Balance</div><div className={`kpi-value mono ${myBalancePaise > 0 ? 'positive' : myBalancePaise < 0 ? 'negative' : ''}`}>{myBalancePaise > 0 ? `+${formatInr(myBalancePaise)}` : formatInr(myBalancePaise)}</div></div>
              <div className="kpi-card"><div className="kpi-label">Debt Simplification</div><div className="kpi-value mono">{dashboard.naiveTransferCount} -&gt; {dashboard.simplifiedTransferCount}</div><div className="muted small">transfers needed</div></div>
              <div className="kpi-card"><div className="kpi-label">Audit Proof</div><div className="kpi-value mono">{formatInr(dashboard.auditProof.netSumPaise)}</div><div className="muted small">{dashboard.auditProof.totalEntries} entries</div></div>
            </div>

            <div className="grid-2">
              <section className="card">
                <div className="card-header"><h2>Simplified Settlement Plan</h2><span className="muted small">Min-cash-flow heap</span></div>
                {dashboard.simplifiedTransfers.length === 0 ? <div className="muted small">Everyone is settled up.</div> : (
                  <div className="list-stack">
                    {dashboard.simplifiedTransfers.map((t, i) => (
                      <div key={`${t.fromUserId}-${t.toUserId}-${i}`} className="transfer-item">
                        <div className="row-between">
                          <div><strong>{t.fromName}</strong> <span className="muted">pays</span> <strong>{t.toName}</strong>{t.toUpiId && <div className="muted small mono">{t.toUpiId}</div>}</div>
                          <div className="mono" style={{ fontWeight: 700 }}>{formatInr(t.amountPaise)}</div>
                        </div>
                        <div className="row" style={{ marginTop: 10 }}>
                          {t.upiDeepLink && <button type="button" className="btn btn-sm" onClick={() => setQrTransfer(t)}>Show UPI QR</button>}
                          <button type="button" className="btn btn-primary btn-sm" disabled={busy} onClick={() => handleSettle(t)}>Record Settlement</button>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </section>

              <section className="card">
                <div className="card-header"><h2>Add Expense</h2><span className="muted small mono">Idempotent POST</span></div>
                <form onSubmit={handleAddExpense}>
                  <div className="field"><label>Description</label><input value={desc} onChange={(e) => setDesc(e.target.value)} placeholder="Dinner at Baga" required /></div>
                  <div className="row">
                    <div className="field" style={{ flex: 1 }}><label>Amount (INR)</label><input type="number" step="0.01" min="0.01" value={amountRupees} onChange={(e) => setAmountRupees(e.target.value)} placeholder="100.00" required /></div>
                    <div className="field" style={{ flex: 1 }}><label>Category</label><select value={category} onChange={(e) => setCategory(e.target.value)}>{CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}</select></div>
                  </div>
                  <div className="row">
                    <div className="field" style={{ flex: 1 }}><label>Paid by</label><select value={paidByUserId} onChange={(e) => setPaidByUserId(Number(e.target.value))}>{dashboard.members.map((m) => <option key={m.userId} value={m.userId}>{m.name}</option>)}</select></div>
                    <div className="field" style={{ flex: 1 }}><label>Split mode</label><select value={splitType} onChange={(e) => setSplitType(e.target.value as 'EQUAL' | 'EXACT' | 'PERCENTAGE')}><option value="EQUAL">Equal (exact paise)</option><option value="EXACT">Exact (INR)</option><option value="PERCENTAGE">Percentage (%)</option></select></div>
                  </div>
                  <div className="field">
                    <label>Participants</label>
                    {dashboard.members.map((m) => (
                      <div key={m.userId} className="split-row">
                        <input type="checkbox" checked={Boolean(selectedMembers[m.userId])} onChange={(e) => setSelectedMembers((p) => ({ ...p, [m.userId]: e.target.checked }))} />
                        <span>{m.name}</span>
                        {splitType !== 'EQUAL' ? (
                          <input type="number" step="0.01" placeholder={splitType === 'EXACT' ? 'INR' : '%'} disabled={!selectedMembers[m.userId]} value={customValues[m.userId] ?? ''} onChange={(e) => setCustomValues((p) => ({ ...p, [m.userId]: e.target.value }))} />
                        ) : (
                          <span className="mono small muted" style={{ textAlign: 'right' }}>
                            {selectedMembers[m.userId] && splitPreview.shares[m.userId] !== undefined ? formatInr(splitPreview.shares[m.userId]) : '--'}
                          </span>
                        )}
                      </div>
                    ))}
                  </div>
                  <div className="split-preview-bar">
                    <span className="muted">Split check</span>
                    <span className={`mono ${splitPreview.ok ? 'positive' : 'negative'}`}>{splitPreview.status}</span>
                  </div>
                  <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={busy}>Record Expense</button>
                </form>
              </section>
            </div>

            <div className="grid-2">
              <section className="card">
                <div className="card-header"><h2>Members &amp; Balances</h2><span className="muted small">{dashboard.members.length} total</span></div>
                <div className="list-stack" style={{ marginBottom: 14 }}>
                  {dashboard.members.map((m) => (
                    <div key={m.userId} className="member-item row-between">
                      <div>
                        <div className="row" style={{ gap: 6 }}><strong>{m.name}</strong><span className="badge badge-neutral">{m.role}</span></div>
                        <div className="muted small mono">{formatUserId(m.email)}{m.upiId ? ` · ${m.upiId}` : ''}</div>
                      </div>
                      <div className="row">
                        <span className={`mono ${m.netBalancePaise > 0 ? 'positive' : m.netBalancePaise < 0 ? 'negative' : 'muted'}`}>{m.netBalancePaise > 0 ? `+${formatInr(m.netBalancePaise)}` : formatInr(m.netBalancePaise)}</span>
                        {dashboard.myRole === 'ADMIN' && m.userId !== user.id && (
                          <button type="button" className="btn btn-danger btn-sm" onClick={() => { if (!activeGroupId) return; void runAction(async () => { await ledgerApi.removeMember(activeGroupId, m.userId); await refreshGroups(activeGroupId); setNotice('Member removed.') }) }}>Remove</button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
                {dashboard.myRole === 'ADMIN' && (
                  <form className="row" onSubmit={(e) => { e.preventDefault(); if (!activeGroupId || !memberEmail.trim()) return; void runAction(async () => { await ledgerApi.addMember(activeGroupId, memberEmail.trim()); setMemberEmail(''); await refreshGroups(activeGroupId); setNotice('Member added.') }) }}>
                    <input type="text" value={memberEmail} onChange={(e) => setMemberEmail(e.target.value)} placeholder="Add member by User ID or UPI ID" />
                    <button type="submit" className="btn btn-sm">Add Member</button>
                  </form>
                )}
              </section>

              <section className="card">
                <div className="card-header"><h2>Category Spending</h2><span className="muted small">Net expenses</span></div>
                {dashboard.categoryBreakdown.length === 0 ? <div className="muted small">No expenses recorded yet.</div> : (
                  <div className="list-stack">
                    {dashboard.categoryBreakdown.map((c) => {
                      const pct = dashboard.totalSpendPaise > 0 ? Math.min(100, Math.round((c.totalPaise / dashboard.totalSpendPaise) * 100)) : 0
                      return (
                        <div key={c.category}>
                          <div className="row-between small"><strong>{c.category}</strong><span className="mono">{formatInr(c.totalPaise)} ({pct}%)</span></div>
                          <div className="bar-track"><div className="bar-fill" style={{ width: `${pct}%` }} /></div>
                        </div>
                      )
                    })}
                  </div>
                )}
              </section>
            </div>

            <section className="card">
              <div className="card-header"><h2>Immutable Double-Entry Ledger</h2><span className="muted small">Click a row to inspect credit/debit entries</span></div>
              {dashboard.transactions.length === 0 ? <div className="muted small">No ledger transactions yet.</div> : (
                <div className="list-stack">
                  {dashboard.transactions.map((tx) => {
                    const isOpen = expandedTxId === tx.id
                    return (
                      <div key={tx.id} className="tx-item">
                        <div className="row-between">
                          <div style={{ cursor: 'pointer', flex: 1 }} onClick={() => setExpandedTxId(isOpen ? null : tx.id)}>
                            <div className="row" style={{ gap: 8 }}>
                              <span className={`badge ${tx.type === 'REVERSAL' ? 'badge-danger' : tx.type === 'SETTLEMENT' ? 'badge-ok' : 'badge-warn'}`}>{tx.type}</span>
                              <strong>{tx.description}</strong>
                              <span className="muted small">· {tx.category}</span>
                              {tx.alreadyReversed && <span className="badge badge-neutral">REVERSED</span>}
                            </div>
                            <div className="muted small">#{tx.id} · {tx.splitType} · by {tx.createdByName}</div>
                          </div>
                          <div className="row">
                            <span className="mono" style={{ fontWeight: 700 }}>{formatInr(tx.totalPaise)}</span>
                            {tx.type !== 'REVERSAL' && !tx.alreadyReversed && (
                              <button type="button" className="btn btn-danger btn-sm" disabled={busy} onClick={() => { if (!activeGroupId) return; void runAction(async () => { await ledgerApi.reverseTx(activeGroupId, tx.id); await refreshGroups(activeGroupId); setNotice(`Appended REVERSAL for #${tx.id}.`) }) }}>Reverse</button>
                            )}
                          </div>
                        </div>
                        {isOpen && (
                          <table className="entries-table">
                            <thead><tr><th>Entry ID</th><th>Account</th><th>Delta (INR)</th></tr></thead>
                            <tbody>
                              {tx.entries.map((entry) => (
                                <tr key={entry.id}>
                                  <td className="mono">#{entry.id}</td>
                                  <td>{entry.userName}</td>
                                  <td className={`mono ${entry.amountPaise > 0 ? 'positive' : 'negative'}`}>{entry.amountPaise > 0 ? `+${formatInr(entry.amountPaise)}` : formatInr(entry.amountPaise)}</td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        )}
                      </div>
                    )
                  })}
                </div>
              )}
            </section>
          </>
        )}
      </main>

      <UpiQrModal
        transfer={qrTransfer}
        onClose={() => setQrTransfer(null)}
        onMarkSettled={handleSettle}
        busy={busy}
      />
    </div>
  )
}
