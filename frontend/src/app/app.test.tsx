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
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, expect, it, vi } from 'vitest'
import type { DslRevision, Navigation, RowPage, TableDefinition } from '../api/types'
import { fakeApi, problem, USER, type Handler } from '../test/fakeApi'
import { testColumn } from '../test/testColumn'

const label = (ja: string, en: string) => ({ ja, en })
const DEFINITION: TableDefinition = {
  version: 'v1',
  schema: 'sales',
  name: 'orders',
  label: label('注文', 'Orders'),
  view: false,
  open: null,
  create: null,
  update: null,
  delete: null,
  defaultSort: [],
  columns: [
    testColumn('id', {
      valueType: 'INTEGER',
      formPart: 'number',
      primaryKey: true,
      nullable: false,
      operators: ['EQ', 'NE', 'IN'],
      update: 'PRIMARY_KEY',
    }),
    testColumn('note', {
      label: label('備考', ''),
      search: { operator: 'CONTAINS', defaultValue: null, collapsed: false },
    }),
    testColumn('status', {
      formPart: 'select',
      label: label('状態', 'Status'),
      search: { operator: 'EQUALS', defaultValue: null, collapsed: false },
      options: [
        { value: 'NEW', label: label('新規', 'New') },
        { value: 'DONE', label: label('完了', 'Done') },
      ],
    }),
    testColumn('at', { valueType: 'DATETIME_TZ', formPart: 'datetime' }),
  ],
}
const ROWS: RowPage = {
  items: [
    {
      key: { id: '1' },
      rowVersion: 'r1',
      values: { id: '1', note: null, status: 'NEW', at: '2026-12-27T00:30:00Z' },
      truncated: [],
    },
    { key: { id: '2' }, rowVersion: 'r2', values: { id: '2', note: '', status: 'DONE', at: null }, truncated: [] },
  ],
  page: 1,
  size: 50,
  total: 120,
  definitionVersion: 'v1',
}

const ROLES = [
  { id: 1, name: '受注担当' },
  { id: 2, name: '閲覧だけ' },
]
const menuItem = (ja: string, name: string) => ({
  label: label(ja, ''),
  icon: null,
  table: { schema: 'sales', name },
  items: [],
})
const NAVIGATION: Navigation = {
  reason: null,
  items: [
    {
      label: label('販売', ''),
      icon: null,
      table: null,
      items: [menuItem('注文', 'orders'), menuItem('顧客', 'customers')],
    },
  ],
}

let password = ''
const server: Handler = ({ path, body }) => {
  switch (path) {
    case '/api/auth/session/refresh':
      return problem(401, 'REFRESH_FAILED')
    case '/api/auth/login':
      password = (body as { password: string }).password
      return password === 'correct'
        ? { status: 200, body: { accessToken: 'token', user: USER } }
        : problem(401, 'AUTHENTICATION_FAILED')
    case '/api/public-settings':
      return {
        status: 200,
        body: { passwordMinLength: 12, mailAvailable: true, appearance: { brand: 'green', fontFamily: 'sans' } },
      }
    case '/api/me/work-role':
      return { status: 200, body: { current: ROLES[0], roles: ROLES } }
    case '/api/me/navigation':
      return { status: 200, body: NAVIGATION }
    case '/api/records/definition':
      return { status: 200, body: DEFINITION }
    case '/api/records/search':
      return { status: 200, body: ROWS }
    default:
      return undefined
  }
}

/** ログインの状態を引き継がないよう、アプリごと読み込み直す */
async function open(url: string, handler: Handler = server) {
  window.history.replaceState(null, '', url)
  const sent = fakeApi(handler)
  const { startSession } = await import('../api/client')
  const { App } = await import('./App')
  void startSession()
  render(<App />)
  return sent
}

beforeEach(() => {
  vi.resetModules()
  vi.stubGlobal('matchMedia', () => ({ matches: false, addEventListener() {}, removeEventListener() {} }))
})

const URL_ORDERS = '/data/sales/orders'

