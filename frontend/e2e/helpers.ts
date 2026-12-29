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

import { AxeBuilder } from '@axe-core/playwright'
import { expect, type APIRequestContext, type Locator, type Page } from '@playwright/test'

export const ADMIN = { email: 'admin@example.com', password: 'e2e-admin-passphrase' }

/** 画面の誤りと、CSP に止められた読み込みを見逃さない */
export function watchErrors(page: Page): string[] {
  const errors: string[] = []
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('console', (message) => {
    // API の 4xx は、入力の誤りとログインの前に出るもので、画面の誤りではない
    const expected = message.location().url.includes('/api/') && /status of (400|401|404|409|422)/.test(message.text())
    if (message.type() === 'error' && !expected) {
      errors.push(`${message.text()} ${message.location().url}`)
    }
  })
  return errors
}

export async function login(page: Page, { email, password } = ADMIN) {
  await page.getByLabel('メールアドレス').fill(email)
  await page.getByLabel('パスワード').fill(password)
  await page.getByRole('button', { name: 'ログイン' }).click()
}

export async function expectAccessible(page: Page) {
  // 表を横に送った途中では、固定した列の下に隠れかけたセルが「押す所が小さい」とされる
  await page.evaluate(() => {
    for (const grid of document.querySelectorAll('.data-grid-wrapper')) grid.scrollTo({ left: 0 })
  })
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa'])
    .analyze()
  expect(violations.map(({ id, nodes }) => ({ id, targets: nodes.map((node) => node.target) }))).toEqual([])
}

/** 未反映の変更を反映する */
export async function apply(page: Page) {
  await page.getByRole('button', { name: '反映する' }).click()
  await page.getByRole('alertdialog').getByRole('button', { name: '反映する' }).click()
}

/** 窓を、右下のボタンで閉じる */
export const closeDialog = (dialog: Locator) => dialog.getByRole('button', { name: '閉じる' }).last().click()

async function authorize(request: APIRequestContext) {
  const response = await request.post('/api/auth/login', { data: ADMIN })
  const { accessToken, user } = (await response.json()) as { accessToken: string; user: { id: number } }
  return { headers: { Authorization: `Bearer ${accessToken}` }, userId: user.id }
}

/** 言語やテーマはサーバーに残るため、前のテストが変えたものを戻す。 */
export async function resetPreferences(
  request: APIRequestContext,
  changes: { theme?: 'light' | 'dark'; language?: 'ja' | 'en' } = {},
): Promise<void> {
  const response = await request.put('/api/me/preferences', {
    headers: (await authorize(request)).headers,
    data: { displayName: ADMIN.email, language: 'ja', theme: 'light', fontSize: 'md', timeZone: '', ...changes },
  })
  expect(response.ok()).toBe(true)
}

/** アプリ全体の外観を変える。変えたテストは、必ず元に戻す */
export async function setAppearance(request: APIRequestContext, brand: string, fontFamily: string): Promise<void> {
  const response = await request.put('/api/admin/appearance', {
    headers: (await authorize(request)).headers,
    data: { brand, fontFamily },
  })
  expect(response.ok()).toBe(true)
}

/** 生成した DSL の、項目1つを書き換える。道は字下げの段に当たる */
function setItem(yaml: string, path: string[], value: string): string {
  const lines = yaml.split('\n')
  let at = -1
  for (const [depth, name] of path.entries()) {
    const start = `${'  '.repeat(depth)}${name}:`
    at = lines.findIndex((line, index) => index > at && line.startsWith(start))
    if (at < 0) throw new Error(`DSL に無い: ${path.join('.')}`)
  }
  const indent = '  '.repeat(path.length)
  const rest = lines.slice(at + 1).findIndex((line) => !line.startsWith(indent))
  lines.splice(at, rest + 1, `${'  '.repeat(path.length - 1)}${path.at(-1)}: ${value}`)
  return lines.join('\n')
}

const MENUS = `
  - label: {ja: 作業の管理, en: Work}
    icon: folder
    items:
      - {label: {ja: 作業, en: Tasks}, icon: list, table: {schema: sales, name: tasks}}
      - {label: {ja: 訪問, en: Visits}, table: {schema: sales, name: visits}}
      - {label: {ja: 覚え書き, en: Memos}, table: {schema: sales, name: memos}}
      - {label: {ja: 残りの作業, en: Open tasks}, table: {schema: sales, name: open_tasks}}
  - {label: {ja: 注文, en: Orders}, table: {schema: sales, name: orders}}
  - {label: {ja: 顧客, en: Customers}, icon: users, table: {schema: sales, name: customers}}`

