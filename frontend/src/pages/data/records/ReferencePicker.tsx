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

import './ReferencePicker.css'
import { Badge, Button, Modal, Select, TextInput } from 'make-you-chic-ui'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { ColumnDefinition, ColumnReference, ReferencePage, TableDefinition } from '../../../api/types'
import { useApi } from '../../../api/useApi'
import { FilterField, FilterGrid } from '../../../components/FilterField'
import { fromInput, inputTypeOf, toInput } from '../../../components/input'
import { labelText } from '../../../components/labels'
import { Loadable } from '../../../components/Status'
import { formatValue, isNumeric } from '../../../components/value'
import { useRecordTexts } from './useRecordTable'
import { ScrollList } from '../../../components/ScrollList'

export interface ReferencePickerProps {
  definition: TableDefinition
  column: ColumnDefinition
  /** 今の値。同じ行に印を付ける */
  current: string | null | undefined
  /** @param label 選んだ行を見分けるための見出し */
  onPick: (value: string, label: string | null) => void
  onClose: () => void
}

/** 参照先の行を検索して、値を選ぶ（REC-032）。 */
export function ReferencePicker({ definition, column, current, onPick, onClose }: ReferencePickerProps) {
  const { t, i18n } = useTranslation()
  const { timeZone, nameOf } = useRecordTexts(definition)
  const [drafts, setDrafts] = useState<Record<string, string[]>>({})
  const [query, setQuery] = useState<{ filters: { column: string; values: string[] }[]; page: number }>({
    filters: [],
    page: 1,
  })
  const found = useApi<ReferencePage>({
    method: 'POST',
    path: '/api/records/references/search',
    body: { schema: definition.schema, table: definition.name, column: column.name, ...query },
  })
  const { reference } = column
  const submit = (event: FormEvent) => {
    event.preventDefault()
    setQuery({
      filters: Object.entries(drafts)
        .filter(([, values]) => values.some((value) => value !== ''))
        .map(([name, values]) => ({ column: name, values: Array.from(values, (value) => value ?? '') })),
      page: 1,
    })
  }

  return (
    <Modal
      open
      onClose={onClose}
      title={t('records.pickTitle', { name: nameOf(column) })}
      size="lg"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <div className="stack">
        {reference && (
          <p className="muted">{t('records.pickFrom', { name: labelText(reference.label, i18n.language, '–') })}</p>
        )}
        {reference && reference.search.length > 0 && (
          <form className="reference-search" onSubmit={submit}>
            <FilterGrid>
              {reference.search.map((field) => (
                <SearchField
                  key={field.name}
                  field={field}
                  values={drafts[field.name] ?? []}
                  timeZone={timeZone}
                  onChange={(values) => setDrafts((previous) => ({ ...previous, [field.name]: values }))}
                />
              ))}
            </FilterGrid>
            <Button type="submit" size="sm" loading={found.loading}>
              {t('records.pickSubmit')}
            </Button>
          </form>
        )}
        <Loadable state={found}>
          {(page) => (
            <>
              <ScrollList className="reference-list" busy={found.loading}>
                <table className="list-table" aria-label={t('records.pickList')}>
                  <thead>
                    <tr>
                      <th aria-label={t('grid.actions')} />
                      {page.columns.map((entry) => (
                        <th key={entry.name} className={isNumeric(entry.valueType) ? 'reference-number' : undefined}>
                          {nameOf(entry)}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {page.rows.map((row) => (
                      <tr key={JSON.stringify(row)}>
                        <td className="nowrap">
                          <Button
                            size="sm"
                            variant="secondary"
                            aria-label={t('records.pickRow', { value: row.value })}
                            onClick={() => onPick(row.value, row.label)}
                          >
                            {t('records.pick')}
                          </Button>{' '}
                          {row.value === current && <Badge variant="secondary">{t('records.current')}</Badge>}
                        </td>
                        {page.columns.map((entry, index) => (
                          <td key={entry.name} className={isNumeric(entry.valueType) ? 'reference-number' : undefined}>
                            {formatValue(row.values[index] ?? '', entry.valueType, timeZone)}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
                {page.rows.length === 0 && <p className="muted">{t('records.pickNone')}</p>}
              </ScrollList>
              {(page.page > 1 || page.hasNext) && (
                <div className="button-row button-row--top">
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={page.page === 1 || found.loading}
                    onClick={() => setQuery({ ...query, page: page.page - 1 })}
                  >
                    {t('records.previous')}
                  </Button>
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={!page.hasNext || found.loading}
                    onClick={() => setQuery({ ...query, page: page.page + 1 })}
                  >
                    {t('records.next')}
                  </Button>
                </div>
              )}
            </>
          )}
        </Loadable>
      </div>
    </Modal>
  )
}

function SearchField(props: {
  field: ColumnReference['search'][number]
  values: string[]
  timeZone: string
  onChange: (values: string[]) => void
}) {
  const { t, i18n } = useTranslation()
  const { field, values, timeZone, onChange } = props
  const label = labelText(field.label, i18n.language, field.name)
  const { valueType } = field
  const input = (index: number, extra: { id?: string; 'aria-label'?: string }) => (
    <TextInput
      {...extra}
      type={inputTypeOf(valueType, undefined)}
      value={toInput(valueType, values[index], timeZone)}
      onChange={(text) => {
        const next = [values[0] ?? '', values[1] ?? '']
        next[index] = fromInput(valueType, text, timeZone) ?? ''
        onChange(field.operator === 'RANGE' ? next : next.slice(0, 1))
      }}
    />
  )
  return (
    <FilterField label={label}>
      {(id) =>
        field.operator === 'RANGE' ? (
          <div className="filter-range">
            {input(0, { id, 'aria-label': t('filter.fromOf', { name: label }) })}
            <span>–</span>
            {input(1, { 'aria-label': t('filter.toOf', { name: label }) })}
          </div>
        ) : valueType === 'BOOLEAN' ? (
          <Select
            id={id}
            value={values[0] ?? ''}
            options={[
              { value: '', label: t('common.all') },
              { value: 'true', label: t('common.yes') },
              { value: 'false', label: t('common.no') },
            ]}
            onChange={(value) => onChange([value])}
          />
        ) : (
          input(0, { id })
        )
      }
    </FilterField>
  )
}
