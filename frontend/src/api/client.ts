/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import { currentLanguage, type Language } from '../i18n'
import { ApiError, toApiError } from './problem'

export type Method = 'GET' | 'POST' | 'PUT' | 'DELETE'

export interface User {
  id: number
  email: string
  displayName: string
  admin: boolean
  language: Language
  theme: 'light' | 'dark' | 'system'
  fontSize: 'sm' | 'md' | 'lg'
  timeZone: string | null
}

/** ログインした状態にする応答 */
export interface SessionBody {
  accessToken: string
  user: User
}

export type SessionState =
  | { status: 'starting' }
  | { status: 'unreachable'; error: ApiError }
  | { status: 'anonymous'; loggedOut: boolean }
  | { status: 'signed-in'; user: User }

// アクセストークンはメモリだけに持つ（AUT-010）
let accessToken: string | null = null
let state: SessionState = { status: 'starting' }
let refreshing: Promise<boolean> | null = null
let lastTurn: Promise<unknown> = Promise.resolve()
const listeners = new Set<() => void>()

function setState(next: SessionState): void {
  state = next
  for (const listener of listeners) listener()
}

export function getSession(): SessionState {
  return state
}

export function subscribeSession(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function acceptSession(body: SessionBody): void {
  accessToken = body.accessToken
  setState({ status: 'signed-in', user: body.user })
}

/** 自分の設定を変えた後に、画面の表示へ反映する。 */
export function updateUser(user: User): void {
  setState({ status: 'signed-in', user })
}

function forget(loggedOut: boolean): void {
  accessToken = null
  setState({ status: 'anonymous', loggedOut })
}

/** JSON にしないで、そのまま送る本文 */
class Raw {
  readonly content: string | Blob
  readonly type: string

  constructor(content: string | Blob, type: string) {
    this.content = content
    this.type = type
  }
}

function bodyOf(body: unknown): BodyInit | undefined {
  if (body === undefined || body instanceof FormData) return body
  return body instanceof Raw ? body.content : JSON.stringify(body)
}

async function send(method: Method, path: string, body: unknown, token: string | null, signal?: AbortSignal) {
  const headers: Record<string, string> = { 'Accept-Language': currentLanguage() }
  if (token !== null) headers['Authorization'] = `Bearer ${token}`
  // ファイルを送るときの Content-Type は、境界の文字を含めてブラウザが決める
  if (body !== undefined && !(body instanceof FormData)) {
    headers['Content-Type'] = body instanceof Raw ? body.type : 'application/json'
  }
  try {
    return await fetch(path, {
      method,
      headers,
      body: bodyOf(body),
      signal,
      // 更新とログアウトは、途中で画面を離れても最後まで行う。応答を捨てると、新しい Cookie を受け取れず、
      // 使い終わったトークンのままになる
      keepalive: path.startsWith('/api/auth/session/'),
    })
  } catch (cause) {
    throw ApiError.network(cause)
  }
}

async function refreshUnderLock(): Promise<boolean> {
  for (let attempt = 0; ; attempt++) {
    // 更新は順番に行う。重なりの応答（409）のときだけ、待ってからもう一度送る
    // oxlint-disable-next-line no-await-in-loop
    const response = await send('POST', '/api/auth/session/refresh', undefined, null)
    if (response.ok) {
      // oxlint-disable-next-line no-await-in-loop
      acceptSession((await response.json()) as SessionBody)
      return true
    }
    // oxlint-disable-next-line no-await-in-loop
    const error = await ApiError.from(response)
    if (error.problem.code === 'REFRESH_CONFLICT' && attempt === 0) {
      // oxlint-disable-next-line no-await-in-loop
      await new Promise((resolve) => setTimeout(resolve, 300))
      continue
    }
    if (response.status === 401) {
      forget(false)
      return false
    }
    throw error
  }
}

/**
 * 更新とログアウトを、別のタブの分も含めて1つずつ行う。
 * 重なると、ログアウトした後に更新の応答が届いて、ログインした状態に戻ってしまう。
 */
function inTurn<T>(work: () => Promise<T>): Promise<T> {
  const turn = lastTurn.then(async () => ('locks' in navigator ? navigator.locks.request('ms-refresh', work) : work()))
  lastTurn = turn.catch(() => undefined)
  return turn
}

/** トークンを更新する。同じタブでは1つにまとめ、別のタブとは順番に行う（AUT-013）。 */
function refresh(): Promise<boolean> {
  refreshing ??= inTurn(refreshUnderLock).finally(() => {
    refreshing = null
  })
  return refreshing
}

/** 画面を開いたときに、Cookie からログインを引き継ぐ。 */
export async function startSession(): Promise<void> {
  try {
    await refresh()
  } catch (error) {
    setState({ status: 'unreachable', error: toApiError(error) })
  }
}

export async function login(email: string, password: string): Promise<void> {
  const response = await send('POST', '/api/auth/login', { email, password }, null)
  if (!response.ok) throw await ApiError.from(response)
  acceptSession((await response.json()) as SessionBody)
}

export function logout(): Promise<void> {
  return inTurn(async () => {
    const response = await send('POST', '/api/auth/session/logout', undefined, null)
    if (!response.ok) throw await ApiError.from(response)
    forget(true)
  })
}

/** トークンの期限が切れていたら、更新して1回だけやり直す。 */
async function request(method: Method, path: string, body?: unknown, signal?: AbortSignal): Promise<Response> {
  const used = accessToken
  let response = await send(method, path, body, used, signal)
  if (response.status === 401) {
    const error = await ApiError.from(response)
    if (error.problem.code !== 'AUTHENTICATION_REQUIRED') throw error
    // 待っている間に、ほかの要求が更新を済ませていることがある
    const renewed = accessToken !== null && accessToken !== used
    if (!renewed && !(await refresh())) throw error
    response = await send(method, path, body, accessToken, signal)
    if (response.status === 401) forget(false)
  }
  if (!response.ok) throw await ApiError.from(response)
  return response
}

/** API を呼び、JSON の応答を返す。 */
export async function call<T>(method: Method, path: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  const response = await request(method, path, body, signal)
  const text = await response.text()
  // 204 と、中身の無い 201 には本文が無い
  return (text === '' ? undefined : JSON.parse(text)) as T
}

/** 文字かファイルを、JSON にせずにそのまま送る。 */
export async function sendText(path: string, content: string | Blob, type: string): Promise<void> {
  await request('POST', path, new Raw(content, type))
}

/** ファイルを受け取り、ブラウザに保存させる。body があれば POST で頼む。 */
export async function download(path: string, fileName: string, body?: unknown): Promise<void> {
  const response = await request(body === undefined ? 'GET' : 'POST', path, body)
  const url = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  URL.revokeObjectURL(url)
}