const LOOKUP =
  '{source: LOOKUP, table: customers, valueColumn: code, labelColumn: name, ' +
  'lookupSearch: [{column: name, operator: CONTAINS}, {column: city, operator: CONTAINS}], ' +
  'lookupList: [{column: code, order: 1}, {column: name, order: 2}, {column: city, order: 3}]}'

const column = (table: string, name: string) => ['schemas', 'sales', 'tables', table, 'columns', name]

function customized(generated: string): string {
  const changes: [string[], string][] = [
    [['menus'], MENUS],
    [['schemas', 'sales', 'tables', 'tasks', 'label'], '{ja: 作業, en: Tasks}'],
    [[...column('tasks', 'title'), 'label'], '{ja: 題名, en: Title}'],
    [[...column('tasks', 'status'), 'label'], '{ja: 状態, en: Status}'],
    [[...column('tasks', 'status'), 'formPart'], 'select'],
    [[...column('tasks', 'status'), 'search'], '{enabled: true, operator: CHOICE, default: null, collapsed: false}'],
    [
      [...column('tasks', 'status'), 'options'],
      '{source: FIXED, items: [{value: NEW, label: {ja: 未着手, en: New}}, {value: DONE, label: {ja: 完了, en: Done}}]}',
    ],
    [[...column('tasks', 'ticket'), 'search'], '{enabled: true, operator: EQUALS, default: null, collapsed: true}'],
    [[...column('tasks', 'ticket'), 'list'], '{visible: true, order: 90, sortable: false}'],
    [
      [...column('tasks', 'owner_code'), 'options'],
      '{source: REFERENCE, table: customers, valueColumn: code, labelColumn: name}',
    ],
    [[...column('tasks', 'ticket'), 'detail'], '{visible: true}'],
    [[...column('tasks', 'body'), 'list'], '{visible: true, order: 91, width: 160, sortable: false}'],
    [
      [...column('tasks', 'points'), 'validations'],
      '[{type: max, value: 100, origin: MANUAL, message: {ja: 100 以下で入れてください, en: Enter 100 or less}}]',
    ],
    [[...column('tasks', 'pin'), 'formPart'], 'password'],
    [[...column('visits', 'customer_code'), 'formPart'], 'lookup'],
    [[...column('visits', 'customer_code'), 'options'], LOOKUP],
  ]
  let result = generated
  for (const [path, value] of changes) result = setItem(result, path, value)
  return result
}

/** 英語の画面の確かめでも使うため、英語の名前にする */
const ROLE = 'All access'

/** DSL を適用し、sales のすべてを使えるロールを管理者に割り当てる。画面の操作を確かめたいもの以外の用意に使う。 */
export async function prepare(request: APIRequestContext): Promise<void> {
  const { headers, userId } = await authorize(request)
  const send = async (method: 'GET' | 'POST' | 'PUT', path: string, data?: unknown, type = 'application/json') => {
    const response = await request.fetch(path, { method, headers: { ...headers, 'Content-Type': type }, data })
    expect(response.ok(), `${method} ${path}: ${response.status()}`).toBe(true)
    return response
  }
  await send('POST', '/api/admin/dsl/preview/generate')
  const generated = await (await send('GET', '/api/admin/dsl/preview/download')).text()
  await send('POST', '/api/admin/dsl/preview?source=PASTE', customized(generated), 'application/yaml')
  const { preview } = (await (await send('GET', '/api/admin/dsl')).json()) as { preview: { previewId: string } }
  await send('POST', '/api/admin/dsl/apply', { previewId: preview.previewId })

  const roles = async () => (await (await send('GET', '/api/admin/roles')).json()) as { id: number; name: string }[]
  let role = (await roles()).find(({ name }) => name === ROLE)
  if (!role) {
    await send('POST', '/api/admin/roles', { name: ROLE })
    role = (await roles()).find(({ name }) => name === ROLE)!
    await send('POST', `/api/admin/roles/${role.id}/assignments`, { userIds: [userId], groupIds: [] })
    for (const [field, value] of [
      ['MAIN', 'FULL'],
      ['CREATE', 'ALLOW'],
      ['DELETE', 'ALLOW'],
    ]) {
      // oxlint-disable-next-line no-await-in-loop
      await send('PUT', `/api/admin/roles/${role.id}/permissions`, { scopes: [{ schema: 'sales' }], field, value })
    }
  }
  await send('PUT', '/api/me/work-role', { roleId: role.id })
}
