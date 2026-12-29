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

import './FieldEditor.css'
import type { TFunction } from 'i18next'
import { Button, Checkbox, RadioGroup, Select, Switch, Textarea, TextInput } from 'make-you-chic-ui'
import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import type { ColumnDefinition } from '../../../api/types'
import { fromInput, inputTypeOf, TIME_TZ_EXAMPLE, toInput } from '../../../components/input'
import { labelText } from '../../../components/labels'
import { booleanChoices, optionOf } from '../../../components/options'
import { offsetOf, twiceOf } from '../../../components/value'
import { ReferenceLabel, referenceText, useReferenceOptions, type ReferenceTarget } from './references'

export interface FieldEditorProps {
  /** 列のあるテーブル。参照の選択肢を読むのに使う */
  target: ReferenceTarget
  column: ColumnDefinition
  /** 値を出さない列か、追加する行でまだ入れていなければ undefined */
  value: string | null | undefined
  timeZone: string
  label: string
  /** 一覧のセルの中か。開いたらすぐ入力でき、Enter で確定、Esc でやめる */
  inline?: boolean
  onCommit: (value: string | null) => void
  /** 変えずに終えた */
  onCancel?: () => void
  /** 参照先を検索して選ぶ窓を開く */
  onPick: () => void
}

/** 選択肢。label は画面の言語にしたもの */
interface Choice {
  value: string
  label: string
}

const NULL_CHOICE = '\u0000null'

/** まだ入れていない欄に薄く出す文字 */
function emptyText(column: ColumnDefinition, t: TFunction): string {
  if (column.secret) return t('records.secret')
  return column.required ? t('common.choose') : t('records.default')
}

/** 列の入力部品（REC-005・REC-020）。DSL の部品で出し、NULL と空の文字を選び分けられるようにする。 */
export function FieldEditor(props: FieldEditorProps) {
  const { t, i18n } = useTranslation()
  const { column, value, inline, label, onCommit } = props
  if (column.reference?.source === 'REFERENCE') return <ReferenceEditor {...props} />
  if (column.options.length > 0) {
    const choices = column.options.map((option) => ({
      value: option.value,
      label: labelText(option.label, i18n.language, option.value),
    }))
    return <ChoiceEditor {...props} choices={choices} />
  }
  if (column.valueType === 'BOOLEAN') {
    // NULL の無い真偽は、DSL の部品（チェックかスイッチ）のまま出せる。まだ入れていないことは、外した形では表せない
    if (!inline && !column.nullable && value !== null && value !== undefined) {
      const Part = column.formPart === 'switch' ? Switch : Checkbox
      return <Part aria-label={label} checked={value === 'true'} onChange={(on) => onCommit(on ? 'true' : 'false')} />
    }
    return <ChoiceEditor {...props} choices={booleanChoices(column, t)} />
  }
  return <TextEditor {...props} />
}

/** ほかのテーブルの値から選ぶ。多すぎて並べられなければ、検索して選ぶ形にする（REC-031・REC-032）。 */
function ReferenceEditor(props: FieldEditorProps) {
  const { t } = useTranslation()
  const options = useReferenceOptions(props.target, props.column)
  if (options.data && !options.data.tooMany) {
    const choices = options.data.items.map((item) => ({
      value: item.value,
      label: referenceText(item.value, item.label),
    }))
    return <ChoiceEditor {...props} choices={choices} />
  }
  if (options.loading) return <span className="muted">{t('common.loading')}</span>
  return <TextEditor {...props} />
}

function ChoiceEditor(props: FieldEditorProps & { choices: Choice[] }) {
  const { t } = useTranslation()
  const { column, value, label, inline, choices, onCommit, onCancel } = props
  const box = useRef<HTMLDivElement>(null)
  const group = useId()
  useEffect(() => {
    if (inline) box.current?.querySelector('select')?.focus()
  }, [inline])
  // 選択肢と書き方だけが違う値（1.0 と 1 など）は、その選択肢を選んだ形で出す
  const chosen = value == null ? value : (optionOf(column, value)?.value ?? value)
  const known = chosen == null || choices.some((choice) => choice.value === chosen)
  const options: Choice[] = [
    ...(column.nullable || value === null || value === undefined
      ? [
          {
            value: NULL_CHOICE,
            label: value === undefined ? emptyText(column, t) : column.nullable ? 'NULL' : t('common.choose'),
          },
        ]
      : []),
    // 選択肢に無い値が入っている行でも、今の値を見失わないようにする
    ...(known ? [] : [{ value: chosen, label: chosen }]),
    ...choices,
  ]
  const commit = (next: string) => {
    if (next !== NULL_CHOICE) onCommit(next)
    else if (column.nullable) onCommit(null)
  }
  if (column.formPart === 'radio' && !inline) {
    return (
      <RadioGroup
        name={group}
        legend={<span className="visually-hidden">{label}</span>}
        value={chosen ?? NULL_CHOICE}
        options={options}
        onChange={commit}
      />
    )
  }
  return (
    <div
      ref={box}
      className="field-editor"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) onCancel?.()
      }}
    >
      <Select
        aria-label={label}
        value={chosen ?? NULL_CHOICE}
        options={options}
        onChange={commit}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && inline) {
            event.stopPropagation()
            onCancel?.()
          }
        }}
      />
    </div>
  )
}

