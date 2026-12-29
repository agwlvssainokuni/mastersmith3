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
import type { SearchOperator, ValueType } from '../../../api/types'
import { operatorsOf } from '../../../components/operators'
import { testColumn } from '../../../test/testColumn'
import {
  defaultConditions,
  fieldCondition,
  isComplete,
  nextSort,
  readFilter,
  searchColumns,
  splitConditions,
  writeFilter,
  type Filter,
} from './filter'

const search = (operator: SearchOperator, defaultValue: string | null = null) => ({
  search: { operator, defaultValue, collapsed: false },
})
const PLAIN = [testColumn('status', search('EQUALS')), testColumn('note', search('CONTAINS'))]
const WITH_DEFAULT = [...PLAIN, testColumn('ordered_on', { valueType: 'DATE', ...search('RANGE', '2026-04-01') })]
const FILTER: Filter = {
  conditions: [
    { column: 'status', operator: 'EQ', values: ['NEW'] },
    { column: 'a,b "c"', operator: 'BETWEEN', values: ['1', '&x=2'] },
    { column: 'note', operator: 'IS_NULL', values: [] },
  ],
  sort: { key: 'amount', direction: 'desc' },
}

describe('URL と絞り込み（UI-003）', () => {
  it('書いて読むと、元に戻る', () => {
    const params = writeFilter(new URLSearchParams('size=20&page=3'), FILTER, PLAIN)
    expect(readFilter(new URLSearchParams(params.toString()), PLAIN)).toEqual(FILTER)
    expect(params.get('size')).toBe('20')
    // 条件が変わったら、最初のページに戻す
    expect(params.get('page')).toBeNull()
  })

  it('壊れた条件は、無いものとする', () => {
    const params = new URLSearchParams([
      ['f', 'x'],
      ['f', '["a"]'],
      ['f', '["a","DROP"]'],
      ['f', '["a","EQ",1]'],
      ['f', '["a","EQ","1"]'],
    ])
    expect(readFilter(params, PLAIN).conditions).toEqual([{ column: 'a', operator: 'EQ', values: ['1'] }])
  })

  it('何も書いていなければ DSL の初期値を使い、外したことは覚える（REC-010）', () => {
    const initial = readFilter(new URLSearchParams(), WITH_DEFAULT)
    expect(initial.conditions).toEqual([{ column: 'ordered_on', operator: 'GE', values: ['2026-04-01'] }])
    expect(writeFilter(new URLSearchParams(), initial, WITH_DEFAULT).toString()).toBe('')

    const cleared = writeFilter(new URLSearchParams(), { conditions: [], sort: null }, WITH_DEFAULT)
    expect(cleared.toString()).toBe('all=1')
    expect(readFilter(cleared, WITH_DEFAULT).conditions).toEqual([])
  })
})

it('検索の欄で表せる条件は欄に、表せない条件と2つめは、足した条件にする', () => {
  const conditions = [
    { column: 'status', operator: 'EQ' as const, values: ['NEW'] },
    { column: 'status', operator: 'EQ' as const, values: ['DONE'] },
    { column: 'note', operator: 'IS_NULL' as const, values: [] },
    { column: 'ordered_on', operator: 'LE' as const, values: ['2026-04-30'] },
  ]
  const { fields, extra } = splitConditions(WITH_DEFAULT, conditions)
  expect([...fields]).toEqual([
    ['status', ['NEW']],
    ['ordered_on', ['', '2026-04-30']],
  ])
  expect(extra).toEqual([conditions[1], conditions[2]])
})

const column = (changes: Parameters<typeof testColumn>[1]) =>
  searchColumns([testColumn('a', { ...changes, ...search('CHOICE') })])[0]!

it('CHOICE は、選択肢か真偽ならいくつも選べ、ほかは「等しい」になる（REC-010）', () => {
  const fixed = column({ options: [{ value: 'NEW', label: { ja: '新規', en: 'New' } }] })
  expect(fieldCondition(fixed, ['NEW', 'DONE'])?.operator).toBe('IN')
  expect(fieldCondition(fixed, [])).toBeUndefined()
  expect(fieldCondition(column({ valueType: 'BOOLEAN' }), ['true'])).toEqual({
    column: 'a',
    operator: 'IN',
    values: ['true'],
  })
  expect(fieldCondition(column({ formPart: 'select' }), ['C001'])?.operator).toBe('EQ')
})

it('値を入れていない条件は使わない', () => {
  expect(isComplete({ column: 'a', operator: 'EQ', values: [''] })).toBe(false)
  expect(isComplete({ column: 'a', operator: 'BETWEEN', values: ['1', ''] })).toBe(false)
  expect(isComplete({ column: 'a', operator: 'IS_NULL', values: [] })).toBe(true)
  expect(isComplete({ column: 'a', operator: 'IN', values: ['1'] })).toBe(true)
})

it('選択肢のある列は、「等しい」から始める', () => {
  expect(operatorsOf(testColumn('a'))[0]).toBe('CONTAINS')
  expect(operatorsOf(testColumn('a', { options: [{ value: 'a', label: { ja: '', en: '' } }] }))[0]).toBe('EQ')
})

it('見出しを押すたびに、昇順・降順・DSL で決めた並びの順に変わる', () => {
  const asc = { key: 'a', direction: 'asc' } as const
  const desc = { key: 'a', direction: 'desc' } as const
  expect(nextSort(null, null, 'a')).toEqual(asc)
  expect(nextSort(asc, null, 'a')).toEqual(desc)
  expect(nextSort(desc, null, 'a')).toBeNull()
  // はじめから昇順で並んでいる列は、次が降順
  expect(nextSort(null, asc, 'a')).toEqual(desc)
  expect(nextSort(null, desc, 'a')).toEqual(asc)
})

const at = (valueType: ValueType, defaultValue: string) =>
  defaultConditions([testColumn('at', { valueType, ...search('EQUALS', defaultValue) })])

it('DSL に書いた日時の初期値は、時差が無ければ UTC とみなす', () => {
  expect(at('DATETIME_TZ', '2026-12-27T09:30:00')[0]?.values).toEqual(['2026-12-27T09:30:00Z'])
  expect(at('DATETIME_TZ', '2026-12-27T09:30:00+09:00')[0]?.values).toEqual(['2026-12-27T00:30:00Z'])
  // 時差の無い列は、書いたとおり
  expect(at('DATETIME', '2026-12-27T09:30:00')[0]?.values).toEqual(['2026-12-27T09:30:00'])
})
