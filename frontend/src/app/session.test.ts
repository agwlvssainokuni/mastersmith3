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
import { safeNext } from './session'

it.each([
  ['/c/1/data/table?schema=sales&table=orders', '/c/1/data/table?schema=sales&table=orders'],
  [null, '/'],
  ['https://evil.example.com/', '/'],
  ['//evil.example.com/', '/'],
  ['/\\evil.example.com/', '/'],
  ['javascript:alert(1)', '/'],
  ['/login?next=/', '/'],
])('ログインの後の戻る先は、自分のサイトの中だけ: %s', (next, expected) => {
  expect(safeNext(next)).toBe(expected)
})
