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
import { formatInstant, formatValue, groupDigits, offsetOf, toInstant, twiceOf, writtenInstant } from './value'

it.each([
  ['2026-12-27T00:30:00Z', 'Asia/Tokyo', '2026-12-27 09:30:00'],
  ['2026-12-27T00:30:00.123456Z', 'Asia/Tokyo', '2026-12-27 09:30:00.123456'],
  ['2026-12-27T00:30:00Z', 'America/New_York', '2026-12-26 19:30:00'],
  ['2026-12-26T15:00:00Z', 'Asia/Tokyo', '2026-12-27 00:00:00'],
  ['0000-00-00 00:00:00', 'Asia/Tokyo', '0000-00-00 00:00:00'],
])('時点を、利用者のタイムゾーンで出す: %s（%s）', (value, zone, expected) => {
  expect(formatInstant(value, zone)).toBe(expected)
})

it('時差の無い日時は、DB の値のまま出す', () => {
  expect(formatValue('2026-12-27T09:30:00.5', 'DATETIME', 'America/New_York')).toBe('2026-12-27 09:30:00.5')
  expect(formatValue('9223372036854775807', 'INTEGER', 'UTC')).toBe('9223372036854775807')
})

it.each([
  ['2026-12-27T09:30:00', 'Asia/Tokyo', '2026-12-27T00:30:00Z'],
  ['2026-12-27 09:30', 'Asia/Tokyo', '2026-12-27T00:30:00Z'],
  ['2026-12-27T09:30:00.123456', 'Asia/Tokyo', '2026-12-27T00:30:00.123456Z'],
  ['2026-07-01T12:00:00', 'America/New_York', '2026-07-01T16:00:00Z'],
  ['2026-12-01T12:00:00', 'America/New_York', '2026-12-01T17:00:00Z'],
  // 夏時間が始まる日と終わる日の前後
  ['2026-03-08T01:59:59', 'America/New_York', '2026-03-08T06:59:59Z'],
  ['2026-03-08T03:00:00', 'America/New_York', '2026-03-08T07:00:00Z'],
  ['2026-11-01T00:30:00', 'America/New_York', '2026-11-01T04:30:00Z'],
  ['2026-11-01T03:00:00', 'America/New_York', '2026-11-01T08:00:00Z'],
  // 2回ある時刻は早い方
  ['2026-11-01T01:30:00', 'America/New_York', '2026-11-01T05:30:00Z'],
  ['2026-04-05T01:30:00', 'Australia/Lord_Howe', '2026-04-04T14:30:00Z'],
  // 飛ばされて存在しない時刻は、直さずにサーバーに断ってもらう
  ['2026-03-08T02:30:00', 'America/New_York', '2026-03-08T02:30:00'],
  ['きのう', 'Asia/Tokyo', 'きのう'],
  ['2026-02-30T00:00:00', 'Asia/Tokyo', '2026-02-30T00:00:00'],
])('入力した日時を UTC にする: %s（%s）', (local, zone, expected) => {
  expect(toInstant(local, zone)).toBe(expected)
})

it('入力した日時は、表示に戻すと同じになる', () => {
  for (const zone of ['Asia/Tokyo', 'Europe/London', 'America/St_Johns', 'Asia/Kathmandu', 'UTC']) {
    for (let day = 0; day < 365; day += 5) {
      const local = new Date(Date.UTC(2026, 0, 1 + day, day % 24, 15, 30)).toISOString().slice(0, 19)
      // 夏時間で無くなる時刻だけは、戻らない
      const back = formatInstant(toInstant(local, zone), zone).replace(' ', 'T')
      if (!(zone === 'Europe/London' && local.startsWith('2026-03-29T01'))) expect([zone, back]).toEqual([zone, local])
    }
  }
})

it('2回ある時刻は、先と後を選び分けられ、表示では時差を添える', () => {
  const first = '2026-11-01T05:30:00.5Z'
  const second = '2026-11-01T06:30:00.5Z'
  expect(toInstant('2026-11-01T01:30:00.5', 'America/New_York', true)).toBe(second)
  expect(twiceOf(first, 'America/New_York')).toEqual([first, second])
  expect(twiceOf(second, 'America/New_York')).toEqual([first, second])
  expect(formatValue(first, 'DATETIME_TZ', 'America/New_York')).toBe('2026-11-01 01:30:00.5 (-04:00)')
  expect(formatValue(second, 'DATETIME_TZ', 'America/New_York')).toBe('2026-11-01 01:30:00.5 (-05:00)')
  // 30分だけ戻る地域
  expect(twiceOf('2026-04-04T14:45:00Z', 'Australia/Lord_Howe')).toEqual([
    '2026-04-04T14:45:00Z',
    '2026-04-04T15:15:00Z',
  ])
  expect(twiceOf('2026-12-27T00:30:00Z', 'Asia/Tokyo')).toBeUndefined()
  expect(twiceOf('infinity', 'America/New_York')).toBeUndefined()
})

it.each([
  ['2026-12-27T00:30:00Z', 'Asia/Tokyo', '+09:00'],
  ['2026-07-01T00:00:00.9Z', 'America/St_Johns', '-02:30'],
  ['2026-12-27T00:30:00Z', 'UTC', '+00:00'],
])('その時点の時差を出す: %s（%s）', (instant, zone, expected) => {
  expect(offsetOf(instant, zone)).toBe(expected)
})

it.each([
  ['2026-12-27T09:30:00', '2026-12-27T09:30:00Z'],
  ['2026-12-27 09:30', '2026-12-27T09:30:00Z'],
  ['2026-12-27T09:30:00.25+09:00', '2026-12-27T00:30:00.25Z'],
  ['2026-12-27T09:30:00z', '2026-12-27T09:30:00Z'],
  ['きのう', 'きのう'],
  ['2026-12-27', '2026-12-27'],
])('DSL に書いた日時は、時差が無ければ UTC とみなす: %s', (text, expected) => {
  expect(writtenInstant(text)).toBe(expected)
})

it('桁の多い数も、値を変えずに区切る', () => {
  expect(groupDigits('9223372036854775807')).toBe('9,223,372,036,854,775,807')
  expect(groupDigits('-1234.56789')).toBe('-1,234.56789')
  expect(groupDigits('123')).toBe('123')
  expect(groupDigits('NaN')).toBe('NaN')
})
