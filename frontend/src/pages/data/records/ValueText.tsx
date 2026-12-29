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
import { useTranslation } from 'react-i18next'
import type { ColumnDefinition } from '../../../api/types'
import { labelText } from '../../../components/labels'
import { booleanText, optionOf } from '../../../components/options'
import { formatValue, groupDigits } from '../../../components/value'

export interface ValueTextProps {
  column: ColumnDefinition
  /** 追加する行で、まだ入れていないか、値を出さない列なら undefined */
  value: string | null | undefined
  timeZone: string
  truncated?: boolean
}

const note = (text: string) => <span className="data-grid-null">{text}</span>

/** 1つの値。NULL・空の文字・まだ入れていないことを、値と見分けられるように出す。 */
export function ValueText({ column, value, timeZone, truncated }: ValueTextProps) {
  const { t, i18n } = useTranslation()
  if (value === null) return note('NULL')
  if (column.secret) return note(value === undefined ? t('records.secret') : t('records.newSecret'))
  if (column.valueType === 'BINARY') return note(t('records.binary'))
  if (value === undefined) return note(column.required ? t('records.notEntered') : t('records.default'))
  if (value === '') return note(t('records.emptyString'))
  const option = optionOf(column, value)
  return (
    <>
      {option ? labelText(option.label, i18n.language, option.value) : plainText(column, value, timeZone, t)}
      {truncated && <span title={t('records.truncated')}>…</span>}
    </>
  )
}

/** DSL の list.format に合わせて出す（一覧と詳細で同じ）。日時の列に書いた DATE と TIME では、時刻や日付を落とさない */
function plainText({ valueType, list }: ColumnDefinition, value: string, timeZone: string, t: TFunction): string {
  if (valueType === 'BOOLEAN' || list.format === 'BOOLEAN_YES_NO' || list.format === 'BOOLEAN_ON_OFF') {
    return booleanText(list.format, value, t)
  }
  if (list.format === 'NUMBER_GROUPED') return groupDigits(value)
  return formatValue(value, valueType, timeZone)
}
