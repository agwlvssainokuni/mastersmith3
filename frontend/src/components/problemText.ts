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
import type { TFunction } from 'i18next'
import { NETWORK, type ApiError } from '../api/problem'
import type { Denial } from '../api/types'

/** エラーの文言。応答が届いていれば、サーバーが今の言語で返したものを使う。 */
export function problemText(error: ApiError, t: TFunction): { title: string; detail: string } {
  const { code, title, detail, count, max } = error.problem
  if (code === NETWORK) return { title: t('common.networkTitle'), detail: t('common.networkDetail') }
  return count === undefined || max === undefined
    ? { title, detail }
    : {
        title,
        detail: `${detail} ${t('common.overLimit', { count: count.toLocaleString(), max: max.toLocaleString() })}`,
      }
}

const REASONS = new Set([
  'REQUIRED',
  'TOO_SHORT',
  'TOO_LONG',
  'TOO_COMMON',
  'INVALID_VALUE',
  'INVALID_CHARACTER',
  'MISMATCH',
  'DUPLICATE',
  'NOT_ALLOWED',
  'OUT_OF_RANGE',
  'TOO_MANY_DIGITS',
  'NOT_A_CHOICE',
  'PATTERN_MISMATCH',
  'NOT_NULL',
  'MALFORMED',
  'UNKNOWN_FIELD',
  'UNSUPPORTED_VERSION',
  'NOT_FOUND',
  'REFERENCE_NOT_FOUND',
  'REFERENCED',
  'VALUE_REJECTED',
  'DENIED_BY_DATABASE',
  'ROW_NOT_FOUND',
  'ROW_CHANGED',
  'CANNOT_CREATE',
  'PATTERN_TIMEOUT',
] as const)
type Reason = typeof REASONS extends Set<infer R> ? R : never

/** できない理由（ROL-012）。画面を開いた後に権限が変わったときに、行の誤りとして届く */
const DENIALS = new Set<Denial>([
  'VIEW',
  'WRITE_NOT_CONFIGURED',
  'NO_PRIMARY_KEY',
  'PRIMARY_KEY_NOT_READABLE',
  'PRIMARY_KEY_NOT_COMPARABLE',
  'PRIMARY_KEY',
  'NO_PERMISSION',
  'HIDDEN_BY_DSL',
  'UNSUPPORTED_TYPE',
  'REFERENCE_NOT_READABLE',
])

export function reasonText(reason: string, t: TFunction): string {
  if (DENIALS.has(reason as Denial)) return t(`records.denials.${reason as Denial}`)
  return t(`field.${REASONS.has(reason as Reason) ? (reason as Reason) : 'INVALID_VALUE'}`)
}

/** 項目の誤りの文言（COM-003）。誤りが無ければ undefined */
export function fieldText(error: ApiError | undefined, field: string, t: TFunction): string | undefined {
  const reason = error?.reasonOf(field)
  return reason === undefined ? undefined : reasonText(reason, t)
}