it('共有された URL を開くと、ログインの後に同じ画面が出る（UI-042）', async () => {
  const user = userEvent.setup()
  const sent = await open(`${URL_ORDERS}?sort=note&dir=desc&page=2`)

  await user.type(await screen.findByLabelText('メールアドレス'), 'hanako@example.com')
  await user.type(screen.getByLabelText('パスワード'), 'wrong')
  await user.click(screen.getByRole('button', { name: 'ログイン' }))
  expect(await screen.findByText('AUTHENTICATION_FAILED の説明')).toBeInstanceOf(HTMLElement)
  expect(screen.getByLabelText<HTMLInputElement>('パスワード').value).toBe('')

  await user.type(screen.getByLabelText('パスワード'), 'correct')
  await user.click(screen.getByRole('button', { name: 'ログイン' }))

  const table = await screen.findByRole('table', { name: '注文 の行' })
  expect(window.location.search).toBe('?sort=note&dir=desc&page=2')
  expect(sent.findLast((request) => request.path.endsWith('/records/search'))?.body).toEqual({
    schema: 'sales',
    table: 'orders',
    conditions: [],
    sort: [{ column: 'note', descending: true }],
    page: 2,
    size: 50,
  })
  expect(within(table).getAllByText('NULL')).toHaveLength(2)
  expect(within(table).getByText('（空の文字）')).toBeInstanceOf(HTMLElement)
  // USER のタイムゾーン（Asia/Tokyo）で出す
  expect(within(table).getByText('2026-12-27 09:30:00')).toBeInstanceOf(HTMLElement)
})

const signedIn =
  (admin: boolean, extra: Handler = () => undefined): Handler =>
  (request) =>
    extra(request) ??
    (request.path === '/api/auth/session/refresh'
      ? { status: 200, body: { accessToken: 'token', user: { ...USER, admin } } }
      : server(request))

it('列の見出しを押すたびに、昇順・降順・DSL で決めた並びの順に変わる', async () => {
  const user = userEvent.setup()
  await open(URL_ORDERS, signedIn(false))
  const press = async () => user.click(await screen.findByRole('button', { name: /^備考 ?note/ }))

  await press()
  expect(window.location.search).toBe('?sort=note')
  await press()
  expect(window.location.search).toBe('?sort=note&dir=desc')
  await press()
  expect(window.location.search).toBe('')
})

it('管理者でなければ、管理のメニューも画面も出さない', async () => {
  await open('/admin/dsl', signedIn(false))

  expect(await screen.findByRole('heading', { name: '画面が見つかりません' })).toBeInstanceOf(HTMLElement)
  expect(screen.queryByText('管理')).toBeNull()
})

it('使えるロールが無いときは、管理者に頼むよう案内する（UI-004）', async () => {
  await open(
    '/',
    signedIn(false, ({ path }) => {
      if (path === '/api/me/work-role') return { status: 200, body: { current: null, roles: [] } }
      return path === '/api/me/navigation' ? { status: 200, body: { reason: 'NO_ROLE', items: [] } } : undefined
    }),
  )

  expect(await screen.findByText('使えるロールがありません')).toBeInstanceOf(HTMLElement)
  expect(screen.queryByRole('button', { name: 'ロールの画面へ' })).toBeNull()
  expect(screen.queryByRole('link', { name: '注文' })).toBeNull()
})

it('一覧を読めなかったら、理由と「もう一度」を出す', async () => {
  const user = userEvent.setup()
  let broken = true
  await open(
    URL_ORDERS,
    signedIn(false, ({ path }) =>
      broken && path.endsWith('/records/search')
        ? problem(503, 'TARGET_DB_UNAVAILABLE', { traceId: 'abc' })
        : undefined,
    ),
  )

  expect(await screen.findByText('番号: abc')).toBeInstanceOf(HTMLElement)
  broken = false
  await user.click(screen.getByRole('button', { name: 'もう一度' }))

  expect(await screen.findByRole('table', { name: '注文 の行' })).toBeInstanceOf(HTMLElement)
})

it('招待のリンクから登録すると、メールアドレスの入ったログインの画面へ移る（USR-014）', async () => {
  const user = userEvent.setup()
  let attempts = 0
  const sent = await open('/register#token=abc123', (request) => {
    if (request.path === '/api/registration/verify') {
      return { status: 200, body: { email: 'jiro@example.com', language: 'en' } }
    }
    if (request.path === '/api/registration/complete') {
      return attempts++ === 0
        ? problem(400, 'VALIDATION_FAILED', { fieldErrors: [{ field: 'password', reason: 'TOO_COMMON' }] })
        : { status: 204 }
    }
    return server(request)
  })

  // 招待の言語で出し、アドレス欄からトークンを消す
  await user.type(await screen.findByLabelText(/^Name/), 'Jiro')
  expect(window.location.hash).toBe('')
  await user.type(screen.getByLabelText(/^Password/), 'password1234')
  await user.type(screen.getByLabelText(/^Confirm/), 'password1234')
  await user.click(screen.getByRole('button', { name: 'Register' }))
  expect(await screen.findByText('Commonly used passwords are not allowed.')).toBeInstanceOf(HTMLElement)
  await user.click(screen.getByRole('button', { name: 'Register' }))

  expect(await screen.findByText('Your registration is complete. Sign in to continue.')).toBeInstanceOf(HTMLElement)
  expect(screen.getByLabelText<HTMLInputElement>('Email address').value).toBe('jiro@example.com')
  expect(sent.findLast((request) => request.path === '/api/registration/complete')?.body).toEqual({
    token: 'abc123',
    displayName: 'Jiro',
    password: 'password1234',
    passwordConfirmation: 'password1234',
    language: 'en',
  })
})

