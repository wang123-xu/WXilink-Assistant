export type Mode = 'TRAVEL' | 'KNOWLEDGE' | 'CHAT' | 'CITY' | 'CITY_GUIDE'

export interface User {
  id: string | number
  username: string
  role: string
}

export interface Conversation {
  id: string | number
  title: string
  mode: Mode
  updatedAt: string
  citySlug?: string | null
  cityName?: string | null
}

export type CityGuideStatus = 'READY' | 'UNCONFIGURED' | 'FAILED'

export interface CitySummary {
  slug: string
  name: string
  landmark: string
  summary: string
  knowledgeStatus: 'READY' | 'PENDING' | 'FAILED' | 'UNCONFIGURED'
}

export interface CityDetail extends CitySummary {
  sections: { topic: string; items: { title: string; text: string; sourceTitle: string; sourceUrl: string; verifiedAt: string }[] }[]
}

export interface Citation {
  id: string | number
  title: string
  excerpt: string
  location?: string | null
  sourceUrl?: string | null
}

export interface Plan {
  destination: string
  summary: string
  days: { day: number; title: string; activities: string[] }[]
  budget: { item: string; estimatedCny: number }[]
  totalEstimatedCny: number
  railSummary?: string | null
  budgetContext?: {
    amountCents?: number | null
    people: number
    perPerson: boolean
    hardCap: boolean
    choice?: string | null
    railCents?: number | null
    remainingCents?: number | null
    deficitCents: number
  } | null
}

export interface Message {
  id: string | number
  role: string
  content: string
  citations?: Citation[] | null
  plan?: Plan | null
  travel?: { phase: string; options: string[] } | null
}

export interface ConversationDetail extends Omit<Conversation, 'updatedAt'> {
  messages: Message[]
}

export type BindingStatus = 'UNBOUND' | 'WAITING' | 'SCANNED' | 'ONLINE' | 'OFFLINE' | 'EXPIRED'

export interface Binding {
  status: BindingStatus
  qrContent?: string | null
}

export interface KnowledgeDocument {
  id: string | number
  title: string
  status: 'QUEUED' | 'PROCESSING' | 'READY' | 'FAILED'
  error?: string | null
  updatedAt: string
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

interface CsrfToken {
  headerName: string
  token: string
}

const apiRoot = /^\/admin(?:\/|$)/.test(window.location.pathname) ? '/admin/api' : '/api'
let csrfRequest: Promise<CsrfToken> | undefined

export function resetCsrf() {
  csrfRequest = undefined
}

function csrf() {
  csrfRequest ??= fetch(`${apiRoot}/auth/csrf`, { credentials: 'same-origin' })
    .then(readJson<CsrfToken>)
    .catch((error) => {
      resetCsrf()
      throw error
    })
  return csrfRequest
}

async function send(path: string, init: RequestInit = {}) {
  const method = init.method ?? 'GET'
  const headers = new Headers(init.headers)
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  if (['POST', 'DELETE'].includes(method)) {
    const token = await csrf()
    headers.set(token.headerName, token.token)
  }
  return fetch(`${apiRoot}${path}`, { ...init, method, headers, credentials: 'same-origin' })
}

async function checkResponse(response: Response) {
  if (response.ok) return response
  const body = await response.json().catch(() => undefined)
  if (response.status === 403) resetCsrf()
  throw new ApiError(response.status, body?.message || `请求失败（${response.status}）`)
}

async function readJson<T>(response: Response): Promise<T> {
  await checkResponse(response)
  if (response.status === 204 || response.headers.get('content-length') === '0') return undefined as T
  const body = await response.text()
  return body ? JSON.parse(body) as T : undefined as T
}

export function api<T = void>(path: string, init?: RequestInit): Promise<T> {
  return send(path, init).then(readJson<T>)
}

export function post<T = void>(path: string, body?: unknown): Promise<T> {
  return api<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })
}

export async function streamTurn(
  id: Conversation['id'],
  data: { content: string; requestId: string; replyTo?: string },
  onDelta: (text: string) => void,
  signal?: AbortSignal,
): Promise<Message> {
  const response = await send(`/conversations/${encodeURIComponent(id)}/turns`, {
    method: 'POST',
    headers: { Accept: 'text/event-stream' },
    body: JSON.stringify(data),
    signal,
  }).then(checkResponse)
  if (!response.body) throw new Error('服务未返回回复流。')

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let message: Message | undefined

  function readEvent(block: string) {
    let event = ''
    const lines: string[] = []
    for (const line of block.split(/\r?\n/)) {
      if (line.startsWith('event:')) event = line.slice(6).trim()
      if (line.startsWith('data:')) lines.push(line.slice(5).replace(/^ /, ''))
    }
    if (!lines.length) return
    const payload = JSON.parse(lines.join('\n'))
    if (event === 'delta' && typeof payload.text === 'string') onDelta(payload.text)
    if (event === 'done') message = payload.message
    if (event === 'error') throw new Error(payload.message || '生成回复失败。')
  }

  try {
    while (!message) {
      const { value, done } = await reader.read()
      buffer += decoder.decode(value, { stream: !done })
      const events = buffer.split(/\r?\n\r?\n/)
      buffer = events.pop() ?? ''
      for (const event of events) readEvent(event)
      if (done) {
        if (buffer.trim()) readEvent(buffer)
        break
      }
    }
  } finally {
    await reader.cancel().catch(() => undefined)
    reader.releaseLock()
  }

  if (!message) throw new Error('回复连接已中断，请重试。')
  return message
}

export function errorText(error: unknown) {
  if (error instanceof TypeError) return '暂时无法连接服务，请稍后重试。'
  return error instanceof Error ? error.message : '操作失败，请重试。'
}
