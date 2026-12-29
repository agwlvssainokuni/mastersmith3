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
import type { ValueType } from '../api/types'

const INSTANT = /^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(\.\d+)?Z$/
const LOCAL = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2}(?:\.\d+)?)$/

const formatters = new Map<string, Intl.DateTimeFormat>()

function formatterOf(timeZone: string): Intl.DateTimeFormat {
  let formatter = formatters.get(timeZone)
  if (formatter === undefined) {
    formatter = new Intl.DateTimeFormat('en-US', {
      timeZone,
      calendar: 'gregory',
      numberingSystem: 'latn',
      hourCycle: 'h23',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
    })
    formatters.set(timeZone, formatter)
  }
  return formatter
}

export function browserTimeZone(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone
}

/** UTC の時点を、利用者のタイムゾーンの 2026-12-27 09:30:00 の形にする。秒より下は桁を落とさない。 */
export function formatInstant(value: string, timeZone: string): string {
  const match = INSTANT.exec(value)
  if (!match) return value
  const parts = new Map(
    formatterOf(timeZone)
      .formatToParts(new Date(`${match[1]}Z`))
      .map((part) => [part.type, part.value]),
  )
  const get = (type: Intl.DateTimeFormatPartTypes) => parts.get(type) ?? ''
  const year = get('year').padStart(4, '0')
  return `${year}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}:${get('second')}${match[2] ?? ''}`
}

const LOCAL_INPUT = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(\.\d+)?)?$/

const DAY = 86_400_000
const seconds = (time: number) => new Date(time).toISOString().slice(0, 19)

/**
 * 利用者のタイムゾーンの日時を、UTC の時点にする（REC-003）。
 *
 * @param later 夏時間の終わりに2回ある時刻を、後の方とするか。範囲の終わりで使う
 *
 * 形が違うものと、夏時間の始まりで飛ばされて存在しない時刻は、そのまま返す（サーバーが誤りとして返す）。
 */
export function toInstant(value: string, timeZone: string, later = false): string {
  const match = LOCAL_INPUT.exec(value)
  if (!match) return value
  const [, year, month, day, hour, minute, second = '00', fraction = ''] = match
  const wanted = Date.parse(`${year}-${month}-${day}T${hour}:${minute}:${second}Z`)
  // 2月30日のような、暦に無い日を黙って直さない
  if (Number.isNaN(wanted) || seconds(wanted) !== `${year}-${month}-${day}T${hour}:${minute}:${second}`) return value
  const localOf = (time: number) => Date.parse(`${formatInstant(`${seconds(time)}Z`, timeZone).replace(' ', 'T')}Z`)
  // 切り替わりの前と後の時差で求め、表示に戻して同じになるものを選ぶ
  const [before, after] = [wanted - DAY, wanted + DAY].map((time) => wanted - (localOf(time) - time)) as [
    number,
    number,
  ]
  const valid = [before, after].filter((time) => localOf(time) === wanted)
  return valid.length === 0 ? value : `${seconds(later ? Math.max(...valid) : Math.min(...valid))}${fraction}Z`
}

const two = (value: number) => String(value).padStart(2, '0')

/** その時点の時差。+09:00 の形 */
export function offsetOf(instant: string, timeZone: string): string {
  const utc = Date.parse(instant)
  const local = Date.parse(`${formatInstant(`${seconds(utc)}Z`, timeZone).replace(' ', 'T')}Z`)
  const minutes = Math.round((local - Math.floor(utc / 1000) * 1000) / 60_000)
  return `${minutes < 0 ? '-' : '+'}${two(Math.floor(Math.abs(minutes) / 60))}:${two(Math.abs(minutes) % 60)}`
}

/** 夏時間の終わりに2回ある時刻なら、先と後の時点。1回しか無ければ undefined */
export function twiceOf(instant: string, timeZone: string): [string, string] | undefined {
  if (!INSTANT.test(instant)) return undefined
  const local = formatInstant(instant, timeZone)
  const [first, second] = [toInstant(local, timeZone), toInstant(local, timeZone, true)]
  return first === second ? undefined : [first, second]
}

/** DSL に書いてある日時を、UTC の時点にする。時差を書いていなければ UTC とみなす。読めなければそのまま返す */
export function writtenInstant(text: string): string {
  const match = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2}(?::\d{2})?)(\.\d+)?(Z|[+-]\d{2}:\d{2})?$/i.exec(text.trim())
  if (!match) return text
  const [, date, time, fraction = '', offset = 'Z'] = match
  const instant = Date.parse(`${date}T${time}${offset.toUpperCase()}`)
  return Number.isNaN(instant) ? text : `${seconds(instant)}${fraction}Z`
}

/** API の形（REC-003）の値を、画面で見せる形にする。知らない形の値は、そのまま出す。 */
export function formatValue(value: string, type: ValueType, timeZone: string): string {
  switch (type) {
    case 'DATETIME':
      return value.replace(LOCAL, '$1 $2')
    case 'DATETIME_TZ':
      // 2回ある時刻は、どちらかが分かるように時差を付ける
      return twiceOf(value, timeZone)
        ? `${formatInstant(value, timeZone)} (${offsetOf(value, timeZone)})`
        : formatInstant(value, timeZone)
    default:
      return value
  }
}

export function isNumeric(type: ValueType): boolean {
  return type === 'INTEGER' || type === 'DECIMAL'
}

/** 整数の部分を、3桁ごとに区切る。桁を落とさないように、文字のまま行う */
export function groupDigits(value: string): string {
  const match = /^([+-]?)(\d+)(\.\d+)?$/.exec(value)
  if (!match) return value
  const [, sign = '', whole = '', fraction = ''] = match
  return `${sign}${whole.replace(/\B(?=(\d{3})+$)/g, ',')}${fraction}`
}