it('使えないリンクでは、入力欄を出さずに理由を伝える', async () => {
  await open('/password-reset#token=used', (request) =>
    request.path === '/api/password-reset/verify' ? problem(404, 'NOT_FOUND') : server(request),
  )

  expect(await screen.findByText('このリンクは使えません')).toBeInstanceOf(HTMLElement)
  expect(screen.queryByRole('button', { name: 'パスワードを変える' })).toBeNull()
})

it('保存してある言語とテーマで表示し、変えると保存する（USR-030）', async () => {
  const user = userEvent.setup()
  const saved = { ...USER, language: 'en' as const, theme: 'dark' as const }
  const sent = await open('/', (request) => {
    if (request.path === '/api/auth/session/refresh')
      return { status: 200, body: { accessToken: 'token', user: saved } }
    if (request.path === '/api/me/preferences') return { status: 200, body: { ...saved, ...(request.body as object) } }
    return server(request)
  })

  expect(await screen.findByRole('heading', { name: 'Home' })).toBeInstanceOf(HTMLElement)
  expect(document.documentElement.dataset['theme']).toBe('dark')
  await user.click(screen.getByRole('button', { name: 'Menu of 佐藤 花子' }))
  await user.click(screen.getByRole('menuitem', { name: '日本語' }))

  expect(await screen.findByRole('heading', { name: 'ホーム' })).toBeInstanceOf(HTMLElement)
  // 変えた項目だけを送る。別の端末で変えた値を、古い値に戻さないため
  expect(sent.find((request) => request.method === 'PUT')?.body).toEqual({ language: 'ja' })
})

const applied = (sent: { path: string; body: unknown }[]) =>
  sent.filter((request) => request.path.endsWith('/records/apply')).map((request) => request.body)

it('変えたセルだけを、読んだときの版を付けて反映し、断られたらセルに理由を出す（REC-020〜023）', async () => {
  const user = userEvent.setup()
  let attempts = 0
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      if (!path.endsWith('/records/apply')) return undefined
      return attempts++ === 0
        ? problem(400, 'VALIDATION_FAILED', {
            rowErrors: [{ index: 0, column: 'note', reason: 'TOO_LONG', current: null }],
          })
        : { status: 200, body: { created: 1, updated: 1, deleted: 1 } }
    }),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })
  const [first, second] = within(table).getAllByRole('row').slice(1) as [HTMLElement, HTMLElement]

  // NULL のセルを開いて閉じただけでは、変えたことにならない
  await user.click(within(first).getByRole('button', { name: /備考を編集/ }))
  await user.keyboard('{Enter}')
  expect(screen.queryByText(/^未反映/)).toBeNull()

  await user.click(within(first).getByRole('button', { name: /備考を編集/ }))
  await user.type(within(first).getByRole('textbox', { name: '備考' }), 'abc{Enter}')
  await user.click(within(first).getByRole('button', { name: /状態を編集/ }))
  await user.selectOptions(within(first).getByRole('combobox', { name: '状態' }), '完了')
  await user.click(within(second).getByRole('button', { name: '削除' }))
  await user.click(screen.getByRole('button', { name: '行を追加' }))
  const added = await screen.findByRole('dialog', { name: '新しい行' })
  await user.type(within(added).getByRole('textbox', { name: '備考' }), 'new')
  await user.click(within(added).getByRole('button', { name: '未反映の変更に入れる' }))
  expect(screen.getByText('未反映: 追加 1・変更 1・削除 1')).toBeInstanceOf(HTMLElement)

  await user.click(screen.getByRole('button', { name: '反映する' }))
  await user.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: '反映する' }))
  expect(applied(sent)[0]).toEqual({
    schema: 'sales',
    table: 'orders',
    definitionVersion: 'v1',
    changes: [
      { operation: 'DELETE', key: { id: '2' }, rowVersion: 'r2', values: {} },
      { operation: 'UPDATE', key: { id: '1' }, rowVersion: 'r1', values: { note: 'abc', status: 'DONE' } },
      { operation: 'CREATE', values: { note: 'new' } },
    ],
  })
  // 番号 0 は、削除する行のこと
  expect(await screen.findByText('1 行に誤りがあり、反映できませんでした')).toBeInstanceOf(HTMLElement)
  expect(within(second).getByText('長すぎます。')).toBeInstanceOf(HTMLElement)

  await user.click(screen.getByRole('button', { name: '反映する' }))
  await user.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: '反映する' }))
  expect(await screen.findByText('追加 1・変更 1・削除 1 を反映しました。')).toBeInstanceOf(HTMLElement)
  expect(screen.queryByText(/^未反映/)).toBeNull()
}, 60_000)

