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
import { useUser } from '../app/session'
import { browserTimeZone, formatInstant, offsetOf } from './value'

/** 内部DB の日時を、利用者のタイムゾーンで秒まで出す（UI-005）。 */
export function useDateTime(): (value: string) => string {
  const timeZone = useUser().timeZone ?? browserTimeZone()
  return (value) => formatInstant(value.replace(/\.\d+Z$/, 'Z'), timeZone)
}

/** どのタイムゾーンで出しているかの案内（REC-003）。時差は、夏時間があると変わるので今のものを出す */
export function zoneNote(timeZone: string, t: TFunction): string {
  return t('common.zoneNote', { zone: timeZone, offset: offsetOf(new Date().toISOString(), timeZone) })
}
