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
import { Button, Modal } from 'make-you-chic-ui'
import { useTranslation } from 'react-i18next'
import type { TableDefinition } from '../../../api/types'
import type { Edits } from './edits'
import { useRecordTexts } from './useRecordTable'
import { ValueText } from './ValueText'
import { ScrollList } from '../../../components/ScrollList'

export interface ConflictDialogProps {
  definition: TableDefinition
  edits: Edits
  /** 今の値の上に、自分の変更を重ねる */
  onRebase: (id: string) => void
  /** 自分の変更を捨てる */
  onDrop: (id: string) => void
  onClose: () => void
}

/** ほかの人が先に変えていた行（REC-024）。1行ずつ、どうするかを選ぶ。 */
export function ConflictDialog({ definition, edits, onRebase, onDrop, onClose }: ConflictDialogProps) {
  const { t } = useTranslation()
  const { timeZone, nameOf, keyText } = useRecordTexts(definition)
  const [entry] = edits.conflicts
  if (!entry) return null
  const [id, current] = entry
  const mine = edits.updated.get(id)
  const before = mine?.base.values ?? edits.deleted.get(id)?.values ?? {}
  const columns = definition.columns.filter(
    ({ name }) => before[name] !== current.values[name] || mine?.values[name] !== undefined,
  )
  return (
    <Modal
      open
      onClose={onClose}
      title={t('records.conflictTitle')}
      size="lg"
      role="alertdialog"
      closeLabel={t('common.close')}
      closeOnBackdropClick={false}
    >
      <div className="stack">
        <p>{t('records.conflictText', { row: keyText(id) })}</p>
        {edits.conflicts.size > 1 && (
          <p className="muted">{t('records.conflictRest', { n: edits.conflicts.size - 1 })}</p>
        )}
        <ScrollList>
          <table className="list-table" aria-label={t('records.conflictTitle')}>
            <thead>
              <tr>
                <th>{t('records.column')}</th>
                <th>{t('records.opened')}</th>
                <th>{t('records.current')}</th>
                <th>{t('records.mine')}</th>
              </tr>
            </thead>
            <tbody>
              {columns.map((column) => (
                <tr key={column.name}>
                  <td>{nameOf(column)}</td>
                  <td>
                    <ValueText column={column} value={before[column.name]} timeZone={timeZone} />
                  </td>
                  <td>
                    <ValueText column={column} value={current.values[column.name]} timeZone={timeZone} />
                  </td>
                  <td>
                    {mine?.values[column.name] === undefined ? (
                      <span className="muted">{mine ? t('records.notChanged') : t('records.states.deleted')}</span>
                    ) : (
                      <strong>
                        <ValueText column={column} value={mine.values[column.name]} timeZone={timeZone} />
                      </strong>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </ScrollList>
      </div>
      <div className="button-row">
        <Button variant="secondary" onClick={() => onDrop(id)}>
          {t('records.dropMine')}
        </Button>
        <Button onClick={() => onRebase(id)}>{t(mine ? 'records.keepMine' : 'records.keepDelete')}</Button>
      </div>
    </Modal>
  )
}
