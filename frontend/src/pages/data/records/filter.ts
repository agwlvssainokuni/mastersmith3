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

import type { ColumnDefinition } from '../../../api/types'
import type { DataGridSort } from '../../../components/DataGrid'
import { isOperator, valueCount, type Operator } from '../../../components/operators'
import { writtenInstant } from '../../../components/value'

export interface Condition {
  column: string
  operator: Operator
  values: string[]
}

/** 使っている絞り込みと並び。URL に含める（UI-003） */
export interface Filter {
  conditions: Condition[]
  /** 見出しを押して選んだ並び。無ければ、DSL で決めた並びになる */
  sort: DataGridSort | null
}

/** 検索の欄を持つ列（REC-010） */
export interface SearchColumn extends ColumnDefinition {
  search: NonNullable<ColumnDefinition['search']>
}

export function searchColumns(columns: ColumnDefinition[]): SearchColumn[] {
  return columns.filter((column): column is SearchColumn => column.search !== null)
}

/** 選択肢から、いくつも選べる欄か。選択肢の無い CHOICE と IN は、「等しい」とみなす（REC-010） */
export function isMultiple({ search, options, valueType }: SearchColumn): boolean {
  return (search.operator === 'CHOICE' || search.operator === 'IN') && (options.length > 0 || valueType === 'BOOLEAN')
}

/** 検索の欄に入れた値を、条件にする。値が無ければ undefined */
export function fieldCondition(column: SearchColumn, values: string[]): Condition | undefined {
  const [first = '', last = ''] = values
  const condition = (operator: Operator, used: string[]) => ({ column: column.name, operator, values: used })
  if (isMultiple(column)) return values.length === 0 ? undefined : condition('IN', values)
  switch (column.search.operator) {
    case 'RANGE':
      if (first !== '' && last !== '') return condition('BETWEEN', [first, last])
      if (first !== '') return condition('GE', [first])
      return last === '' ? undefined : condition('LE', [last])
    default:
      return first === '' ? undefined : condition(column.search.operator === 'CONTAINS' ? 'CONTAINS' : 'EQ', [first])
  }
}

/** 条件が検索の欄で表せるなら、欄に入れる値。表せなければ undefined */
function fieldValues(column: SearchColumn, { operator, values }: Condition): string[] | undefined {
  const [first = '', last = ''] = values
  if (isMultiple(column)) return operator === 'IN' || operator === 'EQ' ? values : undefined
  switch (column.search.operator) {
    case 'RANGE':
      return { GE: [first, ''], LE: ['', first], BETWEEN: [first, last] }[operator as string]
    default:
      return operator === (column.search.operator === 'CONTAINS' ? 'CONTAINS' : 'EQ') ? [first] : undefined
  }
}

/** 使っている条件を、検索の欄に入れるものと、足した条件とに分ける。 */
export function splitConditions(columns: ColumnDefinition[], conditions: Condition[]) {
  const searches = new Map(searchColumns(columns).map((column) => [column.name, column]))
  const fields = new Map<string, string[]>()
  const extra: Condition[] = []
  for (const condition of conditions) {
    const column = searches.get(condition.column)
    const values = column && !fields.has(column.name) ? fieldValues(column, condition) : undefined
    if (values) fields.set(condition.column, values)
    else extra.push(condition)
  }
  return { fields, extra }
}

/** DSL の初期値による条件。画面を開いたときに使う */
export function defaultConditions(columns: ColumnDefinition[]): Condition[] {
  return searchColumns(columns).flatMap((column) => {
    const { defaultValue } = column.search
    if (!defaultValue) return []
    return (
      fieldCondition(column, [column.valueType === 'DATETIME_TZ' ? writtenInstant(defaultValue) : defaultValue]) ?? []
    )
  })
}

function parseCondition(text: string): Condition | undefined {
  try {
    const parsed: unknown = JSON.parse(text)
    if (!Array.isArray(parsed) || !parsed.every((item) => typeof item === 'string')) return undefined
    const [column, operator, ...values] = parsed as string[]
    return column !== undefined && operator !== undefined && isOperator(operator)
      ? { column, operator, values }
      : undefined
  } catch {
    return undefined
  }
}

const write = ({ column, operator, values }: Condition) => JSON.stringify([column, operator, ...values])

/** URL から読む。読めない条件は無いものとする。何も書いていなければ、DSL の初期値を使う。 */
export function readFilter(params: URLSearchParams, columns: ColumnDefinition[]): Filter {
  const sort = params.get('sort')
  const written = params.getAll('f')
  return {
    conditions:
      written.length === 0 && !params.has('all')
        ? defaultConditions(columns)
        : written.flatMap((text) => parseCondition(text) ?? []),
    sort: sort === null ? null : { key: sort, direction: params.get('dir') === 'desc' ? 'desc' : 'asc' },
  }
}

/** 絞り込みを URL に書く。条件が変わったら、最初のページに戻す。 */
export function writeFilter(params: URLSearchParams, filter: Filter, columns: ColumnDefinition[]): URLSearchParams {
  const next = new URLSearchParams(params)
  for (const name of ['f', 'all', 'sort', 'dir', 'page']) next.delete(name)
  const conditions = filter.conditions.map(write)
  // 初期値のままなら書かない。初期値のある画面で条件を全部外したときは、外したことを書く
  if (conditions.join() !== defaultConditions(columns).map(write).join()) {
    if (conditions.length === 0) next.set('all', '1')
    for (const condition of conditions) next.append('f', condition)
  }
  if (filter.sort) {
    next.set('sort', filter.sort.key)
    if (filter.sort.direction === 'desc') next.set('dir', 'desc')
  }
  return next
}

/** 値を入れていない条件は、使わない。 */
export function isComplete({ operator, values }: Condition): boolean {
  const count = valueCount(operator)
  const filled = values.filter((value) => value !== '')
  return count === null ? filled.length > 0 : filled.length >= count
}

/** 見出しを押したときの、次の並び。昇順 → 降順 → DSL で決めた並び、の順に切り替える。 */
export function nextSort(chosen: DataGridSort | null, initial: DataGridSort | null, key: string): DataGridSort | null {
  const shown = chosen ?? initial
  if (shown?.key !== key) return { key, direction: 'asc' }
  if (shown.direction === 'asc') return { key, direction: 'desc' }
  return chosen === null ? { key, direction: 'asc' } : null
}
