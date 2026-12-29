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

import './FilterPanel.css'
import { Button, Checkbox, Icon, Select, TextInput } from 'make-you-chic-ui'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { ApiError } from '../../../api/problem'
import type { ColumnDefinition, TableDefinition } from '../../../api/types'
import { FilterField, FilterGrid } from '../../../components/FilterField'
import { fromInput, inputTypeOf, toInput, TIME_TZ_EXAMPLE } from '../../../components/input'
import { operatorsOf, valueCount, type Operator } from '../../../components/operators'
import { booleanChoices, booleanText, optionOf } from '../../../components/options'
import { fieldText } from '../../../components/problemText'
import { formatValue } from '../../../components/value'
import {
  fieldCondition,
  isComplete,
  isMultiple,
  searchColumns,
  splitConditions,
  type Condition,
  type Filter,
  type SearchColumn,
} from './filter'
import { referenceText, useReferenceOptions, type ReferenceTarget } from './references'
import { useRecordTexts } from './useRecordTable'

export interface FilterPanelProps {
  definition: TableDefinition
  /** 今使っている絞り込み */
  filter: Filter
  error: ApiError | undefined
  onApply: (filter: Filter) => void
}

interface Draft extends Condition {
  id: number
}

/** 検索（REC-010・REC-011）。DSL で決めた欄と、足した条件を並べ、ボタンを押したときだけ使う条件を替える。 */
export function FilterPanel({ definition, filter, error, onApply }: FilterPanelProps) {
  const { t } = useTranslation()
  const { columns } = definition
  const [open, toggle] = useOpen()
  const [initial] = useState(() => splitConditions(columns, filter.conditions))
  const [fields, setFields] = useState(initial.fields)
  const [drafts, setDrafts] = useState<Draft[]>(() => initial.extra.map((condition, id) => ({ ...condition, id })))
  const [nextId, setNextId] = useState(initial.extra.length)
  const searches = searchColumns(columns)
  const collapsed = searches.filter(({ search }) => search.collapsed)
  const [first] = columns.filter(({ operators }) => operators.length > 0)

  const add = () => {
    if (!first) return
    setDrafts((previous) => [
      ...previous,
      { id: nextId, column: first.name, operator: operatorsOf(first)[0] ?? 'IS_NULL', values: [] },
    ])
    setNextId(nextId + 1)
  }
  const submit = (event: FormEvent) => {
    event.preventDefault()
    const conditions = [
      ...searches.flatMap((column) => fieldCondition(column, fields.get(column.name) ?? []) ?? []),
      ...drafts.filter(isComplete).map(({ column, operator, values }) => ({
        column,
        operator,
        values: values.filter((value) => value !== '').slice(0, valueCount(operator) ?? undefined),
      })),
    ]
    onApply({ ...filter, conditions })
  }
  const fieldGrid = (shown: SearchColumn[]) => (
    <FilterGrid>
      {shown.map((column) => (
        <SearchField
          key={column.name}
          definition={definition}
          column={column}
          values={fields.get(column.name) ?? []}
          onChange={(values) => setFields((previous) => new Map(previous).set(column.name, values))}
        />
      ))}
    </FilterGrid>
  )

  return (
    <form className="filter-panel" aria-label={t('filter.title')} onSubmit={submit}>
      <div className="filter-panel-used">
        <button type="button" className="filter-panel-toggle" aria-expanded={open} onClick={toggle}>
          <Icon name="chevron-down" size={14} />
          {t('filter.title')}
        </button>
        <Used definition={definition} filter={filter} error={error} onApply={onApply} />
      </div>
      {open && (
        <>
          <div className="filter-panel-fields">
            {searches.length > collapsed.length && fieldGrid(searches.filter(({ search }) => !search.collapsed))}
            {collapsed.length > 0 && (
              // 使っている条件があれば、開いた形で始める
              <details className="filter-panel-more" open={collapsed.some(({ name }) => initial.fields.has(name))}>
                <summary>{t('filter.more', { n: collapsed.length })}</summary>
                {fieldGrid(collapsed)}
              </details>
            )}
            {drafts.map((draft) => (
              <ConditionRow
                key={draft.id}
                definition={definition}
                condition={draft}
                onChange={(change) =>
                  setDrafts((previous) =>
                    previous.map((entry) => (entry.id === draft.id ? { ...entry, ...change } : entry)),
                  )
                }
                onRemove={() => setDrafts((previous) => previous.filter((entry) => entry.id !== draft.id))}
              />
            ))}
          </div>
          <div className="filter-panel-buttons">
            {first && (
              <Button type="button" variant="secondary" size="sm" onClick={add}>
                {t('filter.add')}
              </Button>
            )}
            <span className="filter-panel-space" />
            <Button
              type="button"
              variant="ghost"
              size="sm"
              disabled={fields.size === 0 && drafts.length === 0}
              onClick={() => {
                setFields(new Map())
                setDrafts([])
              }}
            >
              {t('filter.clear')}
            </Button>
            <Button type="submit" size="sm">
              {t('filter.apply')}
            </Button>
          </div>
        </>
      )}
    </form>
  )
}

