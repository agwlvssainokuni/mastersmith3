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
import { vi } from 'vitest'
import type { User } from '../api/client'

export interface Sent {
  method: string
  path: string
  body: unknown
  token: string | null
}

export type Handler = (request: Sent) => { status: number; body?: unknown } | undefined

export const USER: User = {
  id: 1,
  email: 'hanako@example.com',
  displayName: '佐藤 花子',
  admin: false,
  language: 'ja',
  theme: 'light',
  fontSize: 'md',
  timeZone: 'Asia/Tokyo',
}

export function problem(status: number, code: string, extra: object = {}) {
  return { status, body: { title: code, detail: `${code} の説明`, status, code, ...extra } }
}

/** fetch の代わりに答える。答えを決めていない要求は 404 にする。送った要求を順に返す。 */
export function fakeApi(handler: Handler): Sent[] {
  const sent: Sent[] = []
  vi.stubGlobal('fetch', async (path: string, init: RequestInit = {}) => {
    const headers = new Headers(init.headers)
    const request: Sent = {
      method: init.method ?? 'GET',
      path,
      body:
        typeof init.body === 'string' && headers.get('Content-Type') === 'application/json'
          ? JSON.parse(init.body)
          : init.body,
      token: headers.get('Authorization')?.replace('Bearer ', '') ?? null,
    }
    sent.push(request)
    const { status, body } = handler(request) ?? problem(404, 'NOT_FOUND')
    return new Response(body === undefined ? null : JSON.stringify(body), { status })
  })
  return sent
}
