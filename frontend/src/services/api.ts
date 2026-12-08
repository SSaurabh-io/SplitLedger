const API_BASE = import.meta.env.PROD
  ? ''
  : (import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8082')

export type User = {
  id: number
  name: string
  email: string
  upiId: string | null
}

export type GroupSummary = {
  id: number
  name: string
  currency: string
  myRole: string
  memberCount: number
  myNetBalancePaise: number
  version: number
  createdAt: string
}

export type MemberBalance = {
  userId: number
  name: string
  email: string
  role: string
  upiId: string | null
  netBalancePaise: number
}

export type SimplifiedTransfer = {
  fromUserId: number
  fromName: string
  toUserId: number
  toName: string
  toUpiId: string | null
  amountPaise: number
  upiDeepLink: string | null
}

export type LedgerEntry = {
  id: number
  userId: number
  userName: string
  amountPaise: number
}

export type LedgerTx = {
  id: number
  type: 'EXPENSE' | 'SETTLEMENT' | 'REVERSAL'
  description: string
  totalPaise: number
  splitType: string
  category: string
  reversedTxId: number | null
  alreadyReversed: boolean
  createdByName: string
  createdAt: string
  entries: LedgerEntry[]
}

export type CategorySpend = {
  category: string
  totalPaise: number
}

export type AuditProof = {
  balanced: boolean
  totalCreditsPaise: number
  totalDebitsPaise: number
  netSumPaise: number
  totalEntries: number
  ledgerVersion: number
}

export type GroupDashboard = {
  id: number
  name: string
  currency: string
  myRole: string
  version: number
  totalSpendPaise: number
  naiveTransferCount: number
  simplifiedTransferCount: number
  members: MemberBalance[]
  simplifiedTransfers: SimplifiedTransfer[]
  categoryBreakdown: CategorySpend[]
  transactions: LedgerTx[]
  auditProof: AuditProof
}

export type SplitInput = {
  userId: number
  exactPaise?: number
  percentage?: number
}

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'))
  return match ? decodeURIComponent(match[1]) : null
}

async function getCsrf(): Promise<{ headerName: string; token: string }> {
  const res = await fetch(`${API_BASE}/api/v1/auth/csrf`, { credentials: 'include' })
  if (!res.ok) throw new Error('Unable to fetch CSRF token')
  return res.json()
}

export async function api<T>(
  path: string,
  options: RequestInit & { idempotencyKey?: string } = {},
): Promise<T> {
  const method = (options.method ?? 'GET').toUpperCase()
  const headers = new Headers(options.headers)
  headers.set('Accept', 'application/json')
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  if (options.idempotencyKey) {
    headers.set('Idempotency-Key', options.idempotencyKey)
  }
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const cookieToken = readCookie('XSRF-TOKEN')
    if (cookieToken) {
      headers.set('X-XSRF-TOKEN', cookieToken)
    } else {
      const csrf = await getCsrf()
      headers.set(csrf.headerName, csrf.token)
    }
  }
  const res = await fetch(`${API_BASE}${path}`, {
    ...options,
    method,
    headers,
    credentials: 'include',
  })
  const text = await res.text()
  if (!res.ok) {
    try {
      const parsed = JSON.parse(text) as { error?: string; message?: string }
      throw new Error(parsed.error || parsed.message || `HTTP ${res.status}`)
    } catch (e) {
      if (e instanceof Error && !e.message.startsWith('Unexpected')) throw e
      throw new Error(text || `HTTP ${res.status}`)
    }
  }
  if (!text) return undefined as T
  return JSON.parse(text) as T
}

export const authApi = {
  me: () => api<User>('/api/v1/auth/me'),
  register: (body: { name: string; email: string; password: string; upiId?: string }) =>
    api<User>('/api/v1/auth/register', { method: 'POST', body: JSON.stringify(body) }),
  login: (body: { email: string; password: string }) =>
    api<User>('/api/v1/auth/login', { method: 'POST', body: JSON.stringify(body) }),
  logout: () => api<{ message: string }>('/api/v1/auth/logout', { method: 'POST' }),
  updateUpi: (upiId: string) =>
    api<User>('/api/v1/auth/me/upi', { method: 'PATCH', body: JSON.stringify({ upiId }) }),
  demoLogin: () => api<User>('/api/v1/auth/demo', { method: 'POST' }),
}

export const ledgerApi = {
  listGroups: () => api<GroupSummary[]>('/api/v1/groups'),
  createGroup: (name: string) =>
    api<GroupSummary>('/api/v1/groups', { method: 'POST', body: JSON.stringify({ name, currency: 'INR' }) }),
  getDashboard: (groupId: number) => api<GroupDashboard>(`/api/v1/groups/${groupId}`),
  addMember: (groupId: number, email: string) =>
    api<MemberBalance>(`/api/v1/groups/${groupId}/members`, { method: 'POST', body: JSON.stringify({ email }) }),
  removeMember: (groupId: number, userId: number) =>
    api<void>(`/api/v1/groups/${groupId}/members/${userId}`, { method: 'DELETE' }),
  addExpense: (
    groupId: number,
    body: {
      description: string
      totalPaise: number
      paidByUserId: number
      splitType: 'EQUAL' | 'EXACT' | 'PERCENTAGE'
      category: string
      splits: SplitInput[]
    },
    idempotencyKey: string,
  ) =>
    api<LedgerTx>(`/api/v1/groups/${groupId}/expenses`, {
      method: 'POST',
      body: JSON.stringify(body),
      idempotencyKey,
    }),
  settle: (
    groupId: number,
    body: { fromUserId: number; toUserId: number; amountPaise: number; note?: string },
    idempotencyKey: string,
  ) =>
    api<LedgerTx>(`/api/v1/groups/${groupId}/settlements`, {
      method: 'POST',
      body: JSON.stringify(body),
      idempotencyKey,
    }),
  reverseTx: (groupId: number, txId: number) =>
    api<LedgerTx>(`/api/v1/groups/${groupId}/transactions/${txId}/reverse`, { method: 'POST' }),
  csvUrl: (groupId: number) => `${API_BASE}/api/v1/groups/${groupId}/export-csv`,
  streamUrl: (groupId: number) => `${API_BASE}/api/v1/groups/${groupId}/stream`,
}

export function formatInr(paise: number): string {
  const sign = paise < 0 ? '-' : ''
  const abs = Math.abs(paise) / 100
  return `${sign}₹${abs.toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}
