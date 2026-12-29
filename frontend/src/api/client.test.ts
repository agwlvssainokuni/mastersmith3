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
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { fakeApi, problem, USER } from '../test/fakeApi'
import type * as Client from './client'

const REFRESH = '/api/auth/session/refresh'
let client: typeof Client

/** 状態をモジュールの中に持つため、テストごとに読み込み直す */
beforeEach(async () => {
  vi.resetModules()
  client = await import('./client')
})

describe('トークンの更新（AUT-013）', () => {
  it('期限切れの後に3つ同時に呼んでも、更新は1回で、3つとも成功する', async () => {
    let current = 'old'
    const sent = fakeApi(({ path, token }) => {
      if (path === '/api/auth/login') return { status: 200, body: { accessToken: 'old', user: USER } }
      if (path === REFRESH) {
        current = 'new'
        return { status: 200, body: { accessToken: 'new', user: USER } }
      }
      return token === 'new' && current === 'new'
        ? { status: 200, body: path }
        : problem(401, 'AUTHENTICATION_REQUIRED')
    })
    await client.login('a@example.com', 'x')

    const results = await Promise.all(['/api/a', '/api/b', '/api/c'].map((path) => client.call('GET', path)))

    expect(results).toEqual(['/api/a', '/api/b', '/api/c'])
    expect(sent.filter((request) => request.path === REFRESH)).toHaveLength(1)
  })

  it('更新できなければ、ログインしていない状態になる', async () => {
    fakeApi(({ path }) => (path === REFRESH ? problem(401, 'REFRESH_FAILED') : problem(401, 'AUTHENTICATION_REQUIRED')))

    await expect(client.call('GET', '/api/a')).rejects.toMatchObject({
      problem: { code: 'AUTHENTICATION_REQUIRED' },
    })
    expect(client.getSession()).toEqual({ status: 'anonymous', loggedOut: false })
  })

  it('別のタブと重なったら、待ってから1回だけやり直す', async () => {
    let count = 0
    fakeApi(() =>
      count++ === 0 ? problem(409, 'REFRESH_CONFLICT') : { status: 200, body: { accessToken: 'new', user: USER } },
    )

    await client.startSession()

    expect(count).toBe(2)
    expect(client.getSession()).toEqual({ status: 'signed-in', user: USER })
  })

  it('サーバーにつながらないときは、ログアウトした扱いにしない', async () => {
    vi.stubGlobal('fetch', () => Promise.reject(new TypeError('fetch failed')))

    await client.startSession()

    expect(client.getSession()).toMatchObject({ status: 'unreachable', error: { problem: { code: 'NETWORK' } } })
  })

  it('更新の後も 401 なら、くり返さない', async () => {
    const sent = fakeApi(({ path }) =>
      path === REFRESH
        ? { status: 200, body: { accessToken: 'new', user: USER } }
        : problem(401, 'AUTHENTICATION_REQUIRED'),
    )

    await expect(client.call('GET', '/api/a')).rejects.toThrow('AUTHENTICATION_REQUIRED')

    expect(sent).toHaveLength(3)
    expect(client.getSession().status).toBe('anonymous')
  })
})

it('更新の途中でログアウトしても、ログインした状態に戻らない（AUT-014）', async () => {
  const sent: string[] = []
  const answers: (() => void)[] = []
  vi.stubGlobal('fetch', async (path: string) => {
    sent.push(path)
    if (path !== REFRESH) return new Response(null, { status: 204 })
    await new Promise<void>((resolve) => answers.push(resolve))
    return Response.json({ accessToken: 'late', user: USER })
  })

  const starting = client.startSession()
  const leaving = client.logout()
  await vi.waitFor(() => expect(sent).toEqual([REFRESH]))
  answers[0]!()
  await Promise.all([starting, leaving])

  expect(sent).toEqual([REFRESH, '/api/auth/session/logout'])
  expect(client.getSession()).toEqual({ status: 'anonymous', loggedOut: true })
})

it('アクセストークンを、ブラウザに保存しない（AUT-010）', async () => {
  fakeApi(() => ({ status: 200, body: { accessToken: 'secret-token', user: USER } }))
  await client.login('a@example.com', 'x')

  expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('secret-token')
})