it('未反映の変更があると、ほかへ移る前に確かめる。並べ替えでは確かめず、変更も残る', async () => {
  const user = userEvent.setup()
  await open(URL_ORDERS, signedIn(false))
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getAllByRole('button', { name: '削除' })[0]!)

  await user.click(within(table).getByRole('button', { name: /^備考 ?note/ }))
  expect(window.location.search).toContain('sort=note')
  expect(screen.getByText('未反映: 追加 0・変更 0・削除 1')).toBeInstanceOf(HTMLElement)

  await user.click(screen.getByRole('link', { name: 'ホーム' }))
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'とどまる' }))
  expect(window.location.pathname).toBe(URL_ORDERS)

  // ログアウトでも確かめる
  await user.click(screen.getByRole('button', { name: '佐藤 花子 のメニュー' }))
  await user.click(screen.getByRole('menuitem', { name: 'ログアウト' }))
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: '捨てて移る' }))
  await vi.waitFor(() => expect(window.location.pathname).toBe('/logout'))
}, 60_000)

interface SearchBody {
  conditions: { column: string; operator: string; values: string[] }[]
}
const searched = (sent: { path: string; body: unknown }[]) =>
  sent.filter((request) => request.path === '/api/records/search').map((request) => request.body as SearchBody)

it('DSL の検索の欄と足した条件で絞り、1つずつ外せる。誤りはどの条件かを示す（REC-010・REC-011）', async () => {
  const user = userEvent.setup()
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path, body }) => {
      if (path !== '/api/records/search') return undefined
      const index = (body as SearchBody).conditions.findIndex(({ column }) => column === 'id')
      return index < 0
        ? undefined
        : problem(400, 'VALIDATION_FAILED', {
            fieldErrors: [{ field: `conditions[${index}].values`, reason: 'INVALID_FORMAT' }],
          })
    }),
  )
  await screen.findByRole('table', { name: '注文 の行' })
  await user.type(screen.getByRole('textbox', { name: '備考' }), 'abc')
  await user.selectOptions(screen.getByRole('combobox', { name: '状態' }), '新規')
  await user.click(screen.getByRole('button', { name: '＋ 条件を足す' }))
  await user.selectOptions(screen.getByRole('combobox', { name: '列' }), 'id')
  await user.type(screen.getByRole('textbox', { name: '値' }), 'x')
  expect(searched(sent)).toHaveLength(1)
  await user.click(screen.getByRole('button', { name: '検索する' }))

  expect(await screen.findByText('条件に誤りがあります')).toBeInstanceOf(HTMLElement)
  expect(searched(sent).at(-1)?.conditions).toEqual([
    { column: 'note', operator: 'CONTAINS', values: ['abc'] },
    { column: 'status', operator: 'EQ', values: ['NEW'] },
    { column: 'id', operator: 'EQ', values: ['x'] },
  ])
  expect(screen.getByText(/^id 等しい x/).textContent).toContain('正しい形で入力してください。')
  expect(screen.getByRole<HTMLInputElement>('textbox', { name: '値' }).value).toBe('x')

  await user.click(screen.getByRole('button', { name: '「id」の条件を外す' }))
  expect(await screen.findByRole('table', { name: '注文 の行' })).toBeInstanceOf(HTMLElement)
  expect(searched(sent).at(-1)?.conditions).toHaveLength(2)
}, 60_000)

