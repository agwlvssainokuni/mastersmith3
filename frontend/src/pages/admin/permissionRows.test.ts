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

import { describe, expect, it } from 'vitest'
import type { PermissionSchema } from '../../api/types'
import { rowId, scopeAt, visibleRows } from './permissionRows'

const none = { value: 'NONE', level: null } as const
const label = (ja: string, en = '') => ({ ja, en })
const column = {
  name: 'id',
  label: label('番号'),
  type: 'bigint',
  primaryKey: true,
  foreignKey: false,
  main: null,
  effective: none,
}
const table = (name: string, ja = '') => ({
  name,
  label: label(ja, name),
  view: false,
  main: null,
  create: null,
  delete: null,
  effective: none,
  effectiveCreate: { ...none, value: 'DENY' as const },
  effectiveDelete: { ...none, value: 'DENY' as const },
  columns: [column],
})
const TREE: PermissionSchema[] = [
  { ...table('sales'), tables: [table('customers', '顧客'), table('orders')] },
  { ...table('hr'), tables: [table('customers')] },
]
const rows = (keyword: string, closed: string[] = [], opened: string[] = []) =>
  visibleRows(TREE, { keyword, closed: new Set(closed), opened: new Set(opened), language: 'ja' })
const names = (...parameters: Parameters<typeof rows>) => rows(...parameters).map((row) => row.name)

describe('権限の木で見える行', () => {
  it('スキーマは開き、テーブルは閉じて始まる', () => {
    expect(names('')).toEqual(['sales', 'customers', 'orders', 'hr', 'customers'])
  })

  it('表示名でも絞り込め、当たるものの無いスキーマは出さない', () => {
    expect(names('顧客')).toEqual(['sales', 'customers'])
  })

  it('表示名は、名前と違うときだけ添える', () => {
    expect(rows('').map((row) => row.label)).toEqual([null, '顧客', null, null, null])
  })

  it('同じ名前のテーブルがあっても、開くのは片方だけ', () => {
    const id = rowId({ schema: 'hr', table: 'customers', column: null })
    expect(names('customers', [], [id])).toEqual(['sales', 'customers', 'hr', 'customers', 'id'])
  })

  it('名前に点が入っていても、別の行として見分ける', () => {
    expect(rowId({ schema: 'a.b', table: 'c', column: null })).not.toBe(
      rowId({ schema: 'a', table: 'b.c', column: null }),
    )
  })
})

it('実効の値を決めた設定の、対象の名前を出す', () => {
  const scope = { schema: 'sales', table: 'orders', column: 'price' }
  expect(scopeAt(scope, 'SCHEMA')).toBe('sales')
  expect(scopeAt(scope, 'TABLE')).toBe('sales.orders')
  expect(scopeAt(scope, 'COLUMN')).toBe('sales.orders.price')
})
