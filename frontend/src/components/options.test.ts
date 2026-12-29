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
import { expect, it } from 'vitest'
import { optionOf } from './options'

const options = (...values: string[]) => values.map((value) => ({ value, label: { ja: value, en: value } }))

it('書き方が違っても、同じ値の選択肢を見つける', () => {
  const decimal = { valueType: 'DECIMAL' as const, type: 'numeric', options: options('1', '0', '-2.50') }
  expect(optionOf(decimal, '1.0')?.value).toBe('1')
  expect(optionOf(decimal, '0.0')?.value).toBe('0')
  expect(optionOf(decimal, '-2.5')?.value).toBe('-2.50')
  expect(optionOf(decimal, '10')).toBeUndefined()

  const fixed = { valueType: 'STRING' as const, type: 'bpchar', options: options('NEW') }
  expect(optionOf(fixed, 'NEW  ')?.value).toBe('NEW')
  // 長さの決まっていない文字では、空白も値のうち
  expect(optionOf({ ...fixed, type: 'varchar' }, 'NEW ')).toBeUndefined()
  expect(optionOf({ ...fixed, options: options('01') }, '1')).toBeUndefined()
})
