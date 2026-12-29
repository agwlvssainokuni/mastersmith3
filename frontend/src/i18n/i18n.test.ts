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
import { en } from './en'
import { ja } from './ja'

type Tree = { [key: string]: string | Tree }

function flatten(tree: Tree, prefix = ''): [string, string][] {
  return Object.entries(tree).flatMap(([key, value]) =>
    typeof value === 'string' ? [[prefix + key, value] as [string, string]] : flatten(value, `${prefix}${key}.`),
  )
}

const names = (text = '') => [...text.matchAll(/\{\{(\w+)\}\}/g)].map((match) => match[1]).toSorted()

const japanese = new Map(flatten(ja))
const english = new Map(flatten(en))

it('日本語と英語の鍵がそろっている（UI-010）', () => {
  expect([...english.keys()].toSorted()).toEqual([...japanese.keys()].toSorted())
})

it('埋め込む値が、日本語と英語で同じ', () => {
  for (const [key, text] of japanese) expect([key, names(english.get(key))]).toEqual([key, names(text)])
})

it('英語の文言に、日本語が残っていない', () => {
  // 言語の切り替えだけは、切り替えた先の言語で書く
  const left = [...english].filter(
    ([key, text]) =>
      !['shell.otherLanguage', 'profile.languages.ja'].includes(key) && /[\u3040-\u30ff\u4e00-\u9fff]/.test(text),
  )
  expect(left).toEqual([])
})
