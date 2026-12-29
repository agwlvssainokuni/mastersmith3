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

import type { FormPart, ValueType } from '../api/types'
import { formatInstant, toInstant } from './value'

/** 入力欄の種類。小数のある秒は、ブラウザの日時の欄では落ちるため、文字で入れてもらう */
export function inputTypeOf(valueType: ValueType, value: string | null | undefined, formPart?: FormPart): string {
  // 文字の列に日付を入れているテーブルでは、DSL の部品に合わせる。日付の形でない値は、そのまま直せるようにする
  if (valueType === 'STRING' && formPart === 'date')
    return !value || /^\d{4}-\d{2}-\d{2}$/.test(value) ? 'date' : 'text'
  const type = { DATE: 'date', TIME: 'time', DATETIME: 'datetime-local', DATETIME_TZ: 'datetime-local' }[
    valueType as string
  ]
  if (type === undefined) return 'text'
  return value !== null && value !== undefined && /\.\d*[1-9]/.test(value) ? 'text' : type
}

/** API の形の値を、入力欄に入れる形にする。 */
export function toInput(valueType: ValueType, value: string | null | undefined, timeZone: string): string {
  if (value === null || value === undefined) return ''
  const text = valueType === 'DATETIME_TZ' ? formatInstant(value, timeZone) : value
  if (valueType !== 'DATETIME' && valueType !== 'DATETIME_TZ') return text
  return inputTypeOf(valueType, value) === 'text' ? text.replace('T', ' ') : text.replace(' ', 'T').replace(/\.0*$/, '')
}

/**
 * 入力欄の文字を、API の形の値にする。形の誤りはサーバーが返すので、読めないものはそのまま渡す。
 *
 * @param later 2回ある時刻を、後の方とするか
 */
export function fromInput(valueType: ValueType, text: string, timeZone: string, later = false): string | null {
  switch (valueType) {
    case 'STRING':
      return text
    case 'DATETIME':
      return text === '' ? null : text.trim().replace(' ', 'T')
    case 'DATETIME_TZ':
      return text === '' ? null : toInstant(text.trim(), timeZone, later)
    default:
      return text.trim() === '' ? null : text.trim()
  }
}

/** 時差つきの時刻の書き方の例。欄に薄く出す */
export const TIME_TZ_EXAMPLE = '09:30:00+09:00'
