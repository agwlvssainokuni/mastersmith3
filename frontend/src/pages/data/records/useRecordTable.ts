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

import { useTranslation } from 'react-i18next'
import type { ColumnDefinition, TableDefinition } from '../../../api/types'
import { useUser } from '../../../app/session'
import { labelText } from '../../../components/labels'
import { reasonText } from '../../../components/problemText'
import { browserTimeZone } from '../../../components/value'
import type { CellProblem, Edits } from './edits'

/** 行の画面の部品が共通で使う、名前・理由・タイムゾーン */
export interface RecordTexts {
  timeZone: string
  nameOf: (column: Pick<ColumnDefinition, 'name' | 'label'>) => string
  /** 誤りの文言。DSL の検証に文言があれば、それを使う */
  problemOf: (problem: CellProblem) => string
  /** 行を見分けるための、主キーの表示 */
  keyText: (id: string) => string
}

/** 誤りの理由に当たる、DSL の検証の種類 */
const VALIDATIONS: Record<string, string[]> = {
  REQUIRED: ['required'],
  TOO_SHORT: ['minLength'],
  TOO_LONG: ['maxLength'],
  OUT_OF_RANGE: ['min', 'max'],
  PATTERN_MISMATCH: ['pattern'],
  DUPLICATE: ['unique'],
}

export function useRecordTexts(definition: TableDefinition): RecordTexts {
  const { t, i18n } = useTranslation()
  const timeZone = useUser().timeZone ?? browserTimeZone()
  return {
    timeZone,
    nameOf: ({ name, label }) => labelText(label, i18n.language, name),
    problemOf: ({ column, reason }) => {
      const message = definition.columns
        .find((entry) => entry.name === column)
        ?.validations.find(({ type, message: text }) => text !== null && VALIDATIONS[reason]?.includes(type))?.message
      return (message && labelText(message, i18n.language, '')) || reasonText(reason, t)
    },
    keyText: (id) => {
      if (id.startsWith('new-')) return t('records.newRow')
      const key = JSON.parse(id) as [string, string][]
      return key.map(([name, value]) => (key.length === 1 ? value : `${name}=${value}`)).join(', ')
    },
  }
}

const orderOf = ({ list }: ColumnDefinition) => list.order ?? Number.MAX_SAFE_INTEGER

/** 一覧に出す列。DSL で決めた順に並べる（REC-002） */
export function listColumns(definition: TableDefinition): ColumnDefinition[] {
  return definition.columns.filter(({ list }) => list.visible).toSorted((a, b) => orderOf(a) - orderOf(b))
}

/** その行の、今の値（元の値に、変えた分を重ねたもの） */
export function currentValues(edits: Edits, id: string) {
  const updated = edits.updated.get(id)
  if (updated) return { ...updated.base.values, ...updated.values }
  return edits.deleted.get(id)?.values ?? edits.added.find((row) => row.id === id)?.values
}