it('参照の列は、選択肢から選び、検索しても選べる（REC-031・REC-032）', async () => {
  const user = userEvent.setup()
  const reference = {
    label: label('顧客', ''),
    search: [{ name: 'name', label: label('顧客名', ''), valueType: 'STRING' as const, operator: 'CONTAINS' as const }],
  }
  const definition: TableDefinition = {
    ...DEFINITION,
    columns: [
      DEFINITION.columns[0]!,
      testColumn('region', { formPart: 'select', reference: { ...reference, source: 'REFERENCE' } }),
      testColumn('customer', { formPart: 'lookup', reference: { ...reference, source: 'LOOKUP' } }),
    ],
  }
  const row = {
    key: { id: '1' },
    rowVersion: 'r1',
    values: { id: '1', region: 'JP', customer: 'C001' },
    truncated: [],
  }
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      switch (path) {
        case '/api/records/definition':
          return { status: 200, body: definition }
        case '/api/records/search':
          return { status: 200, body: { ...ROWS, items: [row], total: 1 } }
        case '/api/records/references/options':
          return {
            status: 200,
            body: {
              tooMany: false,
              items: [
                { value: 'JP', label: '日本' },
                { value: 'US', label: '米国' },
              ],
            },
          }
        case '/api/records/references/search':
          return {
            status: 200,
            body: {
              columns: [
                { name: 'code', label: label('', ''), valueType: 'STRING' },
                { name: 'name', label: label('顧客名', ''), valueType: 'STRING' },
              ],
              rows: [
                { value: 'C001', label: '山田商店', values: ['C001', '山田商店'] },
                { value: 'C014', label: '鈴木工業', values: ['C014', '鈴木工業'] },
              ],
              page: 1,
              hasNext: false,
            },
          }
        default:
          return undefined
      }
    }),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getByRole('button', { name: /regionを編集/ }))
  await user.selectOptions(await screen.findByRole('combobox', { name: 'region' }), 'US 米国')
  await user.click(within(table).getByRole('button', { name: /customerを編集/ }))
  await user.click(screen.getByRole('button', { name: 'customerを選ぶ' }))

  const dialog = await screen.findByRole('dialog')
  await user.type(within(dialog).getByRole('textbox', { name: '顧客名' }), '鈴木')
  await user.click(within(dialog).getByRole('button', { name: '検索する' }))
  await user.click(await within(dialog).findByRole('button', { name: 'C014 を選ぶ' }))
  expect(sent.findLast((request) => request.path.endsWith('/references/search'))?.body).toEqual({
    schema: 'sales',
    table: 'orders',
    column: 'customer',
    filters: [{ column: 'name', values: ['鈴木'] }],
    page: 1,
  })
  // どれを選んだか分かるように、見出しを添える
  expect(within(table).getByText('鈴木工業')).toBeInstanceOf(HTMLElement)

  await user.click(screen.getByRole('button', { name: '反映する' }))
  await user.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: '反映する' }))
  expect((applied(sent)[0] as { changes: unknown[] }).changes).toEqual([
    { operation: 'UPDATE', key: { id: '1' }, rowVersion: 'r1', values: { region: 'US', customer: 'C014' } },
  ])
}, 60_000)

it('詳細から1行だけを保存しても、ほかの未反映の変更は残る（REC-021）', async () => {
  const user = userEvent.setup()
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      if (path === '/api/records/get') return { status: 200, body: ROWS.items[0] }
      return path === '/api/records/apply' ? { status: 200, body: { created: 0, updated: 1, deleted: 0 } } : undefined
    }),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getAllByRole('button', { name: '削除' })[1]!)
  await user.click(within(table).getAllByRole('button', { name: '詳細' })[0]!)
  const dialog = await screen.findByRole('dialog', { name: '行の詳細: 1' })
  // 欄から離れずに、そのまま保存を押す
  await user.type(await within(dialog).findByRole('textbox', { name: '備考' }), 'abc')
  await user.click(within(dialog).getByRole('button', { name: 'この行だけ保存する' }))

  expect(await screen.findByText('行を保存しました。')).toBeInstanceOf(HTMLElement)
  expect((applied(sent)[0] as { changes: unknown[] }).changes).toEqual([
    { operation: 'UPDATE', key: { id: '1' }, rowVersion: 'r1', values: { note: 'abc' } },
  ])
  expect(screen.getByText('未反映: 追加 0・変更 0・削除 1')).toBeInstanceOf(HTMLElement)
}, 60_000)

it('値を出さない列は、一覧にも変更の一覧にも値を出さず、新しい値だけを送る（REC-005）', async () => {
  const user = userEvent.setup()
  const definition: TableDefinition = {
    ...DEFINITION,
    columns: [DEFINITION.columns[0]!, testColumn('pin', { secret: true, operators: [] })],
  }
  const row = { key: { id: '1' }, rowVersion: 'r1', values: { id: '1' }, truncated: [] }
  await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      if (path === '/api/records/definition') return { status: 200, body: definition }
      return path === '/api/records/search' ? { status: 200, body: { ...ROWS, items: [row], total: 1 } } : undefined
    }),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })
  expect(within(table).getByText('（値は出しません）')).toBeInstanceOf(HTMLElement)
  await user.click(within(table).getByRole('button', { name: /pinを編集/ }))
  const input = screen.getByLabelText<HTMLInputElement>('pin')
  expect(input.type).toBe('password')
  await user.type(input, '4649{Enter}')
  expect(within(table).getByText('（新しい値）')).toBeInstanceOf(HTMLElement)
  await user.click(screen.getByRole('button', { name: '一覧を見る' }))
  expect(within(await screen.findByRole('dialog')).getByText(/（新しい値）/)).toBeInstanceOf(HTMLElement)
  expect(document.body.textContent).not.toContain('4649')
}, 60_000)

const switchTo = async (user: ReturnType<typeof userEvent.setup>, name: string) => {
  await user.click(await screen.findByRole('button', { name: /作業ロール/ }))
  await user.click(screen.getByRole('menuitem', { name: new RegExp(name) }))
}