function TextEditor(props: FieldEditorProps) {
  const { t } = useTranslation()
  const { column, value, timeZone, label, inline, onCommit, onCancel, onPick } = props
  const { valueType, secret } = column
  const initial = secret ? '' : toInput(valueType, value, timeZone)
  const [text, setText] = useState(initial)
  /** 秒の小数を入れるために、日時を文字で書くか */
  const [written, setWritten] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const done = useRef(false)
  useEffect(() => {
    if (inline) box.current?.querySelector('input')?.focus()
  }, [inline])

  const finish = (action?: () => void) => {
    // Enter で確定した後の、欄から離れたことの知らせで、二重に確定しない
    if (inline && done.current) return
    done.current = true
    action?.()
  }
  /** 触っていない欄は、変えたことにしない。NULL を開いて閉じただけで、空の文字にしないため */
  const commit = () => finish(text === initial ? onCancel : () => onCommit(fromInput(valueType, text, timeZone)))
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.nativeEvent.isComposing) return
    if (event.key === 'Enter' && inline) {
      event.preventDefault()
      commit()
    }
    if (event.key === 'Escape' && inline) {
      event.stopPropagation()
      finish(onCancel)
    }
  }
  const placeholder =
    value === null
      ? 'NULL'
      : secret
        ? t(value === undefined ? 'records.secret' : 'records.newSecret')
        : value === undefined && !column.required
          ? emptyText(column, t)
          : valueType === 'TIME_TZ'
            ? TIME_TZ_EXAMPLE
            : undefined
  const suggested = inputTypeOf(valueType, value, column.formPart)
  const type = secret ? 'password' : written ? 'text' : suggested
  const fractional = (suggested === 'time' || suggested === 'datetime-local') && column.scale !== 0
  const twice = !inline && value && valueType === 'DATETIME_TZ' ? twiceOf(value, timeZone) : undefined
  return (
    <div>
      <div
        ref={box}
        className="field-editor"
        onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget)) commit()
        }}
      >
        {column.formPart === 'textarea' && !inline ? (
          <Textarea aria-label={label} rows={4} value={text} placeholder={placeholder} onChange={setText} />
        ) : (
          <TextInput
            aria-label={label}
            type={type}
            step={type === 'time' || type === 'datetime-local' ? 1 : undefined}
            inputMode={valueType === 'INTEGER' || valueType === 'DECIMAL' ? 'decimal' : undefined}
            autoComplete={secret ? 'new-password' : 'off'}
            value={text}
            placeholder={placeholder}
            onChange={setText}
            onKeyDown={onKeyDown}
          />
        )}
        {column.reference && (
          <Button
            type="button"
            size="sm"
            variant="secondary"
            aria-label={t('records.pickTitle', { name: label })}
            onClick={() => finish(onPick)}
          >
            {t('records.pick')}
          </Button>
        )}
        {!inline && fractional && !written && (
          <Button
            type="button"
            size="sm"
            variant="ghost"
            title={t('records.writeTimeHelp')}
            onClick={() => {
              setWritten(true)
              setText(text.replace('T', ' '))
            }}
          >
            {t('records.writeTime')}
          </Button>
        )}
        {valueType === 'STRING' && !secret && value !== '' && text === '' && (
          <Button type="button" size="sm" variant="ghost" onClick={() => finish(() => onCommit(''))}>
            {t('records.setEmpty')}
          </Button>
        )}
        {column.nullable && value !== null && (
          <Button type="button" size="sm" variant="ghost" onClick={() => finish(() => onCommit(null))}>
            NULL
          </Button>
        )}
      </div>
      {twice && (
        <div className="field-editor-twice">
          <Select
            aria-label={t('records.twice', { name: label })}
            value={value === twice[1] ? twice[1] : twice[0]}
            options={twice.map((instant, index) => ({
              value: instant,
              label: t(index === 0 ? 'records.twiceFirst' : 'records.twiceSecond', {
                offset: offsetOf(instant, timeZone),
              }),
            }))}
            onChange={(next) => onCommit(next)}
          />
        </div>
      )}
      {!inline && column.reference && <ReferenceLabel target={props.target} column={column} value={value} />}
    </div>
  )
}
