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

import { globSync, readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { ja } from '../../i18n/ja'

const ROOT = '../backend/src/main/java/cherry/mastersmith'

/** サーバーの enum の名前。Java のソースから読む */
function names(path: string, name: string): string[] {
  const source = readFileSync(`${ROOT}/${path}`, 'utf8')
  const start = source.indexOf(`enum ${name} `)
  expect(start).toBeGreaterThan(0)
  const body = source.slice(start, source.indexOf('}', start))
  return [...body.matchAll(/^ +([A-Z][A-Z_]+)(?:\(.*\))?[,;]?$/gm)].map((match) => match[1]!)
}

it('監査の種類のすべてに、名前がある（UI-010・UI-030）', () => {
  const types = names('audit/AuditType.java', 'AuditType')
  expect(types.length).toBeGreaterThan(40)
  expect(Object.keys(ja.audit.types).toSorted()).toEqual(types.toSorted())
})

it('失敗の理由になる、DSL の誤りの種類と、断る理由のすべてに、名前がある', () => {
  const conflicts = globSync(`${ROOT}/**/*.java`).flatMap((path) =>
    [...readFileSync(path, 'utf8').matchAll(/conflict\("([A-Z_]+)"/g)].map((match) => match[1]!),
  )
  expect(conflicts.length).toBeGreaterThan(5)
  const reasons = [...names('dsl/DslError.java', 'Kind'), ...conflicts]
  expect(reasons.filter((reason) => !Object.hasOwn(ja.audit.reasons, reason))).toEqual([])
})