it('作業ロールを切り替えると、見えなくなったテーブルからホームへ移る（UI-002）', async () => {
  const user = userEvent.setup()
  let role = 1
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ method, path, body }) => {
      if (path === '/api/me/work-role') {
        if (method === 'PUT') role = (body as { roleId: number }).roleId
        return { status: 200, body: { current: ROLES[role - 1], roles: ROLES } }
      }
      return path === '/api/records/definition' && role === 2 ? problem(404, 'NOT_FOUND') : undefined
    }),
  )
  await screen.findByRole('table', { name: '注文 の行' })
  await switchTo(user, '閲覧だけ')

  expect(await screen.findByRole('heading', { name: 'ホーム' })).toBeInstanceOf(HTMLElement)
  expect(window.location.pathname).toBe('/')
  expect(sent.find((request) => request.method === 'PUT')?.body).toEqual({ roleId: 2 })
}, 60_000)

it('未反映の変更があると、作業ロールを切り替える前に確かめ、やめると元のまま（UI-002）', async () => {
  const user = userEvent.setup()
  const sent = await open(URL_ORDERS, signedIn(false))
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getAllByRole('button', { name: '削除' })[0]!)
  await switchTo(user, '閲覧だけ')
  await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'とどまる' }))

  expect(sent.filter((request) => request.method === 'PUT')).toEqual([])
  expect(screen.getByText('未反映: 追加 0・変更 0・削除 1')).toBeInstanceOf(HTMLElement)
}, 60_000)

it('変えたまま別のテーブルを開こうとすると確かめ、捨てずには移れない（REC-020）', async () => {
  const user = userEvent.setup()
  await open('/data/sales/customers', signedIn(false))
  await screen.findByRole('table', { name: '注文 の行' })
  await user.click(await screen.findByRole('link', { name: '注文' }))
  await vi.waitFor(() => expect(window.location.pathname).toBe(URL_ORDERS))
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getAllByRole('button', { name: '削除' })[0]!)

  // 「戻る」で、前に見ていた別のテーブルへ
  window.history.back()
  const dialog = await screen.findByRole('alertdialog')
  await user.click(within(dialog).getByRole('button', { name: 'とどまる' }))
  await vi.waitFor(() => expect(window.location.pathname).toBe(URL_ORDERS))
  expect(screen.getByText('未反映: 追加 0・変更 0・削除 1')).toBeInstanceOf(HTMLElement)
}, 60_000)

it('見る権限だけのテーブルでは、足す・消す・直すができず、理由が分かる（UI-005）', async () => {
  const definition: TableDefinition = {
    ...DEFINITION,
    create: 'NO_PERMISSION',
    update: 'NO_PERMISSION',
    delete: 'NO_PERMISSION',
    columns: DEFINITION.columns.map((entry) => ({ ...entry, update: 'NO_PERMISSION' as const })),
  }
  await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => (path === '/api/records/definition' ? { status: 200, body: definition } : undefined)),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })

  expect(screen.getByRole<HTMLButtonElement>('button', { name: '行を追加' }).disabled).toBe(true)
  for (const button of within(table).getAllByRole<HTMLButtonElement>('button', { name: '削除' })) {
    expect(button.disabled).toBe(true)
    expect(button.title).toBe('権限が無いため')
  }
  expect(within(table).queryAllByRole('button', { name: /を編集/ })).toEqual([])
  expect(screen.getByText(/行は追加できません.*権限が無いため|権限が無いため.*追加/)).toBeInstanceOf(HTMLElement)
})

it('英語の画面では、DSL の英語の表示名を出し、無ければ日本語の名前を出す（DSL-002）', async () => {
  await open(URL_ORDERS, (request) =>
    request.path === '/api/auth/session/refresh'
      ? { status: 200, body: { accessToken: 'token', user: { ...USER, language: 'en' } } }
      : server(request),
  )
  const table = await screen.findByRole('table', { name: /Orders/ })

  expect(within(table).getByRole('columnheader', { name: /Status/ })).toBeInstanceOf(HTMLElement)
  expect(within(table).getByRole('columnheader', { name: /備考/ })).toBeInstanceOf(HTMLElement)
  expect(within(table).getByText('New')).toBeInstanceOf(HTMLElement)
  expect(within(table).queryByText('新規')).toBeNull()
})

const revision = (id: number, changes: Partial<DslRevision> = {}): DslRevision => ({
  id,
  previewId: null,
  hash: `${id}`.repeat(64),
  source: 'UPLOAD',
  submittedAt: '2026-12-27T00:30:00Z',
  submittedBy: '佐藤 花子',
  appliedAt: null,
  appliedBy: null,
  ...changes,
})

