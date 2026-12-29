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
import { useUser } from '../app/session'
import { browserTimeZone, formatInstant } from './value'

/** 内部DB の日時を、利用者のタイムゾーンで秒まで出す（UI-005）。 */
export function useDateTime(): (value: string) => string {
  const timeZone = useUser().timeZone ?? browserTimeZone()
  return (value) => formatInstant(value.replace(/\.\d+Z$/, 'Z'), timeZone)
}
