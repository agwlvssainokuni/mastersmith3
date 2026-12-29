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
import { fromInput, inputTypeOf, toInput } from './input'

it.each([
  ['DATETIME_TZ', '2026-12-27T00:30:00Z', 'datetime-local', '2026-12-27T09:30:00'],
  ['DATETIME_TZ', '2026-12-27T00:30:00.123456Z', 'text', '2026-12-27 09:30:00.123456'],
  ['DATETIME', '2026-12-27T09:30:00', 'datetime-local', '2026-12-27T09:30:00'],
  ['DATETIME', '2026-12-27T09:30:00.5', 'text', '2026-12-27 09:30:00.5'],
  ['DATE', '2026-12-27', 'date', '2026-12-27'],
  ['DECIMAL', '1.50', 'text', '1.50'],
  ['STRING', 'v1.5', 'text', 'v1.5'],
] as const)('入力欄に入れて戻すと、同じ値になる: %s %s', (valueType, value, type, text) => {
  expect(inputTypeOf(valueType, value)).toBe(type)
  expect(toInput(valueType, value, 'Asia/Tokyo')).toBe(text)
  expect(fromInput(valueType, text, 'Asia/Tokyo')).toBe(value)
})

it('文字の列でも、DSL の部品が日付なら日付の欄にする。日付でない値は文字のまま直せる', () => {
  expect(inputTypeOf('STRING', '2026-12-27', 'date')).toBe('date')
  expect(inputTypeOf('STRING', null, 'date')).toBe('date')
  expect(inputTypeOf('STRING', '未定', 'date')).toBe('text')
  expect(inputTypeOf('STRING', '2026-12-27', 'text')).toBe('text')
})

it('範囲の終わりでは、2回ある時刻を後の方とする', () => {
  expect(fromInput('DATETIME_TZ', '2026-11-01T01:30:00', 'America/New_York')).toBe('2026-11-01T05:30:00Z')
  expect(fromInput('DATETIME_TZ', '2026-11-01T01:30:00', 'America/New_York', true)).toBe('2026-11-01T06:30:00Z')
})

it('空にした欄は、文字の列だけ空の文字になる', () => {
  expect(fromInput('STRING', '', 'UTC')).toBe('')
  expect(fromInput('STRING', ' a ', 'UTC')).toBe(' a ')
  expect(fromInput('INTEGER', ' ', 'UTC')).toBeNull()
  expect(fromInput('DATE', '', 'UTC')).toBeNull()
})