it('DSL を貼り付け、誤りの位置を見て直し、確かめてから適用する（UI-041）', async () => {
  const user = userEvent.setup()
  let submitted = false
  let done = false
  const preview = revision(2, { previewId: 'p2', source: 'PASTE' })
  const sent = await open(
    '/admin/dsl',
    signedIn(true, ({ method, path, body }) => {
      if (path === '/api/admin/dsl') {
        return {
          status: 200,
          body: {
            state: done ? 'APPLIED' : 'NOT_APPLIED',
            applied: done ? { ...preview, appliedAt: '2026-12-27T01:00:00Z', appliedBy: '佐藤 花子' } : null,
            preview: submitted && !done ? preview : null,
            droppedMenuItems: 0,
            targetConfigured: true,
          },
        }
      }
      if (path === '/api/admin/dsl/revisions') return { status: 200, body: [] }
      if (path === '/api/admin/dsl/preview?source=PASTE') {
        if (body === 'version: 2') {
          submitted = true
          return { status: 204 }
        }
        return problem(422, 'DSL_INVALID', {
          errorCount: 1,
          errors: [{ kind: 'UNSUPPORTED_VERSION', line: 1, column: 10, path: 'version', message: '版は 2 だけです。' }],
        })
      }
      if (path.startsWith('/api/admin/dsl/preview') && method === 'GET') {
        return {
          status: 200,
          body: {
            preview,
            summary: {
              tables: 1,
              views: 0,
              columns: 4,
              menus: [{ label: label('注文', ''), icon: null, table: { schema: 'sales', name: 'orders' }, items: [] }],
              missingLabels: [],
              missingLabelCount: 0,
            },
            applied: null,
            diff: [],
            warnings: [],
          },
        }
      }
      if (path === '/api/admin/dsl/apply') {
        done = true
        return { status: 204 }
      }
      return undefined
    }),
  )
  await user.click(await screen.findByRole('button', { name: '貼り付ける' }))
  await user.type(screen.getByRole('textbox'), 'version: 1')
  await user.click(screen.getByRole('button', { name: 'プレビューに置く' }))
  const errors = await screen.findByRole('table', { name: '説明' })
  expect(within(errors).getByText('1:10')).toBeInstanceOf(HTMLElement)
  expect(within(errors).getByText('版は 2 だけです。')).toBeInstanceOf(HTMLElement)

  await user.type(screen.getByRole('textbox'), '{Backspace}2')
  await user.click(screen.getByRole('button', { name: 'プレビューに置く' }))
  expect(await screen.findByText('sales.orders')).toBeInstanceOf(HTMLElement)
  expect(screen.queryByRole('table', { name: '説明' })).toBeNull()

  await user.click(screen.getByRole('button', { name: '適用する' }))
  await user.click(within(screen.getByRole('alertdialog')).getByRole('button', { name: '適用する' }))
  await vi.waitFor(() =>
    expect(sent.find((request) => request.path === '/api/admin/dsl/apply')?.body).toEqual({ previewId: 'p2' }),
  )
  expect(await screen.findByText('22222222')).toBeInstanceOf(HTMLElement)
}, 60_000)

const apply = async (user: ReturnType<typeof userEvent.setup>) => {
  await user.click(screen.getByRole('button', { name: '反映する' }))
  return screen.getByRole('alertdialog')
}

it('必ず入れる真偽は「いいえ」で始め、何も入れずに閉じた行は残さない（REC-021）', async () => {
  const user = userEvent.setup()
  const flag = testColumn('active', {
    label: label('有効', ''),
    valueType: 'BOOLEAN',
    formPart: 'checkbox',
    nullable: false,
    required: true,
  })
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      if (path === '/api/records/apply') return { status: 200, body: { created: 1, updated: 0, deleted: 0 } }
      return path === '/api/records/definition'
        ? { status: 200, body: { ...DEFINITION, columns: [...DEFINITION.columns, flag] } }
        : undefined
    }),
  )
  await user.click(await screen.findByRole('button', { name: '行を追加' }))
  let dialog = await screen.findByRole('dialog', { name: '新しい行' })
  expect(within(dialog).getByRole<HTMLInputElement>('checkbox', { name: '有効' }).checked).toBe(false)
  await user.click(within(dialog).getByRole('button', { name: '未反映の変更に入れる' }))
  expect(screen.queryByText(/^未反映/)).toBeNull()

  await user.click(screen.getByRole('button', { name: '行を追加' }))
  dialog = await screen.findByRole('dialog', { name: '新しい行' })
  await user.type(within(dialog).getByRole('textbox', { name: '備考' }), 'abc')
  await user.click(within(dialog).getByRole('button', { name: 'この行だけ保存する' }))

  expect(await screen.findByText('行を保存しました。')).toBeInstanceOf(HTMLElement)
  expect((applied(sent)[0] as { changes: unknown[] }).changes).toEqual([
    { operation: 'CREATE', values: { active: 'false', note: 'abc' } },
  ])
}, 60_000)