const STORAGE_KEY = 'ms-filter-closed'

/** 検索の欄を開いているか。表を広く使いたい人のために、たたんだことをこの端末で覚える */
function useOpen(): [boolean, () => void] {
  const [open, setOpen] = useState(() => {
    try {
      return localStorage.getItem(STORAGE_KEY) === null
    } catch {
      return true
    }
  })
  const toggle = () => {
    setOpen(!open)
    try {
      if (open) localStorage.setItem(STORAGE_KEY, '1')
      else localStorage.removeItem(STORAGE_KEY)
    } catch {
      // 保存できない設定のブラウザでは、画面を開いている間だけ効く
    }
  }
  return [open, toggle]
}

/** 今使っている条件。1つずつ外せる。 */
function Used({ definition, filter, error, onApply }: FilterPanelProps) {
  const { t, i18n } = useTranslation()
  const { timeZone, nameOf } = useRecordTexts(definition)
  const { conditions } = filter
  if (conditions.length === 0) return null
  const columnOf = (name: string) => definition.columns.find((entry) => entry.name === name)
  const valueText = (condition: Condition) => {
    const column = columnOf(condition.column)
    return condition.values
      .map((value) => {
        if (!column) return value
        const label = optionOf(column, value)?.label
        const text = (i18n.language === 'en' ? label?.en : label?.ja) ?? ''
        if (text !== '') return text
        if (column.valueType === 'BOOLEAN') return booleanText(column.list.format, value, t)
        return formatValue(value, column.valueType, timeZone)
      })
      .join(condition.operator === 'BETWEEN' ? ' – ' : ', ')
  }
  return (
    <>
      <span className="muted">{t('filter.used')}</span>
      {conditions.map((condition, index) => {
        const column = columnOf(condition.column)
        const name = column ? nameOf(column) : condition.column
        const problem = (['column', 'operator', 'values'] as const)
          .map((field) => fieldText(error, `conditions[${index}].${field}`, t))
          .find((text) => text !== undefined)
        return (
          <span key={JSON.stringify(condition)} className="filter-chip">
            <span className="filter-chip-text">
              {name} {t(`filter.operators.${condition.operator}`)} {valueText(condition)}
              {problem && <strong> – {problem}</strong>}
            </span>
            <button
              type="button"
              aria-label={t('filter.remove', { name })}
              onClick={() => onApply({ ...filter, conditions: conditions.filter((_, position) => position !== index) })}
            >
              <Icon name="close" size={12} />
            </button>
          </span>
        )
      })}
    </>
  )
}

interface SearchFieldProps {
  definition: TableDefinition
  column: SearchColumn
  values: string[]
  onChange: (values: string[]) => void
}

/** DSL で決めた検索の欄1つ */
function SearchField({ definition, column, values, onChange }: SearchFieldProps) {
  const { t, i18n } = useTranslation()
  const { timeZone, nameOf } = useRecordTexts(definition)
  const label = nameOf(column)
  const { operator } = column.search
  const value = (index: number, name?: string, id?: string): ReactNode => (
    <ConditionValue
      id={id}
      target={definition}
      column={column}
      label={name}
      value={values[index] ?? ''}
      timeZone={timeZone}
      end={index === 1}
      onChange={(next) => {
        const changed = [values[0] ?? '', values[1] ?? '']
        changed[index] = next
        onChange(operator === 'RANGE' ? changed : changed.slice(0, 1))
      }}
    />
  )
  return (
    <FilterField label={label}>
      {(id) => {
        if (operator === 'RANGE') {
          return (
            <div className="filter-range">
              {value(0, t('filter.fromOf', { name: label }), id)}
              <span>–</span>
              {value(1, t('filter.toOf', { name: label }))}
            </div>
          )
        }
        if (!isMultiple(column)) return value(0, undefined, id)
        const choices =
          column.options.length > 0
            ? column.options.map((option) => ({
                value: option.value,
                label: (i18n.language === 'en' ? option.label.en : option.label.ja) || option.value,
              }))
            : booleanChoices(column, t)
        return (
          <div id={id} role="group" aria-label={label} className="filter-choices">
            {choices.map((option) => (
              <Checkbox
                key={option.value}
                label={option.label}
                checked={values.includes(option.value)}
                onChange={(on) =>
                  onChange(on ? [...values, option.value] : values.filter((entry) => entry !== option.value))
                }
              />
            ))}
          </div>
        )
      }}
    </FilterField>
  )
}

