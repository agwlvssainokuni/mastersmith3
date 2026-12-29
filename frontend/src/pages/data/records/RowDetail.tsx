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

import { Alert, Button, Modal } from 'make-you-chic-ui'
import { Fragment, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { ColumnDefinition, Row, RowValues, TableDefinition } from '../../../api/types'
import { useApi } from '../../../api/useApi'
import { Loadable } from '../../../components/Status'
import { isBaseRow, type BaseRow, type CellProblem } from './edits'
import { FieldEditor } from './FieldEditor'
import { ReferenceLabel } from './references'
import { useRecordTexts } from './useRecordTable'
import { ValueText } from './ValueText'

export interface RowDetailProps {
  definition: TableDefinition
  id: string
  /** 今ある行なら、一覧で読んだ行。追加する行なら undefined */
  row: Row | undefined
  /** 変えた分だけの値 */
  changes: RowValues
  problems: CellProblem[]
  deleted: boolean
  /** 前の反映が届いたか分からないままか */
  uncertain: boolean
  onSet: (column: string, value: string | null, base?: BaseRow) => void
  onUnset: (column: string) => void
  onPick: (column: string, base?: BaseRow) => void
  /** この行だけをすぐに保存する（REC-021） */
  onSave: () => Promise<void>
  onClose: () => void
}

/** 1行の詳細と、行の追加（REC-005・REC-021）。長い値の全文を読み、列の多いテーブルを縦に並べて直せる。 */
export function RowDetail(props: RowDetailProps) {
  const { t } = useTranslation()
  const { definition, id, row, changes, problems } = props
  const { keyText, problemOf } = useRecordTexts(definition)
  const [saving, setSaving] = useState(false)
  /** 欄に何か打ったか。値が決まるのは欄から離れたときなので、ボタンの文言は先に変えておく */
  const [touched, setTouched] = useState(false)
  // 一覧の値は途中で切れていることがあるため、全文を読み直す
  const full = useApi<Row>(
    row?.key
      ? {
          method: 'POST',
          path: '/api/records/get',
          body: { schema: definition.schema, table: definition.name, key: row.key },
        }
      : null,
  )
  const pending = !row || touched || Object.keys(changes).length > 0
  const editable = !props.deleted && definition.columns.some((column) => (row ? column.update : column.create) === null)
  const general = problems.filter((problem) => !shownColumns(definition).some(({ name }) => name === problem.column))
  const touch = () => setTouched(true)
  const save = async () => {
    setSaving(true)
    await props.onSave()
    setSaving(false)
  }
  return (
    <Modal
      open
      onClose={props.onClose}
      title={row ? t('records.detailTitle', { row: keyText(id) }) : t('records.newRow')}
      size="lg"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      {props.uncertain && pending && <Alert variant="warning">{t('records.maybeApplied')}</Alert>}
      {general.length > 0 && <Alert variant="danger">{general.map(problemOf).join(' ')}</Alert>}
      {row?.key ? (
        <Loadable state={full}>{(loaded) => <Fields {...props} row={loaded} onTouch={touch} />}</Loadable>
      ) : (
        <Fields {...props} onTouch={touch} />
      )}
      <div className="button-row">
        <Button variant="secondary" onClick={props.onClose}>
          {t(pending && !props.deleted ? 'records.keepRow' : 'common.close')}
        </Button>
        {editable && (
          <Button loading={saving} onClick={() => void save()}>
            {t('records.saveRow')}
          </Button>
        )}
      </div>
    </Modal>
  )
}

/** 詳細に出す列。主キーは、どの行かが分かるように必ず出す */
function shownColumns(definition: TableDefinition): ColumnDefinition[] {
  return definition.columns.filter((column) => column.detailVisible || column.primaryKey)
}

function Fields(props: RowDetailProps & { onTouch: () => void }) {
  const { t } = useTranslation()
  const { definition, row, changes, problems } = props
  const { timeZone, nameOf, problemOf } = useRecordTexts(definition)
  const denialOf = (column: ColumnDefinition) => (props.deleted ? 'DELETED' : row ? column.update : column.create)
  return (
    <div className="records-detail" onInput={props.onTouch}>
      {shownColumns(definition).map((column) => {
        const changed = changes[column.name] !== undefined
        const value = changed ? changes[column.name] : row?.values[column.name]
        const denial = denialOf(column)
        const problem = problems.find((entry) => entry.column === column.name)
        const label = nameOf(column)
        const base = row && isBaseRow(row) ? row : undefined
        return (
          <Fragment key={column.name}>
            <div className="records-detail-name">
              {label}
              {label !== column.name && <div className="mono muted">{column.name}</div>}
              {column.required && denial === null && <div className="muted">{t('records.requiredMark')}</div>}
            </div>
            <div className={changed && row ? 'records-detail-changed' : undefined}>
              {denial === null ? (
                <FieldEditor
                  // 取り消しや保存の後に、入力欄を今の値にそろえる
                  key={JSON.stringify(value ?? null)}
                  target={definition}
                  column={column}
                  value={value}
                  timeZone={timeZone}
                  label={label}
                  onCommit={(next) => props.onSet(column.name, next, base)}
                  onPick={() => props.onPick(column.name, base)}
                />
              ) : (
                <div className="records-detail-value">
                  <ValueText column={column} value={value} timeZone={timeZone} />
                  <ReferenceLabel target={definition} column={column} value={value} />
                  {denial !== 'DELETED' && <div className="muted">{t(`records.denials.${denial}`)}</div>}
                </div>
              )}
              {!row && changed && (
                <button type="button" className="link-button" onClick={() => props.onUnset(column.name)}>
                  {t('records.useDefault')}
                </button>
              )}
              {problem && (
                <div className="records-detail-problem" role="alert">
                  {problemOf(problem)}
                </div>
              )}
            </div>
          </Fragment>
        )
      })}
    </div>
  )
}