it('反映の応答が届かなければ、一覧を読み直し、もう一度送る前に二重になりうることを伝える（REC-023）', async () => {
  const user = userEvent.setup()
  let attempts = 0
  const sent = await open(
    URL_ORDERS,
    signedIn(false, ({ path }) => {
      if (path !== '/api/records/apply') return undefined
      return attempts++ === 0
        ? problem(503, 'RESULT_UNKNOWN')
        : { status: 200, body: { created: 0, updated: 0, deleted: 1 } }
    }),
  )
  const table = await screen.findByRole('table', { name: '注文 の行' })
  await user.click(within(table).getAllByRole('button', { name: '削除' })[0]!)
  const searches = () => sent.filter((request) => request.path === '/api/records/search').length
  const before = searches()
  await user.click(within(await apply(user)).getByRole('button', { name: '反映する' }))

  expect(await screen.findByText('保存できたか確かめられませんでした')).toBeInstanceOf(HTMLElement)
  expect(searches()).toBe(before + 1)
  expect(screen.getByText('未反映: 追加 0・変更 0・削除 1')).toBeInstanceOf(HTMLElement)

  const dialog = await apply(user)
  expect(within(dialog).getByText(/前の反映が、すでに届いているかもしれません/)).toBeInstanceOf(HTMLElement)
  await user.click(within(dialog).getByRole('button', { name: '反映する' }))
  expect(await screen.findByText('追加 0・変更 0・削除 1 を反映しました。')).toBeInstanceOf(HTMLElement)
  expect(screen.queryByText('保存できたか確かめられませんでした')).toBeNull()
}, 60_000)

it('時差つきの日時のある表では、どのタイムゾーンで出しているかを伝える（REC-003）', async () => {
  await open(URL_ORDERS, signedIn(false))
  expect(await screen.findByText(/^日時は .+（今は [+-]\d{2}:\d{2}）で表示しています。/)).toBeInstanceOf(HTMLElement)
})

it('ログインしたまま招待のリンクを開いたら、ログアウトしてから登録を続ける（USR-014）', async () => {
  const user = userEvent.setup()
  await open(
    '/register#token=abc123',
    signedIn(false, ({ path }) => {
      if (path === '/api/registration/verify')
        return { status: 200, body: { email: 'jiro@example.com', language: 'ja' } }
      return path === '/api/auth/session/logout' ? { status: 204 } : undefined
    }),
  )

  expect(await screen.findByText(/としてログインしています/)).toBeInstanceOf(HTMLElement)
  expect(screen.queryByLabelText(/^パスワード/)).toBeNull()
  await user.click(screen.getByRole('button', { name: 'ログアウトして続ける' }))

  expect(await screen.findByDisplayValue('jiro@example.com')).toBeInstanceOf(HTMLElement)
})

const member = (id: number, displayName: string, suspended = false) => ({
  id,
  displayName,
  email: `u${id}@example.com`,
  suspended,
})

it('ロールの割り当ての窓に、グループを通して持つ利用者を、外せない形で出す（ROL-003）', async () => {
  const user = userEvent.setup()
  await open(
    '/admin/roles',
    signedIn(true, ({ path }) => {
      switch (path) {
        case '/api/admin/roles':
          return { status: 200, body: [{ id: 1, name: '営業', users: 1, groups: 1 }] }
        case '/api/admin/roles/1/assignments':
          return {
            status: 200,
            body: {
              users: [member(1, '佐藤 花子', true)],
              groups: [{ id: 9, name: '東京' }],
              viaGroups: [{ user: member(2, '鈴木 次郎'), groups: ['東京'] }],
            },
          }
        case '/api/admin/user-choices':
          return { status: 200, body: [member(1, '佐藤 花子', true), member(2, '鈴木 次郎')] }
        case '/api/admin/groups':
          return { status: 200, body: [{ id: 9, name: '東京', members: 1, roles: ['営業'] }] }
        default:
          return undefined
      }
    }),
  )
  await user.click(await screen.findByRole('button', { name: /割り当て/ }))
  const dialog = await screen.findByRole('dialog')

  const via = await within(dialog).findByRole('list', { name: 'グループを通して持つ利用者' })
  expect(within(via).getByText('u2@example.com（東京）')).toBeInstanceOf(HTMLElement)
  expect(within(via).queryByRole('button')).toBeNull()
  expect(within(dialog).getByText('停止中')).toBeInstanceOf(HTMLElement)
  // 直接の割り当てとグループは外せる
  expect(within(dialog).getAllByRole('button', { name: '外す' })).toHaveLength(2)
}, 60_000)
