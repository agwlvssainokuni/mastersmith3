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
import type { ColumnDefinition } from '../api/types'

/** 後ろを空白で埋める、固定長の文字の型 */
const PADDED = new Set(['bpchar', 'char', 'character', 'nchar'])

type Column = Pick<ColumnDefinition, 'valueType' | 'type' | 'options'>

/** 書き方が違っても、同じ値なら同じになる形（1 と 1.0、固定長の文字の後ろの空白）。サーバーの確かめ方とそろえる */
function plain({ valueType, type }: Column, value: string): string {
  if ((valueType === 'INTEGER' || valueType === 'DECIMAL') && /^[+-]?\d+(\.\d*)?$/.test(value)) {
    const [whole = '', fraction = ''] = value.replace(/^\+/, '').split('.')
    const rest = fraction.replace(/0+$/, '')
    const digits = whole.replace(/^(-?)0+(?=\d)/, '$1') + (rest === '' ? '' : `.${rest}`)
    return digits === '-0' ? '0' : digits
  }
  return PADDED.has(type.toLowerCase()) ? value.trimEnd() : value
}

/** 値に当たる選択肢。無ければ undefined */
export function optionOf(column: Column, value: string): Column['options'][number] | undefined {
  const wanted = plain(column, value)
  return column.options.find((option) => plain(column, option.value) === wanted)
}