/** コンマで区切って並べる値 */
function ListValue(props: { label: string; values: string[]; onChange: (values: string[]) => void }) {
  const { t } = useTranslation()
  return (
    <TextInput
      aria-label={props.label}
      placeholder={t('filter.inPlaceholder')}
      value={props.values.join(', ')}
      onChange={(text) => props.onChange(text === '' ? [] : text.split(/, ?/))}
    />
  )
}

interface ConditionRowProps {
  definition: TableDefinition
  condition: Condition
  onChange: (change: Partial<Condition>) => void
  onRemove: () => void
}

/** 足した条件1つ。列・比べ方・値を選ぶ */
function ConditionRow({ definition, condition, onChange, onRemove }: ConditionRowProps) {
  const { t } = useTranslation()
  const { timeZone, nameOf } = useRecordTexts(definition)
  const columns = definition.columns.filter(({ operators }) => operators.length > 0)
  const column = columns.find((entry) => entry.name === condition.column)
  if (!column) return null
  const count = valueCount(condition.operator)
  const setValue = (index: number, value: string) => {
    const values = [...condition.values]
    while (values.length <= index) values.push('')
    values[index] = value
    onChange({ values })
  }
  return (
    <div className="filter-panel-row">
      <Select
        aria-label={t('filter.column')}
        value={condition.column}
        options={columns.map((entry) => ({ value: entry.name, label: nameOf(entry) }))}
        onChange={(name) => {
          const next = columns.find((entry) => entry.name === name)
          onChange({ column: name, operator: (next && operatorsOf(next)[0]) ?? 'IS_NULL', values: [] })
        }}
      />
      <Select
        aria-label={t('filter.operator')}
        value={condition.operator}
        options={operatorsOf(column).map((operator) => ({ value: operator, label: t(`filter.operators.${operator}`) }))}
        onChange={(operator) => onChange({ operator: operator as Operator })}
      />
      <div className="filter-panel-values">
        {count === null ? (
          <ListValue label={t('filter.value')} values={condition.values} onChange={(values) => onChange({ values })} />
        ) : (
          Array.from({ length: count }, (_, index) => (
            <ConditionValue
              key={index}
              target={definition}
              column={column}
              label={count === 1 ? t('filter.value') : t(index === 0 ? 'filter.from' : 'filter.to')}
              value={condition.values[index] ?? ''}
              timeZone={timeZone}
              end={index === 1 || condition.operator === 'LE' || condition.operator === 'GT'}
              onChange={(value) => setValue(index, value)}
            />
          ))
        )}
      </div>
      <Button type="button" variant="ghost" size="sm" aria-label={t('filter.removeRow')} onClick={onRemove}>
        <Icon name="close" size={16} />
      </Button>
    </div>
  )
}

interface ConditionValueProps {
  id?: string | undefined
  target: ReferenceTarget
  column: ColumnDefinition
  /** 見出しの欄が別にあるときは無し */
  label?: string | undefined
  value: string
  timeZone: string
  /** 範囲の終わりか。夏時間の終わりに2回ある時刻を、後の方とする */
  end?: boolean
  onChange: (value: string) => void
}

function ConditionValue({ id, target, column, label, value, timeZone, end, onChange }: ConditionValueProps) {
  const { t, i18n } = useTranslation()
  const references = useReferenceOptions(target, column)
  const choices =
    column.options.length > 0
      ? column.options.map((option) => ({
          value: option.value,
          label: (i18n.language === 'en' ? option.label.en : option.label.ja) || option.value,
        }))
      : column.valueType === 'BOOLEAN'
        ? booleanChoices(column, t)
        : references.data && !references.data.tooMany
          ? references.data.items.map((item) => ({ value: item.value, label: referenceText(item.value, item.label) }))
          : undefined
  if (choices) {
    return (
      <Select
        id={id}
        aria-label={label}
        value={value}
        options={[
          { value: '', label: t('common.choose') },
          // 共有された URL などで、選択肢に無い値が使われていることがある
          ...(value === '' || choices.some((choice) => choice.value === value) ? [] : [{ value, label: value }]),
          ...choices,
        ]}
        onChange={onChange}
      />
    )
  }
  const type = inputTypeOf(column.valueType, value, column.formPart)
  return (
    <TextInput
      id={id}
      aria-label={label}
      type={type}
      step={type === 'time' || type === 'datetime-local' ? 1 : undefined}
      placeholder={column.valueType === 'TIME_TZ' ? TIME_TZ_EXAMPLE : undefined}
      value={toInput(column.valueType, value, timeZone)}
      onChange={(text) => onChange(fromInput(column.valueType, text, timeZone, end) ?? '')}
    />
  )
}
