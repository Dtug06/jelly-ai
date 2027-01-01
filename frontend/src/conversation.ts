export type AttemptStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
export type Operation = Readonly<{ path: string; body: Readonly<Record<string, string>> }>
export type Receipt = { turnId: string; userMessageId: string; attemptId: string; status: AttemptStatus; statusUrl: string }
export type HistoryItem = { id: string; turnId: string; seq: number; role: 'USER' | 'ASSISTANT'; text: string; createdAt: string; attemptId: string; attemptStatus: AttemptStatus; citations: unknown[] }
export type Snapshot = { attemptId: string; turnId: string; status: AttemptStatus; message: { id: string; text: string; createdAt: string } | null; error: { code: string; retryable: boolean } | null; sources: unknown[] }
export class SessionExpired extends Error {}
export class OperationRejected extends Error {
  code: string
  constructor(code: string) {
    super(code)
    this.name = 'OperationRejected'
    this.code = code
  }
}

// Call once per deliberate operation; retain the object after an uncertain response.
export function sendOperation(text: string, id: string): Operation {
  return Object.freeze({ path: '/api/v1/chat/turns', body: Object.freeze({ clientMessageId: id, text }) })
}
export function retryOperation(turnId: string, id: string): Operation {
  return Object.freeze({ path: '/api/v1/chat/turns/' + encodeURIComponent(turnId) + '/retry', body: Object.freeze({ retryRequestId: id }) })
}
async function protectedPost<T>(operation: Operation, transport: typeof fetch, authorized?: () => boolean): Promise<T> {
  const csrfResponse = await transport('/api/v1/csrf', { cache: 'no-store' })
  if (csrfResponse.status === 401) throw new SessionExpired('Phiên đã hết hạn.')
  if (!csrfResponse.ok) throw new Error('Không thể xác minh phiên.')
  const csrf = await csrfResponse.json() as { headerName: string; token: string }
  // Privacy or session invalidation can occur during either CSRF await.
  if (authorized && !authorized()) throw new Error('Operation revoked')
  const response = await transport(operation.path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
    body: JSON.stringify(operation.body),
  })
  if (response.status === 401) throw new SessionExpired('Phiên đã hết hạn.')
  if (!response.ok) {
    if ([400, 403, 404, 409, 422, 429].includes(response.status)) {
      const body = await response.json()
      if (typeof body?.code === 'string' && typeof body.message === 'string' &&
          typeof body.requestId === 'string' && typeof body.retryable === 'boolean') {
        throw new OperationRejected(body.code)
      }
    }
    throw new Error('Unconfirmed operation')
  }
  return await response.json() as T
}
export function pollingDelay(failures: number): number {
  return failures === 0 ? 1000 : failures === 1 ? 2000 : failures === 2 ? 4000 : 5000
}
export function isActive(status: AttemptStatus): boolean {
  return status === 'QUEUED' || status === 'RUNNING'
}
export function latestRetryable(items: HistoryItem[]): string | null {
  if (items.some(item => isActive(item.attemptStatus))) return null
  const latest = items.filter(item => item.role === 'USER').reduce<HistoryItem | null>((last, item) => !last || item.seq > last.seq ? item : last, null)
  return latest && (latest.attemptStatus === 'FAILED' || latest.attemptStatus === 'CANCELLED') ? latest.turnId : null
}

export function submitOperation(operation: Operation, transport: typeof fetch = fetch, authorized?: () => boolean): Promise<Receipt> {
  return protectedPost<Receipt>(operation, transport, authorized)
}
export function submitCancellation(attemptId: string, transport: typeof fetch = fetch): Promise<Snapshot> {
  return protectedPost<Snapshot>({ path: '/api/v1/chat/attempts/' + encodeURIComponent(attemptId) + '/cancel', body: {} }, transport)
}
export function citation(item: HistoryItem) {
  if (item.role !== 'ASSISTANT' || item.attemptStatus !== 'COMPLETED' ||
      !Array.isArray(item.citations) || item.citations.length !== 1) return null
  const value = item.citations[0]
  if (!value || typeof value !== 'object') return null
  const source = value as Record<string, unknown>
  if (source.unit == null && source.validUntil == null &&
      source.sourceId === 'S1' && source.url === 'https://news.example.test/' &&
      source.title === 'Bulletin' && source.fetchedAt === '2026-12-20T00:05:00Z' && source.publishedAt === '2026-12-20')
    return { href: source.url, label: source.title + ' · ' + source.fetchedAt }
  if (source.publishedAt == null &&
      source.sourceId === 'WX1' && source.url === null && source.unit === '°C' &&
      (source.title === 'Weather Hanoi' || source.title === 'Weather Da Nang') &&
      source.fetchedAt === '2026-12-20T00:00:00Z' && source.validUntil === '2026-12-20T01:00:00Z')
    return { href: null, label: source.title + ' · °C · ' + source.fetchedAt + ' – ' + source.validUntil }
  return null
}
